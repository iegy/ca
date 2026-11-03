package net.iegy.cassette.video

import android.content.Context
import android.content.Intent
import android.net.Uri

data class VideoItem(val uri: Uri, val title: String, val path: String? = null, val mime: String? = null)

/** Hands a playlist to the player without squeezing it through an Intent. */
object VideoQueue {
    var items: List<VideoItem> = emptyList()
    var index: Int = 0

    fun open(ctx: Context, list: List<VideoItem>, start: Int) {
        items = list
        index = start.coerceIn(0, (list.size - 1).coerceAtLeast(0))
        ctx.startActivity(Intent(ctx, VideoPlayerActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK.takeIf { ctx !is android.app.Activity } ?: 0))
    }
}
