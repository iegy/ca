package net.iegy.cassette.video

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.viewinterop.DesktopView

/** The video surface: draws the engine's newest frame with the chosen scale, rotation and colour matrix. */
class VideoHost(private val act: VideoPlayerActivity) : DesktopView {
    @Composable
    override fun Content(modifier: Modifier) {
        val e = act.engine
        Canvas(modifier) {
            drawRect(Color.Black)
            val sink = e?.frames ?: return@Canvas
            sink.version.longValue // invalidate on every frame
            val img = sink.latest ?: return@Canvas
            val rot = act.rotation
            val iw0 = img.width.toFloat(); val ih0 = img.height.toFloat()
            // Display aspect: the frame's own, or the forced one.
            val forced = when (act.scale) { ScaleMode.R16_9 -> 16f / 9f; ScaleMode.R4_3 -> 4f / 3f; ScaleMode.R21_9 -> 2.21f; else -> 0f }
            var aw = if (forced > 0) ih0 * forced else iw0
            var ah = ih0
            if (rot % 180 != 0) { val t = aw; aw = ah; ah = t }
            val W = size.width; val H = size.height
            val (dw, dh) = when (act.scale) {
                ScaleMode.STRETCH -> W to H
                ScaleMode.CROP -> { val s = maxOf(W / aw, H / ah); aw * s to ah * s }
                ScaleMode.ORIGINAL -> aw to ah
                else -> { val s = minOf(W / aw, H / ah); aw * s to ah * s }
            }
            val filter = Picture.matrix()?.let { ColorFilter.colorMatrix(it) }
            rotate(rot.toFloat(), Offset(W / 2, H / 2)) {
                // Rotated by 90/270: draw with swapped width/height so it fills after the turn.
                val (w, h) = if (rot % 180 != 0) dh to dw else dw to dh
                drawImage(
                    img, srcOffset = IntOffset.Zero, srcSize = IntSize(img.width, img.height),
                    dstOffset = IntOffset(((W - w) / 2).toInt(), ((H - h) / 2).toInt()), dstSize = IntSize(w.toInt(), h.toInt()),
                    colorFilter = filter, filterQuality = FilterQuality.Medium,
                )
            }
            // Brightness gesture / wheel: a black veil, like dimming a CRT.
            if (act.dim > 0f) drawRect(Color.Black.copy(alpha = act.dim), size = Size(W, H))
        }
    }
}
