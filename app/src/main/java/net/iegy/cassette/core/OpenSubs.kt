package net.iegy.cassette.core

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.ByteBuffer
import java.nio.ByteOrder

data class OnlineSub(val fileId: Long, val lang: String, val release: String, val downloads: Int, val hashMatch: Boolean)

/** OpenSubtitles.com REST client. */
object OpenSubs {
    private const val BASE = "https://api.opensubtitles.com/api/v1"
    private const val BUILT_IN_KEY = "NQ07kMSRYPwh88tvmuC6B02KFQbWOmVZ"
    private const val UA = "Cassette v1.1"

    private fun key() = Prefs.osApiKey.ifBlank { BUILT_IN_KEY }

    private fun call(method: String, path: String, body: JSONObject? = null, auth: Boolean = false): Pair<Int, String> {
        val c = URL(BASE + path).openConnection() as HttpURLConnection
        c.requestMethod = method
        c.connectTimeout = 12000; c.readTimeout = 20000
        c.setRequestProperty("Api-Key", key())
        c.setRequestProperty("User-Agent", UA)
        c.setRequestProperty("Accept", "application/json")
        if (auth && Prefs.osToken.isNotBlank()) c.setRequestProperty("Authorization", "Bearer ${Prefs.osToken}")
        if (body != null) {
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json")
            c.outputStream.use { it.write(body.toString().toByteArray()) }
        }
        val code = c.responseCode
        val text = (if (code in 200..299) c.inputStream else c.errorStream)?.use { it.readBytes().toString(Charsets.UTF_8) } ?: ""
        return code to text
    }

    /** Standard OpenSubtitles hash: file size + checksum of the first and last 64 KB. */
    fun hash(ctx: Context, uri: Uri): String? = runCatching {
        val chunk = 65536L
        ctx.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
            FileInputStream(pfd.fileDescriptor).channel.use { ch ->
                val size = ch.size()
                if (size < chunk * 2) return@runCatching null
                var h = size
                for (start in listOf(0L, size - chunk)) {
                    val buf = ByteBuffer.allocate(chunk.toInt()).order(ByteOrder.LITTLE_ENDIAN)
                    ch.position(start); while (buf.hasRemaining() && ch.read(buf) > 0) {}
                    buf.flip()
                    val lb = buf.asLongBuffer()
                    while (lb.hasRemaining()) h += lb.get()
                }
                String.format(java.util.Locale.US, "%016x", h)
            }
        }
    }.getOrNull()

    /** Strips release noise from a file name to get a searchable title. */
    fun cleanTitle(name: String): String = name.substringBeforeLast('.')
        .replace(Regex("[._]+"), " ")
        .replace(Regex("""(?i)\b(1080p|720p|2160p|4k|x264|x265|h264|h265|hevc|web[- ]?dl|webrip|bluray|brrip|hdrip|dvdrip|aac|ac3|dts|yify|rarbg)\b.*"""), "")
        .replace(Regex("""\[.*?]|\(.*?\)"""), "")
        .trim()

    suspend fun search(ctx: Context, uri: Uri, name: String, query: String? = null): Result<List<OnlineSub>> = withContext(Dispatchers.IO) {
        runCatching {
            val hash = if (query == null) hash(ctx, uri) else null
            val q = query ?: cleanTitle(name)
            val params = buildList {
                if (hash != null) add("moviehash=$hash")
                if (q.isNotBlank()) add("query=" + URLEncoder.encode(q, "UTF-8"))
                add("languages=" + URLEncoder.encode(Prefs.subLangs, "UTF-8"))
                add("order_by=download_count")
            }.sorted().joinToString("&") // the API wants alphabetical parameters (else it redirects)
            val (code, text) = call("GET", "/subtitles?$params")
            if (code !in 200..299) error("HTTP $code ${JSONObject(text.ifBlank { "{}" }).optString("message")}")
            val data = JSONObject(text).getJSONArray("data")
            (0 until data.length()).mapNotNull { i ->
                val a = data.getJSONObject(i).getJSONObject("attributes")
                val files = a.optJSONArray("files") ?: return@mapNotNull null
                if (files.length() == 0) return@mapNotNull null
                OnlineSub(
                    files.getJSONObject(0).getLong("file_id"), a.optString("language"),
                    a.optString("release").ifBlank { files.getJSONObject(0).optString("file_name") },
                    a.optInt("download_count"), a.optBoolean("moviehash_match"),
                )
            }.sortedWith(compareByDescending<OnlineSub> { it.hashMatch }.thenByDescending { it.downloads })
        }
    }

    suspend fun download(ctx: Context, sub: OnlineSub): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val (code, text) = call("POST", "/download", JSONObject().put("file_id", sub.fileId), auth = true)
            val o = JSONObject(text.ifBlank { "{}" })
            if (code !in 200..299) error(o.optString("message").ifBlank { "HTTP $code" })
            val link = o.getString("link")
            val name = o.optString("file_name", "online.srt")
            val bytes = URL(link).openStream().use { it.readBytes() }
            val dir = File(ctx.cacheDir, "subs").apply { mkdirs() }
            val out = File(dir, "${System.currentTimeMillis()}_${name.replace(Regex("[^A-Za-z0-9._-]"), "_")}")
            out.writeText(SubtitleUtil.decode(bytes), Charsets.UTF_8)
            out
        }
    }

    suspend fun login(user: String, pass: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val (code, text) = call("POST", "/login", JSONObject().put("username", user).put("password", pass))
            val o = JSONObject(text.ifBlank { "{}" })
            if (code !in 200..299) error(o.optString("message").ifBlank { "HTTP $code" })
            o.getString("token").also { Prefs.osToken = it; Prefs.osUser = user }
        }
    }

    fun logout() { Prefs.osToken = ""; Prefs.osUser = "" }
}
