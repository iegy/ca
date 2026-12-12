package net.iegy.cassette.ui.common

import net.iegy.cassette.core.Prefs
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.Clip
import javax.sound.sampled.DataLine
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

/**
 * Windows version: the same synthesised clunk / latch / tick, played through Java Sound.
 *
 * Each sound is loaded once into a few small [Clip]s (like Android's SoundPool) and a click only
 * rewinds and starts one of them, so nothing waits for the previous sound to finish. The old
 * version wrote every click into one long-lived line and waited for it to drain: on Windows that
 * wait is long (clicks lagged), and after the sound device changed (headphones, Bluetooth, sleep)
 * the line could hang for good and every later click was dropped (silence until a restart).
 * Now a clip that fails or doesn't move is thrown away and everything is opened again.
 */
object Clicker {
    private val fmt = AudioFormat(44100f, 16, 1, true, false)
    private val exec = Executors.newSingleThreadScheduledExecutor { r -> Thread(r, "clicker").apply { isDaemon = true } }

    private class Voice(val clip: Clip) { var startedAt = 0L }
    private class Sound(val pcm: ByteArray, val voices: Int) {
        var clips: List<Voice> = emptyList()
        var next = 0
        var lastStart = 0L
    }

    private val clunk by lazy { Sound(synth(0.07, 95.0, 0.55, 0.6f), 3) }
    private val latch by lazy { Sound(synth(0.12, 70.0, 0.75, 0.8f), 2) }
    private val tick by lazy { Sound(synth(0.018, 2600.0, 0.35, 0.45f), 3) }
    private val all get() = listOf(clunk, latch, tick)

    /** Last time anything played; the clips are reopened after a long pause (the device may have changed). */
    private var lastUse = 0L

    fun init(@Suppress("UNUSED_PARAMETER") ctx: Any? = null) { exec.execute { runCatching { openAll() } } }

    private fun openAll() {
        all.forEach { s ->
            if (s.clips.isNotEmpty()) return@forEach
            s.clips = (0 until s.voices).mapNotNull { open(s.pcm)?.let(::Voice) }
            s.next = 0
        }
    }

    private fun open(pcm: ByteArray): Clip? = runCatching {
        (AudioSystem.getLine(DataLine.Info(Clip::class.java, fmt)) as Clip).apply { open(fmt, pcm, 0, pcm.size) }
    }.getOrNull()

    private fun closeAll() {
        all.forEach { s -> s.clips.forEach { v -> runCatching { v.clip.stop(); v.clip.close() } }; s.clips = emptyList() }
    }

    /** Renders the sound with its volume baked in, padded with silence so very short sounds still play on every driver. */
    private fun synth(seconds: Double, thump: Double, noiseMix: Double, gain: Float): ByteArray {
        val rate = 44100; val n = (rate * seconds).toInt()
        val total = maxOf(n, rate / 10) // at least 100 ms
        val out = ByteArray(total * 2); val rnd = Random(7); var lp = 0.0
        for (i in 0 until n) {
            val t = i.toDouble() / rate
            val env = exp(-t * 55)
            lp += (rnd.nextDouble(-1.0, 1.0) - lp) * 0.35
            val s = (sin(2 * Math.PI * thump * t) * (1 - noiseMix) + lp * noiseMix * 1.6) * env * 0.85 * gain
            val v = (s.coerceIn(-1.0, 1.0) * 32000).toInt()
            out[i * 2] = (v and 0xff).toByte(); out[i * 2 + 1] = (v shr 8).toByte()
        }
        return out
    }

    private fun play(s: Sound, minGapMs: Long) {
        exec.execute {
            runCatching {
                val now = System.currentTimeMillis()
                if (now - s.lastStart < minGapMs) return@runCatching
                // After a long quiet spell, start from fresh lines: Windows may have moved to another device meanwhile.
                if (lastUse != 0L && now - lastUse > 5 * 60_000) closeAll()
                lastUse = now
                if (s.clips.isEmpty()) openAll()
                if (s.clips.isEmpty()) return@runCatching
                val v = s.clips[s.next % s.clips.size]
                s.next++
                s.lastStart = now
                v.startedAt = now
                v.clip.stop()
                v.clip.framePosition = 0
                v.clip.start()
                // Watchdog: a clip that hasn't moved after a moment sits on a dead device, so reopen everything.
                exec.schedule({
                    runCatching {
                        if (v.startedAt == now && v.clip.isOpen && v.clip.longFramePosition == 0L) closeAll()
                    }.onFailure { closeAll() }
                }, 400, TimeUnit.MILLISECONDS)
            }.onFailure { closeAll() }
        }
    }

    fun click() { if (Prefs.clickSound) play(clunk, 15) }
    fun tick() { if (Prefs.volumeSound) play(tick, 25) }
    fun latch() { if (Prefs.clickSound) play(latch, 15) }
}
