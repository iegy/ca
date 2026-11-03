package net.iegy.cassette.ui.common

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Piano-key transport button. At rest the key stands proud of the panel (its side is visible);
 * pressing sinks it flush into its well, and a latched key (PLAY while playing) stays down and lit.
 */
@Composable
fun MechKey(
    label: String,
    icon: ImageVector,
    skin: DeckSkin,
    modifier: Modifier = Modifier,
    latched: Boolean = false,
    width: Dp = 64.dp,
    height: Dp = 40.dp,
    onLongPress: (() -> Unit)? = null,
    onRelease: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    var pressed by remember { mutableStateOf(false) }
    val haptic = LocalHapticFeedback.current
    val travel = 8.dp
    val down = pressed || latched
    val depth by animateDpAsState(
        when { pressed -> travel; latched -> travel - 1.dp; else -> 0.dp },
        spring(dampingRatio = if (down) 0.9f else 0.45f, stiffness = if (down) 3000f else 900f), label = "key",
    )
    val face = if (latched) skin.accent else skin.key
    val side = face.darken(0.35f)
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, color = skin.keyText.copy(alpha = 0.75f), fontSize = 9.sp, fontFamily = RetroFonts.brand, letterSpacing = 1.sp, maxLines = 1)
        Box(
            Modifier
                .width(width).height(height + travel)
                .pointerInput(onLongPress) {
                    detectTapGestures(
                        onPress = {
                            pressed = true
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            Clicker.click()
                            tryAwaitRelease()
                            pressed = false
                            onRelease?.invoke()
                        },
                        onLongPress = onLongPress?.let { lp -> { lp() } },
                        onTap = { onClick() },
                    )
                }
        ) {
            // The slot in the panel.
            Box(Modifier.fillMaxWidth().height(height + travel).clip(RoundedCornerShape(8.dp)).background(Color.Black.copy(alpha = 0.55f)))
            // The key's visible side (shrinks as it goes down).
            Box(
                Modifier.fillMaxWidth().height(height + travel - depth).offset(y = depth)
                    .clip(RoundedCornerShape(7.dp)).background(side)
            )
            // Key top.
            Box(
                Modifier.fillMaxWidth().height(height).offset(y = depth)
                    .clip(RoundedCornerShape(7.dp))
                    .background(Brush.verticalGradient(listOf(face.lighten(if (down) 0f else 0.12f), face, face.darken(if (down) 0.18f else 0.08f))))
                    .border(1.dp, Color.Black.copy(alpha = if (down) 0.4f else 0.2f), RoundedCornerShape(7.dp)),
                contentAlignment = Alignment.Center,
            ) {
                // Inner shadow at the top edge when the key is sunk.
                if (down) Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.28f), 0.3f to Color.Transparent)))
                Icon(icon, label, tint = if (latched) Color(0xFF2A1A05) else skin.keyText.copy(alpha = if (pressed) 0.7f else 1f), modifier = Modifier.size(22.dp))
            }
            if (latched) Box(Modifier.align(Alignment.TopEnd).offset(x = (-6).dp, y = depth + 5.dp).size(6.dp).clip(CircleShape).background(Color(0xFFFFE9A8)))
        }
    }
}

