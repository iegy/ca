package net.iegy.cassette.ui.common

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import net.iegy.cassette.core.Prefs
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

/** Synthesises the mechanical "clunk" of deck keys once, then plays it through SoundPool. */
object Clicker {
    private var pool: SoundPool? = null
    private var clunk = 0
    private var latch = 0
    private var tick = 0

    fun init(ctx: Context) {
        if (pool != null) return
        val p = SoundPool.Builder().setMaxStreams(3).setAudioAttributes(
            AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
        ).build()
        clunk = p.load(write(ctx, "clunk.wav", 0.07, 95.0, 0.55), 1)
        latch = p.load(write(ctx, "latch.wav", 0.12, 70.0, 0.75), 1)
        tick = p.load(write(ctx, "tick.wav", 0.018, 2600.0, 0.35), 1)
        pool = p
    }

    private fun write(ctx: Context, name: String, seconds: Double, thump: Double, noiseMix: Double): String {
        val f = File(ctx.cacheDir, name)
        if (f.exists()) return f.absolutePath
        val rate = 44100
        val n = (rate * seconds).toInt()
        val pcm = ByteBuffer.allocate(n * 2).order(ByteOrder.LITTLE_ENDIAN)
        val rnd = Random(7)
        var lp = 0.0
        for (i in 0 until n) {
            val t = i.toDouble() / rate
            val env = exp(-t * 55)
            lp += (rnd.nextDouble(-1.0, 1.0) - lp) * 0.35
            val s = (sin(2 * Math.PI * thump * t) * (1 - noiseMix) + lp * noiseMix * 1.6) * env * 0.85
            pcm.putShort((s.coerceIn(-1.0, 1.0) * 32000).toInt().toShort())
        }
        FileOutputStream(f).use { o ->
            val data = pcm.array()
            val h = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
            h.put("RIFF".toByteArray()); h.putInt(36 + data.size); h.put("WAVE".toByteArray())
            h.put("fmt ".toByteArray()); h.putInt(16); h.putShort(1); h.putShort(1); h.putInt(rate); h.putInt(rate * 2)
            h.putShort(2); h.putShort(16); h.put("data".toByteArray()); h.putInt(data.size)
            o.write(h.array()); o.write(data)
        }
        return f.absolutePath
    }

    fun click() { if (Prefs.clickSound) pool?.play(clunk, 0.6f, 0.6f, 1, 0, 1f) }
    /** Detent of the volume knob. */
    fun tick() { if (Prefs.volumeSound) pool?.play(tick, 0.45f, 0.45f, 1, 0, 1f) }
    fun latch() { if (Prefs.clickSound) pool?.play(latch, 0.8f, 0.8f, 1, 0, 1f) }
}
