package net.iegy.cassette.video

import kotlinx.coroutines.asCoroutineDispatcher

import android.net.Uri
import java.io.File

data class TrackOption(val id: String, val label: String, val selected: Boolean)

enum class ScaleMode(val label: String) { FIT("FIT"), CROP("CROP"), STRETCH("STRETCH"), R16_9("16:9"), R4_3("4:3"), R21_9("21:9"), ORIGINAL("100%") }

interface EngineListener {
    fun onStateChanged()
    fun onEnded()
    fun onError(message: String)
    fun onVideoSize(width: Int, height: Int)
    fun onTracksChanged()
}

/** Same contract as the Android engines; frames go to [frames] and are drawn by Compose. */
interface VideoEngine {
    val name: String
    val frames: net.iegy.cassette.desktop.engine.FrameSink
    val isPlaying: Boolean
    val isBuffering: Boolean
    val position: Long
    val duration: Long
    fun open(uri: Uri, title: String, startMs: Long, subs: List<File>)
    fun play()
    fun pause()
    fun seek(ms: Long, exact: Boolean = true)
    fun setSpeed(speed: Float)
    fun audioTracks(): List<TrackOption>
    fun subtitleTracks(): List<TrackOption>
    fun selectAudio(id: String)
    fun selectSubtitle(id: String?)
    fun addSubtitle(file: File)
    val supportsDelay: Boolean
    fun setSubtitleDelay(ms: Long)
    fun setAudioDelay(ms: Long)
    fun scaleModes(): List<ScaleMode> = ScaleMode.entries
    fun setScale(mode: ScaleMode) {}
    fun setBoost(percent: Int)
    val usesTexture: Boolean get() = true
    fun applySubtitleStyle(): Boolean = false
    fun chapters(): List<Pair<Long, String>> = emptyList()
    fun info(): List<Pair<String, String>> = emptyList()
    fun addAudioTrack(uri: Uri) {}
    fun setNight(on: Boolean) {}
    fun release()
}

data class VideoItem(val uri: Uri, val title: String, val path: String? = null, val mime: String? = null)

/** Picture adjustments, -1..1 each (0 = untouched); applied as a colour matrix when drawing. */
object Picture {
    @Volatile var brightness = 0f
    @Volatile var contrast = 0f
    @Volatile var saturation = 0f
    val isDefault get() = brightness == 0f && contrast == 0f && saturation == 0f

    fun matrix(): androidx.compose.ui.graphics.ColorMatrix? {
        if (isDefault) return null
        val m = androidx.compose.ui.graphics.ColorMatrix().apply { setToSaturation(1f + saturation) }
        val c = 1f + contrast * 0.8f
        val t = (1f - c) * 128f + brightness * 90f
        m.timesAssign(androidx.compose.ui.graphics.ColorMatrix(floatArrayOf(
            c, 0f, 0f, 0f, t,
            0f, c, 0f, 0f, t,
            0f, 0f, c, 0f, t,
            0f, 0f, 0f, 1f, 0f,
        )))
        return m
    }
}

object NightProcessor { @Volatile var enabled = false }

/** Frames for the scrub preview. */
class SeekPreview {
    private val worker = java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread(r, "seek-preview").apply { isDaemon = true } }
    private val dispatcher = worker.asCoroutineDispatcher()
    suspend fun frame(uri: Uri, ms: Long, width: Int): androidx.compose.ui.graphics.ImageBitmap? = kotlinx.coroutines.withContext(dispatcher) {
        val f = uri.toFile() ?: return@withContext null
        runCatching { grabber.frame(f, ms, width) }.getOrNull()
    }
    /** Its own decoder: never waits for the library's thumbnails. */
    private val grabber = net.iegy.cassette.desktop.engine.Grabber()
    fun release() { worker.execute { grabber.release() }; worker.shutdown() }
}

