package net.iegy.cassette.ui.common

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Spacer
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextLayoutResult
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

/** Physical cassette designs the user can pick (or mix automatically per album). */
enum class TapeStyle(val label: String) {
    CLASSIC("Classic"), CLEAR("Crystal"), CHROME("Chrome CrO2"), METAL("Metal"), RETRO70("70s Stripes"), NEON("Neon 80s"), MIXTAPE("Mixtape");

    companion object {
        /** Style for a given album when the user chose "mix" (0); otherwise the fixed style. */
        fun pick(pref: Int, seed: Int): TapeStyle =
            if (pref <= 0) entries[((seed % entries.size) + entries.size) % entries.size] else entries[(pref - 1).coerceIn(0, entries.size - 1)]
    }
}

/**
 * A cassette drawn on canvas. Tape moves from the left (supply) reel to the right
 * (take-up) reel with [progress]; at constant tape speed the fuller reel turns slower, as on a real deck.
 * [speed] is 1 for play, ~±10 for FF/REW, 0 when stopped (no frames are drawn then).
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
    style: TapeStyle = TapeStyle.CLASSIC,
) {
    val measurer = rememberTextMeasurer()
    var leftAngle by remember { mutableFloatStateOf(0f) }
    var rightAngle by remember { mutableFloatStateOf(0f) }
    val pr by rememberUpdatedState(progress)
    val sp by rememberUpdatedState(speed)
    val moving = speed != 0f
    LaunchedEffect(moving) {
        if (!moving) return@LaunchedEffect
        var last = 0L
        while (true) {
            withFrameNanos { now ->
                if (last != 0L) {
                    val dt = ((now - last) / 1e9f).coerceAtMost(0.05f)
                    val rl = reelRadiusFrac(1f - pr); val rr = reelRadiusFrac(pr)
                    val base = 150f * sp
                    leftAngle = (leftAngle + base * dt * (0.36f / rl)) % 360f
                    rightAngle = (rightAngle + base * dt * (0.36f / rr)) % 360f
                }
                last = now
            }
        }
    }
    Spacer(
        modifier.drawWithCache {
            // Text is measured once per size/title, not every frame.
            val w = size.width; val h = size.height
            val lw = w * 0.88f
            val look = looks(style, label, shell)
            val tl = measurer.measure(title, TextStyle(color = look.ink, fontSize = (h * 0.085f / density).sp, fontFamily = handFont(title)),
                maxLines = 1, overflow = TextOverflow.Ellipsis, constraints = Constraints(maxWidth = (lw * 0.8f).toInt().coerceAtLeast(1)))
            val sl = if (subtitle.isEmpty()) null else measurer.measure(subtitle,
                TextStyle(color = look.ink.copy(alpha = 0.75f), fontSize = (h * 0.055f / density).sp, fontFamily = handFont(subtitle)),
                maxLines = 1, overflow = TextOverflow.Ellipsis, constraints = Constraints(maxWidth = (lw * 0.8f).toInt().coerceAtLeast(1)))
            val sideL = measurer.measure(side, TextStyle(color = look.ink, fontSize = (h * 0.1f / density).sp, fontFamily = RetroFonts.brand))
            val brandL = look.brand?.let { measurer.measure(it, TextStyle(color = look.ink.copy(alpha = 0.85f), fontSize = (h * 0.06f / density).sp, fontFamily = RetroFonts.brand, letterSpacing = (h * 0.01f / density).sp)) }
            onDrawBehind { drawCassette(look, tl, sl, sideL, brandL, pr, leftAngle, rightAngle) }
        }
    )
}

/** Tape pack radius as a fraction of the maximum (area-proportional). */
private fun reelRadiusFrac(amount: Float): Float {
    val hub = 0.36f
    return sqrt(hub * hub + (1 - hub * hub) * amount.coerceIn(0f, 1f))
}

