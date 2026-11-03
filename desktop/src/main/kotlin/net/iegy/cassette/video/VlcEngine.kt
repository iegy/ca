package net.iegy.cassette.video

import android.net.Uri
import net.iegy.cassette.core.Prefs
import net.iegy.cassette.desktop.MasterVolume
import net.iegy.cassette.desktop.engine.FrameSink
import net.iegy.cassette.desktop.engine.VlcCore
import uk.co.caprica.vlcj.factory.MediaPlayerFactory
import uk.co.caprica.vlcj.media.MediaSlaveType
import uk.co.caprica.vlcj.player.base.MediaPlayer
import uk.co.caprica.vlcj.player.base.MediaPlayerEventAdapter
import uk.co.caprica.vlcj.player.embedded.EmbeddedMediaPlayer
import uk.co.caprica.vlcj.player.embedded.videosurface.callback.BufferFormat
import uk.co.caprica.vlcj.player.embedded.videosurface.callback.BufferFormatCallback
import uk.co.caprica.vlcj.player.embedded.videosurface.callback.RenderCallback
import uk.co.caprica.vlcj.player.embedded.videosurface.callback.format.RV32BufferFormat
import java.io.File
import java.nio.ByteBuffer

/** Mo2 on Windows: libVLC decoding into our own frame buffers (so the VHS overlays sit on top). */
class VlcEngine(private val listener: EngineListener) : VideoEngine {
    override val name = "VLC"
    override val frames = FrameSink()
    private val factory = MediaPlayerFactory(VlcCore.videoOptions())
    private val mp: EmbeddedMediaPlayer = factory.mediaPlayers().newEmbeddedMediaPlayer()
    @Volatile private var buffering = false
    @Volatile private var ended = false
    private var boost = 100
    private var lastUri: Uri? = null
    private val volListener: () -> Unit = { applyVolume() }

    init {
        val fmt = object : BufferFormatCallback {
            override fun getBufferFormat(w: Int, h: Int): BufferFormat {
                // Very large sources are scaled by libVLC to keep the copy cheap.
                val s = minOf(1f, 1920f / w.coerceAtLeast(1), 1080f / h.coerceAtLeast(1))
                return RV32BufferFormat((w * s).toInt().coerceAtLeast(2) and 1.inv(), (h * s).toInt().coerceAtLeast(2) and 1.inv())
            }
            override fun allocatedBuffers(buffers: Array<out ByteBuffer>) {}
        }
        val render = RenderCallback { _, buffers, f -> frames.publish(f.width, f.height, buffers[0], f.pitches[0]) }
        mp.videoSurface().set(factory.videoSurfaces().newVideoSurface(fmt, render, true))
        mp.events().addMediaPlayerEventListener(object : MediaPlayerEventAdapter() {
            override fun playing(p: MediaPlayer) { buffering = false; ended = false; applyVolume(); listener.onStateChanged() }
            override fun paused(p: MediaPlayer) = listener.onStateChanged()
            override fun stopped(p: MediaPlayer) = listener.onStateChanged()
            override fun lengthChanged(p: MediaPlayer, l: Long) = listener.onStateChanged()
            override fun buffering(p: MediaPlayer, c: Float) { buffering = c < 100f; listener.onStateChanged() }
            override fun finished(p: MediaPlayer) { ended = true; listener.onEnded() }
            override fun error(p: MediaPlayer) = listener.onError("Mo2: cannot play this media")
            override fun videoOutput(p: MediaPlayer, count: Int) {
                val d = p.video().videoDimension() ?: return
                listener.onVideoSize(d.width, d.height)
            }
            override fun elementaryStreamAdded(p: MediaPlayer, type: uk.co.caprica.vlcj.media.TrackType, id: Int) = listener.onTracksChanged()
            override fun elementaryStreamDeleted(p: MediaPlayer, type: uk.co.caprica.vlcj.media.TrackType, id: Int) = listener.onTracksChanged()
            override fun elementaryStreamSelected(p: MediaPlayer, type: uk.co.caprica.vlcj.media.TrackType, id: Int) = listener.onTracksChanged()
        })
        MasterVolume.listeners += volListener
    }

    private fun applyVolume() { mp.audio().setVolume((boost * MasterVolume.value.value).toInt().coerceIn(0, 200)) }

