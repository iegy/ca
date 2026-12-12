package net.iegy.cassette.desktop

import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import kotlinx.coroutines.flow.MutableStateFlow
import net.iegy.cassette.core.Prefs
import net.iegy.cassette.video.VideoPlayerActivity

/** Short messages at the bottom of the window (Android's Toast). */
object Toasts {
    val message = MutableStateFlow<Pair<Long, String>?>(null)
    fun show(s: String) { message.value = System.nanoTime() to s }
}

/** The video player window (one at a time, like the Android activity). */
object VideoWindows {
    val current = mutableStateOf<VideoPlayerActivity?>(null)
    val title = MutableStateFlow("")
    val pip = MutableStateFlow(false)
    fun open() {
        val existing = current.value
        if (existing != null) { existing.openCurrent(-1, null); return }
        pip.value = false
        current.value = VideoPlayerActivity().also { it.start() }
    }
    fun close(a: VideoPlayerActivity) { if (current.value === a) current.value = null }
}

/** The main window's tab, switched from anywhere (e.g. a file opened from Explorer). */
object MainWindow {
    val tab = mutableIntStateOf(Prefs.lastTab.coerceIn(0, 4))
    val bringToFront = MutableStateFlow(0)
    /** The main window itself (the Store rating dialog sits on it). */
    @Volatile var frame: java.awt.Frame? = null
    fun showDeck() { tab.intValue = 0; Prefs.lastTab = 0 }
}
