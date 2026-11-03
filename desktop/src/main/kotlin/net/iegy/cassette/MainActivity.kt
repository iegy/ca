package net.iegy.cassette

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.swing.Swing
import net.iegy.cassette.core.MediaRepository
import net.iegy.cassette.core.Prefs
import net.iegy.cassette.desktop.MainWindow

/** Windows: the main window's controller (what the shared Settings screen talks to). */
class MainActivity : android.content.Context() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Swing)
    val tourRequest = androidx.compose.runtime.mutableStateOf(false)
    val tabState get() = MainWindow.tab
    fun switchTab(t: Int) { MainWindow.tab.intValue = t; Prefs.lastTab = t }
    fun hasMediaPermission(): Boolean = true
    fun loadLibrary() { scope.launch { MediaRepository.refresh(this@MainActivity) } }
}
