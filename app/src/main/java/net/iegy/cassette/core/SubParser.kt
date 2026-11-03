package net.iegy.cassette.core

import java.io.File

data class Cue(val start: Long, val end: Long, val text: String)

/** Minimal SRT / WebVTT / ASS reader used for the second (top) subtitle line. */
object SubParser {
    private val srtTime = Regex("""(\d{1,2}):(\d{2}):(\d{2})[,.](\d{1,3})""")
    private val vttShort = Regex("""^(\d{2}):(\d{2})[.](\d{3})""")

    fun parse(f: File): List<Cue> = runCatching {
        val text = f.readText()
        when (Formats.ext(f.name)) {
            "ass", "ssa" -> ass(text)
            else -> srt(text)
        }.sortedBy { it.start }
    }.getOrDefault(emptyList())

    private fun ms(m: MatchResult): Long {
        val g = m.groupValues
        return g[1].toLong() * 3_600_000 + g[2].toLong() * 60_000 + g[3].toLong() * 1000 + g[4].padEnd(3, '0').take(3).toLong()
    }

    private fun clean(s: String) = s.replace(Regex("<[^>]+>"), "").replace(Regex("""\{[^}]*}"""), "").replace("\\N", "\n").replace("\\n", "\n").trim()

    private fun srt(text: String): List<Cue> {
        val out = ArrayList<Cue>()
        text.replace("\r", "").split(Regex("\n\\s*\n")).forEach { block ->
            val lines = block.trim().lines()
            val ti = lines.indexOfFirst { "-->" in it }
            if (ti < 0) return@forEach
            val parts = lines[ti].split("-->")
            val a = srtTime.find(parts[0]) ?: vttShort.find(parts[0].trim())?.let { srtTime.find("00:" + it.value) } ?: return@forEach
            val b = srtTime.find(parts.getOrElse(1) { "" }) ?: vttShort.find(parts.getOrElse(1) { "" }.trim())?.let { srtTime.find("00:" + it.value) } ?: return@forEach
            val body = clean(lines.drop(ti + 1).joinToString("\n"))
            if (body.isNotEmpty()) out += Cue(ms(a), ms(b), body)
        }
        return out
    }

    private fun assTime(s: String): Long {
        val p = s.trim().split(':', '.')
        if (p.size < 4) return 0
        return p[0].toLong() * 3_600_000 + p[1].toLong() * 60_000 + p[2].toLong() * 1000 + p[3].padEnd(3, '0').take(3).toLong()
    }

    private fun ass(text: String): List<Cue> = text.lineSequence().filter { it.startsWith("Dialogue:") }.mapNotNull { l ->
        val f = l.removePrefix("Dialogue:").split(',', limit = 10)
        if (f.size < 10) null else Cue(assTime(f[1]), assTime(f[2]), clean(f[9])).takeIf { it.text.isNotEmpty() }
    }.toList()

    fun at(cues: List<Cue>, ms: Long): String? {
        var lo = 0; var hi = cues.size - 1
        while (lo <= hi) {
            val mid = (lo + hi) / 2
            val c = cues[mid]
            when {
                ms < c.start -> hi = mid - 1
                ms > c.end -> lo = mid + 1
                else -> return c.text
            }
        }
        return null
    }
}
