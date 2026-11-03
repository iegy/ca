package net.iegy.cassette.ui.common

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.sp

private val Olive = Color(0xFF7C8A3E)
private val OliveDark = Color(0xFF55611F)
private val Antenna = Color(0xFFF08A24)

/** Mo — the iegy robot (clay style: monitor head showing </>, olive body, orange antenna, tank treads) holding a cassette. */
@Composable
fun MoRobot(modifier: Modifier, bob: Boolean = true) {
    val measurer = rememberTextMeasurer()
    val t = rememberInfiniteTransition(label = "mo")
    val y by t.animateFloat(0f, if (bob) 1f else 0f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "bob")
    val blink by t.animateFloat(0f, 1f, infiniteRepeatable(tween(2600)), label = "blink")
    Canvas(modifier) {
        val w = size.width; val h = size.height
        val dy = -y * h * 0.02f
        // Treads.
        drawRoundRect(Color(0xFF2B2B2F), Offset(w * 0.2f, h * 0.82f), Size(w * 0.6f, h * 0.15f), CornerRadius(h * 0.075f))
        for (i in 0..4) drawCircle(Color(0xFF55555C), h * 0.045f, Offset(w * (0.28f + i * 0.11f), h * 0.895f))
        for (i in 0..11) drawLine(Color(0xFF1A1A1D), Offset(w * (0.22f + i * 0.05f), h * 0.82f), Offset(w * (0.22f + i * 0.05f), h * 0.84f), 3f)
        withTransform({ translate(0f, dy) }) {
            // Body.
            drawRoundRect(Brush.verticalGradient(listOf(Olive.lighten(0.15f), Olive, OliveDark)), Offset(w * 0.27f, h * 0.5f), Size(w * 0.46f, h * 0.33f), CornerRadius(w * 0.08f))
            drawCircle(Color.White.copy(alpha = 0.18f), w * 0.05f, Offset(w * 0.35f, h * 0.56f))
            // Neck.
            drawRect(OliveDark, Offset(w * 0.45f, h * 0.45f), Size(w * 0.1f, h * 0.06f))
            // Monitor head.
            drawRoundRect(Brush.verticalGradient(listOf(Olive.lighten(0.2f), Olive, OliveDark)), Offset(w * 0.2f, h * 0.14f), Size(w * 0.6f, h * 0.33f), CornerRadius(w * 0.07f))
            drawRoundRect(Color(0xFF15201A), Offset(w * 0.26f, h * 0.19f), Size(w * 0.48f, h * 0.23f), CornerRadius(w * 0.035f))
            val eyes = if (blink > 0.95f) "-_-" else "</>"
            val tl = measurer.measure(eyes, TextStyle(color = Color(0xFF9CFF7A), fontSize = (h * 0.11f / density).sp, fontFamily = RetroFonts.vcr))
            drawText(tl, topLeft = Offset(w * 0.5f - tl.size.width / 2, h * 0.305f - tl.size.height / 2))
            drawRect(Color.White.copy(alpha = 0.06f), Offset(w * 0.26f, h * 0.19f), Size(w * 0.48f, h * 0.07f))
            // Antenna.
            drawLine(Color(0xFF3A3A3F), Offset(w * 0.5f, h * 0.14f), Offset(w * 0.5f, h * 0.06f), w * 0.02f)
            drawCircle(Brush.radialGradient(listOf(Color.White, Antenna), Offset(w * 0.49f, h * 0.045f), w * 0.06f), w * 0.045f, Offset(w * 0.5f, h * 0.05f))
            // Arms holding a cassette.
            drawLine(OliveDark, Offset(w * 0.28f, h * 0.6f), Offset(w * 0.33f, h * 0.7f), w * 0.05f)
            drawLine(OliveDark, Offset(w * 0.72f, h * 0.6f), Offset(w * 0.67f, h * 0.7f), w * 0.05f)
            val cx = w * 0.3f; val cy = h * 0.62f; val cw = w * 0.4f; val ch = cw * 0.63f
            drawRoundRect(Color(0xFFF1EEE8), Offset(cx, cy), Size(cw, ch), CornerRadius(cw * 0.05f))
            drawRoundRect(Color(0xFFC8323B), Offset(cx + cw * 0.07f, cy + ch * 0.1f), Size(cw * 0.86f, ch * 0.5f), CornerRadius(cw * 0.02f))
            drawRoundRect(Color(0xFF2A2420), Offset(cx + cw * 0.22f, cy + ch * 0.27f), Size(cw * 0.56f, ch * 0.2f), CornerRadius(ch * 0.1f))
            drawCircle(Color.White, ch * 0.08f, Offset(cx + cw * 0.33f, cy + ch * 0.37f))
            drawCircle(Color.White, ch * 0.08f, Offset(cx + cw * 0.67f, cy + ch * 0.37f))
            drawRoundRect(Color.Black.copy(alpha = 0.2f), Offset(cx, cy), Size(cw, ch), CornerRadius(cw * 0.05f), style = Stroke(2f))
        }
    }
}
