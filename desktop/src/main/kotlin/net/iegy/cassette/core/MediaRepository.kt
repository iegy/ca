package net.iegy.cassette.core

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import net.iegy.cassette.desktop.AppDirs
import net.iegy.cassette.desktop.MediaIndex
import java.io.File

/**
 * Windows library: the folders in [Prefs] (Music, Videos and Downloads by default) are scanned,
 * with tags cached in an index so a 4000-file library opens instantly after the first scan.
 */
object MediaRepository {
    private val _tracks = MutableStateFlow<List<Track>>(emptyList())
    val tracks: StateFlow<List<Track>> = _tracks
    private val _videos = MutableStateFlow<List<Video>>(emptyList())
    val videos: StateFlow<List<Video>> = _videos
    private val _vaultVideos = MutableStateFlow<List<Video>>(emptyList())
    val vaultVideos: StateFlow<List<Video>> = _vaultVideos
    private val _vaultTracks = MutableStateFlow<List<Track>>(emptyList())
    val vaultTracks: StateFlow<List<Track>> = _vaultTracks
    private val _loading = MutableStateFlow(false)
    val loading: StateFlow<Boolean> = _loading

    fun setHidden(key: String, hide: Boolean) {
        Prefs.hidden = if (hide) Prefs.hidden + key else Prefs.hidden - key
        if (hide) {
            _videos.value.filter { playUri(it.uri, it.path).toString() == key }.let { m -> _vaultVideos.value += m; _videos.value -= m.toSet() }
            _tracks.value.filter { playUri(it.uri, it.path).toString() == key }.let { m -> _vaultTracks.value += m; _tracks.value -= m.toSet() }
        } else {
            _vaultVideos.value.filter { playUri(it.uri, it.path).toString() == key }.let { m -> _videos.value += m; _vaultVideos.value -= m.toSet() }
            _vaultTracks.value.filter { playUri(it.uri, it.path).toString() == key }.let { m -> _tracks.value += m; _vaultTracks.value -= m.toSet() }
        }
    }

    fun preview(t: List<Track>, v: List<Video>) { _tracks.value = t; _videos.value = v }

    /** Default library folders on Windows. */
    fun defaultFolders(): List<String> {
        val home = System.getProperty("user.home")
        val out = LinkedHashSet<String>()
        // The real Music / Videos / Downloads, even when Windows moved them (OneDrive, another drive).
        if (net.iegy.cassette.desktop.AppDirs.isWindows) runCatching {
            val k = com.sun.jna.platform.win32.KnownFolders::class.java
            listOf("FOLDERID_Music", "FOLDERID_Videos", "FOLDERID_Downloads").forEach { n ->
                runCatching {
                    val guid = k.getField(n).get(null) as com.sun.jna.platform.win32.Guid.GUID
                    com.sun.jna.platform.win32.Shell32Util.getKnownFolderPath(guid)?.let { out += it }
                }
            }
        }
        listOf("Music", "Videos", "Downloads", "OneDrive/Music", "OneDrive/Videos").forEach { out += File(home, it).path }
        return out.filter { File(it).isDirectory }.distinctBy { File(it).canonicalPath.lowercase() }
    }

    /**
     * What gets scanned: the whole computer (every local drive) unless the user picked folders.
     * The usual Music / Videos / Downloads are listed first so they appear quickly.
     */
    fun folders(): List<String> = (defaultFolders() + Prefs.libraryFolders + drives()).distinctBy { it.lowercase().trimEnd('\\', '/') }

    /** Local fixed drives (no CD/DVD, no removed floppies, no network drives that might hang). */
    fun drives(): List<String> = File.listRoots().filter { r ->
        runCatching {
            val v = javax.swing.filechooser.FileSystemView.getFileSystemView()
            r.totalSpace > 0 && !v.isFloppyDrive(r) && (v.getSystemTypeDescription(r)?.contains("Network", true) != true) &&
                (v.getSystemTypeDescription(r)?.let { d -> d.contains("CD", true) || d.contains("DVD", true) } != true)
        }.getOrDefault(true)
    }.map { it.path }

    private var firstLoad = true

    suspend fun refresh(ctx: Context) = withContext(MediaIndex.background) {
        if (firstLoad) {
            // Show the cached index at once, then rescan.
            firstLoad = false
            publish(MediaIndex.cached())
        }
        _loading.value = true
        val started = System.currentTimeMillis()
        runCatching { publish(MediaIndex.scan(folders()) { publish(it) }) }
        val left = 700 - (System.currentTimeMillis() - started)
        if (left > 0) kotlinx.coroutines.delay(left)
        _loading.value = false
        MediaIndex.fillDetailsLater { publish(MediaIndex.current()) }
    }

    private fun publish(all: Pair<List<Track>, List<Video>>) {
        val hidden = Prefs.hidden
        val (va, ta) = all.first.filterNot { excluded(it.path) }.partition { playUri(it.uri, it.path).toString() in hidden }
        val (vv, tv) = all.second.filterNot { excluded(it.path) }.partition { playUri(it.uri, it.path).toString() in hidden }
        _vaultTracks.value = va; _tracks.value = ta.sortedBy { it.title.lowercase() }
        _vaultVideos.value = vv; _videos.value = tv.sortedByDescending { it.dateAdded }
    }

    fun albums(list: List<Track>): List<Album> =
        list.groupBy { it.albumId }.map { (id, t) ->
            val first = t.first()
            Album(id, first.album, first.artist, t.sortedWith(compareBy({ it.trackNo % 1000 }, { it.title })))
        }.sortedBy { it.title.lowercase() }

    fun excluded(path: String?): Boolean {
        if (path == null) return false
        val ex = Prefs.excludedFolders
        if (ex.isEmpty()) return false
        val parent = File(path).parent ?: return false
        return ex.any { parent.equals(it, true) || parent.lowercase().startsWith(it.lowercase() + File.separator) }
    }

    fun playUri(uri: Uri, path: String?): Uri = if (path != null) Uri.fromFile(File(path)) else uri

    @Suppress("unused") private val keepDirs = AppDirs.data
}
