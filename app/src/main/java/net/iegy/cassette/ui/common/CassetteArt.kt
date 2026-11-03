package net.iegy.cassette.ui.common

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.sp
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * A compact cassette drawn on canvas. Tape moves from the left (supply) reel to the right
 * (take-up) reel with [progress]; at constant tape speed the fuller reel turns slower, as on a real deck.
 * [speed] is 1 for play, ~±10 for FF/REW, 0 when stopped.
 */
@Composable
fun CassetteTape(
    modifier: Modifier,
    shell: Color,
    label: Color,
    title: String,
    subtitle: String = "",
    progress: Float = 0f,
    speed: Float = 0f,
    side: String = "A",
    window: Color = Color(0xFF2A2420),
) {
    val measurer = rememberTextMeasurer()
    var leftAngle by remember { mutableFloatStateOf(0f) }
    var rightAngle by remember { mutableFloatStateOf(0f) }
    val sp by rememberUpdatedState(speed)
    val pr by rememberUpdatedState(progress)
    LaunchedEffect(Unit) {
        var last = 0L
        while (true) {
            withFrameNanos { now ->
                if (last != 0L && sp != 0f) {
                    val dt = (now - last) / 1e9f
                    val rl = reelRadiusFrac(1f - pr); val rr = reelRadiusFrac(pr)
                    val base = 150f * sp // deg/s at hub size
                    leftAngle = (leftAngle + base * dt * (0.36f / rl)) % 360f
                    rightAngle = (rightAngle + base * dt * (0.36f / rr)) % 360f
                }
                last = now
            }
        }
    }
    Canvas(modifier) {
        drawCassette(measurer, shell, label, title, subtitle, progress, leftAngle, rightAngle, side, window)
    }
}

/** Tape pack radius as a fraction of the maximum (area-proportional). */
private fun reelRadiusFrac(amount: Float): Float {
    val hub = 0.36f
    return sqrt(hub * hub + (1 - hub * hub) * amount.coerceIn(0f, 1f))
}

fun DrawScope.drawCassette(
    measurer: TextMeasurer, shell: Color, label: Color, title: String, subtitle: String,
    progress: Float, leftAngle: Float, rightAngle: Float, side: String, window: Color,
) {
    val w = size.width; val h = size.height
    val cr = CornerRadius(w * 0.035f)
    // Shell with soft bevel.
    drawRoundRect(Color.Black.copy(alpha = 0.35f), Offset(0f, h * 0.015f), Size(w, h), cr)
    drawRoundRect(Brush.verticalGradient(listOf(shell.lighten(0.08f), shell, shell.darken(0.12f))), size = Size(w, h * 0.985f), cornerRadius = cr)
    drawRoundRect(Color.Black.copy(alpha = 0.18f), size = Size(w, h * 0.985f), cornerRadius = cr, style = Stroke(2f))
    // Label.
    val lx = w * 0.06f; val ly = h * 0.07f; val lw = w * 0.88f; val lh = h * 0.6f
    drawRoundRect(label, Offset(lx, ly), Size(lw, lh), CornerRadius(w * 0.015f))
    val ink = labelInk(label)
    drawRect(ink.copy(alpha = 0.12f), Offset(lx, ly + lh * 0.62f), Size(lw, lh * 0.06f))
    for (i in 0..1) drawLine(ink.copy(alpha = 0.25f), Offset(lx + lw * 0.1f, ly + lh * (0.24f + i * 0.16f)), Offset(lx + lw * 0.95f, ly + lh * (0.24f + i * 0.16f)), 1f)
    // Title (handwritten).
    val tStyle = TextStyle(color = ink, fontSize = (h * 0.085f / density).sp, fontFamily = handFont(title))
    val tl = measurer.measure(title, tStyle, maxLines = 1, overflow = TextOverflow.Ellipsis, constraints = Constraints(maxWidth = (lw * 0.8f).toInt().coerceAtLeast(1)))
    drawText(tl, topLeft = Offset(lx + lw * 0.12f, ly + lh * 0.07f))
    if (subtitle.isNotEmpty()) {
        val sStyle = TextStyle(color = ink.copy(alpha = 0.7f), fontSize = (h * 0.055f / density).sp, fontFamily = handFont(subtitle))
        val sl = measurer.measure(subtitle, sStyle, maxLines = 1, overflow = TextOverflow.Ellipsis, constraints = Constraints(maxWidth = (lw * 0.8f).toInt().coerceAtLeast(1)))
        drawText(sl, topLeft = Offset(lx + lw * 0.12f, ly + lh * 0.27f))
    }
    val sideL = measurer.measure(side, TextStyle(color = ink, fontSize = (h * 0.1f / density).sp, fontFamily = RetroFonts.brand))
    drawText(sideL, topLeft = Offset(lx + lw * 0.025f, ly + lh * 0.48f))
    // Window band.
    val wx = w * 0.2f; val wy = h * 0.33f; val ww = w * 0.6f; val wh = h * 0.21f
    val wr = RoundRect(wx, wy, wx + ww, wy + wh, CornerRadius(wh / 2))
    val c1 = Offset(w * 0.315f, wy + wh / 2); val c2 = Offset(w * 0.685f, wy + wh / 2)
    val rMax = w * 0.17f; val hubR = w * 0.052f
    val windowPath = Path().apply { addRoundRect(wr) }
    drawPath(windowPath, window)
    clipPath(windowPath) {
        val lr = rMax * reelRadiusFrac(1f - progress); val rr = rMax * reelRadiusFrac(progress)
        drawCircle(Brush.radialGradient(listOf(Color(0xFF6B4A33), Color(0xFF3B2618)), c1, lr), lr, c1)
        drawCircle(Brush.radialGradient(listOf(Color(0xFF6B4A33), Color(0xFF3B2618)), c2, rr), rr, c2)
        // Tape path along the bottom.
        drawLine(Color(0xFF3B2618), Offset(c1.x, wy + wh * 0.98f), Offset(c2.x, wy + wh * 0.98f), 3f)
        // Glass reflection.
        drawRect(Color.White.copy(alpha = 0.07f), Offset(wx, wy), Size(ww, wh * 0.35f))
    }
    drawPath(windowPath, Color.Black.copy(alpha = 0.4f), style = Stroke(2f))
    // Reel hubs (visible through the label holes).
    for ((c, ang) in listOf(c1 to leftAngle, c2 to rightAngle)) {
        drawCircle(Color(0xFFF7F5F0), hubR * 1.25f, c)
        drawCircle(Color.Black.copy(alpha = 0.3f), hubR * 1.25f, c, style = Stroke(1.5f))
        drawCircle(Color(0xFF2C2C30), hubR * 0.62f, c)
        rotate(ang, c) {
            for (k in 0 until 6) {
                val a = Math.toRadians(k * 60.0)
                val p1 = Offset(c.x + (hubR * 0.25f * cos(a)).toFloat(), c.y + (hubR * 0.25f * sin(a)).toFloat())
                val p2 = Offset(c.x + (hubR * 0.62f * cos(a)).toFloat(), c.y + (hubR * 0.62f * sin(a)).toFloat())
                drawLine(Color(0xFFF7F5F0), p1, p2, hubR * 0.22f)
            }
        }
    }
    // Bottom head area.
    val bp = Path().apply {
        moveTo(w * 0.18f, h * 0.985f); lineTo(w * 0.24f, h * 0.76f); lineTo(w * 0.76f, h * 0.76f); lineTo(w * 0.82f, h * 0.985f); close()
    }
    drawPath(bp, shell.darken(0.1f))
    drawPath(bp, Color.Black.copy(alpha = 0.2f), style = Stroke(1.5f))
    listOf(0.31f, 0.44f, 0.56f, 0.69f).forEachIndexed { i, x ->
        val r = if (i == 0 || i == 3) h * 0.028f else h * 0.02f
        drawCircle(Color(0xFF26262A), r, Offset(w * x, h * 0.87f))
    }
    drawRect(Color(0xFF26262A), Offset(w * 0.47f, h * 0.84f), Size(w * 0.06f, h * 0.06f))
    // Screws.
    listOf(Offset(w * 0.035f, h * 0.05f), Offset(w * 0.965f, h * 0.05f), Offset(w * 0.035f, h * 0.93f), Offset(w * 0.965f, h * 0.93f), Offset(w * 0.5f, h * 0.71f))
        .forEach { p -> drawCircle(Color(0xFFB5B5BC), h * 0.022f, p); drawLine(Color(0xFF5A5A62), Offset(p.x - h * 0.012f, p.y), Offset(p.x + h * 0.012f, p.y), 1.5f) }
}

