package net.iegy.cassette.video

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.delay
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.layout
import kotlinx.coroutines.flow.conflate
import androidx.compose.foundation.layout.offset
import kotlinx.coroutines.launch
import net.iegy.cassette.R
import net.iegy.cassette.cast.CastButton
import net.iegy.cassette.core.Formats
import net.iegy.cassette.core.Prefs
import net.iegy.cassette.ui.common.Ltr
import net.iegy.cassette.ui.common.RetroFonts
import net.iegy.cassette.ui.common.VcrGreen
import net.iegy.cassette.ui.common.basicMarqueeSafe
import net.iegy.cassette.ui.common.scrollWithBar
import kotlin.math.abs

private val Amber = Color(0xFFF2A93B)
private val vcrStyle = TextStyle(fontFamily = RetroFonts.vcr, color = VcrGreen, shadow = Shadow(Color.Black, Offset(2f, 2f), 2f))

@OptIn(UnstableApi::class)
@Composable
fun VideoScreen(act: VideoPlayerActivity) {
    var controls by remember { mutableStateOf(true) }
    var locked by remember { mutableStateOf(false) }
    var lastTouch by remember { mutableStateOf(System.currentTimeMillis()) }
    var gestureText by remember { mutableStateOf<String?>(null) }
    var seekPreview by remember { mutableStateOf<Long?>(null) }
    var sheet by remember { mutableIntStateOf(0) } // 0 none, 1 audio, 2 subs, 3 more
    var crt by remember { mutableStateOf(Prefs.crtFilter) }
    var vcrState by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(lastTouch, controls, act.isPlaying) {
        if (controls && act.isPlaying) { delay(3500); controls = false }
    }
    LaunchedEffect(act.isPlaying, act.buffering) {
        vcrState = when { act.buffering -> "◌ LOADING"; act.isPlaying -> "PLAY ▶"; else -> "PAUSE ❚❚" }
        delay(2500); vcrState = null
    }
    LaunchedEffect(act.osdMessage) { if (act.osdMessage != null) { delay(1600); act.osdMessage = null } }
    LaunchedEffect(gestureText) { if (gestureText != null && seekPreview == null) { delay(900); gestureText = null } }
    LaunchedEffect(act.requestSheet) { if (act.requestSheet != 0) { sheet = act.requestSheet; act.requestSheet = 0 } }
    LaunchedEffect(act.resumedFrom) { if (act.resumedFrom > 0) { delay(6000); act.resumedFrom = 0 } }

    BackHandler(locked) { }

    Box(Modifier.fillMaxSize().background(Color.Black).then(
        // PC: moving the mouse shows the controls, like VLC.
        if (!net.iegy.cassette.ui.common.Platform.desktop) Modifier else Modifier.pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) {
                    val e = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                    if (e.type == androidx.compose.ui.input.pointer.PointerEventType.Move) { controls = true; lastTouch = System.currentTimeMillis() }
                }
            }
        }
    )) {
        AndroidView(factory = { act.host }, modifier = Modifier.fillMaxSize())
        if (crt && !act.inPip) CrtOverlay()

        if (!act.inPip) {
            // Gesture surface: tap / double tap / swipe seek / brightness / volume / pinch zoom.
            Box(
                Modifier.fillMaxSize()
                    .pointerInput(locked) {
                        detectTapGestures(
                            onTap = { controls = !controls; lastTouch = System.currentTimeMillis() },
                            onDoubleTap = { p ->
                                if (locked) return@detectTapGestures
                                val step = Prefs.seekStep * 1000L
                                when {
                                    p.x < size.width * 0.35f -> { act.seekBy(-step); gestureText = "◀◀ ${Prefs.seekStep}s" }
                                    p.x > size.width * 0.65f -> { act.seekBy(step); gestureText = "${Prefs.seekStep}s ▶▶" }
                                    else -> if (net.iegy.cassette.ui.common.Platform.desktop) act.toggleFullscreen() else act.togglePlay()
                                }
                            },
                        )
                    }
                    .pointerInput(locked) {
                        if (locked) return@pointerInput
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            var mode = 0
                            val startPos = act.position
                            val startBright = act.brightness()
                            val startVol = act.volume()
                            var pinchStart = 0f
                            var zoom = 1f
                            while (true) {
                                val ev = awaitPointerEvent()
                                val pressed = ev.changes.filter { it.pressed }
                                if (pressed.isEmpty()) break
                                if (pressed.size >= 2) {
                                    mode = 4
                                    val d = (pressed[0].position - pressed[1].position).getDistance()
                                    if (pinchStart == 0f) pinchStart = d
                                    zoom = d / pinchStart
                                    gestureText = if (zoom > 1f) "⤢ ZOOM" else "⤡ FIT"
                                    pressed.forEach { it.consume() }
                                    continue
                                }
                                if (mode == 4) continue
                                val c = pressed[0]
                                val dx = c.position.x - down.position.x
                                val dy = c.position.y - down.position.y
                                if (mode == 0 && (abs(dx) > viewConfiguration.touchSlop * 1.5f || abs(dy) > viewConfiguration.touchSlop * 1.5f)) {
                                    mode = if (abs(dx) > abs(dy)) 1 else if (down.position.x < size.width / 2) 2 else 3
                                }
                                when (mode) {
                                    1 -> {
                                        val span = minOf(act.duration.takeIf { it > 0 } ?: 120_000L, 180_000L)
                                        val target = (startPos + (dx / size.width * span).toLong()).coerceIn(0, maxOf(act.duration, 0))
                                        seekPreview = target
                                        val delta = (target - startPos) / 1000
                                        gestureText = "${if (delta >= 0) "+" else ""}${delta}s  ${Formats.time(target)}"
                                    }
                                    2 -> {
                                        val v = (startBright - dy / size.height * 1.4f).coerceIn(0.01f, 1f)
                                        act.setBrightness(v); gestureText = "☀ ${(v * 100).toInt()}%"
                                    }
                                    3 -> {
                                        val v = (startVol - dy / size.height * 1.4f).coerceIn(0f, 1f)
                                        act.setVolume(v); gestureText = "🔊 ${(v * 100).toInt()}%"
                                    }
                                }
                                if (mode != 0) c.consume()
                            }
                            when (mode) {
                                1 -> seekPreview?.let { act.seekTo(it) }
                                4 -> act.setScaleMode(if (zoom > 1.12f) ScaleMode.CROP else if (zoom < 0.9f) ScaleMode.FIT else act.scale)
                            }
                            seekPreview = null
                        }
                    }
            )

            // VCR on-screen display.
            if (Prefs.vcrOsd) {
                vcrState?.let {
                    Text(it, style = vcrStyle, fontSize = 30.sp, modifier = Modifier.align(Alignment.TopStart).windowInsetsPadding(WindowInsets.safeDrawing).padding(28.dp))
                }
            }
            (gestureText ?: act.osdMessage)?.let {
                Text(
                    it, style = vcrStyle.copy(color = Color.White), fontSize = 34.sp,
                    modifier = Modifier.align(Alignment.Center).clip(RoundedCornerShape(8.dp)).background(Color.Black.copy(alpha = 0.45f)).padding(horizontal = 18.dp, vertical = 6.dp),
                )
            }
            if (act.buffering && !act.isPlaying) {
                Text("◌", style = vcrStyle, fontSize = 48.sp, modifier = Modifier.align(Alignment.Center))
            }

            AnimatedVisibility(controls && !locked, enter = fadeIn(), exit = fadeOut()) {
                Controls(act, crt, onCrt = { crt = it; Prefs.crtFilter = it }, onLock = { locked = true; controls = false }, openSheet = { sheet = it; lastTouch = System.currentTimeMillis() })
            }
            if (locked && controls) {
                IconButton(
                    onClick = { locked = false },
                    modifier = Modifier.align(Alignment.CenterStart).windowInsetsPadding(WindowInsets.safeDrawing).padding(24.dp)
                        .size(56.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.6f)),
                ) { Icon(Icons.Default.Lock, null, tint = Amber) }
            }

            if (act.resumedFrom > 0) {
                Text(
                    stringResource(R.string.resumed_from, Formats.time(act.resumedFrom)),
                    style = vcrStyle.copy(color = Color.White), fontSize = 22.sp,
                    modifier = Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.safeDrawing).padding(bottom = 110.dp)
                        .clip(RoundedCornerShape(8.dp)).background(Color.Black.copy(alpha = 0.65f))
                        .clickable { act.seekTo(0); act.resumedFrom = 0 }.padding(horizontal = 14.dp, vertical = 6.dp),
                )
            }

            // Second (top) subtitle line.
            if (act.secondCues.isNotEmpty()) {
                net.iegy.cassette.core.SubParser.at(act.secondCues, act.position)?.let { line ->
                    Text(
                        line, color = Color(0xFFFFF3B0), fontFamily = RetroFonts.ui, fontSize = (Prefs.subSize - 2).sp,
                        fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        style = TextStyle(shadow = Shadow(Color.Black, Offset(2f, 2f), 6f)),
                        modifier = Modifier.align(Alignment.TopCenter).windowInsetsPadding(WindowInsets.safeDrawing).padding(top = 18.dp, start = 40.dp, end = 40.dp),
                    )
                }
            }
            val hasNext = VideoQueue.index + 1 < VideoQueue.items.size
            // Skip intro (episodes only).
            if (hasNext && !act.introSkipped && act.startedFrom < 10_000 && act.duration > 10 * 60_000 && act.position in 5_000..240_000) {
                Text(
                    "⏭ " + stringResource(R.string.skip_intro, Prefs.skipIntroSec), color = Color(0xFF1B1A1F), fontFamily = RetroFonts.brand, fontSize = 18.sp,
                    modifier = Modifier.align(Alignment.BottomEnd).windowInsetsPadding(WindowInsets.safeDrawing).padding(bottom = 120.dp, end = 24.dp)
                        .clip(RoundedCornerShape(8.dp)).background(Amber).clickable { act.introSkipped = true; act.seekBy(Prefs.skipIntroSec * 1000L) }
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                )
            }
            // Next episode countdown.
            val left = act.duration - act.position
            if (hasNext && Prefs.autoNext && !act.nextCancelled && act.duration > 60_000 && left in 1..10_000) {
                Column(
                    Modifier.align(Alignment.BottomEnd).windowInsetsPadding(WindowInsets.safeDrawing).padding(bottom = 110.dp, end = 24.dp)
                        .clip(RoundedCornerShape(10.dp)).background(Color(0xEE1B1A1F)).padding(12.dp).width(240.dp),
                ) {
                    Text(stringResource(R.string.next_in, ((left + 999) / 1000).toInt()), style = vcrStyle, fontSize = 20.sp)
                    Text(VideoQueue.items[VideoQueue.index + 1].title, color = Color.White, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
                        TextBtn(stringResource(R.string.now)) { act.next() }
                        Text("✕", color = Color.White, fontSize = 20.sp, modifier = Modifier.clickable { act.nextCancelled = true }.padding(horizontal = 10.dp, vertical = 4.dp))
                    }
                }
            }

            act.errorText?.let { msg ->
                Column(
                    Modifier.align(Alignment.Center).padding(24.dp).clip(RoundedCornerShape(12.dp)).background(Color(0xEE1B1A1F)).padding(18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text("TRACKING ERROR", style = vcrStyle.copy(color = Color(0xFFFF6B6B)), fontSize = 28.sp)
                    Text(msg, color = Color.White, fontSize = 13.sp, fontFamily = RetroFonts.ui)
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        TextBtn(stringResource(R.string.try_other_engine)) { act.errorText = null; act.switchEngine() }
                        TextBtn(stringResource(R.string.close)) { act.finish() }
                    }
                }
            }
        }
    }

    if (sheet != 0) key(sheet) { TracksAndMoreSheet(act, sheet, crt, { crt = it; Prefs.crtFilter = it }, onSwitch = { sheet = it }) { sheet = 0 } }
}

