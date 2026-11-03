package net.iegy.cassette.desktop

import android.net.Uri
import kotlinx.coroutines.flow.MutableStateFlow
import java.awt.FileDialog
import java.awt.Frame
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import javax.swing.JFileChooser
import javax.swing.SwingUtilities

/** Back handlers registered by the shared UI (Esc, mouse back button). */
object BackStack {
    class Entry(val enabled: () -> Boolean, val onBack: () -> Unit)
    private val stack = CopyOnWriteArrayList<Entry>()
    fun push(e: Entry) { stack += e }
    fun remove(e: Entry) { stack -= e }
    /** Returns true when a handler took the back press. */
    fun back(): Boolean {
        val e = stack.lastOrNull { it.enabled() } ?: return false
        e.onBack(); return true
    }
}

/** Cassette's own volume (0..1), shared by the deck and the video player. */
object MasterVolume {
    val listeners = java.util.concurrent.CopyOnWriteArrayList<() -> Unit>()
    val value = MutableStateFlow(android.content.JsonPrefs.of("cassette").getFloat("master_vol", 0.8f))
    fun set(v: Float) {
        value.value = v.coerceIn(0f, 1f)
        android.content.JsonPrefs.of("cassette").edit().putFloat("master_vol", value.value).apply()
        listeners.forEach { it() }
    }
}

/** Native Windows open / save / folder dialogs. */
object FilePick {
    @Volatile var owner: Frame? = null

    private fun pattern(mimes: List<String>): String? {
        val exts = LinkedHashSet<String>()
        mimes.forEach { m ->
            when {
                m == "*/*" || m == "application/octet-stream" -> return null
                m.startsWith("audio/") -> exts += net.iegy.cassette.core.Formats.audioExt
                m.startsWith("video/") -> exts += net.iegy.cassette.core.Formats.videoExt
                m.contains("json") -> exts += "json"
                m.contains("mpegurl") -> { exts += "m3u"; exts += "m3u8" }
                m.startsWith("text/") -> { exts += "srt"; exts += "ass"; exts += "ssa"; exts += "vtt"; exts += "sub"; exts += "txt" }
            }
        }
        return exts.takeIf { it.isNotEmpty() }?.joinToString(";") { "*.$it" }
    }

    fun open(mimes: List<String>, multiple: Boolean, done: (List<Uri>) -> Unit) = SwingUtilities.invokeLater {
        val d = FileDialog(owner, null, FileDialog.LOAD)
        d.isMultipleMode = multiple
        pattern(mimes)?.let { d.file = it }
        d.isVisible = true
        done(d.files.orEmpty().map { Uri.fromFile(it) })
    }

    fun save(name: String, done: (Uri?) -> Unit) = SwingUtilities.invokeLater {
        val d = FileDialog(owner, null, FileDialog.SAVE)
        d.file = name
        d.isVisible = true
        done(d.file?.let { Uri.fromFile(File(d.directory, it)) })
    }

    fun folder(done: (Uri?) -> Unit) = SwingUtilities.invokeLater {
        val c = JFileChooser().apply { fileSelectionMode = JFileChooser.DIRECTORIES_ONLY; isAcceptAllFileFilterUsed = false }
        val r = c.showOpenDialog(owner)
        done(if (r == JFileChooser.APPROVE_OPTION) c.selectedFile?.let { Uri.fromFile(it) } else null)
    }
}
