package net.iegy.cassette.video

import android.net.Uri
import com.sun.jna.Memory
import net.iegy.cassette.core.Prefs
import net.iegy.cassette.desktop.MasterVolume
import net.iegy.cassette.desktop.engine.FrameSink
import net.iegy.cassette.desktop.engine.Mpv
import net.iegy.cassette.desktop.engine.MpvLib
import java.io.File
import java.util.Locale
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit

/** Mo1 on Windows: libmpv with its software renderer (subtitles via libass, drawn into our frames). */
class MpvEngine(private val listener: EngineListener) : VideoEngine {
    override val name = "EXO" // the "Mo1" slot
    override val frames = FrameSink()
    private val m = Mpv(mapOf(
        "vo" to "libmpv", "volume-max" to "200", "sub-font" to "Segoe UI", "sub-ass-override" to "no",
        // Hardware decoding through Direct3D only (no Vulkan probing on PCs without a Vulkan driver).
        "hwdec" to (if (Prefs.hwDecoding) "d3d11va-copy,dxva2-copy,auto-copy" else "no"),
        // Warnings go to a file next to Cassette's log, to diagnose files that won't play.
        "log-file" to java.io.File(net.iegy.cassette.desktop.AppDirs.data, "mpv-log.txt").path, "msg-level" to "all=warn",
    ))
    private val render = m.SwRender()
    private val wake = Semaphore(0)
    @Volatile private var running = true
    @Volatile private var pendingSubs: List<File> = emptyList()
    @Volatile private var loaded = false
    @Volatile private var ended = false
    private var boost = 100
    private var buf: Memory? = null

    private val renderThread = Thread({
        while (running) {
            wake.tryAcquire(100, TimeUnit.MILLISECONDS)
            if (!running) break
            if (!render.needsFrame()) continue
            val dw = m.get("dwidth")?.toIntOrNull() ?: 0
            val dh = m.get("dheight")?.toIntOrNull() ?: 0
            if (dw <= 0 || dh <= 0) continue
            val s = minOf(1f, 1920f / dw, 1080f / dh)
            val w = (dw * s).toInt().coerceAtLeast(2); val h = (dh * s).toInt().coerceAtLeast(2)
            val need = w.toLong() * h * 4
            val b = buf?.takeIf { it.size() >= need } ?: Memory(need).also { buf = it }
            render.render(w, h, b)
            frames.publish(w, h, b.getByteBuffer(0, need))
        }
    }, "mpv-render").apply { isDaemon = true }

    private val eventThread = Thread({
        while (running) {
            val (ev, reason, err) = m.waitEventFull(0.25)
            if (ev == MpvLib.EVENT_END_FILE && reason == 4) {
                // The file could not be opened or decoded by Mo1: let the player switch to Mo2.
                listener.onError("Mo1: " + m.errorText(err))
            }
            when (ev) {
                MpvLib.EVENT_FILE_LOADED -> {
                    loaded = true; ended = false
                    m.set("start", "none")
                    pendingSubs.forEachIndexed { i, f -> m.command("sub-add", f.path, if (i == pendingSubs.lastIndex) "select" else "auto") }
                    pendingSubs = emptyList()
                    applyVolume()
                    listener.onTracksChanged(); listener.onStateChanged()
                }
                MpvLib.EVENT_VIDEO_RECONFIG -> {
                    val w = m.get("dwidth")?.toIntOrNull() ?: 0; val h = m.get("dheight")?.toIntOrNull() ?: 0
                    if (w > 0 && h > 0) listener.onVideoSize(w, h)
                }
                MpvLib.EVENT_PLAYBACK_RESTART -> listener.onStateChanged()
                MpvLib.EVENT_END_FILE -> if (loaded) {
                    // keep-open=yes: the end of a file shows up as eof-reached instead (see isPlaying poll).
                }
                MpvLib.EVENT_SHUTDOWN -> break
            }
            if (loaded && !ended && m.flag("eof-reached")) { ended = true; listener.onEnded() }
        }
    }, "mpv-events").apply { isDaemon = true }

    private val volListener: () -> Unit = { applyVolume() }

    init {
        render.onUpdate = { wake.release() }
        renderThread.start(); eventThread.start()
        MasterVolume.listeners += volListener
        applySubtitleStyle()
    }

    private fun applyVolume() { m.set("volume", (boost * MasterVolume.value.value).toInt().coerceIn(0, 200).toString()) }
    private fun sec(ms: Long) = String.format(Locale.US, "%.3f", ms / 1000.0)

    override fun open(uri: Uri, title: String, startMs: Long, subs: List<File>) {
        loaded = false; ended = false
        pendingSubs = subs
        m.set("start", if (startMs > 0) sec(startMs) else "none")
        m.set("af", if (NightProcessor.enabled) "lavfi=[acompressor=ratio=4:threshold=-20dB:makeup=8]" else "")
        m.set("pause", "no")
        val target = uri.toFile()?.path ?: uri.toString()
        if (m.command("loadfile", target, "replace") < 0) listener.onError("Mo1: cannot open this media")
    }