@Composable
private fun TextBtn(text: String, onClick: () -> Unit) {
    Text(
        text, color = Color(0xFF1B1A1F), fontFamily = RetroFonts.brand, fontSize = 18.sp,
        modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(Amber).clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 6.dp),
    )
}

@Composable
private fun CrtOverlay() {
    Canvas(Modifier.fillMaxSize()) {
        var y = 0f
        while (y < size.height) { drawRect(Color.Black.copy(alpha = 0.16f), Offset(0f, y), Size(size.width, 1.5f)); y += 4f }
        drawRect(Brush.radialGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.55f)), center, size.maxDimension * 0.72f))
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun Controls(act: VideoPlayerActivity, crt: Boolean, onCrt: (Boolean) -> Unit, onLock: () -> Unit, openSheet: (Int) -> Unit) {
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.7f), Color.Transparent, Color.Transparent, Color.Black.copy(alpha = 0.8f)))))
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(horizontal = 8.dp, vertical = 4.dp)) {
            // Top bar.
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { act.finish() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null, tint = Color.White) }
                Text(
                    act.title, color = Color.White, fontFamily = RetroFonts.ui, fontSize = 16.sp, maxLines = 1,
                    modifier = Modifier.weight(1f).basicMarqueeSafe(),
                )
                Text(
                    net.iegy.cassette.core.engineLabel(act.engine?.name), style = vcrStyle, fontSize = 18.sp,
                    modifier = Modifier.clip(RoundedCornerShape(4.dp)).background(Color.Black.copy(alpha = 0.5f)).clickable { act.switchEngine() }.padding(horizontal = 8.dp),
                )
                CastButton(Modifier.size(44.dp))
                if (VideoQueue.items.size > 1) IconButton(onClick = { openSheet(4) }) { Icon(Icons.AutoMirrored.Filled.List, null, tint = Color.White) }
                IconButton(onClick = { openSheet(2) }) { Icon(Icons.Default.ClosedCaption, null, tint = Color.White) }
                IconButton(onClick = { openSheet(1) }) { Icon(Icons.Default.Audiotrack, null, tint = Color.White) }
                IconButton(onClick = { openSheet(3) }) { Icon(Icons.Default.MoreVert, null, tint = Color.White) }
            }
            Spacer(Modifier.weight(1f))
            // Centre transport.
            Ltr { Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                Big(Icons.Default.SkipPrevious, 44.dp) { act.previous() }
                Big(Icons.Default.FastRewind, 44.dp) { act.seekBy(-Prefs.seekStep * 1000L) }
                Big(if (act.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow, 64.dp) { act.togglePlay() }
                Big(Icons.Default.FastForward, 44.dp) { act.seekBy(Prefs.seekStep * 1000L) }
                Big(Icons.Default.SkipNext, 44.dp) { act.next() }
            } }
            Spacer(Modifier.weight(1f))
            SeekBar(act)
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
                Small(Icons.Default.Lock) { onLock() }
                Chip(act.scale.label) { act.cycleScale() }
                Chip("×" + String.format(java.util.Locale.US, "%.2f", act.speed).trimEnd('0').trimEnd('.')) { openSheet(3) }
                Chip(if (act.abA >= 0 && act.abB < 0) "A-…" else "A-B", act.abA >= 0) { act.abRepeat() }
                Chip("CRT", crt) { onCrt(!crt) }
                Small(Icons.Default.ScreenRotation) { act.rotate() }
                Small(Icons.Default.PictureInPictureAlt) { act.enterPip() }
                Small(Icons.Default.PhotoCamera) { act.screenshot() }
                if (net.iegy.cassette.ui.common.Platform.desktop) Small(Icons.Default.Fullscreen) { act.toggleFullscreen() }
                else Small(Icons.Default.AspectRatio) { act.cycleScale() }
            }
        }
    }
}

