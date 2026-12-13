package net.iegy.cassette.desktop

import android.net.Uri
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.asCoroutineDispatcher
import net.iegy.cassette.core.Formats
import net.iegy.cassette.core.Track
import net.iegy.cassette.core.Video
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.logging.Level
import java.util.logging.Logger

/** File-system library index for Windows: tags cached by path + size + modified time. */
object MediaIndex {
    private val file get() = File(AppDirs.data, "library.json")
    private data class Entry(
        val path: String, val size: Long, val mtime: Long, val video: Boolean,
        var title: String, var artist: String = "—", var album: String = "—", var albumArtist: String = "",
        var track: Int = 0, var durationMs: Long = 0, var width: Int = 0, var height: Int = 0, var detailed: Boolean = false,
        /** Version of the engine probe that read this entry (2 = fixed reader from 1.5.8). */
        var probed: Int = 0,
    )
    private val entries = ConcurrentHashMap<String, Entry>()
    @Volatile private var loaded = false

    init { Logger.getLogger("org.jaudiotagger").level = Level.OFF }

    private fun load() {
        if (loaded) return
        loaded = true
        runCatching {
            val a = JSONArray(file.readText())
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)
                val e = Entry(
                    o.getString("p"), o.getLong("s"), o.getLong("m"), o.getBoolean("v"), o.optString("t"),
                    o.optString("ar", "—"), o.optString("al", "—"), o.optString("aa"), o.optInt("n"), o.optLong("d"),
                    o.optInt("w"), o.optInt("h"), o.optBoolean("x"), o.optInt("pv"),
                )
                // Up to 1.5.7 the reader failed on every video and still marked it done: read those again once.
                if (e.video && e.detailed && e.durationMs == 0L && e.probed < 2) e.detailed = false
                entries[e.path] = e
            }
        }
    }

    @Synchronized private fun save() {
        val a = JSONArray()
        entries.values.forEach { e ->
            a.put(JSONObject().put("p", e.path).put("s", e.size).put("m", e.mtime).put("v", e.video).put("t", e.title)
                .put("ar", e.artist).put("al", e.album).put("aa", e.albumArtist).put("n", e.track).put("d", e.durationMs)
                .put("w", e.width).put("h", e.height).put("x", e.detailed).put("pv", e.probed))
        }
        runCatching { val tmp = File(file.path + ".tmp"); tmp.writeText(a.toString()); tmp.copyTo(file, true); tmp.delete() }
    }

    fun cached(): Pair<List<Track>, List<Video>> { load(); return current() }

    fun current(): Pair<List<Track>, List<Video>> {
        val t = ArrayList<Track>(); val v = ArrayList<Video>()
        entries.values.forEach { e -> if (e.video) v += toVideo(e) else t += toTrack(e) }
        return t to v
    }

    private fun id(path: String): Long = path.lowercase().hashCode().toLong() and 0xffffffffL

    private fun toTrack(e: Entry): Track {
        val f = File(e.path)
        val albumKey = (e.albumArtist.ifBlank { e.artist } + "|" + e.album).takeIf { e.album != "—" } ?: ("dir|" + f.parent)
        return Track(
            id = id(e.path), uri = Uri.fromFile(f), path = e.path, title = e.title, artist = e.artist,
            album = if (e.album == "—") (f.parentFile?.name ?: "—") else e.album,
            albumId = albumKey.lowercase().hashCode().toLong() and 0xffffffffL,
            durationMs = e.durationMs, trackNo = e.track, folder = f.parentFile?.name ?: "—",
            mime = null, dateAdded = e.mtime / 1000,
        )
    }

    private fun toVideo(e: Entry): Video {
        val f = File(e.path)
        return Video(id(e.path), Uri.fromFile(f), e.path, e.title, e.durationMs, e.width, e.height, e.size, f.parentFile?.name ?: "—", e.mtime / 1000, null)
    }

    /** Path of any track of an album (for album art). */
    fun trackOfAlbum(albumId: Long): String? = current().first.firstOrNull { it.albumId == albumId }?.path

    /** System, program and cache folders: never media the user put there, and slow to walk. */
    private val skipDirs = setOf(
        "\$recycle.bin", "system volume information", "appdata", "node_modules", ".git", ".svn", "windows", "program files",
        "program files (x86)", "programdata", "recovery", "perflogs", "msocache", "\$windows.~bt", "\$windows.~ws", "\$winreagent",
        "windowsapps", "intel", "amd", "nvidia", "drivers", "boot", "efi", "config.msi", "onedrivetemp", "\$sysreset", "cache",
        ".gradle", ".m2", ".nuget", ".android", "gradle", "site-packages", "steamapps", "temp", "tmp",
    )

    fun scan(folders: List<String>, onProgress: (Pair<List<Track>, List<Video>>) -> Unit = {}): Pair<List<Track>, List<Video>> {
        load()
        val seen = HashSet<String>()
        var found = 0
        folders.forEach { root ->
            val top = File(root)
            top.walkTopDown()
                // Drive roots (C:\) carry the Hidden+System flags on Windows: only judge folders below them.
                .onEnter { d -> d == top || (d.name.lowercase() !in skipDirs && !d.isHidden && !d.name.startsWith(".")) }
                .maxDepth(14)
                .forEach { f ->
                    if (!f.isFile) return@forEach
                    val video = Formats.isVideo(f.name); val audio = !video && Formats.isAudio(f.name)
                    if (!video && !audio) return@forEach
                    if (audio && f.length() < 40_000) return@forEach // ringtones / blips
                    if (video && f.length() < 150_000) return@forEach // tiny clips inside apps
                    val p = f.path; seen += p
                    val old = entries[p]
                    if (old != null && old.size == f.length() && old.mtime == f.lastModified()) return@forEach
                    val e = Entry(p, f.length(), f.lastModified(), video, f.nameWithoutExtension)
                    if (audio) readTags(f, e)
                    entries[p] = e
                    // Whole-drive scans take a while: show what was found so far.
                    if (++found % 300 == 0) onProgress(current())
                    if (audio && found % 20 == 0) Thread.sleep(2)
                }
            // Each folder shows up as soon as it is done (Music / Videos / Downloads come first).
            onProgress(current())
        }
        entries.keys.retainAll(seen)
        save()
        return current()
    }

    private fun readTags(f: File, e: Entry) = runCatching {
        val af = org.jaudiotagger.audio.AudioFileIO.read(f)
        e.durationMs = af.audioHeader.trackLength * 1000L
        val tag = af.tag ?: return@runCatching
        fun g(k: org.jaudiotagger.tag.FieldKey) = runCatching { tag.getFirst(k) }.getOrNull()?.trim().orEmpty()
        g(org.jaudiotagger.tag.FieldKey.TITLE).takeIf { it.isNotBlank() }?.let { e.title = it }
        g(org.jaudiotagger.tag.FieldKey.ARTIST).takeIf { it.isNotBlank() }?.let { e.artist = it }
        g(org.jaudiotagger.tag.FieldKey.ALBUM).takeIf { it.isNotBlank() }?.let { e.album = it }
        e.albumArtist = g(org.jaudiotagger.tag.FieldKey.ALBUM_ARTIST)
        e.track = g(org.jaudiotagger.tag.FieldKey.TRACK).substringBefore('/').toIntOrNull() ?: 0
        e.detailed = true
    }

    private var detailsJob: Job? = null
    /** Library work runs on one low-priority thread, so scanning the whole PC never slows playback. */
    val background: kotlinx.coroutines.CoroutineDispatcher =
        java.util.concurrent.Executors.newFixedThreadPool(2) { r -> Thread(r, "library").apply { isDaemon = true; priority = Thread.MIN_PRIORITY } }
            .asCoroutineDispatcher()
    private val scope = CoroutineScope(SupervisorJob() + background)

    /** Video durations / sizes and untagged audio lengths, read in the background by the engine. */
    fun fillDetailsLater(onBatch: () -> Unit) {
        if (detailsJob?.isActive == true) return
        detailsJob = scope.launch {
            var n = 0
            // Videos first: they have no other source for their length, and they're what the grid shows.
            entries.values.filter { !it.detailed }.sortedBy { !it.video }.forEach { e ->
                val info = net.iegy.cassette.desktop.engine.Probe.info(File(e.path))
                if (info != null) { e.durationMs = info.durationMs; e.width = info.width; e.height = info.height }
                e.detailed = true; e.probed = 2
                if (++n % 40 == 0) { save(); onBatch() }
                kotlinx.coroutines.delay(40)
            }
            if (n > 0) { save(); onBatch() }
        }
    }
}
