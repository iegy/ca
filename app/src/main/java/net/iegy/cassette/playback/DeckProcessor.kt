package net.iegy.cassette.playback

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.flow.MutableStateFlow
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

/** Shared audio-effect state used by both engines. */
object AudioFx {
    /** Ten classic graphic-EQ centre frequencies. */
    val bands = floatArrayOf(31f, 62f, 125f, 250f, 500f, 1000f, 2000f, 4000f, 8000f, 16000f)
    @Volatile var enabled = false
    @Volatile var gainsDb = FloatArray(10)
    @Volatile var preampDb = 0f
    @Volatile var bassDb = 0f
    @Volatile var balance = 0f
    @Volatile var mono = false
    @Volatile var normalize = false
    @Volatile var version = 0
    /** Peak levels 0..1 for the left/right VU needles. */
    val vu = MutableStateFlow(0f to 0f)

    fun loadFromPrefs() {
        val p = net.iegy.cassette.core.Prefs
        enabled = p.eqEnabled; gainsDb = p.eqBands; preampDb = p.eqPreamp; bassDb = p.bassBoost.toFloat()
        balance = p.balance; mono = p.mono; normalize = p.normalize
        version++
        listeners.forEach { it() }
    }

    val listeners = mutableListOf<() -> Unit>()

    val presets: List<Pair<String, FloatArray>> = listOf(
        "Flat" to floatArrayOf(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f),
        "Rock" to floatArrayOf(5f, 4f, 3f, 1f, -1f, -1f, 1f, 3f, 4f, 5f),
        "Pop" to floatArrayOf(-1f, 1f, 3f, 4f, 3f, 0f, -1f, -1f, 1f, 2f),
        "Jazz" to floatArrayOf(3f, 2f, 1f, 2f, -1f, -1f, 0f, 1f, 2f, 3f),
        "Classical" to floatArrayOf(4f, 3f, 2f, 1f, -1f, -1f, 0f, 2f, 3f, 4f),
        "Oriental" to floatArrayOf(2f, 3f, 2f, 0f, 1f, 3f, 4f, 3f, 1f, 0f),
        "Vocal" to floatArrayOf(-2f, -1f, 0f, 2f, 4f, 4f, 3f, 1f, 0f, -1f),
        "Quran" to floatArrayOf(-3f, -2f, 0f, 2f, 3f, 4f, 3f, 1f, -1f, -2f),
        "Bass" to floatArrayOf(7f, 6f, 5f, 3f, 1f, 0f, 0f, 0f, 0f, 0f),
        "Treble" to floatArrayOf(0f, 0f, 0f, 0f, 0f, 1f, 3f, 5f, 6f, 7f),
        "Walkman" to floatArrayOf(4f, 3f, 1f, 0f, -1f, 0f, 1f, 2f, 1f, -2f),
        "Loudness" to floatArrayOf(6f, 4f, 1f, 0f, -2f, -1f, 0f, 2f, 5f, 6f),
    )
}

/**
 * PCM processor for the ExoPlayer path: true 10-band biquad graphic EQ, low-shelf bass
 * boost, preamp with soft limiter and a peak meter feeding the deck's VU needles.
 */
