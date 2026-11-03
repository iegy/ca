package net.iegy.cassette.video

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.withContext
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sqrt

/** Night mode for films: a gentle compressor that lifts dialogue and tames explosions. */
@UnstableApi
class NightProcessor : BaseAudioProcessor() {
    private var env = 0.0
    private var rate = 48000
    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) return AudioProcessor.AudioFormat.NOT_SET
        rate = inputAudioFormat.sampleRate
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val n = inputBuffer.remaining()
        if (n == 0) return
        val out = replaceOutputBuffer(n)
        val on = enabled
        val inb = inputBuffer.order(ByteOrder.nativeOrder())
        val attack = 1 - Math.exp(-1.0 / (rate * 0.005))
        val release = 1 - Math.exp(-1.0 / (rate * 0.25))
        val threshold = 0.12 // ≈ -18 dBFS
        val ratio = 4.0
        val makeup = 2.2
        while (inb.remaining() >= 2) {
            var x = inb.short / 32768.0
            if (on) {
                val a = abs(x)
                env += (a - env) * (if (a > env) attack else release)
                val g = if (env > threshold) (threshold * (env / threshold).pow(1 / ratio)) / env else 1.0
                x = (x * g * makeup).coerceIn(-0.98, 0.98)
            }
            out.putShort((x * 32767).toInt().toShort())
        }
        out.flip()
    }

    companion object { @Volatile var enabled = false }
}

/** Picture adjustments, -1..1 each (0 = untouched). */
object Picture {
    @Volatile var brightness = 0f
    @Volatile var contrast = 0f
    @Volatile var saturation = 0f
    val isDefault get() = brightness == 0f && contrast == 0f && saturation == 0f

    /** Colour matrix applied to the video TextureView: works the same for both engines. */
    fun paint(): android.graphics.Paint? {
        if (isDefault) return null
        val m = android.graphics.ColorMatrix().apply { setSaturation(1f + saturation) }
        val c = 1f + contrast * 0.8f
        val t = (1f - c) * 128f + brightness * 90f
        m.postConcat(android.graphics.ColorMatrix(floatArrayOf(
            c, 0f, 0f, 0f, t,
            0f, c, 0f, 0f, t,
            0f, 0f, c, 0f, t,
            0f, 0f, 0f, 1f, 0f,
        )))
        return android.graphics.Paint().apply { colorFilter = android.graphics.ColorMatrixColorFilter(m) }
    }
}

/** Frames for the scrub preview, decoded off the main thread on a single worker. */
class SeekPreview(private val ctx: Context) {
    private val worker = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
    private var retriever: MediaMetadataRetriever? = null
    private var forUri: Uri? = null

    suspend fun frame(uri: Uri, ms: Long, width: Int): Bitmap? = withContext(worker) {
        runCatching {
            if (uri.scheme != "file" && uri.scheme != "content") return@runCatching null
            if (forUri != uri) {
                retriever?.release()
                retriever = MediaMetadataRetriever().apply { setDataSource(ctx, uri) }
                forUri = uri
            }
            val r = retriever ?: return@runCatching null
            if (Build.VERSION.SDK_INT >= 27) r.getScaledFrameAtTime(ms * 1000, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, width, width * 9 / 16)
            else r.getFrameAtTime(ms * 1000, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
        }.getOrNull()
    }

    fun release() { runCatching { retriever?.release() }; worker.close() }

    @Suppress("unused") private fun unused() = Dispatchers.IO to sqrt(1.0)
}