@Composable
private fun Big(icon: ImageVector, size: androidx.compose.ui.unit.Dp, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.size(size + 16.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.35f))) {
        Icon(icon, null, tint = Color.White, modifier = Modifier.size(size))
    }
}

@Composable
private fun Small(icon: ImageVector, onClick: () -> Unit) {
    IconButton(onClick = onClick) { Icon(icon, null, tint = Color.White) }
}

@Composable
private fun Chip(text: String, on: Boolean = false, onClick: () -> Unit) {
    Text(
        text, style = vcrStyle.copy(color = if (on) Color(0xFF1B1A1F) else Color.White, shadow = null), fontSize = 18.sp,
        modifier = Modifier.padding(horizontal = 4.dp).clip(RoundedCornerShape(4.dp))
            .background(if (on) Amber else Color.White.copy(alpha = 0.12f)).clickable(onClick = onClick).padding(horizontal = 8.dp, vertical = 2.dp),
    )
}

@OptIn(UnstableApi::class)
@Composable
private fun SeekBar(act: VideoPlayerActivity) {
    var drag by remember { mutableStateOf<Float?>(null) }
    /** Mouse hovering over the bar (PC, or a mouse on a tablet): preview without seeking. */
    var hover by remember { mutableStateOf<Float?>(null) }
    val d = act.duration
    val p = drag ?: if (d > 0) act.position.toFloat() / d else 0f
    val look = drag ?: hover
    val bms = act.bookmarks
    val chs = remember(act.tracksVersion, act.engine, d) { act.engine?.chapters()?.map { it.first }.orEmpty() }
    var thumb by remember { mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null) }
    var barW by remember { mutableIntStateOf(1) }
    // Frames are fetched for the newest position once the previous one is ready (never cancelled
    // half-way), in 1-second steps, so moving the mouse stays smooth.
    LaunchedEffect(Unit) {
        // Reads the states themselves (not a captured copy), so every mouse move / drag is seen.
        androidx.compose.runtime.snapshotFlow { (drag ?: hover)?.let { (it * act.duration / 1000).toLong() } }
            .conflate()
            .collect { sec ->
                if (sec == null) { thumb = null; return@collect }
                val item = act.current ?: return@collect
                val uri = net.iegy.cassette.core.MediaRepository.playUri(item.uri, item.path)
                thumb = act.preview.frame(uri, sec * 1000, 320)?.asImageBitmap() ?: thumb
            }
    }
    Ltr { Box {
    if (look != null && thumb != null) {
        val x = with(androidx.compose.ui.platform.LocalDensity.current) { ((look * barW).toDp() - 80.dp).coerceIn(0.dp, (barW.toDp() - 160.dp).coerceAtLeast(0.dp)) }
        // Zero-size in layout: the preview floats above the bar and never pushes the bar around.
        Column(Modifier.layout { m, c ->
            val pl = m.measure(c.copy(minWidth = 0, minHeight = 0, maxHeight = androidx.compose.ui.unit.Constraints.Infinity))
            layout(0, 0) { pl.place(x.roundToPx(), -pl.height - 6.dp.roundToPx()) }
        }, horizontalAlignment = Alignment.CenterHorizontally) {
            androidx.compose.foundation.Image(thumb!!, null, contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                modifier = Modifier.width(160.dp).height(90.dp).clip(RoundedCornerShape(6.dp)).background(Color.Black))
            Text(Formats.time((look * d).toLong()), style = vcrStyle.copy(color = Color.White), fontSize = 18.sp)
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.onSizeChanged { barW = it.width }) {
        Text(Formats.time((p * d).toLong()), style = vcrStyle.copy(color = Color.White), fontSize = 20.sp)
        Canvas(
            Modifier.weight(1f).height(30.dp).padding(horizontal = 10.dp)
                .pointerInput(d) {
                    awaitPointerEventScope {
                        while (true) {
                            val e = awaitPointerEvent()
                            when (e.type) {
                                androidx.compose.ui.input.pointer.PointerEventType.Move, androidx.compose.ui.input.pointer.PointerEventType.Enter ->
                                    if (!e.changes.any { it.pressed }) hover = (e.changes.first().position.x / size.width).coerceIn(0f, 1f)
                                androidx.compose.ui.input.pointer.PointerEventType.Exit -> hover = null
                            }
                        }
                    }
                }
                .pointerInput(d) { detectTapGestures { act.seekTo((it.x / size.width * d).toLong()) } }
                .pointerInput(d) {
                    detectHorizontalDragGestures(
                        onDragStart = { drag = (it.x / size.width).coerceIn(0f, 1f) },
                        onDragEnd = { drag?.let { f -> act.seekTo((f * d).toLong()) }; drag = null },
                        onDragCancel = { drag = null },
                    ) { ch, _ -> drag = (ch.position.x / size.width).coerceIn(0f, 1f); act.seekTo((drag!! * d).toLong(), exact = false) }
                }
        ) {
            val y = size.height / 2
            drawRect(Color.White.copy(alpha = 0.25f), Offset(0f, y - 3f), Size(size.width, 6f))
            drawRect(Amber, Offset(0f, y - 3f), Size(size.width * p, 6f))
            if (d > 0) {
                if (act.abA >= 0) drawRect(VcrGreen, Offset(size.width * act.abA / d - 2f, y - 10f), Size(4f, 20f))
                if (act.abB >= 0) drawRect(VcrGreen, Offset(size.width * act.abB / d - 2f, y - 10f), Size(4f, 20f))
                bms.forEach { b -> drawCircle(Color(0xFF7DF9FF), 6f, Offset(size.width * b / d, y - 12f)) }
                chs.forEach { c -> drawRect(Color.White.copy(alpha = 0.7f), Offset(size.width * c / d - 1f, y - 5f), Size(2f, 10f)) }
            }
            drawCircle(Color.White, 11f, Offset(size.width * p, y))
        }
        Text(Formats.time(d), style = vcrStyle.copy(color = Color.White), fontSize = 20.sp)
    } } }
}

