package net.iegy.cassette.ui.common

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.LruCache
import android.util.Size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.withPermit

object ArtCache {
    // Hard limits so a library of thousands of videos can't flood the CPU, disk and memory.
    private val gate = kotlinx.coroutines.sync.Semaphore(3)
    private val frameGate = kotlinx.coroutines.sync.Semaphore(1)
    private val cache = object : LruCache<String, Bitmap>(24 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }
    private val misses = HashSet<String>()

    suspend fun load(ctx: Context, uri: Uri, px: Int, videoId: Long = -1): Bitmap? = withContext(Dispatchers.IO) {
        val key = "$uri@$px"
        cache.get(key)?.let { return@withContext it }
        if (synchronized(misses) { key in misses }) return@withContext null
        val bmp = gate.withPermit { cache.get(key) ?: loadNow(ctx, uri, px, videoId) }
        if (bmp != null) cache.put(key, bmp) else synchronized(misses) { misses += key }
        bmp
    }

    private suspend fun loadNow(ctx: Context, uri: Uri, px: Int, videoId: Long): Bitmap? {
        kotlinx.coroutines.yield() // cancelled if the card scrolled away while waiting
        val sys = runCatching {
            if (Build.VERSION.SDK_INT >= 29) {
                ctx.contentResolver.loadThumbnail(uri, Size(px, px), null)
            } else if (videoId >= 0) {
                @Suppress("DEPRECATION")
                MediaStore.Video.Thumbnails.getThumbnail(ctx.contentResolver, videoId, MediaStore.Video.Thumbnails.MINI_KIND, null)
            } else {
                ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
            }
        }.getOrNull()
        if (sys != null || videoId < 0) return sys
        return frameGate.withPermit { kotlinx.coroutines.yield(); frameOf(ctx, uri, px) }
    }
}

/** Fallback for videos the system can't thumbnail (often MKV/AVI): grab a frame ourselves. */
private fun frameOf(ctx: Context, uri: Uri, px: Int): Bitmap? = runCatching {
    val r = android.media.MediaMetadataRetriever()
    try {
        r.setDataSource(ctx, uri)
        val dur = r.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        val at = (dur * 1000 / 10).coerceAtLeast(1_000_000L)
        val f = if (Build.VERSION.SDK_INT >= 27) r.getScaledFrameAtTime(at, android.media.MediaMetadataRetriever.OPTION_CLOSEST_SYNC, px, px * 9 / 16)
        else r.getFrameAtTime(at)
        f
    } finally { runCatching { r.release() } }
}.getOrNull()

@Composable
fun rememberArt(uri: Uri?, px: Int = 256, videoId: Long = -1): State<ImageBitmap?> {
    val ctx = LocalContext.current
    return produceState<ImageBitmap?>(null, uri, px) {
        value = uri?.let { ArtCache.load(ctx, it, px, videoId)?.asImageBitmap() }
    }
}
