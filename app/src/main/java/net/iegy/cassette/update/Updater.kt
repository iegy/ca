package net.iegy.cassette.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import net.iegy.cassette.BuildConfig
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

data class Release(val version: String, val notes: String, val apkUrl: String, val size: Long)

/**
 * The release notes in the app's language. An entry may carry an English part under «### English»:
 * Arabic shows the entry without it, English shows only it. Entries without one show as they are.
 */
fun Release.notesFor(lang: String): String = notes.split(Regex("(?m)^(?=## )")).joinToString("") { entry ->
    val i = entry.indexOf("### English")
    if (i < 0) entry
    else {
        val head = entry.substringBefore('\n') + "\n\n"
        if (lang == "en") head + entry.substring(i + "### English".length).trimStart() else entry.substring(0, i)
    }
}.trim()

/** Checks the public release repo (iegy/mp) and installs the APK for this device's CPU. */
object Updater {
    private const val API = "https://api.github.com/repos/iegy/mp/releases/latest"

    suspend fun check(): Release? = withContext(Dispatchers.IO) {
        runCatching {
            val c = URL(API).openConnection() as HttpURLConnection
            c.setRequestProperty("Accept", "application/vnd.github+json")
            c.connectTimeout = 10000; c.readTimeout = 15000
            val json = JSONObject(c.inputStream.use { it.readBytes().toString(Charsets.UTF_8) })
            val tag = json.getString("tag_name").removePrefix("v")
            if (!newer(tag, BuildConfig.VERSION_NAME)) return@runCatching null
            val assets = json.getJSONArray("assets")
            val abi = Build.SUPPORTED_ABIS.firstOrNull() ?: "arm64-v8a"
            var url: String? = null; var size = 0L; var fallback: Pair<String, Long>? = null
            for (i in 0 until assets.length()) {
                val a = assets.getJSONObject(i)
                val name = a.getString("name")
                if (!name.endsWith(".apk")) continue
                if (name.contains(abi)) { url = a.getString("browser_download_url"); size = a.getLong("size") }
                if (name.contains("universal")) fallback = a.getString("browser_download_url") to a.getLong("size")
            }
            if (url == null) fallback?.let { url = it.first; size = it.second }
            url?.let { Release(tag, json.optString("body"), it, size) }
        }.getOrNull()
    }

    fun newer(a: String, b: String): Boolean {
        val x = a.split('.').map { it.filter(Char::isDigit).toIntOrNull() ?: 0 }
        val y = b.split('.').map { it.filter(Char::isDigit).toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(x.size, y.size)) {
            val d = x.getOrElse(i) { 0 } - y.getOrElse(i) { 0 }
            if (d != 0) return d > 0
        }
        return false
    }

    suspend fun download(ctx: Context, r: Release, progress: (Float) -> Unit): File? = withContext(Dispatchers.IO) {
        runCatching {
            val out = File(ctx.cacheDir, "update.apk")
            var link = r.apkUrl
            var conn: HttpURLConnection
            var hops = 0
            while (true) {
                conn = URL(link).openConnection() as HttpURLConnection
                conn.instanceFollowRedirects = false
                conn.connectTimeout = 15000; conn.readTimeout = 30000
                val code = conn.responseCode
                if (code in 300..399 && hops++ < 5) { link = conn.getHeaderField("Location"); continue }
                break
            }
            val total = conn.contentLengthLong.takeIf { it > 0 } ?: r.size
            conn.inputStream.use { input ->
                out.outputStream().use { o ->
                    val buf = ByteArray(128 * 1024); var done = 0L
                    while (true) {
                        val n = input.read(buf); if (n < 0) break
                        o.write(buf, 0, n); done += n
                        if (total > 0) progress(done.toFloat() / total)
                    }
                }
            }
            out
        }.getOrNull()
    }

    fun install(ctx: Context, apk: File) {
        if (Build.VERSION.SDK_INT >= 26 && !ctx.packageManager.canRequestPackageInstalls()) {
            ctx.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return
        }
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", apk)
        ctx.startActivity(
            Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
}
