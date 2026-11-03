package net.iegy.cassette.ui.common

import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import net.iegy.cassette.core.Formats
import net.iegy.cassette.desktop.MediaIndex
import net.iegy.cassette.desktop.engine.Probe
import org.jetbrains.skia.Image
import java.io.File

/** Windows art: embedded cover / folder.jpg for music, a grabbed frame for videos. */
object ArtCache {
    private val gate = Semaphore(3)
    private val frameGate = Semaphore(1)
    private val cache = object : LinkedHashMap<String, ImageBitmap>(64, 0.75f, true) {
        override fun removeEldestEntry(e: MutableMap.MutableEntry<String, ImageBitmap>) = size > 220
    }
    private val misses = HashSet<String>()

    suspend fun load(uri: Uri, px: Int, videoId: Long = -1): ImageBitmap? = withContext(Dispatchers.IO) {
        val key = "$uri@$px"
        synchronized(cache) { cache[key] }?.let { return@withContext it }
        if (synchronized(misses) { key in misses }) return@withContext null
        val img = gate.withPermit { synchronized(cache) { cache[key] } ?: loadNow(uri, px, videoId) }
        if (img != null) synchronized(cache) { cache[key] = img } else synchronized(misses) { misses += key }
        img
    }

    private suspend fun loadNow(uri: Uri, px: Int, videoId: Long): ImageBitmap? {
        kotlinx.coroutines.yield()
        val s = uri.toString()
        val file: File? = if (s.startsWith("content://media/external/audio/albumart/")) {
            s.substringAfterLast('/').toLongOrNull()?.let(MediaIndex::trackOfAlbum)?.let(::File)
        } else uri.toFile()
        file ?: return null
        if (!file.exists()) return null
        val video = videoId >= 0 || Formats.isVideo(file.name)
        if (!video) return cover(file)
        return frameGate.withPermit { kotlinx.coroutines.yield(); runCatching { Probe.thumbnail(file, px.coerceAtLeast(320)) }.getOrNull() }
    }

    private fun cover(f: File): ImageBitmap? {
        val embedded = runCatching {
            org.jaudiotagger.audio.AudioFileIO.read(f).tag?.firstArtwork?.binaryData
        }.getOrNull()
        val bytes = embedded ?: listOf("cover.jpg", "folder.jpg", "Cover.jpg", "Folder.jpg", "front.jpg", "AlbumArtSmall.jpg", "cover.png")
            .map { File(f.parentFile, it) }.firstOrNull { it.exists() }?.readBytes()
        return bytes?.let { runCatching { Image.makeFromEncoded(it).toComposeImageBitmap() }.getOrNull() }
    }
}

@Composable
fun rememberArt(uri: Uri?, px: Int = 256, videoId: Long = -1): State<ImageBitmap?> =
    produceState<ImageBitmap?>(null, uri, px) { value = uri?.let { ArtCache.load(it, px, videoId) } }
