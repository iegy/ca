package net.iegy.cassette.ui.common

import net.iegy.cassette.core.Prefs
import java.util.concurrent.Executors
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.SourceDataLine
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

/** Windows version: the same synthesised clunk / latch / tick, played through Java Sound. */
object Clicker {
    private val fmt = AudioFormat(44100f, 16, 1, true, false)
    private val clunk by lazy { synth(0.07, 95.0, 0.55) }
    private val latchPcm by lazy { synth(0.12, 70.0, 0.75) }
    private val tickPcm by lazy { synth(0.018, 2600.0, 0.35) }
    private val exec = Executors.newSingleThreadExecutor { r -> Thread(r, "clicker").apply { isDaemon = true } }
    private var line: SourceDataLine? = null

    fun init(@Suppress("UNUSED_PARAMETER") ctx: Any? = null) { exec.execute { open() } }

    private fun open(): SourceDataLine? = line ?: runCatching {
        (AudioSystem.getLine(javax.sound.sampled.DataLine.Info(SourceDataLine::class.java, fmt)) as SourceDataLine).apply {
            open(fmt, 8192); start()
        }
    }.getOrNull().also { line = it }

    private fun synth(seconds: Double, thump: Double, noiseMix: Double): ByteArray {
        val rate = 44100; val n = (rate * seconds).toInt()
        val out = ByteArray(n * 2); val rnd = Random(7); var lp = 0.0
        for (i in 0 until n) {
            val t = i.toDouble() / rate
            val env = exp(-t * 55)
            lp += (rnd.nextDouble(-1.0, 1.0) - lp) * 0.35
            val s = (sin(2 * Math.PI * thump * t) * (1 - noiseMix) + lp * noiseMix * 1.6) * env * 0.85
            val v = (s.coerceIn(-1.0, 1.0) * 32000).toInt()
            out[i * 2] = (v and 0xff).toByte(); out[i * 2 + 1] = (v shr 8).toByte()
        }
        return out
    }

    /** Sounds waiting to play; extra ticks are dropped instead of queuing up (no endless clicking). */
    private val queued = java.util.concurrent.atomic.AtomicInteger(0)

    private fun play(pcm: ByteArray, gain: Float, droppable: Boolean = false) {
        if (droppable && queued.get() > 0) return
        if (queued.get() > 2) return
        queued.incrementAndGet()
        exec.execute { try { playNow(pcm, gain) } finally { queued.decrementAndGet() } }
    }

    private fun playNow(pcm: ByteArray, gain: Float) {
        val l = open() ?: return
        val b = ByteArray(pcm.size)
        for (i in 0 until pcm.size / 2) {
            val v = ((pcm[i * 2].toInt() and 0xff) or (pcm[i * 2 + 1].toInt() shl 8)).toShort() * gain
            val s = v.toInt(); b[i * 2] = (s and 0xff).toByte(); b[i * 2 + 1] = (s shr 8).toByte()
        }
        l.write(b, 0, b.size)
        l.drain()
    }

    fun click() { if (Prefs.clickSound) play(clunk, 0.6f) }
    fun tick() { if (Prefs.volumeSound) play(tickPcm, 0.45f, droppable = true) }
    fun latch() { if (Prefs.clickSound) play(latchPcm, 0.8f) }
}
