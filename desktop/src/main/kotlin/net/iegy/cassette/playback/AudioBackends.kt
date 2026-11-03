package net.iegy.cassette.playback

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import com.sun.jna.Pointer
import net.iegy.cassette.desktop.engine.Mpv
import net.iegy.cassette.desktop.engine.MpvLib
import net.iegy.cassette.desktop.engine.VlcCore
import uk.co.caprica.vlcj.player.base.MediaPlayer
import uk.co.caprica.vlcj.player.base.MediaPlayerEventAdapter
import uk.co.caprica.vlcj.player.base.callback.AudioCallback
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.SourceDataLine
import kotlin.math.log10
import kotlin.math.pow

/** One engine for the cassette deck. Callbacks may arrive on any thread. */
interface AudioBackend {
    val name: String
    var onEnded: () -> Unit
    var onError: (String) -> Unit
    var onChanged: () -> Unit
    fun open(uri: Uri, startMs: Long, play: Boolean)
    fun play()
    fun pause()
    fun stop()
    fun seek(ms: Long)
    val position: Long
    val duration: Long
    val isPlaying: Boolean
    val buffering: Boolean
    fun setRate(speed: Float, pitch: Float)
    /** 0..1, already including fades and the master volume. */
    fun setVolume(v: Float)
    fun release()
}

/**
 * Mo2 for the deck: libVLC decodes, then the very same DeckProcessor as on Android (10-band EQ,
 * bass, limiter, balance, mono, loudness, VU) runs on the PCM before it goes to the sound card.
 */
class VlcAudio : AudioBackend {
    override val name = "VLC"
    override var onEnded: () -> Unit = {}
    override var onError: (String) -> Unit = {}
    override var onChanged: () -> Unit = {}
    private val mp = VlcCore.audio().mediaPlayers().newMediaPlayer()
    private val dsp = DeckProcessor()
    private val rate = 48000
    private val fmt = AudioFormat(rate.toFloat(), 16, 2, true, false)
    @Volatile private var line: SourceDataLine? = null
    @Volatile private var gain = 1f
    @Volatile private var buffered = false
    private var pitch = 1f
    private var lastUri: Uri? = null
    private var inBuf = ByteBuffer.allocateDirect(0).order(ByteOrder.nativeOrder())
    private var outArr = ByteArray(0)

    private fun line(): SourceDataLine? = line ?: runCatching {
        (AudioSystem.getLine(javax.sound.sampled.DataLine.Info(SourceDataLine::class.java, fmt)) as SourceDataLine).apply {
            open(fmt, rate / 5 * 4) // ~200 ms
            start()
        }
    }.getOrNull().also { line = it }

    init {
        dsp.configure(AudioProcessor.AudioFormat(rate, 2, C.ENCODING_PCM_16BIT))
        mp.audio().callback("S16N", rate, 2, object : AudioCallback {
            override fun play(p: MediaPlayer, samples: Pointer, count: Int, pts: Long) {
                val bytes = count * 4
                if (inBuf.capacity() < bytes) inBuf = ByteBuffer.allocateDirect(bytes).order(ByteOrder.nativeOrder())
                inBuf.clear()
                inBuf.put(samples.getByteBuffer(0, bytes.toLong()))
                inBuf.flip()
                dsp.queueInput(inBuf)
                val out = dsp.getOutput()
                val n = out.remaining()
                if (outArr.size < n) outArr = ByteArray(n)
                out.get(outArr, 0, n)
                val g = gain
                if (g < 0.999f) {
                    var i = 0
                    while (i + 1 < n) {
                        val s = ((outArr[i].toInt() and 0xff) or (outArr[i + 1].toInt() shl 8)).toShort() * g
                        val v = s.toInt(); outArr[i] = (v and 0xff).toByte(); outArr[i + 1] = (v shr 8).toByte(); i += 2
                    }
                }
                val l = line()
                // No sound device: keep real-time pace so the deck still runs (and the VU still moves).
                if (l != null) l.write(outArr, 0, n) else Thread.sleep((count * 1000L / rate).coerceAtLeast(1))
            }
            override fun pause(p: MediaPlayer, pts: Long) { line?.stop() }
            override fun resume(p: MediaPlayer, pts: Long) { line?.start() }
            override fun flush(p: MediaPlayer, pts: Long) { line?.flush(); dsp.flush() }
            override fun drain(p: MediaPlayer) { line?.drain() }
            override fun setVolume(volume: Float, mute: Boolean) {}
        })
        mp.events().addMediaPlayerEventListener(object : MediaPlayerEventAdapter() {
            override fun playing(p: MediaPlayer) { buffered = false; onChanged() }
            override fun paused(p: MediaPlayer) = onChanged()
            override fun stopped(p: MediaPlayer) = onChanged()
            override fun lengthChanged(p: MediaPlayer, l: Long) = onChanged()
            override fun buffering(p: MediaPlayer, c: Float) { buffered = c < 100f; onChanged() }
            override fun finished(p: MediaPlayer) = onEnded()
            override fun error(p: MediaPlayer) = onError("Mo2: cannot play this file")
        })
    }

