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
    private val infoLock = Any()

    private fun probe(): Mpv? = probe ?: runCatching { Mpv(mapOf("vo" to "null", "ao" to "null", "pause" to "yes", "sid" to "no", "hwdec" to "no")) }.getOrNull().also { probe = it }

    /**
     * Waits for FILE_LOADED (or failure) after a loadfile. An END_FILE that comes before this
     * load's START_FILE belongs to the previous file (stop / replace), so it doesn't count.
     */
    internal fun awaitLoad(m: Mpv, timeoutMs: Long): Boolean {
        val until = System.currentTimeMillis() + timeoutMs
        var started = false
        while (System.currentTimeMillis() < until) {
            when (m.waitEvent(0.2)) {
                MpvLib.EVENT_START_FILE -> started = true
                MpvLib.EVENT_FILE_LOADED -> return true
                MpvLib.EVENT_END_FILE -> if (started) return false
                MpvLib.EVENT_SHUTDOWN -> return false
            }
        }
        return false
    }

    private var failures = 0

    fun info(f: File): MediaInfo? = synchronized(infoLock) { infoNow(f) }

    private fun infoNow(f: File): MediaInfo? {
        val m = probe() ?: return null
        m.command("loadfile", f.path, "replace")
        if (!awaitLoad(m, 4000)) {
            if (failures++ < 20) System.err.println("probe: could not read ${f.path}")
            m.command("stop"); return null
        }
        val d = ((m.double("duration") ?: 0.0) * 1000).toLong()
        var w = 0; var h = 0
        val n = m.get("track-list/count")?.toIntOrNull() ?: 0
        for (i in 0 until n) if (m.get("track-list/$i/type") == "video" && m.get("track-list/$i/albumart") != "yes") {
            w = m.get("track-list/$i/demux-w")?.toIntOrNull() ?: 0; h = m.get("track-list/$i/demux-h")?.toIntOrNull() ?: 0; break
        }
        m.command("stop")
        return MediaInfo(d, w, h)
    }

    /** Library thumbnails have their own decoder; the seek bar gets another (see [Grabber]). */
    private val thumbs = Grabber()

    /** One frame at [ms] (or at a "12%"-style position), scaled to [width] px wide. */
    fun frame(f: File, ms: Long, width: Int): ImageBitmap? = thumbs.frame(f, ms, width)

    /** Library thumbnail, cached on disk as JPEG. */
    fun thumbnail(f: File, px: Int): ImageBitmap? {
        val key = (f.path + f.lastModified()).hashCode().toUInt().toString(16)
        val cached = File(AppDirs.cache, "thumbs/$key.jpg")
        if (cached.exists()) return runCatching { Image.makeFromEncoded(cached.readBytes()).toComposeImageBitmap() }.getOrNull()
        // No duration lookup first: open straight at 12 % of the film.
        val img = thumbs.frameAt(f, "12%", px, fresh = true) ?: return null
        runCatching {
            val data = Image.makeFromBitmap(img.asSkiaBitmap()).encodeToData(EncodedImageFormat.JPEG, 85)
            if (data != null) { cached.parentFile.mkdirs(); cached.writeBytes(data.bytes) }
        }
        return img
    }
}

/**
 * A hidden mpv that decodes single frames. Each user has its own instance and lock, so the
 * library's background work never makes the seek-bar preview wait.
 */
class Grabber {
    private var m: Mpv? = null
    private var r: Mpv.SwRender? = null
    private var loaded: String? = null

    private fun player(): Pair<Mpv, Mpv.SwRender>? {
        val a = m; val b = r
        if (a != null && b != null) return a to b
        return runCatching {
            val mm = Mpv(mapOf("vo" to "libmpv", "ao" to "null", "pause" to "yes", "aid" to "no", "sid" to "no", "hr-seek" to "no", "hwdec" to "no", "demuxer-readahead-secs" to "1"))
            val rr = mm.SwRender()
            m = mm; r = rr
            mm to rr
        }.onFailure { System.err.println("frame grabber: $it") }.getOrNull()
    }

    @Synchronized
    fun frame(f: File, ms: Long, width: Int): ImageBitmap? = frameAt(f, String.format(java.util.Locale.US, "%.2f", ms / 1000.0), width, false)

    @Synchronized
    fun frameAt(f: File, pos: String, width: Int, fresh: Boolean): ImageBitmap? {
        val (mm, rr) = player() ?: return null
        if (fresh || loaded != f.path) {
            mm.set("start", pos)
            mm.command("loadfile", f.path, "replace")
            if (!Probe.awaitLoad(mm, 5000)) { loaded = null; return null }
            mm.set("start", "none")
            loaded = if (fresh) null else f.path
        } else {
            mm.command("seek", pos, "absolute+keyframes")
        }
        val until = System.currentTimeMillis() + 2500
        var ready = false
        while (System.currentTimeMillis() < until) {
            mm.waitEvent(0.03)
            if (rr.needsFrame()) { ready = true; break }
        }
        if (!ready) return null
        val w0 = (mm.get("video-params/w")?.toIntOrNull() ?: 16).coerceAtLeast(1)
        val h0 = (mm.get("video-params/h")?.toIntOrNull() ?: 9).coerceAtLeast(1)
        val w = width.coerceAtMost(w0).coerceAtLeast(16)
        val h = (w.toLong() * h0 / w0).toInt().coerceAtLeast(9)
        val mem = Memory(w.toLong() * h * 4)
        rr.render(w, h, mem)
        val b = Bitmap()
        b.installPixels(ImageInfo(w, h, ColorType.BGRA_8888, ColorAlphaType.OPAQUE), mem.getByteArray(0, w * h * 4), w * 4)
        b.setImmutable()
        return b.asComposeImageBitmap()
    }

    fun release() { runCatching { r?.free() }; runCatching { m?.destroy() }; m = null; r = null }
}