/** Mechanical wheel counter showing mm:ss (or h:mm:ss). */
@Composable
fun TapeCounter(ms: Long, modifier: Modifier = Modifier, ink: Color = Color.White) {
    val t = (ms / 1000).coerceAtLeast(0)
    val digits = if (t >= 3600) String.format(java.util.Locale.US, "%d%02d%02d", t / 3600, (t % 3600) / 60, t % 60)
    else String.format(java.util.Locale.US, "%02d%02d", t / 60, t % 60)
    Row(
        modifier.clip(RoundedCornerShape(6.dp)).background(Color(0xFF111114))
            .border(2.dp, Color(0xFF3A3A40), RoundedCornerShape(6.dp)).padding(horizontal = 6.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        digits.forEachIndexed { i, c ->
            if ((digits.length == 4 && i == 2) || (digits.length == 5 && (i == 1 || i == 3))) {
                Text(":", color = ink.copy(alpha = 0.7f), fontSize = 18.sp, fontFamily = RetroFonts.vcr)
            }
            Box(
                Modifier.padding(horizontal = 1.dp).width(16.dp).height(26.dp).clip(RoundedCornerShape(2.dp))
                    .background(Brush.verticalGradient(listOf(Color(0xFF2A2A2E), Color(0xFF050506), Color(0xFF2A2A2E)))),
                contentAlignment = Alignment.Center,
            ) { Text(c.toString(), color = ink, fontSize = 20.sp, fontFamily = RetroFonts.vcr, textAlign = TextAlign.Center) }
        }
    }
}

@Composable
fun Led(on: Boolean, color: Color = Color(0xFFFF8A3D), size: Dp = 12.dp) {
    val a by animateFloatAsState(if (on) 1f else 0.18f, label = "led")
    Canvas(Modifier.size(size)) {
        drawCircle(Color.Black.copy(alpha = 0.5f), radius = this.size.minDimension / 2)
        drawCircle(
            Brush.radialGradient(listOf(Color.White.copy(alpha = a), color.copy(alpha = a), color.copy(alpha = a * 0.4f))),
            radius = this.size.minDimension / 2 - 1.5f,
        )
        if (on) drawCircle(color.copy(alpha = 0.25f), radius = this.size.minDimension)
    }
}

/** Analogue VU meter with a damped needle. */
@Composable
fun VuMeter(level: Float, label: String, modifier: Modifier = Modifier, face: Color = Color(0xFFF3E3B5)) {
    val needle by animateFloatAsState(level.coerceIn(0f, 1.1f), spring(dampingRatio = 0.55f, stiffness = 260f), label = "vu")
    Box(modifier) {
    Canvas(Modifier.fillMaxSize().clip(RoundedCornerShape(6.dp)).background(Color(0xFF16161A)).padding(3.dp)) {
        val w = size.width; val h = size.height
        drawRoundRect(Brush.verticalGradient(listOf(face, face.copy(red = face.red * 0.92f, green = face.green * 0.88f))), cornerRadius = androidx.compose.ui.geometry.CornerRadius(8f))
        val pivot = Offset(w / 2, h * 1.18f)
        val r = h * 0.98f
        // Scale arc: green zone then red zone.
        val start = -140f; val sweep = 100f
        drawArc(Color(0xFF2B2B2B), start, sweep * 0.72f, false, Offset(pivot.x - r * 0.86f, pivot.y - r * 0.86f), Size(r * 1.72f, r * 1.72f), style = Stroke(2.2f))
        drawArc(Color(0xFFD7262E), start + sweep * 0.72f, sweep * 0.28f, false, Offset(pivot.x - r * 0.86f, pivot.y - r * 0.86f), Size(r * 1.72f, r * 1.72f), style = Stroke(5f))
        for (i in 0..10) {
            val ang = Math.toRadians((start + sweep * i / 10f).toDouble())
            val o = Offset(pivot.x + (r * 0.86f * cos(ang)).toFloat(), pivot.y + (r * 0.86f * sin(ang)).toFloat())
            val inner = Offset(pivot.x + (r * 0.78f * cos(ang)).toFloat(), pivot.y + (r * 0.78f * sin(ang)).toFloat())
            drawLine(if (i >= 8) Color(0xFFD7262E) else Color(0xFF2B2B2B), inner, o, 1.6f)
        }
        val a = Math.toRadians((start + sweep * needle.coerceIn(0f, 1.05f)).toDouble())
        val tip = Offset(pivot.x + (r * 0.95f * cos(a)).toFloat(), pivot.y + (r * 0.95f * sin(a)).toFloat())
        drawLine(Color(0xFF151515), pivot, tip, 2.4f, cap = StrokeCap.Round)
        drawRect(Color(0xFF1A1A1A), Offset(0f, h * 0.84f), Size(w, h * 0.16f))
    }
    Text(label, color = Color(0xFFDDDDDD), fontSize = 9.sp, fontFamily = RetroFonts.brand, modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 1.dp))
    }
}

