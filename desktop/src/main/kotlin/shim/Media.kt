package android.media

import net.iegy.cassette.desktop.MasterVolume

/** Windows: "system" volume is Cassette's master volume (15 steps, like a phone). */
class AudioManager {
    fun getStreamVolume(stream: Int): Int = kotlin.math.round(MasterVolume.value.value * MAX).toInt()
    fun getStreamMaxVolume(stream: Int): Int = MAX
    fun setStreamVolume(stream: Int, index: Int, flags: Int) { MasterVolume.set(index.toFloat() / MAX) }
    companion object { const val STREAM_MUSIC = 3; private const val MAX = 15 }
}