class TapeLook(
    val style: TapeStyle,
    val shell: Brush,
    val shellBase: Color,
    val label: Brush,
    val ink: Color,
    val window: Color,
    val hub: Color,
    val brand: String?,
)

private fun looks(style: TapeStyle, label: Color, shell: Color): TapeLook = when (style) {
    TapeStyle.CLASSIC -> TapeLook(style, Brush.verticalGradient(listOf(shell.lighten(0.08f), shell, shell.darken(0.12f))), shell,
        SolidColor(label), labelInk(label), Color(0xFF2A2420), Color(0xFFF7F5F0), null)
    TapeStyle.CLEAR -> TapeLook(style, Brush.verticalGradient(listOf(Color(0x66D8E4EC), Color(0x55A9BCC8), Color(0x6690A4B0))), Color(0xFF9FB4C0),
        SolidColor(label), labelInk(label), Color.Transparent, Color(0xFFFFFFFF), null)
    TapeStyle.CHROME -> TapeLook(style, Brush.verticalGradient(listOf(Color(0xFF3A3A40), Color(0xFF16161A), Color(0xFF0C0C0E))), Color(0xFF1A1A1E),
        Brush.horizontalGradient(listOf(Color(0xFF1C1C20), Color(0xFF2A2A30), Color(0xFF1C1C20))), Color(0xFFE8C46A), Color(0xFF0E0E10), Color(0xFFE8C46A), "CrO2 · HIGH BIAS")
    TapeStyle.METAL -> TapeLook(style, Brush.linearGradient(listOf(Color(0xFFE6E8EC), Color(0xFFA7ACB4), Color(0xFFDDE0E5), Color(0xFF9AA0A8))), Color(0xFFB9BEC6),
        Brush.verticalGradient(listOf(Color(0xFF111114), Color(0xFF2B2B33))), Color(0xFFF1F1F4), Color(0xFF050506), Color(0xFFD9DCE2), "METAL · TYPE IV")
    TapeStyle.RETRO70 -> TapeLook(style, Brush.verticalGradient(listOf(Color(0xFFF3E7CF), Color(0xFFE6D6B4))), Color(0xFFEADBBB),
        Brush.verticalGradient(0f to Color(0xFFF6EBD3), 0.55f to Color(0xFFF6EBD3), 0.55f to Color(0xFFE76F1E), 0.68f to Color(0xFFE76F1E),
            0.68f to Color(0xFFF2B630), 0.8f to Color(0xFFF2B630), 0.8f to Color(0xFF8C3B1E), 1f to Color(0xFF8C3B1E)),
        Color(0xFF4A2A14), Color(0xFF2A2420), Color(0xFFF7F0E0), null)
    TapeStyle.NEON -> TapeLook(style, Brush.verticalGradient(listOf(Color(0xFF26203A), Color(0xFF120E1E))), Color(0xFF1A1428),
        Brush.linearGradient(listOf(Color(0xFFFF4FA3), Color(0xFF8C52FF), Color(0xFF22D3EE))), Color.White, Color(0xFF0B0716), Color(0xFF22D3EE), "STEREO ✦ 80s")
    TapeStyle.MIXTAPE -> TapeLook(style, Brush.verticalGradient(listOf(Color(0xFFF6F2EA), Color(0xFFE2DCD0))), Color(0xFFEDE7DC),
        SolidColor(Color(0xFFD9BE8E)), Color(0xFF2B2118), Color(0xFF2A2420), Color(0xFFF7F5F0), "MIXTAPE")
}