    override val isPlaying get() = loaded && !m.flag("pause") && !m.flag("core-idle")
    override val isBuffering get() = !loaded || m.flag("paused-for-cache") || m.flag("seeking")
    override val position get() = ((m.double("time-pos") ?: 0.0) * 1000).toLong().coerceAtLeast(0)
    override val duration get() = ((m.double("duration") ?: 0.0) * 1000).toLong().coerceAtLeast(0)
    override fun play() {
        if (ended) { ended = false; m.command("seek", "0", "absolute") }
        m.set("pause", "no"); listener.onStateChanged()
    }
    override fun pause() { m.set("pause", "yes"); listener.onStateChanged() }
    override fun seek(ms: Long, exact: Boolean) { ended = false; m.commandAsync("seek", sec(ms.coerceAtLeast(0)), if (exact) "absolute+exact" else "absolute+keyframes") }
    override fun setSpeed(speed: Float) { m.set("speed", speed.toString()) }

    private fun tracks(type: String): List<TrackOption> {
        val n = m.get("track-list/count")?.toIntOrNull() ?: 0
        return (0 until n).filter { m.get("track-list/$it/type") == type && m.get("track-list/$it/albumart") != "yes" }.map { i ->
            val id = m.get("track-list/$i/id") ?: "$i"
            val label = listOfNotNull(
                m.get("track-list/$i/title"), m.get("track-list/$i/lang")?.uppercase(), m.get("track-list/$i/codec"),
                if (m.get("track-list/$i/external") == "yes") "ext" else null,
            ).filter { it.isNotBlank() }.joinToString(" · ").ifBlank { "Track $id" }
            TrackOption(id, label, m.get("track-list/$i/selected") == "yes")
        }
    }
    override fun audioTracks() = tracks("audio")
    override fun subtitleTracks(): List<TrackOption> {
        val list = tracks("sub")
        return listOf(TrackOption("off", "OFF", list.none { it.selected })) + list
    }
    override fun selectAudio(id: String) { m.set("aid", id); listener.onTracksChanged() }
    override fun selectSubtitle(id: String?) { m.set("sid", if (id == null || id == "off") "no" else id); listener.onTracksChanged() }
    override fun addSubtitle(file: File) { if (loaded) m.command("sub-add", file.path, "select") else pendingSubs = pendingSubs + file; listener.onTracksChanged() }
    override val supportsDelay = true
    override fun setSubtitleDelay(ms: Long) { m.set("sub-delay", sec(ms)) }
    override fun setAudioDelay(ms: Long) { m.set("audio-delay", sec(ms)) }
    override fun setBoost(percent: Int) { boost = percent.coerceIn(0, 200); applyVolume() }
    override fun addAudioTrack(uri: Uri) { m.command("audio-add", uri.toFile()?.path ?: uri.toString(), "select"); listener.onTracksChanged() }
    override fun setNight(on: Boolean) { m.set("af", if (on) "lavfi=[acompressor=ratio=4:threshold=-20dB:makeup=8]" else "") }

    override fun applySubtitleStyle(): Boolean {
        m.set("sub-font-size", (Prefs.subSize * 2.2).toInt().toString())
        m.set("sub-color", String.format("#%06X", Prefs.subColor and 0xFFFFFF))
        m.set("sub-bold", if (Prefs.subBold) "yes" else "no")
        m.set("sub-border-size", if (Prefs.subOutline) "3" else "0")
        m.set("sub-back-color", if (Prefs.subBg) "#99000000" else "#00000000")
        m.set("sub-border-style", if (Prefs.subBg) "background-box" else "outline-and-shadow")
        m.set("sub-margin-y", (22 + Prefs.subMargin * 4).toString())
        if (Prefs.subEncoding.isNotBlank() && !Prefs.subEncoding.equals("UTF-8", true)) m.set("sub-codepage", Prefs.subEncoding)
        return true
    }

    override fun chapters(): List<Pair<Long, String>> {
        val n = m.get("chapter-list/count")?.toIntOrNull() ?: 0
        return (0 until n).map { i -> ((m.double("chapter-list/$i/time") ?: 0.0) * 1000).toLong() to (m.get("chapter-list/$i/title")?.takeIf { it.isNotBlank() } ?: "Chapter ${i + 1}") }
    }

    override fun info(): List<Pair<String, String>> = buildList {
        m.get("file-format")?.let { add("Container" to it) }
        m.get("video-codec")?.let { add("Video" to it) }
        val w = m.get("video-params/w"); val h = m.get("video-params/h")
        if (w != null && h != null) add("Resolution" to "$w×$h")
        m.double("container-fps")?.let { add("Frame rate" to String.format(Locale.US, "%.3f fps", it)) }
        m.get("hwdec-current")?.takeIf { it != "no" }?.let { add("HW decoding" to it) }
        m.get("audio-codec")?.let { add("Audio" to listOfNotNull(it, m.get("audio-params/channel-count")?.let { c -> "$c ch" }, m.get("audio-params/samplerate")?.let { r -> "$r Hz" }).joinToString(" · ")) }
    }

    override fun release() {
        running = false
        MasterVolume.listeners -= volListener
        wake.release()
        runCatching { renderThread.join(500) }
        render.free()
        m.wakeup()
        runCatching { eventThread.join(1500) }
        m.destroy()
        frames.clear()
    }
}
