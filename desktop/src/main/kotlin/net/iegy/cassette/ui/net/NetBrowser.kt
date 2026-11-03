package net.iegy.cassette.ui.net

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import net.iegy.cassette.core.Formats
import net.iegy.cassette.desktop.engine.VlcCore
import uk.co.caprica.vlcj.media.Meta
import uk.co.caprica.vlcj.media.ParseFlag
import java.io.File

data class NetEntry(val name: String, val uri: Uri, val isDir: Boolean)

/** A login request from a share (SMB / FTP / …), answered by the shared NetworkScreen dialog. */
class LoginRequest(val title: String, val text: String, val defaultUsername: String?, private val answer: (String?, String?) -> Unit) {
    fun postLogin(user: String, pass: String, store: Boolean) = answer(user, pass)
    fun dismiss() = answer(null, null)
}

/**
 * Network browsing on Windows. smb:// and \\server\share go through Windows itself (your saved
 * Windows credentials apply); UPnP/DLNA, FTP, NFS and others go through Mo2 (libVLC).
 */
class NetBrowser(@Suppress("UNUSED_PARAMETER") ctx: Context) {
    val entries = MutableStateFlow<List<NetEntry>>(emptyList())
    val loading = MutableStateFlow(false)
    val path = MutableStateFlow<List<NetEntry>>(emptyList())
    val login = MutableStateFlow<LoginRequest?>(null)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private fun show(list: List<NetEntry>) {
        entries.value = list.distinctBy { it.uri.toString() }.sortedWith(compareBy({ !it.isDir }, { it.name.lowercase() }))
    }

    /** UNC path for smb://host/share/dir (Windows opens it natively). */
    private fun unc(u: Uri): File? {
        val s = u.toString()
        return when {
            s.startsWith("\\\\") -> File(s)
            s.startsWith("smb://", true) -> File("\\\\" + s.substring(6).trimEnd('/').replace('/', '\\'))
            else -> null
        }
    }

    fun discover() {
        path.value = emptyList()
        entries.value = emptyList()
        loading.value = true
        scope.launch {
            // DLNA / UPnP media servers via libVLC's discoverer.
            runCatching {
                if (!VlcCore.available) return@runCatching
                val f = VlcCore.audio()
                val d = f.mediaDiscoverers().discoverer("upnp") ?: return@runCatching
                d.start()
                repeat(8) {
                    delay(1000)
                    val list = d.newMediaList()
                    val found = (0 until list.media().count()).map { i -> entryOf(list.media().newMedia(i)) }
                    list.release()
                    if (found.isNotEmpty()) show(entries.value + found)
                }
                d.stop(); d.release()
            }
            loading.value = false
        }
    }

    private fun entryOf(m: uk.co.caprica.vlcj.media.Media): NetEntry {
        val mrl = m.info().mrl()
        val title = m.meta().get(Meta.TITLE)?.takeIf { it.isNotBlank() } ?: mrl.trimEnd('/').substringAfterLast('/')
        val type = m.info().type()
        m.release()
        val dir = type == uk.co.caprica.vlcj.media.MediaType.DIRECTORY || (type != uk.co.caprica.vlcj.media.MediaType.FILE && Formats.ext(mrl).isEmpty())
        return NetEntry(title, Uri.parse(mrl), dir)
    }

    fun open(e: NetEntry) {
        path.value = path.value + e
        entries.value = emptyList()
        loading.value = true
        scope.launch {
            val local = unc(e.uri)
            if (local != null) {
                val files = local.listFiles()
                if (files != null) show(files.filter { !it.isHidden }.mapNotNull { f ->
                    when {
                        f.isDirectory -> NetEntry(f.name, Uri.parse(f.path), true)
                        Formats.isAudio(f.name) || Formats.isVideo(f.name) -> NetEntry(f.nameWithoutExtension, Uri.fromFile(f), false)
                        else -> null
                    }
                })
                loading.value = false
                return@launch
            }
            runCatching {
                val f = VlcCore.audio()
                val m = f.media().newMedia(VlcCore.mrl(e.uri)) ?: return@runCatching
                m.parsing().parse(10000, ParseFlag.PARSE_NETWORK, ParseFlag.DO_INTERACT)
                repeat(52) { if (m.parsing().status() != null) return@repeat; delay(200) }
                val list = m.subitems().newMediaList()
                val found = (0 until list.media().count()).map { i -> entryOf(list.media().newMedia(i)) }
                    .filter { it.isDir || Formats.isAudio(it.uri.toString()) || Formats.isVideo(it.uri.toString()) }
                list.release(); m.release()
                show(found)
            }
            loading.value = false
        }
    }

    fun openUri(name: String, uri: Uri) = open(NetEntry(name, uri, true))

    fun up(): Boolean {
        val p = path.value
        if (p.isEmpty()) return false
        val rest = p.dropLast(1)
        if (rest.isEmpty()) discover() else { path.value = rest.dropLast(1); open(rest.last()) }
        return true
    }

    fun release() { scope.cancel() }
}