    private fun options(startMs: Long): Array<String> = buildList {
        add(":no-video")
        if (startMs > 0) add(":start-time=" + String.format(Locale.US, "%.3f", startMs / 1000.0))
        if (kotlin.math.abs(pitch - 1f) > 0.01f) {
            add(":audio-filter=scaletempo_pitch")
            add(":pitch-shift=" + String.format(Locale.US, "%.2f", 12 * kotlin.math.ln(pitch.toDouble()) / kotlin.math.ln(2.0)))
        }
    }.toTypedArray()

    override fun open(uri: Uri, startMs: Long, play: Boolean) {
        lastUri = uri
        buffered = true
        dsp.flush()
        if (play) mp.media().play(VlcCore.mrl(uri), *options(startMs)) else mp.media().prepare(VlcCore.mrl(uri), *options(startMs))
    }
    override fun play() { if (mp.status().state() == uk.co.caprica.vlcj.player.base.State.ENDED) { mp.controls().stop(); mp.controls().play() } else mp.controls().play() }
    override fun pause() = mp.controls().setPause(true)
    override fun stop() { mp.controls().stop(); line?.flush() }
    override fun seek(ms: Long) { mp.controls().setTime(ms.coerceAtLeast(0)) }
    override val position get() = mp.status().time().coerceAtLeast(0)
    override val duration get() = mp.status().length().coerceAtLeast(0)
    override val isPlaying get() = mp.status().isPlaying
    override val buffering get() = buffered
    override fun setRate(speed: Float, pitch: Float) {
        mp.controls().setRate(speed)
        if (kotlin.math.abs(pitch - this.pitch) > 0.01f) {
            this.pitch = pitch
            // Pitch is a filter option: reopen in place.
            val u = lastUri ?: return
            val pos = position; val was = isPlaying
            open(u, pos, was)
            mp.controls().setRate(speed)
        }
    }
    override fun setVolume(v: Float) { gain = v.coerceIn(0f, 1f) }
    override fun release() {
        runCatching { mp.controls().stop() }
        runCatching { mp.release() }
        runCatching { line?.close() }
        line = null
    }
}

/**
 * Mo1 for the deck: libmpv. The EQ, bass, preamp, balance and mono are built as an FFmpeg filter
 * chain from the same settings, and the VU needles read mpv's live level meter.
 */
class MpvAudio : AudioBackend {
    override val name = "EXO"
    override var onEnded: () -> Unit = {}
    override var onError: (String) -> Unit = {}
    override var onChanged: () -> Unit = {}
    private val m = Mpv(mapOf("vo" to "null", "vid" to "no", "volume-max" to "100", "audio-display" to "no"))
    @Volatile private var running = true
    @Volatile private var loaded = false
    @Volatile private var ended = false
    private var builtFx = -1

    private val events = Thread({
        var vuTick = 0L
        while (running) {
            when (m.waitEvent(0.03)) {
                MpvLib.EVENT_FILE_LOADED -> { loaded = true; ended = false; m.set("start", "none"); onChanged() }
                MpvLib.EVENT_PLAYBACK_RESTART -> onChanged()
                MpvLib.EVENT_SHUTDOWN -> break
            }
            if (builtFx != AudioFx.version) applyFx()
            if (loaded && !ended && m.flag("eof-reached")) { ended = true; onEnded() }
            val now = System.currentTimeMillis()
            if (now - vuTick > 33) { vuTick = now; readVu() }
        }
    }, "mpv-audio").apply { isDaemon = true }

