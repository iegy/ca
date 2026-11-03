package net.iegy.cassette.ui.net

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.flow.MutableStateFlow
import net.iegy.cassette.core.Formats
import net.iegy.cassette.playback.Vlc
import org.videolan.libvlc.Dialog
import org.videolan.libvlc.interfaces.IMedia
import org.videolan.libvlc.util.MediaBrowser

data class NetEntry(val name: String, val uri: Uri, val isDir: Boolean)

/** SMB / UPnP-DLNA / FTP / NFS browsing through libVLC's media browser. */
class NetBrowser(ctx: Context) {
    private val lib = Vlc.audio(ctx)
    private val handler = Handler(Looper.getMainLooper())
    val entries = MutableStateFlow<List<NetEntry>>(emptyList())
    val loading = MutableStateFlow(false)
    val path = MutableStateFlow<List<NetEntry>>(emptyList())
    val login = MutableStateFlow<Dialog.LoginDialog?>(null)
    private var browser: MediaBrowser? = null

    private val listener = object : MediaBrowser.EventListener {
        override fun onMediaAdded(index: Int, media: IMedia) {
            val uri = media.uri ?: return
            val title = media.getMeta(IMedia.Meta.Title)?.takeIf { it.isNotBlank() } ?: uri.lastPathSegment ?: uri.toString()
            val dir = media.type == IMedia.Type.Directory || (media.type != IMedia.Type.File && Formats.ext(uri.toString()).isEmpty())
            if (!dir && !(Formats.isAudio(uri.toString()) || Formats.isVideo(uri.toString()))) return
            entries.value = (entries.value + NetEntry(title, uri, dir)).distinctBy { it.uri.toString() }
                .sortedWith(compareBy({ !it.isDir }, { it.name.lowercase() }))
        }
        override fun onMediaRemoved(index: Int, media: IMedia) {
            entries.value = entries.value.filterNot { it.uri == media.uri }
        }
        override fun onBrowseEnd() { loading.value = false }
    }

    init {
        Dialog.setCallbacks(lib, object : Dialog.Callbacks {
            override fun onDisplay(d: Dialog.ErrorMessage) {}
            override fun onDisplay(d: Dialog.LoginDialog) { login.value = d }
            override fun onDisplay(d: Dialog.QuestionDialog) { d.postAction(1) }
            override fun onDisplay(d: Dialog.ProgressDialog) {}
            override fun onCanceled(d: Dialog?) { if (d === login.value) login.value = null }
            override fun onProgressUpdate(d: Dialog.ProgressDialog) {}
        })
    }

    private fun fresh(): MediaBrowser {
        browser?.release()
        entries.value = emptyList()
        loading.value = true
        return MediaBrowser(lib, listener, handler).also { browser = it }
    }

    fun discover() {
        path.value = emptyList()
        fresh().discoverNetworkShares()
        handler.postDelayed({ loading.value = false }, 8000)
    }

    fun open(e: NetEntry) {
        path.value = path.value + e
        fresh().browse(e.uri, MediaBrowser.Flag.Interact or MediaBrowser.Flag.NoSlavesAutodetect)
    }

    fun openUri(name: String, uri: Uri) = open(NetEntry(name, uri, true))

    fun up(): Boolean {
        val p = path.value
        if (p.isEmpty()) return false
        val rest = p.dropLast(1)
        if (rest.isEmpty()) discover() else { path.value = rest.dropLast(1); open(rest.last()) }
        return true
    }

    fun release() { browser?.release(); browser = null; Dialog.setCallbacks(lib, null) }
}
