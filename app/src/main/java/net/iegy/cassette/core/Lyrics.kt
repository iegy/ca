package net.iegy.cassette.core

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class LyricLine(val timeMs: Long, val text: String)

data class Lyrics(val lines: List<LyricLine>, val synced: Boolean, val source: String) {
    fun indexAt(ms: Long): Int {
        if (!synced || lines.isEmpty()) return -1
        var lo = 0; var hi = lines.size - 1; var ans = -1
        while (lo <= hi) { val mid = (lo + hi) / 2; if (lines[mid].timeMs <= ms) { ans = mid; lo = mid + 1 } else hi = mid - 1 }
        return ans
    }
}

/** Loads lyrics from a sidecar .lrc, then the cache, then lrclib.net (free, no key). */
object LyricsRepo {
    /** Lyrics of the tape currently in the deck. */
    val current = kotlinx.coroutines.flow.MutableStateFlow<Lyrics?>(null)

    private val tag = Regex("""\[(\d{1,3}):(\d{1,2})(?:[.:](\d{1,3}))?]""")

    fun parse(text: String, source: String): Lyrics? {
        var offset = 0L
        val out = ArrayList<LyricLine>()
        val plain = ArrayList<String>()
        text.lineSequence().forEach { raw ->
            val line = raw.trim()
            Regex("""\[offset:([+-]?\d+)]""", RegexOption.IGNORE_CASE).find(line)?.let { offset = it.groupValues[1].toLong(); return@forEach }
            val stamps = tag.findAll(line).toList()
            if (stamps.isEmpty()) {
                if (line.isNotEmpty() && !line.startsWith("[")) plain += line
                return@forEach
            }
            val words = line.substring(stamps.last().range.last + 1).trim()
            stamps.forEach { m ->
                val min = m.groupValues[1].toLong(); val sec = m.groupValues[2].toLong()
                val frac = m.groupValues[3].let { if (it.isEmpty()) 0L else it.padEnd(3, '0').take(3).toLong() }
                out += LyricLine(min * 60_000 + sec * 1000 + frac - offset, words)
            }
        }
        return when {
            out.isNotEmpty() -> Lyrics(out.sortedBy { it.timeMs }, true, source)
            plain.isNotEmpty() -> Lyrics(plain.map { LyricLine(0, it) }, false, source)
            else -> null
        }
    }

    suspend fun load(ctx: Context, uri: String, title: String, artist: String, durationMs: Long): Lyrics? = withContext(Dispatchers.IO) {
        // 1. Sidecar file next to the song.
        Uri.parse(uri).takeIf { it.scheme == "file" }?.path?.let { p ->
            val base = p.substringBeforeLast('.')
            for (ext in listOf("lrc", "LRC", "txt")) {
                val f = File("$base.$ext")
                if (f.canRead()) parse(SubtitleUtil.decode(f.readBytes()), "file")?.let { return@withContext it }
            }
        }
        // 2. Cache (an empty file means "looked before, nothing found").
        val dir = File(ctx.cacheDir, "lyrics").apply { mkdirs() }
        val cache = File(dir, (artist + "|" + title).hashCode().toString() + ".lrc")
        if (cache.exists()) return@withContext if (cache.length() == 0L) null else parse(cache.readText(), "cache")
        // 3. lrclib.net
        if (!Prefs.onlineLyrics || title.isBlank()) return@withContext null
        val text = runCatching { fetch(title, artist, durationMs) }.getOrNull()
        runCatching { cache.writeText(text ?: "") }
        text?.let { parse(it, "lrclib") }
    }

    private fun get(url: String): String? {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 8000; c.readTimeout = 10000
        c.setRequestProperty("User-Agent", "Cassette Android player (https://iegy.net/mp)")
        return if (c.responseCode == 200) c.inputStream.use { it.readBytes().toString(Charsets.UTF_8) } else null
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    private fun fetch(title: String, artist: String, durationMs: Long): String? {
        val cleanTitle = title.replace(Regex("""\(.*?\)|\[.*?]"""), "").trim()
        val hasArtist = artist.isNotBlank() && artist != "—"
        if (hasArtist) {
            val url = "https://lrclib.net/api/get?track_name=${enc(cleanTitle)}&artist_name=${enc(artist)}" +
                (if (durationMs > 0) "&duration=${durationMs / 1000}" else "")
            get(url)?.let { j ->
                val o = JSONObject(j)
                o.optString("syncedLyrics").takeIf { it.isNotBlank() && it != "null" }?.let { return it }
                o.optString("plainLyrics").takeIf { it.isNotBlank() && it != "null" }?.let { return it }
            }
        }
        val q = if (hasArtist) "$artist $cleanTitle" else cleanTitle
        val arr = get("https://lrclib.net/api/search?q=${enc(q)}")?.let { JSONArray(it) } ?: return null
        var best: JSONObject? = null
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            if (durationMs > 0 && kotlin.math.abs(o.optDouble("duration", 0.0) * 1000 - durationMs) > 6000) continue
            if (o.optString("syncedLyrics").isNotBlank()) { best = o; break }
            if (best == null) best = o
        }
        return best?.let { o -> o.optString("syncedLyrics").takeIf { it.isNotBlank() && it != "null" } ?: o.optString("plainLyrics").takeIf { it.isNotBlank() && it != "null" } }
    }
}
