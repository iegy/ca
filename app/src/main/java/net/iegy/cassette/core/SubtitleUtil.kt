package net.iegy.cassette.core

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

object SubtitleUtil {

    fun displayName(ctx: Context, uri: Uri): String? {
        if (uri.scheme == "file") return uri.lastPathSegment
        return runCatching {
            ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull() ?: uri.lastPathSegment
    }

    /**
     * Copies a subtitle into the cache as clean UTF-8. Arabic .srt files are very often
     * Windows-1256; engines would show garbage without this step.
     */
    fun normalize(ctx: Context, uri: Uri, nameHint: String? = null): File? = runCatching {
        val bytes = ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return null
        val name = (nameHint ?: displayName(ctx, uri) ?: "sub.srt").replace(Regex("[^A-Za-z0-9._-]"), "_")
        val ext = Formats.ext(name).ifEmpty { "srt" }
        val text = decode(bytes)
        val dir = File(ctx.cacheDir, "subs").apply { mkdirs() }
        val out = File(dir, "${System.currentTimeMillis()}_${name.substringBeforeLast('.')}.$ext")
        out.writeText(text, Charsets.UTF_8)
        out
    }.getOrNull()

    fun decode(bytes: ByteArray): String {
        // BOMs first.
        if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte())
            return String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
        if (bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte())
            return String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
        if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte())
            return String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
        // Strict UTF-8 attempt.
        try {
            return Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes)).toString()
        } catch (_: CharacterCodingException) { }
        val cs = runCatching { Charset.forName(Prefs.subEncoding) }.getOrDefault(Charset.forName("windows-1256"))
        return String(bytes, cs)
    }

    /** Find subtitle files next to a local video (same base name). */
    fun sidecars(videoPath: String?): List<File> {
        if (videoPath == null) return emptyList()
        val f = File(videoPath)
        val dir = f.parentFile ?: return emptyList()
        val base = f.name.substringBeforeLast('.').lowercase()
        val files = runCatching { dir.listFiles() }.getOrNull() ?: return emptyList()
        return files.filter {
            val n = it.name.lowercase()
            Formats.ext(n) in Formats.subtitleExt && Formats.ext(n) != "txt" && n.startsWith(base)
        }.sortedBy { it.name.length }
    }

    fun mimeFor(ext: String): String = when (ext) {
        "srt" -> "application/x-subrip"
        "ass", "ssa" -> "text/x-ssa"
        "vtt" -> "text/vtt"
        "ttml", "dfxp" -> "application/ttml+xml"
        else -> "application/x-subrip"
    }
}
