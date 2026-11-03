package net.iegy.cassette.desktop.engine

import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asComposeImageBitmap
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.ImageInfo
import java.nio.ByteBuffer

/**
 * Receives decoded BGRA frames from either engine (any thread) and exposes the newest one to Compose.
 * Three bitmaps rotate so the UI never draws a frame that is being written.
 */
class FrameSink {
    private val slots = arrayOfNulls<Bitmap>(3)
    private val images = arrayOfNulls<ImageBitmap>(3)
    private val addrs = LongArray(3)
    private var next = 0
    private var tmp = ByteArray(0)
    @Volatile var width = 0; private set
    @Volatile var height = 0; private set
    @Volatile var latest: ImageBitmap? = null; private set
    /** Read by the drawing code so every new frame invalidates it. */
    val version = mutableLongStateOf(0L)

    @Synchronized
    fun publish(w: Int, h: Int, data: ByteBuffer, stride: Int = w * 4) {
        if (w <= 0 || h <= 0) return
        val need = stride * h
        val i = next; next = (next + 1) % slots.size
        var b = slots[i]
        if (b == null || b.width != w || b.height != h || b.rowBytes != stride) {
            b?.close()
            b = Bitmap(); slots[i] = b; images[i] = null
            b.allocPixels(ImageInfo(w, h, ColorType.BGRA_8888, ColorAlphaType.OPAQUE), stride)
            addrs[i] = b.peekPixels()?.use { it.addr } ?: 0L
        }
        val dst = addrs[i]
        val src = if (data.isDirect) com.sun.jna.Native.getDirectBufferPointer(data) else null
        if (dst != 0L && src != null) {
            // One native copy, straight from the decoder's buffer into the bitmap.
            Copy.memcpy(com.sun.jna.Pointer(dst), src, minOf(need.toLong(), data.capacity().toLong()))
        } else {
            if (tmp.size < need) tmp = ByteArray(need)
            val dup = data.duplicate(); dup.position(0)
            dup.get(tmp, 0, minOf(need, dup.remaining()))
            b.installPixels(ImageInfo(w, h, ColorType.BGRA_8888, ColorAlphaType.OPAQUE), tmp, stride)
        }
        b.notifyPixelsChanged()
        val img = images[i] ?: b.asComposeImageBitmap().also { images[i] = it }
        width = w; height = h
        latest = img
        version.longValue++
    }

    @Synchronized
    fun clear() { latest = null; width = 0; height = 0; version.longValue++ }
}

/** The C runtime's memcpy (msvcrt on Windows, libc elsewhere). */
object Copy {
    private val fn: com.sun.jna.Function? = runCatching {
        com.sun.jna.NativeLibrary.getInstance(if (System.getProperty("os.name").startsWith("Windows")) "msvcrt" else "c").getFunction("memcpy")
    }.getOrNull()
    fun memcpy(dst: com.sun.jna.Pointer, src: com.sun.jna.Pointer, n: Long) {
        val f = fn
        if (f != null) f.invoke(com.sun.jna.Pointer::class.java, arrayOf(dst, src, com.sun.jna.NativeLong(n)))
        else dst.write(0, src.getByteArray(0, n.toInt()), 0, n.toInt())
    }
}