/** Vertical fader with a ribbed thumb. */
@Composable
fun Fader(value: Float, onChange: (Float) -> Unit, skin: DeckSkin, modifier: Modifier = Modifier) {
    Box(
        modifier.clip(RoundedCornerShape(10.dp)).background(Color(0xFF26262B))
            .pointerInput(Unit) {
                detectVerticalDragGestures { change, _ ->
                    onChange((1f - change.position.y / size.height).coerceIn(0f, 1f))
                }
            }
            .pointerInput(Unit) { detectTapGestures { onChange((1f - it.y / size.height).coerceIn(0f, 1f)) } },
    ) {
        Canvas(Modifier.fillMaxSize().padding(vertical = 10.dp)) {
            val cx = size.width / 2
            drawLine(Color.Black, Offset(cx, 0f), Offset(cx, size.height), 6f, StrokeCap.Round)
            for (i in 0..10) {
                val y = size.height * i / 10f
                drawLine(Color.White.copy(alpha = 0.35f), Offset(cx + 10f, y), Offset(cx + (if (i % 5 == 0) 22f else 16f), y), 1.5f)
            }
            val y = size.height * (1f - value)
            drawRoundRect(Color(0xFF0E0E10), Offset(cx - 18f, y - 22f), Size(36f, 44f), androidx.compose.ui.geometry.CornerRadius(6f))
            for (k in -2..2) drawLine(Color(0xFF6A6A72), Offset(cx - 13f, y + k * 7f), Offset(cx + 13f, y + k * 7f), 2f)
            drawLine(skin.accent, Offset(cx - 13f, y), Offset(cx + 13f, y), 3f)
        }
    }
}

@Composable
fun RoundKey(color: Color, label: String, modifier: Modifier = Modifier, size: Dp = 40.dp, onClick: () -> Unit) {
    var pressed by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (pressed) 0.9f else 1f, label = "round")
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Canvas(
            Modifier.size(size).pointerInput(Unit) {
                detectTapGestures(onPress = { pressed = true; Clicker.click(); tryAwaitRelease(); pressed = false }, onTap = { onClick() })
            }
        ) {
            val r = this.size.minDimension / 2 * scale
            drawCircle(Color.Black.copy(alpha = 0.45f), r + 3f, center.copy(y = center.y + 3f))
            drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.9f), color, color.copy(red = color.red * 0.7f, green = color.green * 0.7f)), center = Offset(center.x - r / 3, center.y - r / 3), radius = r * 1.4f), r)
            drawCircle(Color.Black.copy(alpha = 0.25f), r, style = Stroke(2f))
        }
        Text(label, fontSize = 9.sp, fontFamily = RetroFonts.brand, color = Color.Black.copy(alpha = 0.6f), letterSpacing = 1.sp)
    }
}

/** Decorative Phillips screw. */
@Composable
fun Screw(modifier: Modifier = Modifier, size: Dp = 10.dp, angle: Float = 30f) {
    Canvas(modifier.size(size)) {
        val r = this.size.minDimension / 2
        drawCircle(Brush.radialGradient(listOf(Color(0xFFE8E8EC), Color(0xFF8C8C94))), r)
        drawCircle(Color.Black.copy(alpha = 0.35f), r, style = Stroke(1f))
        rotate(angle) {
            drawLine(Color(0xFF55555C), Offset(center.x - r * 0.6f, center.y), Offset(center.x + r * 0.6f, center.y), 1.8f)
            drawLine(Color(0xFF55555C), Offset(center.x, center.y - r * 0.6f), Offset(center.x, center.y + r * 0.6f), 1.8f)
        }
    }
}

/** LCD style scrolling text strip. */
@Composable
fun LcdStrip(text: String, color: Color, modifier: Modifier = Modifier) {
    Box(
        modifier.clip(RoundedCornerShape(4.dp)).background(Color(0xFF0B0F0A))
            .border(1.dp, Color(0xFF2E3A2B), RoundedCornerShape(4.dp)).padding(horizontal = 8.dp, vertical = 2.dp),
    ) {
        Text(
            text, color = color, fontFamily = RetroFonts.vcr, fontSize = 18.sp, maxLines = 1,
            modifier = Modifier.fillMaxWidth().then(Modifier.basicMarqueeSafe()),
        )
    }
}

fun Modifier.basicMarqueeSafe(): Modifier = this.basicMarquee(iterations = Int.MAX_VALUE)

@Suppress("unused")
private fun polar(c: Offset, r: Float, deg: Float) = Offset(c.x + r * cos(deg * PI / 180).toFloat(), c.y + r * sin(deg * PI / 180).toFloat())

@Composable
fun Spacer6() = androidx.compose.foundation.layout.Spacer(Modifier.height(6.dp))

@Composable
fun KeyRow(content: @Composable () -> Unit) = Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) { content() }

