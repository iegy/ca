package net.iegy.cassette.core

import android.net.Uri

data class Track(
    val id: Long,
    val uri: Uri,
    val path: String?,
    val title: String,
    val artist: String,
    val album: String,
    val albumId: Long,
    val durationMs: Long,
    val trackNo: Int,
    val folder: String,
    val mime: String?,
    val dateAdded: Long = 0,
)

data class Album(val id: Long, val title: String, val artist: String, val tracks: List<Track>) {
    val artUri: Uri get() = Uri.parse("content://media/external/audio/albumart/$id")
}

data class Video(
    val id: Long,
    val uri: Uri,
    val path: String?,
    val title: String,
    val durationMs: Long,
    val width: Int,
    val height: Int,
    val size: Long,
    val folder: String,
    val dateAdded: Long,
    val mime: String?,
)

/** Something the player can open: local file, content uri or network stream. */
data class Playable(
    val uri: Uri,
    val title: String,
    val subtitle: String = "",
    val mime: String? = null,
    val artUri: Uri? = null,
    val durationMs: Long = 0,
    val isVideo: Boolean = false,
)