/** A VHS cassette as seen from the front, used for the video library. */
fun DrawScope.drawVhs(measurer: TextMeasurer, title: String, labelColor: Color, accent: Color) {
    val w = size.width; val h = size.height
    drawRoundRect(Color.Black.copy(alpha = 0.4f), Offset(0f, h * 0.02f), Size(w, h), CornerRadius(w * 0.02f))
    drawRoundRect(Brush.verticalGradient(listOf(Color(0xFF2A2A2E), Color(0xFF141416))), size = Size(w, h * 0.98f), cornerRadius = CornerRadius(w * 0.02f))
    // Label
    val lx = w * 0.06f; val ly = h * 0.08f; val lw = w * 0.88f; val lh = h * 0.34f
    drawRoundRect(labelColor, Offset(lx, ly), Size(lw, lh), CornerRadius(w * 0.01f))
    drawRect(accent, Offset(lx, ly), Size(lw * 0.08f, lh))
    val ink = labelInk(labelColor)
    val tl = measurer.measure(title, TextStyle(color = ink, fontSize = (h * 0.13f / density).sp, fontFamily = handFont(title)), maxLines = 1,
        overflow = TextOverflow.Ellipsis, constraints = Constraints(maxWidth = (lw * 0.85f).toInt().coerceAtLeast(1)))
    drawText(tl, topLeft = Offset(lx + lw * 0.12f, ly + (lh - tl.size.height) / 2))
    // Windows
    val wy = h * 0.52f; val wh = h * 0.3f
    drawRoundRect(Color(0xFF0A0A0B), Offset(w * 0.12f, wy), Size(w * 0.76f, wh), CornerRadius(wh * 0.2f))
    drawCircle(Color(0xFF3A3A3F), wh * 0.38f, Offset(w * 0.3f, wy + wh / 2))
    drawCircle(Color(0xFF3A3A3F), wh * 0.38f, Offset(w * 0.7f, wy + wh / 2))
    drawCircle(Color(0xFF8A8A92), wh * 0.14f, Offset(w * 0.3f, wy + wh / 2))
    drawCircle(Color(0xFF8A8A92), wh * 0.14f, Offset(w * 0.7f, wy + wh / 2))
}

fun Color.lighten(f: Float) = Color(red + (1 - red) * f, green + (1 - green) * f, blue + (1 - blue) * f, alpha)
fun Color.darken(f: Float) = Color(red * (1 - f), green * (1 - f), blue * (1 - f), alpha)