/**
 * Vertical scrolling with a visible scroll bar, for sheets that don't fit (e.g. phone in landscape).
 * The bar is drawn in viewport coordinates, so it is applied before verticalScroll.
 */
fun Modifier.scrollWithBar(state: androidx.compose.foundation.ScrollState, color: Color): Modifier = this
    .drawWithContent {
        drawContent()
        if (state.maxValue in 1 until Int.MAX_VALUE) {
            val vh = size.height
            val total = vh + state.maxValue
            val th = (vh * vh / total).coerceAtLeast(36f)
            val ty = state.value.toFloat() / state.maxValue * (vh - th)
            drawRoundRect(color.copy(alpha = 0.18f), Offset(size.width - 10f, 0f), Size(6f, vh), androidx.compose.ui.geometry.CornerRadius(3f))
            drawRoundRect(color, Offset(size.width - 10f, ty), Size(6f, th), androidx.compose.ui.geometry.CornerRadius(3f))
        }
    }
    .verticalScroll(state)

/**
 * Rotary volume knob: drag around it (270° travel). Each volume step clicks like a detented pot.
 * [steps] is the number of discrete positions (the system volume steps).
 */
@Composable
fun VolumeKnob(value: Float, steps: Int, onChange: (Float) -> Unit, skin: DeckSkin, modifier: Modifier = Modifier) {
    val haptic = LocalHapticFeedback.current
    var v by remember { mutableStateOf(value) }
    if (kotlin.math.abs(v - value) > 1f / steps && !dragging.value) v = value
    var lastStep by remember { mutableStateOf((value * steps).toInt()) }
    Canvas(
        modifier.pointerInput(steps) {
            detectDragGestures(
                onDragStart = { dragging.value = true },
                onDragEnd = { dragging.value = false },
                onDragCancel = { dragging.value = false },
            ) { change, _ ->
                change.consume()
                val c = Offset(size.width / 2f, size.height / 2f)
                val prev = change.previousPosition - c
                val now = change.position - c
                var d = Math.toDegrees(kotlin.math.atan2(now.y.toDouble(), now.x.toDouble()) - kotlin.math.atan2(prev.y.toDouble(), prev.x.toDouble())).toFloat()
                if (d > 180) d -= 360f; if (d < -180) d += 360f
                v = (v + d / 270f).coerceIn(0f, 1f)
                val step = kotlin.math.round(v * steps).toInt()
                if (step != lastStep) {
                    lastStep = step
                    Clicker.tick()
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onChange(step / steps.toFloat())
                }
            }
        }
    ) {
        val r = size.minDimension / 2f
        val ctr = center
        // Scale marks.
        for (i in 0..10) {
            val a = Math.toRadians((135 + 27.0 * i))
            val o = Offset(ctr.x + (r * 0.98f * cos(a)).toFloat(), ctr.y + (r * 0.98f * sin(a)).toFloat())
            val inr = Offset(ctr.x + (r * 0.84f * cos(a)).toFloat(), ctr.y + (r * 0.84f * sin(a)).toFloat())
            drawLine(if (i <= (v * 10).toInt()) skin.accent else Color.Black.copy(alpha = 0.45f), inr, o, if (i % 5 == 0) 3f else 2f)
        }
        val kr = r * 0.74f
        drawCircle(Color.Black.copy(alpha = 0.45f), kr + 3f, ctr.copy(y = ctr.y + 4f))
        drawCircle(Brush.radialGradient(listOf(Color(0xFFF2F2F5), Color(0xFFB8BBC2), Color(0xFF6E727A)), Offset(ctr.x - kr * 0.35f, ctr.y - kr * 0.35f), kr * 1.6f), kr, ctr)
        // Knurled edge.
        val ang = 135f + v * 270f
        rotate(ang, ctr) {
            for (k in 0 until 36) {
                val a = Math.toRadians(k * 10.0)
                drawLine(Color.Black.copy(alpha = 0.18f),
                    Offset(ctr.x + (kr * 0.86f * cos(a)).toFloat(), ctr.y + (kr * 0.86f * sin(a)).toFloat()),
                    Offset(ctr.x + (kr * cos(a)).toFloat(), ctr.y + (kr * sin(a)).toFloat()), 1.5f)
            }
            drawCircle(Color(0xFFDADDE2), kr * 0.62f, ctr)
            drawLine(skin.accent, Offset(ctr.x + kr * 0.15f, ctr.y), Offset(ctr.x + kr * 0.8f, ctr.y), 5f, StrokeCap.Round)
        }
    }
}