@OptIn(UnstableApi::class)
@kotlin.OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TracksAndMoreSheet(act: VideoPlayerActivity, which: Int, crt: Boolean, onCrt: (Boolean) -> Unit, onSwitch: (Int) -> Unit = {}, onDismiss: () -> Unit) {
    val openInfo = { onSwitch(5) }
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let { act.addSubtitle(it) } }
    val audioPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let { act.addAudioTrack(it); onDismiss() } }
    var noJisr by remember { mutableStateOf(false) }
    if (noJisr) net.iegy.cassette.ui.common.JisrPrompt { noJisr = false }
    var onlineOpen by remember { mutableStateOf(false) }
    if (onlineOpen) { OnlineSubsSheet(act) { onlineOpen = false; onDismiss() }; return }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = state, containerColor = Color(0xF21B1A1F)) {
        Column(Modifier.fillMaxWidth().scrollWithBar(rememberScrollState(), Amber).padding(horizontal = 18.dp).padding(bottom = 26.dp)) {
            val v = act.tracksVersion // recompose on track changes
            when (which) {
                1 -> {
                    Header(stringResource(R.string.audio_tracks))
                    TrackList(act.engine?.audioTracks().orEmpty().also { v }) { act.engine?.selectAudio(it); onDismiss() }
                    TextBtn(stringResource(R.string.add_audio)) { audioPicker.launch(arrayOf("audio/*", "video/*", "application/octet-stream")) }
                    DelayRow(stringResource(R.string.audio_delay), act.audioDelay, act.engine?.supportsDelay == true) { act.setAudioDelayValue(it) }
                    BoostRow(act)
                }
                2 -> {
                    Header(stringResource(R.string.subtitles))
                    TrackList(act.engine?.subtitleTracks().orEmpty().also { v }) { act.engine?.selectSubtitle(it); onDismiss() }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextBtn(stringResource(R.string.add_subtitle)) { picker.launch(arrayOf("*/*")) }
                        TextBtn(stringResource(R.string.sub_online)) { onlineOpen = true }
                    }
                    Spacer(Modifier.height(8.dp))
                    DelayRow(stringResource(R.string.subtitle_delay), act.subDelay, act.engine?.supportsDelay == true) { act.setSubtitleDelay(it) }
                    Header(stringResource(R.string.second_sub))
                    if (act.subFiles.isEmpty()) Text(stringResource(R.string.second_sub_hint), color = Color.Gray, fontSize = 12.sp)
                    else Row(Modifier.horizontalScroll(rememberScrollState())) {
                        Chip("OFF", act.secondName == null) { act.setSecondSubtitle(null) }
                        act.subFiles.forEach { f -> val n = f.name.substringAfter('_'); Chip(n.take(24), act.secondName == n) { act.setSecondSubtitle(f) } }
                    }
                    SubStyle(act)
                }
                4 -> {
                    Header(stringResource(R.string.episodes))
                    VideoQueue.items.forEachIndexed { i, it ->
                        val on = i == VideoQueue.index
                        val resume = Prefs.resumePos(net.iegy.cassette.core.MediaRepository.playUri(it.uri, it.path).toString())
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(if (on) Amber.copy(alpha = 0.22f) else Color.Transparent)
                                .clickable { act.jumpTo(i); onDismiss() }.padding(vertical = 10.dp, horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(String.format(java.util.Locale.US, "%02d", i + 1), style = vcrStyle.copy(color = if (on) Amber else VcrGreen), fontSize = 20.sp, modifier = Modifier.width(40.dp))
                            Text(it.title, color = Color.White, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                            if (resume > 0) Text("⏸ " + Formats.time(resume), style = vcrStyle.copy(color = Color.Gray, shadow = null), fontSize = 16.sp)
                        }
                    }
                }
                5 -> {
                    Header(stringResource(R.string.file_info))
                    val item = act.current
                    val rows = buildList {
                        item?.let { add("Name" to it.title) }
                        item?.path?.let { p -> add("Path" to p); java.io.File(p).length().takeIf { it > 0 }?.let { add("Size" to String.format(java.util.Locale.US, "%.1f MB", it / 1048576.0)) } }
                        add("Duration" to Formats.time(act.duration))
                        add("Engine" to net.iegy.cassette.core.engineLabel(act.engine?.name))
                        addAll(act.engine?.info().orEmpty())
                    }
                    Ltr {
                        Column {
                            rows.forEach { (k, value) ->
                                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                                    Text(k, style = vcrStyle.copy(color = Amber, shadow = null), fontSize = 17.sp, modifier = Modifier.width(120.dp))
                                    Text(value, color = Color.White, fontSize = 13.sp, modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
                else -> {
                    Header(stringResource(R.string.speed))
                    var sp by remember { mutableFloatStateOf(act.speed) }
                    Slider(sp, { sp = (kotlin.math.round(it * 20) / 20f); act.setSpeedValue(sp) }, valueRange = 0.25f..4f,
                        colors = SliderDefaults.colors(thumbColor = Amber, activeTrackColor = Amber, inactiveTrackColor = Color.White.copy(alpha = 0.18f), inactiveTickColor = Color.Transparent, activeTickColor = Color.Transparent))
                    Row(Modifier.horizontalScroll(rememberScrollState())) {
                        listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f, 3f).forEach { s -> Chip("×$s", s == act.speed) { sp = s; act.setSpeedValue(s) } }
                    }
                    Header(stringResource(R.string.bookmarks))
                    Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
                        Chip("＋ ★") { act.addBookmark() }
                        act.bookmarks.forEach { b ->
                            Text(
                                "★ " + Formats.time(b), style = vcrStyle.copy(color = Color(0xFF7DF9FF), shadow = null), fontSize = 18.sp,
                                modifier = Modifier.padding(horizontal = 4.dp).clip(RoundedCornerShape(4.dp)).background(Color.White.copy(alpha = 0.12f))
                                    .pointerInput(b) { detectTapGestures(onTap = { act.seekTo(b) }, onLongPress = { act.removeBookmark(b) }) }
                                    .padding(horizontal = 8.dp, vertical = 2.dp),
                            )
                        }
                    }
                    val chapters = remember(act.tracksVersion, act.engine) { act.engine?.chapters().orEmpty() }
                    if (chapters.size > 1) {
                        Header(stringResource(R.string.chapters))
                        Row(Modifier.horizontalScroll(rememberScrollState())) {
                            chapters.forEach { (t, n) -> Chip("${Formats.time(t)} · $n") { act.seekTo(t) } }
                        }
                    }
                    Header(stringResource(R.string.sleep_timer))
                    Row(Modifier.horizontalScroll(rememberScrollState())) {
                        listOf(0, 15, 30, 45, 60, 90).forEach { m ->
                            Chip(if (m == 0) "OFF" else "${m}m", act.sleepAt > 0 && m > 0) { act.sleepAt = if (m == 0) 0 else System.currentTimeMillis() + m * 60_000L }
                        }
                    }
                    Header(stringResource(R.string.display))
                    Row(Modifier.horizontalScroll(rememberScrollState())) {
                        act.engine?.scaleModes()?.forEach { m -> Chip(m.label, m == act.scale) { act.setScaleMode(m) } }
                    }
                    Header(stringResource(R.string.picture_adjust))
                    var pb by remember { mutableFloatStateOf(Picture.brightness) }
                    var pc by remember { mutableFloatStateOf(Picture.contrast) }
                    var ps by remember { mutableFloatStateOf(Picture.saturation) }
                    PicSlider(stringResource(R.string.pic_brightness), pb) { pb = it; Picture.brightness = it; act.applyPicture() }
                    PicSlider(stringResource(R.string.pic_contrast), pc) { pc = it; Picture.contrast = it; act.applyPicture() }
                    PicSlider(stringResource(R.string.pic_saturation), ps) { ps = it; Picture.saturation = it; act.applyPicture() }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextBtn(stringResource(R.string.apply_style)) { act.applyPicture() }
                        TextBtn("↺") { pb = 0f; pc = 0f; ps = 0f; Picture.brightness = 0f; Picture.contrast = 0f; Picture.saturation = 0f; act.applyPicture() }
                    }
                    var night by remember { mutableStateOf(Prefs.nightAudio) }
                    var autoNext by remember { mutableStateOf(Prefs.autoNext) }
                    Toggle(stringResource(R.string.night_audio), night) { night = it; act.setNight(it) }
                    Toggle(stringResource(R.string.auto_next), autoNext) { autoNext = it; Prefs.autoNext = it }
                    var osd by remember { mutableStateOf(Prefs.vcrOsd) }
                    var bg by remember { mutableStateOf(Prefs.bgPlay) }
                    Toggle(stringResource(R.string.crt_filter), crt, onCrt)
                    Toggle(stringResource(R.string.vcr_osd), osd) { osd = it; Prefs.vcrOsd = it }
                    Toggle(stringResource(R.string.bg_play), bg) { bg = it; Prefs.bgPlay = it }
                    Spacer(Modifier.height(8.dp))
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextBtn(stringResource(R.string.play_as_audio)) { act.playAsAudio() }
                        TextBtn(stringResource(R.string.switch_engine, if (act.engine?.name == "VLC") "Mo1" else "Mo2")) { act.switchEngine(); onDismiss() }
                        TextBtn(stringResource(R.string.cast)) { act.castNow(); onDismiss() }
                    }
                    Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextBtn("ⓘ " + stringResource(R.string.file_info)) { openInfo() }
                        TextBtn("🌉 " + stringResource(R.string.share_jisr)) { if (!act.shareCurrent(true)) noJisr = true }
                        TextBtn("↗ " + stringResource(R.string.share_other)) { act.shareCurrent(false) }
                    }
                }
            }
        }
    }
}

