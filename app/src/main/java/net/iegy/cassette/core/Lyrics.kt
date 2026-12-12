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

    /** One lyrics entry on lrclib. */
    data class Candidate(
        val id: Long, val track: String, val artist: String, val album: String,
        val durationMs: Long, val synced: String?, val plain: String?,
    ) {
        val text: String? get() = synced ?: plain
    }

    /** Where the chosen lyrics of a song are kept (v2: the v1 cache could hold another song's lyrics). */
    private fun cacheFile(ctx: Context, title: String, artist: String): File {
        val dir = File(ctx.cacheDir, "lyrics2").apply { mkdirs() }
        return File(dir, (artist + "|" + title).hashCode().toString() + ".lrc")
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
        runCatching { File(ctx.cacheDir, "lyrics").deleteRecursively() } // old cache, may hold wrong lyrics
        val cache = cacheFile(ctx, title, artist)
        if (cache.exists()) return@withContext if (cache.length() == 0L) null else parse(cache.readText(), "cache")
        // 3. lrclib.net
        if (!Prefs.onlineLyrics || title.isBlank()) return@withContext null
        val best = runCatching { candidates(title, artist, durationMs).firstOrNull() }.getOrNull()
        val text = best?.text
        runCatching { cache.writeText(text ?: "") }
        text?.let { parse(it, "lrclib") }
    }

    /** Other lyrics lrclib has for this song, best match first (for «choose other lyrics»). */
    suspend fun alternatives(title: String, artist: String, durationMs: Long): List<Candidate> = withContext(Dispatchers.IO) {
        runCatching { candidates(title, artist, durationMs, strict = false) }.getOrDefault(emptyList())
    }

    /** Keeps [c] as this song's lyrics (or "no lyrics" when null) and shows it now. */
    suspend fun choose(ctx: Context, title: String, artist: String, c: Candidate?) = withContext(Dispatchers.IO) {
        val text = c?.text
        runCatching { cacheFile(ctx, title, artist).writeText(text ?: "") }
        current.value = text?.let { parse(it, "lrclib") }
    }

    private fun get(url: String): String? {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 8000; c.readTimeout = 10000
        c.setRequestProperty("User-Agent", "Cassette player (https://iegy.net/mp)")
        return if (c.responseCode == 200) c.inputStream.use { it.readBytes().toString(Charsets.UTF_8) } else null
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    private fun JSONObject.str(k: String) = optString(k).takeIf { it.isNotBlank() && it != "null" }

    private fun cand(o: JSONObject) = Candidate(
        o.optLong("id"), o.optString("trackName"), o.optString("artistName"), o.optString("albumName"),
        (o.optDouble("duration", 0.0) * 1000).toLong(), o.str("syncedLyrics"), o.str("plainLyrics"),
    )

    /**
     * Everything lrclib finds for the song, checked against the title, the artist, the length and the
     * script of the words, best first. With [strict] only real matches are kept: the old code took the
     * first search result of about the right length, which was often another song or a translation.
     */
    private fun candidates(title: String, artist: String, durationMs: Long, strict: Boolean = true): List<Candidate> {
        val ct = cleanTitle(title)
        val hasArtist = artist.isNotBlank() && artist != "—"
        val found = LinkedHashMap<Long, Candidate>()
        fun add(c: Candidate) { if (c.text != null && c.id !in found) found[c.id] = c }
        if (hasArtist) {
            get("https://lrclib.net/api/get?track_name=${enc(ct)}&artist_name=${enc(artist)}" +
                (if (durationMs > 0) "&duration=${durationMs / 1000}" else ""))?.let { add(cand(JSONObject(it))) }
            // A sure exact match needs no searching.
            if (strict) found.values.firstOrNull()?.takeIf { score(it, ct, artist, durationMs) >= 0.8 }?.let { return listOf(it) }
            get("https://lrclib.net/api/search?track_name=${enc(ct)}&artist_name=${enc(artist)}")
                ?.let { val a = JSONArray(it); for (i in 0 until a.length()) add(cand(a.getJSONObject(i))) }
        }
        get("https://lrclib.net/api/search?q=${enc(if (hasArtist) "$artist $ct" else ct)}")
            ?.let { val a = JSONArray(it); for (i in 0 until a.length()) add(cand(a.getJSONObject(i))) }
        if (found.size < 3 && hasArtist) get("https://lrclib.net/api/search?track_name=${enc(ct)}")
            ?.let { val a = JSONArray(it); for (i in 0 until a.length()) add(cand(a.getJSONObject(i))) }
        val scored = found.values.map { it to score(it, ct, if (hasArtist) artist else "", durationMs) }
        return scored.filter { !strict || it.second >= ACCEPT }.sortedByDescending { it.second }.map { it.first }.take(20)
    }

    private const val ACCEPT = 0.55

    /** 0..1 — how sure we are that [c] is the lyrics of this song, in its own language. */
    internal fun score(c: Candidate, title: String, artist: String, durationMs: Long): Double {
        val ts = similarity(cleanTitle(c.track), title)
        if (ts < 0.5) return 0.0
        val dDiff = if (durationMs > 0 && c.durationMs > 0) kotlin.math.abs(c.durationMs - durationMs) else -1L
        if (dDiff > 8000) return 0.0
        val ds = if (dDiff < 0) 0.5 else 1.0 - dDiff / 8000.0
        val asim = if (artist.isBlank()) 0.5 else similarity(c.artist, artist)
        // Same script as the title: an Arabic title wants Arabic words (not a translation or a romanisation).
        val words = c.text.orEmpty().replace(Regex("""\[[^\]]*]"""), "")
        val titleArabic = arabicShare(title) > 0.5
        val wordsArabic = arabicShare(words)
        val scriptOk = when {
            titleArabic -> wordsArabic > 0.4
            arabicShare(c.track) > 0.5 -> true // lrclib's own title is Arabic too
            else -> wordsArabic < 0.6 || asim > 0.6
        }
        if (!scriptOk) return 0.0
        // Artist written in another script (e.g. "Amr Diab" / «عمرو دياب») can't be compared: lean on the title and length.
        val artistUncomparable = artist.isNotBlank() && (arabicShare(artist) > 0.5) != (arabicShare(c.artist) > 0.5)
        val a = if (artistUncomparable) (if (dDiff in 0..3000) 0.6 else 0.3) else asim
        if (artist.isNotBlank() && !artistUncomparable && asim < 0.3) return 0.0
        return ts * 0.45 + a * 0.3 + ds * 0.15 + (if (c.synced != null) 0.1 else 0.0)
    }

    private fun cleanTitle(t: String) = t.replace(Regex("""\(.*?\)|\[.*?]"""), "")
        .replace(Regex("""(?i)\s(feat\.?|ft\.?)\s.*$"""), "").trim().ifEmpty { t.trim() }

    private fun arabicShare(s: String): Double {
        var letters = 0; var ar = 0
        for (ch in s) if (ch.isLetter()) { letters++; if (ch in '\u0600'..'\u06FF' || ch in '\u0750'..'\u077F' || ch in '\uFB50'..'\uFEFF') ar++ }
        return if (letters == 0) 0.0 else ar.toDouble() / letters
    }

    /** Lower case, no diacritics, one way of writing each Arabic letter, no punctuation. */
    internal fun normalize(s: String): String {
        val sb = StringBuilder()
        for (ch in s.lowercase()) {
            when (ch) {
                in '\u064B'..'\u065F', '\u0670', '\u0640' -> {}
                'أ', 'إ', 'آ', 'ٱ' -> sb.append('ا')
                'ى', 'ئ' -> sb.append('ي')
                'ة' -> sb.append('ه')
                'ؤ' -> sb.append('و')
                else -> sb.append(if (ch.isLetterOrDigit()) ch else ' ')
            }
        }
        return sb.toString().split(' ').filter { it.isNotBlank() }.joinToString(" ")
    }

    internal fun similarity(a: String, b: String): Double {
        val x = normalize(a); val y = normalize(b)
        if (x.isEmpty() || y.isEmpty()) return 0.0
        if (x == y) return 1.0
        if (x.replace(" ", "") == y.replace(" ", "")) return 0.95
        if (x.contains(y) || y.contains(x)) return 0.8
        val tx = x.split(' ').toSet(); val ty = y.split(' ').toSet()
        return tx.intersect(ty).size.toDouble() / tx.union(ty).size
    }
}