private val dragging = mutableStateOf(false)

/**
 * Walkman-style vertical thumb-wheel in a slot: drag up/down, the ribs roll with the volume,
 * dots on the side grow towards "loud" and an arrow marks the level. Clicks on every step.
 */
@Composable
fun VolumeWheel(value: Float, steps: Int, onChange: (Float) -> Unit, skin: DeckSkin, modifier: Modifier = Modifier) {
    val haptic = LocalHapticFeedback.current
    var v by remember { mutableStateOf(value) }
    var held by remember { mutableStateOf(false) }
    if (!held && kotlin.math.abs(v - value) > 0.5f / steps) v = value
    var lastStep by remember { mutableStateOf(kotlin.math.round(value * steps).toInt()) }
    Canvas(
        modifier.pointerInput(steps) {
            detectVerticalDragGestures(
                onDragStart = { held = true },
                onDragEnd = { held = false },
                onDragCancel = { held = false },
            ) { change, dy ->
                change.consume()
                v = (v - dy / (size.height * 1.4f)).coerceIn(0f, 1f)
                val st = kotlin.math.round(v * steps).toInt()
                if (st != lastStep) {
                    lastStep = st
                    Clicker.tick()
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onChange(st / steps.toFloat())
                }
            }
        }
    ) {
        val w = size.width; val h = size.height
        val slotW = w * 0.48f
        val slotX = w - slotW - w * 0.06f
        // Level dots (small = quiet at the bottom, big = loud at the top) and the arrow.
        for (i in 0..4) {
            val y = h * (0.15f + i * 0.17f)
            val r = w * (0.075f - i * 0.012f)
            drawCircle(skin.keyText.copy(alpha = 0.55f), r, Offset(slotX - w * 0.2f, y))
        }
        val ay = h * (0.83f - v * 0.68f)
        val path = androidx.compose.ui.graphics.Path().apply {
            moveTo(slotX - w * 0.05f, ay); lineTo(slotX - w * 0.2f, ay - w * 0.08f); lineTo(slotX - w * 0.2f, ay + w * 0.08f); close()
        }
        drawPath(path, skin.keyText.copy(alpha = 0.85f))
        // The slot.
        drawRoundRect(Color(0xFF151518), Offset(slotX, 0f), Size(slotW, h), androidx.compose.ui.geometry.CornerRadius(slotW * 0.3f))
        drawRoundRect(Color.Black.copy(alpha = 0.6f), Offset(slotX, 0f), Size(slotW, h), androidx.compose.ui.geometry.CornerRadius(slotW * 0.3f), style = Stroke(3f))
        // The wheel: a cylinder seen edge-on, its ribs rolling with the value.
        val inset = slotW * 0.14f
        val cx = slotX + inset; val cw = slotW - inset * 2
        val cy = h / 2f; val rr = h / 2f - inset
        drawRoundRect(
            Brush.horizontalGradient(listOf(Color(0xFF2B2B30), Color(0xFF5A5A62), Color(0xFF2B2B30)), startX = cx, endX = cx + cw),
            Offset(cx, inset), Size(cw, h - inset * 2), androidx.compose.ui.geometry.CornerRadius(cw * 0.3f),
        )
        val phase = v * 720f
        var a = -90f + (phase % 12f)
        while (a < 90f) {
            val rad = Math.toRadians(a.toDouble())
            val y = cy + (rr * sin(rad)).toFloat()
            val shade = cos(rad).toFloat()
            drawLine(Color(0xFFDADDE2).copy(alpha = 0.15f + 0.6f * shade), Offset(cx + cw * 0.1f, y), Offset(cx + cw * 0.9f, y), 2f + 2f * shade)
            a += 12f
        }
        // Curvature: dark at the top and bottom of the visible arc.
        drawRoundRect(
            Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.7f), Color.Transparent, Color.Transparent, Color.Black.copy(alpha = 0.7f)), startY = inset, endY = h - inset),
            Offset(cx, inset), Size(cw, h - inset * 2), androidx.compose.ui.geometry.CornerRadius(cw * 0.3f),
        )
    }
}
