package net.iegy.cassette.core

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import java.io.File

object MediaRepository {
    private val _tracks = MutableStateFlow<List<Track>>(emptyList())
    val tracks: StateFlow<List<Track>> = _tracks
    private val _videos = MutableStateFlow<List<Video>>(emptyList())
    val videos: StateFlow<List<Video>> = _videos
    private val _loading = MutableStateFlow(false)
    val loading: StateFlow<Boolean> = _loading

    /** For screenshot tests only. */
    fun preview(t: List<Track>, v: List<Video>) { _tracks.value = t; _videos.value = v }

    suspend fun refresh(ctx: Context) = withContext(Dispatchers.IO) {
        _loading.value = true
        val started = System.currentTimeMillis()
        runCatching { _tracks.value = queryAudio(ctx) }
        runCatching { _videos.value = queryVideo(ctx) }
        // Keep the "scanning" state visible long enough to be noticed.
        val left = 700 - (System.currentTimeMillis() - started)
        if (left > 0) kotlinx.coroutines.delay(left)
        _loading.value = false
    }

    fun albums(list: List<Track>): List<Album> =
        list.groupBy { it.albumId }.map { (id, t) ->
            val first = t.first()
            Album(id, first.album, first.artist, t.sortedWith(compareBy({ it.trackNo % 1000 }, { it.title })))
        }.sortedBy { it.title.lowercase() }

    private fun audioCollection(): Uri =
        if (Build.VERSION.SDK_INT >= 29) MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        else MediaStore.Audio.Media.EXTERNAL_CONTENT_URI

    private fun videoCollection(): Uri =
        if (Build.VERSION.SDK_INT >= 29) MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        else MediaStore.Video.Media.EXTERNAL_CONTENT_URI

    @Suppress("DEPRECATION")
    private fun queryAudio(ctx: Context): List<Track> {
        val out = ArrayList<Track>()
        val proj = arrayOf(
            MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE, MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM, MediaStore.Audio.Media.ALBUM_ID, MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.TRACK, MediaStore.Audio.Media.DATA, MediaStore.Audio.Media.MIME_TYPE,
            MediaStore.Audio.Media.DISPLAY_NAME,
        )
        // Include everything that looks like audio, not only "music" (voice notes are excluded by size).
        val sel = "${MediaStore.Audio.Media.DURATION} >= 15000 OR ${MediaStore.Audio.Media.IS_MUSIC} != 0"
        ctx.contentResolver.query(audioCollection(), proj, sel, null, "${MediaStore.Audio.Media.TITLE} COLLATE NOCASE")?.use { c ->
            while (c.moveToNext()) {
                val id = c.getLong(0)
                val path = c.getString(7)
                val name = c.getString(9) ?: ""
                val artist = c.getString(2)?.takeIf { it != "<unknown>" } ?: "—"
                out += Track(
                    id = id,
                    uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id),
                    path = path,
                    title = c.getString(1)?.takeIf { it.isNotBlank() } ?: name.substringBeforeLast('.'),
                    artist = artist,
                    album = c.getString(3) ?: "—",
                    albumId = c.getLong(4),
                    durationMs = c.getLong(5),
                    trackNo = c.getInt(6),
                    folder = path?.let { File(it).parentFile?.name } ?: "—",
                    mime = c.getString(8),
                )
            }
        }
        return out
    }

    @Suppress("DEPRECATION")
    private fun queryVideo(ctx: Context): List<Video> {
        val out = ArrayList<Video>()
        val proj = arrayOf(
            MediaStore.Video.Media._ID, MediaStore.Video.Media.DISPLAY_NAME, MediaStore.Video.Media.DURATION,
            MediaStore.Video.Media.WIDTH, MediaStore.Video.Media.HEIGHT, MediaStore.Video.Media.SIZE,
            MediaStore.Video.Media.DATA, MediaStore.Video.Media.DATE_ADDED, MediaStore.Video.Media.MIME_TYPE,
        )
        ctx.contentResolver.query(videoCollection(), proj, null, null, "${MediaStore.Video.Media.DATE_ADDED} DESC")?.use { c ->
            while (c.moveToNext()) {
                val id = c.getLong(0)
                val path = c.getString(6)
                out += Video(
                    id = id,
                    uri = ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id),
                    path = path,
                    title = (c.getString(1) ?: "video").substringBeforeLast('.'),
                    durationMs = c.getLong(2),
                    width = c.getInt(3),
                    height = c.getInt(4),
                    size = c.getLong(5),
                    folder = path?.let { File(it).parentFile?.name } ?: "—",
                    dateAdded = c.getLong(7),
                    mime = c.getString(8),
                )
            }
        }
        return out
    }

    /**
     * Best uri for playback engines: a file path beats a content uri (needed by Mo2 for sidecar subs).
     * No filesystem check here — this runs for thousands of items on the UI thread; media files
     * returned by MediaStore are readable by path with the media permission.
     */
    fun playUri(uri: Uri, path: String?): Uri = if (path != null) Uri.fromFile(File(path)) else uri
}