@UnstableApi
class DeckProcessor : BaseAudioProcessor() {
    private var channels = 2
    private var rate = 44100
    private var builtVersion = -1
    // [filter][channel] state
    private var coef = Array(11) { DoubleArray(5) }
    private var z1 = Array(11) { DoubleArray(8) }
    private var z2 = Array(11) { DoubleArray(8) }
    private var preamp = 1.0
    private var peakL = 0f
    private var peakR = 0f
    private var meterCount = 0
    // Loudness normalisation (slow automatic gain).
    private var agcGain = 1.0
    private var rmsAcc = 0.0
    private var rmsN = 0
    private val frame = DoubleArray(8)

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) {
            return AudioProcessor.AudioFormat.NOT_SET
        }
        channels = inputAudioFormat.channelCount
        rate = inputAudioFormat.sampleRate
        builtVersion = -1
        return inputAudioFormat
    }

    private fun rebuild() {
        builtVersion = AudioFx.version
        val g = AudioFx.gainsDb
        for (b in 0 until 10) {
            peaking(coef[b], AudioFx.bands[b].toDouble(), 1.41, if (AudioFx.enabled) g.getOrElse(b) { 0f }.toDouble() else 0.0)
        }
        lowShelf(coef[10], 105.0, if (AudioFx.enabled) AudioFx.bassDb.toDouble() else 0.0)
        preamp = 10.0.pow((if (AudioFx.enabled) AudioFx.preampDb.toDouble() else 0.0) / 20.0)
    }

    private fun peaking(c: DoubleArray, f0: Double, q: Double, db: Double) {
        if (f0 >= rate / 2.0 || db == 0.0) { unity(c); return }
        val a = 10.0.pow(db / 40.0)
        val w0 = 2 * PI * f0 / rate
        val alpha = sin(w0) / (2 * q)
        val cw = cos(w0)
        val a0 = 1 + alpha / a
        c[0] = (1 + alpha * a) / a0; c[1] = (-2 * cw) / a0; c[2] = (1 - alpha * a) / a0
        c[3] = (-2 * cw) / a0; c[4] = (1 - alpha / a) / a0
    }

    private fun lowShelf(c: DoubleArray, f0: Double, db: Double) {
        if (db == 0.0) { unity(c); return }
        val a = 10.0.pow(db / 40.0)
        val w0 = 2 * PI * f0 / rate
        val cw = cos(w0); val sw = sin(w0)
        val alpha = sw / 2 * sqrt(2.0)
        val sa = 2 * sqrt(a) * alpha
        val a0 = (a + 1) + (a - 1) * cw + sa
        c[0] = a * ((a + 1) - (a - 1) * cw + sa) / a0
        c[1] = 2 * a * ((a - 1) - (a + 1) * cw) / a0
        c[2] = a * ((a + 1) - (a - 1) * cw - sa) / a0
        c[3] = -2 * ((a - 1) + (a + 1) * cw) / a0
        c[4] = ((a + 1) + (a - 1) * cw - sa) / a0
    }

    private fun unity(c: DoubleArray) { c[0] = 1.0; c[1] = 0.0; c[2] = 0.0; c[3] = 0.0; c[4] = 0.0 }

    override fun queueInput(inputBuffer: ByteBuffer) {
        if (builtVersion != AudioFx.version) rebuild()
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return
        val out = replaceOutputBuffer(remaining)
        val active = AudioFx.enabled
        val ch = channels.coerceIn(1, 8)
        val bal = AudioFx.balance.toDouble()
        val gl = if (bal > 0) 1 - bal else 1.0
        val gr = if (bal < 0) 1 + bal else 1.0
        val mono = AudioFx.mono && ch >= 2
        val norm = AudioFx.normalize
        val inb = inputBuffer.order(ByteOrder.nativeOrder())
        while (inb.remaining() >= 2 * ch) {
            for (c in 0 until ch) frame[c] = inb.short.toDouble() / 32768.0
            if (mono) { val m = (frame[0] + frame[1]) * 0.5; frame[0] = m; frame[1] = m }
            for (c in 0 until ch) {
                var y = frame[c]
                if (active) {
                    y *= preamp
                    for (f in 0 until 11) {
                        val k = coef[f]
                        if (k[0] == 1.0 && k[1] == 0.0 && k[2] == 0.0) continue
                        val o = k[0] * y + z1[f][c]
                        z1[f][c] = k[1] * y - k[3] * o + z2[f][c]
                        z2[f][c] = k[2] * y - k[4] * o
                        y = o
                    }
                }
                if (norm) { rmsAcc += y * y; rmsN++; y *= agcGain }
                if (c == 0) y *= gl else if (c == 1) y *= gr
                if (active || norm) {
                    // Soft knee limiter keeps boosts from clipping harshly.
                    if (abs(y) > 0.8) y = (if (y > 0) 1 else -1) * (0.8 + 0.2 * tanh((abs(y) - 0.8) / 0.2))
                }
                val a = abs(y).toFloat()
                if (c == 0) peakL = max(peakL, a) else if (c == 1) peakR = max(peakR, a)
                out.putShort((y.coerceIn(-1.0, 0.99997) * 32768.0).toInt().toShort())
            }
            // Re-evaluate loudness every ~0.5 s and glide the gain towards a -16 dBFS RMS target.
            if (norm && rmsN >= rate * ch / 2) {
                val rms = sqrt(rmsAcc / rmsN)
                if (rms > 0.003) {
                    val target = (0.158 / rms).coerceIn(0.35, 2.8)
                    agcGain += (target - agcGain) * (if (target < agcGain) 0.5 else 0.12)
                }
                rmsAcc = 0.0; rmsN = 0
            }
        }
        out.flip()
        meterCount += remaining / 2
        if (meterCount > rate * ch / 30) {
            AudioFx.vu.value = peakL to (if (ch == 1) peakL else peakR)
            peakL = 0f; peakR = 0f; meterCount = 0
        }
    }

    override fun onFlush() {
        for (f in 0 until 11) { z1[f].fill(0.0); z2[f].fill(0.0) }
    }

    override fun onReset() {
        onFlush()
        AudioFx.vu.value = 0f to 0f
    }
}