private fun DrawScope.drawCassette(
    look: TapeLook, title: TextLayoutResult, subtitle: TextLayoutResult?, side: TextLayoutResult, brand: TextLayoutResult?,
    progress: Float, leftAngle: Float, rightAngle: Float,
) {
    val w = size.width; val h = size.height
    val cr = CornerRadius(w * 0.035f)
    val clear = look.style == TapeStyle.CLEAR
    // Shell.
    drawRoundRect(Color.Black.copy(alpha = 0.35f), Offset(0f, h * 0.015f), Size(w, h), cr)
    drawRoundRect(look.shell, size = Size(w, h * 0.985f), cornerRadius = cr)
    drawRoundRect(Color.Black.copy(alpha = 0.22f), size = Size(w, h * 0.985f), cornerRadius = cr, style = Stroke(2f))
    if (look.style == TapeStyle.METAL) for (i in 0..40) drawLine(Color.White.copy(alpha = 0.08f), Offset(0f, h * i / 40f), Offset(w, h * i / 40f), 1f)

    val c1y = h * 0.435f
    val c1 = Offset(w * 0.315f, c1y); val c2 = Offset(w * 0.685f, c1y)
    val rMax = w * 0.17f; val hubR = w * 0.052f
    val lr = rMax * reelRadiusFrac(1f - progress); val rr = rMax * reelRadiusFrac(progress)

    if (clear) {
        // Crystal shell: the whole tape pack, guide rollers and tape path are visible.
        drawCircle(Brush.radialGradient(listOf(Color(0xFF7A5238), Color(0xFF3B2618)), c1, lr), lr, c1)
        drawCircle(Brush.radialGradient(listOf(Color(0xFF7A5238), Color(0xFF3B2618)), c2, rr), rr, c2)
        drawLine(Color(0xFF3B2618), Offset(c1.x - lr * 0.7f, c1y + lr * 0.7f), Offset(w * 0.2f, h * 0.86f), 2.5f)
        drawLine(Color(0xFF3B2618), Offset(c2.x + rr * 0.7f, c1y + rr * 0.7f), Offset(w * 0.8f, h * 0.86f), 2.5f)
        drawLine(Color(0xFF3B2618), Offset(w * 0.2f, h * 0.86f), Offset(w * 0.8f, h * 0.86f), 2.5f)
        drawCircle(Color.White.copy(alpha = 0.7f), h * 0.025f, Offset(w * 0.2f, h * 0.86f))
        drawCircle(Color.White.copy(alpha = 0.7f), h * 0.025f, Offset(w * 0.8f, h * 0.86f))
        // Small label strip on top.
        drawRoundRect(look.label, Offset(w * 0.1f, h * 0.06f), Size(w * 0.8f, h * 0.17f), CornerRadius(w * 0.012f))
        drawText(title, topLeft = Offset(w * 0.14f, h * 0.075f))
        drawText(side, topLeft = Offset(w * 0.86f - side.size.width, h * 0.075f))
        drawRoundRect(Color.White.copy(alpha = 0.12f), Offset(w * 0.04f, h * 0.03f), Size(w * 0.92f, h * 0.12f), CornerRadius(w * 0.03f))
    } else {
        // Label.
        val lx = w * 0.06f; val ly = h * 0.07f; val lw = w * 0.88f; val lh = h * 0.6f
        drawRoundRect(look.label, Offset(lx, ly), Size(lw, lh), CornerRadius(w * 0.015f))
        when (look.style) {
            TapeStyle.CHROME -> {
                drawRect(Color(0xFFE8C46A), Offset(lx, ly + lh * 0.58f), Size(lw, lh * 0.03f))
                drawRect(Color(0xFFC8323B), Offset(lx, ly + lh * 0.63f), Size(lw, lh * 0.03f))
            }
            TapeStyle.METAL -> for (k in 0..2) drawRect(listOf(Color(0xFFD7262E), Color(0xFFF2A93B), Color(0xFF2EA3F2))[k], Offset(lx + lw * (0.55f + k * 0.12f), ly), Size(lw * 0.08f, lh))
            TapeStyle.MIXTAPE -> for (i in 0..3) drawLine(Color(0xFF8C6D45).copy(alpha = 0.5f), Offset(lx + lw * 0.05f, ly + lh * (0.2f + i * 0.13f)), Offset(lx + lw * 0.95f, ly + lh * (0.2f + i * 0.13f)), 1.2f)
            TapeStyle.NEON -> drawRect(Color.Black.copy(alpha = 0.25f), Offset(lx, ly + lh * 0.6f), Size(lw, lh * 0.05f))
            else -> {
                drawRect(look.ink.copy(alpha = 0.12f), Offset(lx, ly + lh * 0.62f), Size(lw, lh * 0.06f))
                for (i in 0..1) drawLine(look.ink.copy(alpha = 0.25f), Offset(lx + lw * 0.1f, ly + lh * (0.24f + i * 0.16f)), Offset(lx + lw * 0.95f, ly + lh * (0.24f + i * 0.16f)), 1f)
            }
        }
        drawText(title, topLeft = Offset(lx + lw * 0.12f, ly + lh * 0.07f))
        subtitle?.let { drawText(it, topLeft = Offset(lx + lw * 0.12f, ly + lh * 0.27f)) }
        drawText(side, topLeft = Offset(lx + lw * 0.025f, ly + lh * 0.48f))
        brand?.let { drawText(it, topLeft = Offset(lx + lw * 0.97f - it.size.width, ly + lh * 0.86f - it.size.height / 2)) }
        // Window band.
        val wx = w * 0.2f; val wy = h * 0.33f; val ww = w * 0.6f; val wh = h * 0.21f
        val windowPath = Path().apply { addRoundRect(RoundRect(wx, wy, wx + ww, wy + wh, CornerRadius(wh / 2))) }
        drawPath(windowPath, look.window)
        clipPath(windowPath) {
            drawCircle(Brush.radialGradient(listOf(Color(0xFF6B4A33), Color(0xFF3B2618)), c1, lr), lr, c1)
            drawCircle(Brush.radialGradient(listOf(Color(0xFF6B4A33), Color(0xFF3B2618)), c2, rr), rr, c2)
            drawLine(Color(0xFF3B2618), Offset(c1.x, wy + wh * 0.98f), Offset(c2.x, wy + wh * 0.98f), 3f)
            drawRect(Color.White.copy(alpha = 0.07f), Offset(wx, wy), Size(ww, wh * 0.35f))
        }
        drawPath(windowPath, Color.Black.copy(alpha = 0.4f), style = Stroke(2f))
    }
    // Reel hubs.
    for ((c, ang) in listOf(c1 to leftAngle, c2 to rightAngle)) {
        drawCircle(look.hub, hubR * 1.25f, c)
        drawCircle(Color.Black.copy(alpha = 0.3f), hubR * 1.25f, c, style = Stroke(1.5f))
        drawCircle(Color(0xFF2C2C30), hubR * 0.62f, c)
        rotate(ang, c) {
            for (k in 0 until 6) {
                val a = Math.toRadians(k * 60.0)
                val p1 = Offset(c.x + (hubR * 0.25f * cos(a)).toFloat(), c.y + (hubR * 0.25f * sin(a)).toFloat())
                val p2 = Offset(c.x + (hubR * 0.62f * cos(a)).toFloat(), c.y + (hubR * 0.62f * sin(a)).toFloat())
                drawLine(look.hub, p1, p2, hubR * 0.22f)
            }
        }
    }
    // Bottom head area.
    if (!clear) {
        val bp = Path().apply {
            moveTo(w * 0.18f, h * 0.985f); lineTo(w * 0.24f, h * 0.76f); lineTo(w * 0.76f, h * 0.76f); lineTo(w * 0.82f, h * 0.985f); close()
        }
        drawPath(bp, look.shellBase.darken(0.1f))
        drawPath(bp, Color.Black.copy(alpha = 0.2f), style = Stroke(1.5f))
    }
    listOf(0.31f, 0.44f, 0.56f, 0.69f).forEachIndexed { i, x ->
        val r = if (i == 0 || i == 3) h * 0.028f else h * 0.02f
        drawCircle(Color(0xFF26262A), r, Offset(w * x, h * 0.92f))
    }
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