    override fun open(uri: Uri, title: String, startMs: Long, subs: List<File>) {
        lastUri = uri
        val opts = ArrayList<String>()
        if (startMs > 0) opts += ":start-time=" + String.format(java.util.Locale.US, "%.3f", startMs / 1000.0)
        if (NightProcessor.enabled) opts += listOf(":audio-filter=compressor", ":compressor-ratio=4", ":compressor-threshold=-20", ":compressor-makeup-gain=8")
        buffering = true
        mp.media().play(VlcCore.mrl(uri), *opts.toTypedArray())
        subs.forEachIndexed { i, f -> mp.media().addSlave(MediaSlaveType.SUBTITLE, VlcCore.mrl(Uri.fromFile(f)), i == subs.lastIndex) }
    }

    override val isPlaying get() = mp.status().isPlaying
    override val isBuffering get() = buffering
    override val position get() = mp.status().time().coerceAtLeast(0)
    override val duration get() = mp.status().length().coerceAtLeast(0)
    override fun play() { if (ended) { ended = false; mp.controls().stop(); mp.controls().play() } else mp.controls().play() }
    override fun pause() = mp.controls().setPause(true)
    override fun seek(ms: Long, exact: Boolean) { mp.controls().setTime(ms.coerceAtLeast(0)) }
    override fun setSpeed(speed: Float) { mp.controls().setRate(speed) }

    override fun audioTracks(): List<TrackOption> {
        val cur = mp.audio().track()
        val list = mp.audio().trackDescriptions().filter { it.id() >= 0 }
        return list.map { TrackOption(it.id().toString(), if (list.size == 1) it.description().replace(Regex("\\s*-\\s*\\[[^]]*]"), "") else it.description(), it.id() == cur) }
    }
    override fun subtitleTracks(): List<TrackOption> {
        val cur = mp.subpictures().track()
        val list = mp.subpictures().trackDescriptions().filter { it.id() >= 0 }.map { TrackOption(it.id().toString(), it.description(), it.id() == cur) }
        return listOf(TrackOption("off", "OFF", cur < 0)) + list
    }
    override fun selectAudio(id: String) { mp.audio().setTrack(id.toInt()) }
    override fun selectSubtitle(id: String?) { mp.subpictures().setTrack(if (id == null || id == "off") -1 else id.toInt()) }
    override fun addSubtitle(file: File) { mp.media().addSlave(MediaSlaveType.SUBTITLE, VlcCore.mrl(Uri.fromFile(file)), true) }
    override val supportsDelay = true
    override fun setSubtitleDelay(ms: Long) { mp.subpictures().setDelay(ms * 1000) }
    override fun setAudioDelay(ms: Long) { mp.audio().setDelay(ms * 1000) }
    override fun setBoost(percent: Int) { boost = percent.coerceIn(0, 200); applyVolume() }
    override fun addAudioTrack(uri: Uri) { mp.media().addSlave(MediaSlaveType.AUDIO, VlcCore.mrl(uri), true) }

    override fun info(): List<Pair<String, String>> {
        val out = ArrayList<Pair<String, String>>()
        runCatching {
            mp.media().info().videoTracks().forEach { v ->
                out += "Video" to listOfNotNull(v.codecName(), v.codecDescription()).joinToString(" · ")
                out += "Resolution" to "${v.width()}×${v.height()}"
                if (v.frameRateBase() > 0) out += "Frame rate" to String.format(java.util.Locale.US, "%.3f fps", v.frameRate().toDouble() / v.frameRateBase())
                if (v.bitRate() > 0) out += "Video bitrate" to "${v.bitRate() / 1000} kb/s"
            }
            mp.media().info().audioTracks().forEach { a ->
                out += "Audio" to listOfNotNull(a.codecName(), a.language(), "${a.channels()} ch · ${a.rate()} Hz").joinToString(" · ")
            }
            mp.media().info().textTracks().forEach { t -> out += "Subtitle" to listOfNotNull(t.codecName(), t.language(), t.description()).joinToString(" · ") }
        }
        return out
    }

    override fun chapters(): List<Pair<Long, String>> = runCatching {
        mp.chapters().descriptions().mapIndexed { i, c -> c.offset() to (c.name()?.takeIf { it.isNotBlank() } ?: "Chapter ${i + 1}") }
    }.getOrDefault(emptyList())

    override fun release() {
        MasterVolume.listeners -= volListener
        runCatching { mp.controls().stop() }
        runCatching { mp.release() }
        runCatching { factory.release() }
        frames.clear()
    }

    @Suppress("unused") private val keepPrefs = Prefs
}
