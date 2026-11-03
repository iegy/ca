package androidx.media3.common.audio

import java.nio.ByteBuffer
import java.nio.ByteOrder

/** The slice of Media3's audio-processor API that DeckProcessor uses, so the same DSP runs on Windows. */
interface AudioProcessor {
    class AudioFormat(@JvmField val sampleRate: Int, @JvmField val channelCount: Int, @JvmField val encoding: Int) {
        companion object { @JvmField val NOT_SET = AudioFormat(-1, -1, -1) }
    }
    class UnhandledAudioFormatException(f: AudioFormat) : Exception("Unhandled format ${f.encoding}")
    fun queueInput(inputBuffer: ByteBuffer)
}

abstract class BaseAudioProcessor : AudioProcessor {
    private var out: ByteBuffer = ByteBuffer.allocate(0).order(ByteOrder.nativeOrder())
    var outputFormat: AudioProcessor.AudioFormat = AudioProcessor.AudioFormat.NOT_SET; private set

    fun configure(f: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat { outputFormat = onConfigure(f); flush(); return outputFormat }
    protected open fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat = inputAudioFormat

    protected fun replaceOutputBuffer(count: Int): ByteBuffer {
        if (out.capacity() < count) out = ByteBuffer.allocateDirect(count).order(ByteOrder.nativeOrder()) else out.clear()
        return out
    }
    /** The processed bytes of the last queueInput call. */
    fun getOutput(): ByteBuffer = out

    fun flush() { onFlush() }
    fun reset() { onReset() }
    protected open fun onFlush() {}
    protected open fun onReset() {}
}