@Composable
private fun Header(t: String) = Text(t, color = Amber, fontFamily = RetroFonts.brand, fontSize = 20.sp, letterSpacing = 1.sp, modifier = Modifier.padding(top = 10.dp, bottom = 4.dp))

@Composable
private fun TrackList(list: List<TrackOption>, onPick: (String) -> Unit) {
    if (list.isEmpty()) { Text("—", color = Color.Gray); return }
    LazyColumn(Modifier.heightIn(max = 220.dp)) {
        items(list, key = { it.id }) { t ->
            Row(Modifier.fillMaxWidth().clickable { onPick(t.id) }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(30.dp)) { if (t.selected) Icon(Icons.Default.Check, null, tint = Amber) }
                Text(t.label, color = Color.White, fontFamily = RetroFonts.ui, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun DelayRow(label: String, value: Long, supported: Boolean, onSet: (Long) -> Unit) {
    Column {
        Text(label + if (!supported) "  (Mo2)" else "", color = Color.White, fontFamily = RetroFonts.ui, fontSize = 14.sp)
        Ltr { Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
            Chip("−0.5s") { onSet(value - 500) }
            Chip("−0.1s") { onSet(value - 100) }
            Text(String.format(java.util.Locale.US, "%+.1fs", value / 1000f), style = vcrStyle, fontSize = 24.sp, modifier = Modifier.padding(horizontal = 8.dp))
            Chip("+0.1s") { onSet(value + 100) }
            Chip("+0.5s") { onSet(value + 500) }
            Chip("0") { onSet(0) }
        } }
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun BoostRow(act: VideoPlayerActivity) {
    Text(stringResource(R.string.volume_boost, act.boost), color = Color.White, fontFamily = RetroFonts.ui, fontSize = 14.sp, modifier = Modifier.padding(top = 8.dp))
    Slider(act.boost.toFloat(), { act.setBoostValue(it.toInt()) }, valueRange = 100f..200f, colors = SliderDefaults.colors(thumbColor = Amber, activeTrackColor = Amber, inactiveTrackColor = Color.White.copy(alpha = 0.18f), inactiveTickColor = Color.Transparent, activeTickColor = Color.Transparent))
}

@OptIn(UnstableApi::class)
@Composable
private fun SubStyle(act: VideoPlayerActivity) {
    var size by remember { mutableIntStateOf(Prefs.subSize) }
    var bg by remember { mutableStateOf(Prefs.subBg) }
    var color by remember { mutableIntStateOf(Prefs.subColor) }
    Header(stringResource(R.string.subtitle_style))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Chip("A−") { size = (size - 2).coerceAtLeast(12); Prefs.subSize = size }
        Text("$size", style = vcrStyle, fontSize = 22.sp, modifier = Modifier.padding(horizontal = 6.dp))
        Chip("A+") { size = (size + 2).coerceAtMost(48); Prefs.subSize = size }
        listOf(0xFFFFFFFF, 0xFFFFE066, 0xFF7CFF6B, 0xFF7DF9FF).forEach { c ->
            Box(
                Modifier.padding(horizontal = 4.dp).size(26.dp).clip(CircleShape).background(Color(c))
                    .clickable { color = c.toInt(); Prefs.subColor = c.toInt() }
                    .then(if (color == c.toInt()) Modifier.background(Color.Transparent) else Modifier)
            )
        }
    }
    Toggle(stringResource(R.string.sub_background), bg) { bg = it; Prefs.subBg = it }
    TextBtn(stringResource(R.string.apply_style)) { act.applySubtitleStyle() }
}

@Composable
private fun Toggle(label: String, value: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onChange(!value) }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = Color.White, fontFamily = RetroFonts.ui, fontSize = 15.sp, modifier = Modifier.weight(1f))
        Switch(value, onChange)
    }
}

@Suppress("unused") private val unusedIcons = listOf(Icons.Default.Repeat, Icons.Default.LockOpen)

@OptIn(UnstableApi::class)
@kotlin.OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OnlineSubsSheet(act: VideoPlayerActivity, onDone: () -> Unit) {
    val item = act.current ?: return
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var query by remember { mutableStateOf(net.iegy.cassette.core.OpenSubs.cleanTitle(item.title)) }
    var results by remember { mutableStateOf<List<net.iegy.cassette.core.OnlineSub>?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    fun run(q: String?) {
        busy = true; error = null
        scope.launch {
            net.iegy.cassette.core.OpenSubs.search(act, item.uri, item.path ?: item.title, q)
                .onSuccess { results = it }.onFailure { error = it.message }
            busy = false
        }
    }
    LaunchedEffect(Unit) { run(null) }
    ModalBottomSheet(onDismissRequest = onDone, containerColor = Color(0xF21B1A1F)) {
        Column(Modifier.fillMaxWidth().scrollWithBar(rememberScrollState(), Amber).padding(horizontal = 18.dp).padding(bottom = 26.dp)) {
            Header(stringResource(R.string.sub_online))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).background(Color.White.copy(alpha = 0.1f)).padding(10.dp)) {
                    androidx.compose.foundation.text.BasicTextField(query, { query = it }, singleLine = true,
                        textStyle = TextStyle(color = Color.White, fontSize = 15.sp), cursorBrush = androidx.compose.ui.graphics.SolidColor(Amber))
                }
                Spacer(Modifier.width(8.dp))
                TextBtn("🔎") { run(query) }
            }
            if (busy) Text("◌ …", style = vcrStyle, fontSize = 22.sp, modifier = Modifier.padding(8.dp))
            error?.let { Text(it, color = Color(0xFFFF6B6B), fontSize = 13.sp) }
            results?.let { list ->
                if (list.isEmpty() && !busy) Text(stringResource(R.string.sub_none), color = Color.Gray, fontSize = 13.sp)
                LazyColumn(Modifier.heightIn(max = 400.dp)) {
                    items(list, key = { it.fileId }) { r ->
                        Row(
                            Modifier.fillMaxWidth().clickable {
                                busy = true; error = null
                                scope.launch {
                                    net.iegy.cassette.core.OpenSubs.download(act, r)
                                        .onSuccess { act.addSubtitleFile(it); onDone() }
                                        .onFailure { error = it.message }
                                    busy = false
                                }
                            }.padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(r.lang.uppercase(), style = vcrStyle, fontSize = 20.sp, modifier = Modifier.width(44.dp))
                            Column(Modifier.weight(1f)) {
                                Text(r.release, color = Color.White, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Text((if (r.hashMatch) "✓ " + stringResource(R.string.sub_exact) + " · " else "") + "⬇ ${r.downloads}", color = Color.Gray, fontSize = 11.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PicSlider(label: String, v: Float, on: (Float) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = Color.White, fontSize = 13.sp, modifier = Modifier.width(80.dp))
        Slider(v, { on((kotlin.math.round(it * 20) / 20f)) }, valueRange = -1f..1f, modifier = Modifier.weight(1f),
            colors = SliderDefaults.colors(thumbColor = Amber, activeTrackColor = Amber, inactiveTrackColor = Color.White.copy(alpha = 0.18f), inactiveTickColor = Color.Transparent, activeTickColor = Color.Transparent))
        Text(String.format(java.util.Locale.US, "%+d", (v * 100).toInt()), style = vcrStyle, fontSize = 18.sp, modifier = Modifier.width(48.dp))
    }
}
