package net.iegy.cassette.video

import android.content.Context

/** Hands a playlist to the player window. */
object VideoQueue {
    var items: List<VideoItem> = emptyList()
    var index: Int = 0

    fun open(ctx: Context, list: List<VideoItem>, start: Int) {
        items = list
        index = start.coerceIn(0, (list.size - 1).coerceAtLeast(0))
        net.iegy.cassette.desktop.VideoWindows.open()
    }
}