    init { events.start() }

    private fun f(v: Float) = String.format(Locale.US, "%.2f", v)

    private fun applyFx() {
        builtFx = AudioFx.version
        val chain = ArrayList<String>()
        if (AudioFx.mono) chain += "pan=stereo|c0=0.5*c0+0.5*c1|c1=0.5*c0+0.5*c1"
        if (AudioFx.enabled) {
            if (AudioFx.preampDb != 0f) chain += "volume=${f(AudioFx.preampDb)}dB"
            AudioFx.bands.forEachIndexed { i, hz ->
                val g = AudioFx.gainsDb.getOrElse(i) { 0f }
                if (g != 0f) chain += "equalizer=f=${hz.toInt()}:t=q:w=1.41:g=${f(g)}"
            }
            if (AudioFx.bassDb != 0f) chain += "bass=g=${f(AudioFx.bassDb)}:f=105"
        }
        if (AudioFx.normalize) chain += "dynaudnorm=f=500:g=15"
        val bal = AudioFx.balance
        if (bal != 0f) chain += "pan=stereo|c0=${f(if (bal > 0) 1 - bal else 1f)}*c0|c1=${f(if (bal < 0) 1 + bal else 1f)}*c1"
        if (AudioFx.enabled || AudioFx.normalize) chain += "alimiter=limit=0.95"
        chain += "astats=metadata=1:reset=1:length=0.05"
        m.set("af", "@vu:lavfi=[" + chain.joinToString(",") + "]")
    }

    private fun readVu() {
        if (!isPlaying) { if (AudioFx.vu.value.first > 0f) AudioFx.vu.value = 0f to 0f; return }
        val meta = m.get("af-metadata/vu") ?: return
        fun lvl(ch: Int): Float {
            val db = Regex("lavfi\\.astats\\.$ch\\.Peak_level\"?:\"?(-?[0-9.]+|-inf)").find(meta)?.groupValues?.get(1)?.toFloatOrNull() ?: return 0f
            return 10f.pow(db / 20f).coerceIn(0f, 1f)
        }
        AudioFx.vu.value = lvl(1) to lvl(2)
    }

    override fun open(uri: Uri, startMs: Long, play: Boolean) {
        loaded = false; ended = false
        m.set("start", if (startMs > 0) String.format(Locale.US, "%.3f", startMs / 1000.0) else "none")
        m.set("pause", if (play) "no" else "yes")
        if (m.command("loadfile", uri.toFile()?.path ?: uri.toString(), "replace") < 0) onError("Mo1: cannot open this file")
    }
    override fun play() { if (ended) { ended = false; m.command("seek", "0", "absolute") }; m.set("pause", "no"); onChanged() }
    override fun pause() { m.set("pause", "yes"); onChanged() }
    override fun stop() { m.command("stop"); loaded = false }
    override fun seek(ms: Long) { ended = false; m.commandAsync("seek", String.format(Locale.US, "%.3f", ms.coerceAtLeast(0) / 1000.0), "absolute+exact") }
    override val position get() = ((m.double("time-pos") ?: 0.0) * 1000).toLong().coerceAtLeast(0)
    override val duration get() = ((m.double("duration") ?: 0.0) * 1000).toLong().coerceAtLeast(0)
    override val isPlaying get() = loaded && !m.flag("pause") && !m.flag("core-idle")
    override val buffering get() = !loaded || m.flag("paused-for-cache")
    override fun setRate(speed: Float, pitch: Float) {
        m.set("speed", speed.toString())
        m.set("audio-pitch-correction", "yes")
        // mpv's rubberband-free pitch: resample by the pitch factor and compensate the tempo.
        m.set("pitch", pitch.toString())
    }
    override fun setVolume(v: Float) { m.set("volume", (100 * v.coerceIn(0f, 1f)).toInt().toString()) }
    override fun release() { running = false; m.wakeup(); runCatching { events.join(1000) }; m.destroy() }

    @Suppress("unused") private fun unused() = log10(1.0)
}
