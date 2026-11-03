package net.iegy.cassette.desktop.engine

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asComposeImageBitmap
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import com.sun.jna.Memory
import net.iegy.cassette.desktop.AppDirs
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo
import java.io.File

data class MediaInfo(val durationMs: Long, val width: Int, val height: Int)

/** Reads durations and grabs thumbnails with a hidden mpv instance (no window, no sound). */
object Probe {
    private var probe: Mpv? = null
    private var thumb: Mpv? = null
    private var thumbRender: Mpv.SwRender? = null

    private fun probe(): Mpv? = probe ?: runCatching { Mpv(mapOf("vo" to "null", "ao" to "null", "pause" to "yes", "vid" to "no", "aid" to "no", "sid" to "no")) }.getOrNull().also { probe = it }

    /** Waits for FILE_LOADED (or failure) after a loadfile. */
    private fun awaitLoad(m: Mpv, timeoutMs: Long): Boolean {
        val until = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < until) {
            when (m.waitEvent(0.2)) {
                MpvLib.EVENT_FILE_LOADED -> return true
                MpvLib.EVENT_END_FILE, MpvLib.EVENT_SHUTDOWN -> return false
            }
        }
        return false
    }

    @Synchronized
    fun info(f: File): MediaInfo? {
        val m = probe() ?: return null
        m.command("loadfile", f.path, "replace")
        if (!awaitLoad(m, 4000)) { m.command("stop"); return null }
        val d = ((m.double("duration") ?: 0.0) * 1000).toLong()
        var w = 0; var h = 0
        val n = m.get("track-list/count")?.toIntOrNull() ?: 0
        for (i in 0 until n) if (m.get("track-list/$i/type") == "video" && m.get("track-list/$i/albumart") != "yes") {
            w = m.get("track-list/$i/demux-w")?.toIntOrNull() ?: 0; h = m.get("track-list/$i/demux-h")?.toIntOrNull() ?: 0; break
        }
        m.command("stop")
        return MediaInfo(d, w, h)
    }

    private fun thumbPlayer(): Pair<Mpv, Mpv.SwRender>? {
        val t = thumb; val r = thumbRender
        if (t != null && r != null) return t to r
        return runCatching {
            val m = Mpv(mapOf("vo" to "libmpv", "ao" to "null", "pause" to "yes", "aid" to "no", "sid" to "no", "hr-seek" to "no", "hwdec" to "no"))
            val sw = m.SwRender()
            thumb = m; thumbRender = sw
            m to sw
        }.getOrNull()
    }

    private var loaded: String? = null

    /** One frame at [ms] scaled to [width] px wide. Reuses the open file for fast scrubbing. */
    @Synchronized
    fun frame(f: File, ms: Long, width: Int): ImageBitmap? {
        val (m, r) = thumbPlayer() ?: return null
        if (loaded != f.path) {
            m.set("start", String.format(java.util.Locale.US, "%.2f", ms / 1000.0))
            m.command("loadfile", f.path, "replace")
            if (!awaitLoad(m, 4000)) { loaded = null; return null }
            m.set("start", "none")
            loaded = f.path
        } else {
            m.command("seek", String.format(java.util.Locale.US, "%.2f", ms / 1000.0), "absolute+keyframes")
        }
        val vw = m.get("video-params/w")?.toIntOrNull() ?: m.get("width")?.toIntOrNull()
        val vh = m.get("video-params/h")?.toIntOrNull() ?: m.get("height")?.toIntOrNull()
        val until = System.currentTimeMillis() + 2500
        // Wait for the decoder to deliver the frame.
        var ready = false
        while (System.currentTimeMillis() < until) {
            m.waitEvent(0.05)
            if (r.needsFrame()) { ready = true; break }
        }
        if (!ready) return null
        val w0 = (m.get("video-params/w")?.toIntOrNull() ?: vw ?: 16).coerceAtLeast(1)
        val h0 = (m.get("video-params/h")?.toIntOrNull() ?: vh ?: 9).coerceAtLeast(1)
        val w = width.coerceAtMost(w0).coerceAtLeast(16)
        val h = (w.toLong() * h0 / w0).toInt().coerceAtLeast(9)
        val mem = Memory(w.toLong() * h * 4)
        r.render(w, h, mem)
        val bytes = mem.getByteArray(0, w * h * 4)
        val b = Bitmap()
        b.installPixels(ImageInfo(w, h, ColorType.BGRA_8888, ColorAlphaType.OPAQUE), bytes, w * 4)
        b.setImmutable()
        return b.asComposeImageBitmap()
    }

    /** Library thumbnail, cached on disk as JPEG. */
    fun thumbnail(f: File, px: Int): ImageBitmap? {
        val key = (f.path + f.lastModified()).hashCode().toUInt().toString(16)
        val cached = File(AppDirs.cache, "thumbs/$key.jpg")
        if (cached.exists()) return runCatching { Image.makeFromEncoded(cached.readBytes()).toComposeImageBitmap() }.getOrNull()
        val info = runCatching { info(f) }.getOrNull()
        val at = info?.durationMs?.takeIf { it > 0 }?.let { (it * 0.12).toLong().coerceAtMost(90_000) } ?: 5_000
        val img = synchronized(this) { loaded = null; frame(f, at, px) } ?: return null
        runCatching {
            val bmp = img.asSkiaBitmap()
            val data = Image.makeFromBitmap(bmp).encodeToData(EncodedImageFormat.JPEG, 85)
            if (data != null) { cached.parentFile.mkdirs(); cached.writeBytes(data.bytes) }
        }
        return img
    }
}
