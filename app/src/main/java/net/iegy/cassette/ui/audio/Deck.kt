package net.iegy.cassette.ui.audio

import android.content.Context
import android.media.AudioManager
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Eject
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import net.iegy.cassette.R
import net.iegy.cassette.core.Formats
import net.iegy.cassette.core.Playable
import net.iegy.cassette.core.Prefs
import net.iegy.cassette.core.MediaRepository
import net.iegy.cassette.playback.AudioFx
import net.iegy.cassette.playback.AudioService
import net.iegy.cassette.playback.DeckState
import net.iegy.cassette.playback.PlayerConnection
import net.iegy.cassette.ui.common.CassetteTape
import net.iegy.cassette.ui.common.TapeStyle
import net.iegy.cassette.ui.common.Clicker
import net.iegy.cassette.ui.common.DeckSkin
import net.iegy.cassette.ui.common.Fader
import net.iegy.cassette.ui.common.VolumeKnob
import net.iegy.cassette.ui.common.VolumeWheel
import net.iegy.cassette.ui.common.LabelColors
import net.iegy.cassette.ui.common.LcdStrip
import net.iegy.cassette.ui.common.Ltr
import net.iegy.cassette.core.engineLabel
import net.iegy.cassette.ui.common.Led
import net.iegy.cassette.ui.common.MechKey
import net.iegy.cassette.ui.common.MoRobot
import net.iegy.cassette.ui.common.RetroFonts
import net.iegy.cassette.ui.common.RoundKey
import net.iegy.cassette.ui.common.Screw
import net.iegy.cassette.ui.common.TapeCounter
import net.iegy.cassette.ui.common.VuMeter
import net.iegy.cassette.ui.common.skin
import kotlin.math.abs
import kotlin.random.Random

fun Tape.toPlayables(): List<Playable> = tracks.map {
    Playable(
        uri = MediaRepository.playUri(it.uri, it.path), title = it.title, subtitle = it.artist, mime = it.mime,
        artUri = android.net.Uri.parse("content://media/external/audio/albumart/${it.albumId}"), durationMs = it.durationMs,
    )
}

@OptIn(UnstableApi::class)
@Composable
fun AudioMode(wide: Boolean) {
    val ctx = LocalContext.current
    val ver by Prefs.version.collectAsState()
    val sk = remember(ver) { skin(Prefs.deckSkin) }
    var rackOpen by remember { mutableStateOf(false) }
    var bayBounds by remember { mutableStateOf(Rect.Zero) }
    var rootPos by remember { mutableStateOf(Offset.Zero) }
    var dragTape by remember { mutableStateOf<Tape?>(null) }
    var dragPos by remember { mutableStateOf(Offset.Zero) }
    var insertKey by remember { mutableIntStateOf(0) }
    var currentTape by remember { mutableStateOf<Tape?>(null) }
    val density = LocalDensity.current
    val slack = with(density) { 36.dp.toPx() }
    val hovering = dragTape != null && bayBounds.inflate(slack).contains(dragPos)

    val insert: (Tape) -> Unit = { t ->
        currentTape = t
        insertKey++
        Clicker.latch()
        PlayerConnection.play(ctx, t.toPlayables(), t.start)
        rackOpen = false
    }
    val dragStart: (Tape, Offset) -> Unit = { t, p -> dragTape = t; dragPos = p; Clicker.click() }
    val dragMove: (Offset) -> Unit = { dragPos += it }
    val dragEnd: () -> Unit = {
        val t = dragTape
        val drop = t != null && bayBounds.inflate(slack).contains(dragPos)
        dragTape = null
        if (drop) insert(t!!)
    }

    Box(Modifier.fillMaxSize().onGloballyPositioned { rootPos = it.positionInRoot() }) {
        if (wide) {
            Row(Modifier.fillMaxSize()) {
                RackPane(Modifier.weight(1f).fillMaxHeight(), insert, dragStart, dragMove, dragEnd)
                Box(Modifier.width(3.dp).fillMaxHeight().background(Color.Black))
                Deck(
                    Modifier.weight(1.1f).fillMaxHeight(),
                    sk, wide = true, insertKey = insertKey, tape = currentTape, onOpenRack = {},
                    dropHighlight = hovering, onBay = { bayBounds = it },
                )
            }
        } else {
            Deck(
                Modifier.fillMaxSize(),
                sk, wide = false, insertKey = insertKey, tape = currentTape, onOpenRack = { rackOpen = true },
                dropHighlight = hovering, onBay = { bayBounds = it },
            )
            AnimatedVisibility(rackOpen && dragTape == null, enter = fadeIn(), exit = fadeOut()) {
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)).pointerInput(Unit) { detectTapGestures { rackOpen = false } })
            }
            AnimatedVisibility(
                rackOpen,
                enter = slideInHorizontally { -it },
                exit = slideOutHorizontally { -it },
            ) {
                // While a tape is being dragged the rack turns see-through so the whole deck is a drop target.
                RackPane(
                    Modifier.fillMaxHeight().fillMaxWidth(0.86f).graphicsLayer { alpha = if (dragTape != null) 0.1f else 1f },
                    insert, dragStart, dragMove, dragEnd,
                    onClose = { rackOpen = false },
                )
            }
        }
        dragTape?.let { t ->
            val w = with(density) { 150.dp.toPx() }
            val h = with(density) { 95.dp.toPx() }
            CassetteTape(
                // absoluteOffset: pointer coordinates are physical, so the ghost must not be mirrored in Arabic.
                // Box children start at the top-RIGHT in Arabic; pin the ghost to the physical top-left first.
                Modifier.align(androidx.compose.ui.AbsoluteAlignment.TopLeft).absoluteOffset { IntOffset((dragPos.x - rootPos.x - w / 2).toInt(), (dragPos.y - rootPos.y - h / 2).toInt()) }
                    .size(150.dp, 95.dp).graphicsLayer {
                        val k = if (hovering) 1.12f else 1f
                        scaleX = k; scaleY = k
                        rotationZ = if (hovering) 0f else -6f
                        alpha = 0.95f
                        shadowElevation = 18f
                    },
                shell = Color(0xFFF1EEE8), label = t.color, title = t.title,
                style = TapeStyle.pick(Prefs.tapeStyle, t.key.hashCode()),
            )
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
fun Deck(
    modifier: Modifier,
    sk: DeckSkin,
    wide: Boolean,
    insertKey: Int,
    tape: Tape?,
    onOpenRack: () -> Unit,
    dropHighlight: Boolean,
    onBay: (Rect) -> Unit,
) {
    val st by PlayerConnection.state.collectAsState()
    val engine by AudioService.engine.collectAsState()
    val pver by Prefs.version.collectAsState()
    val tapePref = remember(pver) { Prefs.tapeStyle }
    val mode = remember(pver) { Prefs.deckMode }
    val scope = rememberCoroutineScope()
    var scanSpeed by remember { mutableFloatStateOf(0f) }
    var scanJob by remember { mutableStateOf<Job?>(null) }
    var menu by remember { mutableStateOf(false) }
    val slide = remember { Animatable(0f) }
    val ctx = LocalContext.current

    val curUri = st.queue.getOrNull(st.index)?.uri
    val lyrics by net.iegy.cassette.core.LyricsRepo.current.collectAsState()
    LaunchedEffect(curUri, st.title) {
        net.iegy.cassette.core.LyricsRepo.current.value = null
        if (curUri != null && st.title.isNotEmpty())
            net.iegy.cassette.core.LyricsRepo.current.value = net.iegy.cassette.core.LyricsRepo.load(ctx, curUri, st.title, st.artist, st.durationMs)
    }
    val lyricLine = lyrics?.let { l -> l.indexAt(st.positionMs).takeIf { it >= 0 }?.let { l.lines[it].text } }

    LaunchedEffect(insertKey) {
        if (insertKey > 0) { slide.snapTo(-1.3f); slide.animateTo(0f, spring(dampingRatio = 0.72f, stiffness = 260f)) }
    }


    fun startScan(dir: Int) {
        scanJob?.cancel()
        scanSpeed = 10f * dir
        scanJob = scope.launch {
            while (isActive) { PlayerConnection.seekBy(dir * 2500L); delay(110) }
        }
    }
    fun stopScan() { scanJob?.cancel(); scanJob = null; scanSpeed = 0f }

    val progress = if (st.durationMs > 0) (st.positionMs.toFloat() / st.durationMs).coerceIn(0f, 1f) else 0f
    val reelSpeed = when {
        scanSpeed != 0f -> scanSpeed
        st.isPlaying -> st.speed
        else -> 0f
    }
    val title = st.title.ifEmpty { tape?.title ?: "" }
    val labelColor = tape?.color ?: LabelColors[(abs(st.album.hashCode()) % LabelColors.size)]

    Ltr { Row(modifier.background(Brush.verticalGradient(listOf(sk.body, sk.bodyDark)))) {
        // ── Main body ──
        Column(Modifier.weight(1f).fillMaxHeight().padding(start = 14.dp, end = 10.dp, top = 12.dp, bottom = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("CASSETTE", color = sk.ink, fontFamily = RetroFonts.brand, fontSize = 34.sp, letterSpacing = 6.sp)
                    Text(stringResource(R.string.deck_tagline, sk.model), color = sk.ink.copy(alpha = 0.7f), fontFamily = RetroFonts.brand, fontSize = 11.sp, letterSpacing = 2.sp)
                }
                Screw(size = 12.dp)
            }
            Spacer(Modifier.height(10.dp))
            // Cassette bay.
            BoxWithConstraints(
                Modifier.weight(1f).fillMaxWidth().onGloballyPositioned { onBay(it.boundsInRoot()) }.clip(RoundedCornerShape(14.dp))
                    .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.55f), Color.Black.copy(alpha = 0.35f))))
                    .border(if (dropHighlight) 4.dp else 2.dp, if (dropHighlight) sk.accent else Color.Black.copy(alpha = 0.3f), RoundedCornerShape(14.dp))
                    .padding(10.dp),
                contentAlignment = Alignment.Center,
            ) {
                val portrait = maxHeight > maxWidth * 1.05f
                val (cw, ch) = if (portrait) {
                    val w = minOf(maxHeight * 0.94f, maxWidth * 0.94f / 0.63f); w to w * 0.63f
                } else {
                    val w = minOf(maxWidth * 0.94f, maxHeight * 0.94f / 0.63f); w to w * 0.63f
                }
                // Door window frame.
                Box(
                    Modifier.fillMaxSize().clip(RoundedCornerShape(10.dp)).background(Color(0xFF0E0E11))
                        .border(2.dp, sk.bodyDark, RoundedCornerShape(10.dp))
                )
                if (st.hasTape) {
                    CassetteTape(
                        Modifier.requiredSize(cw, ch).graphicsLayer {
                            rotationZ = if (portrait) -90f else 0f
                            if (portrait) translationY = slide.value * size.width else translationY = slide.value * size.height
                        },
                        shell = sk.shell, label = labelColor, title = title, subtitle = st.artist,
                        progress = progress, speed = reelSpeed,
                        style = TapeStyle.pick(tapePref, abs(st.album.hashCode() + st.artist.hashCode())),
                    )
                } else {
                    val moSize = minOf(maxWidth, maxHeight) * 0.45f
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        MoRobot(Modifier.size(moSize))
                        Text(stringResource(R.string.deck_insert), color = sk.accent, fontFamily = RetroFonts.brand, fontSize = 18.sp, letterSpacing = 2.sp)
                        Text("⇧", color = sk.accent, fontSize = 30.sp)
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            LcdStrip(
                when {
                    !st.hasTape -> "NO TAPE"
                    !lyricLine.isNullOrBlank() -> "♪ $lyricLine"
                    else -> "${st.index + 1}/${st.queue.size}  $title — ${st.artist}"
                },
                sk.lcd, Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(6.dp))
            TapeScrubber(progress, st.durationMs, sk, st.abA, st.abB) { PlayerConnection.seekTo((it * st.durationMs).toLong()) }
            Spacer(Modifier.height(6.dp))
            VuPair(st.isPlaying, engine, Modifier.fillMaxWidth().height(if (wide) 64.dp else 54.dp))
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Led(st.isPlaying || scanSpeed != 0f, sk.accent)
                    Text(stringResource(R.string.deck_operation), color = sk.ink.copy(alpha = 0.75f), fontSize = 9.sp, fontFamily = RetroFonts.brand)
                }
                Spacer(Modifier.width(12.dp))
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    TapeCounter(st.positionMs)
                    Text(stringResource(R.string.deck_counter), color = sk.ink.copy(alpha = 0.75f), fontSize = 9.sp, fontFamily = RetroFonts.brand)
                }
                Spacer(Modifier.weight(1f))
                DeckToggles(st, sk, engine, curUri)
            }
            if (!wide) {
                Spacer(Modifier.height(6.dp))
                Text(
                    stringResource(R.string.deck_open), color = sk.ink, fontFamily = RetroFonts.brand, fontSize = 18.sp, letterSpacing = 3.sp,
                    modifier = Modifier.align(Alignment.CenterHorizontally).clip(RoundedCornerShape(6.dp)).clickable { Clicker.click(); onOpenRack() }
                        .padding(horizontal = 18.dp, vertical = 4.dp),
                )
            }
        }
        // ── Control column ──
        Column(
            Modifier.width(98.dp).fillMaxHeight().background(Brush.horizontalGradient(listOf(sk.panelDark, sk.panel, sk.panel)))
                .padding(vertical = 12.dp, horizontal = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            MechKey(stringResource(R.string.key_play), Icons.Default.PlayArrow, sk, latched = st.isPlaying) {
                if (st.hasTape) PlayerConnection.playPause() else onOpenRack()
            }
            // Books / Quran: the keys jump inside the file instead of changing track.
            val spoken = mode != 0
            MechKey(
                if (spoken) "+30s" else stringResource(R.string.key_ff), Icons.Default.FastForward, sk, latched = scanSpeed > 0,
                onLongPress = { startScan(1) }, onRelease = { stopScan() },
            ) { if (spoken) PlayerConnection.seekBy(30_000) else PlayerConnection.next() }
            MechKey(
                if (spoken) "−15s" else stringResource(R.string.key_rew), Icons.Default.FastRewind, sk, latched = scanSpeed < 0,
                onLongPress = { startScan(-1) }, onRelease = { stopScan() },
            ) { if (spoken) PlayerConnection.seekBy(-15_000) else PlayerConnection.previous() }
            MechKey(stringResource(R.string.key_stop), if (st.isPlaying) Icons.Default.Stop else Icons.Default.Eject, sk) {
                if (st.isPlaying) PlayerConnection.pause()
                else if (st.hasTape) scope.launch {
                    slide.animateTo(-1.3f, tween(380)); PlayerConnection.eject(); slide.snapTo(0f)
                }
            }
            // Previous / next track (always change track, whatever the mode).
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                MechKey(stringResource(R.string.key_prev), Icons.Default.SkipPrevious, sk, width = 33.dp, height = 28.dp) { PlayerConnection.previous() }
                MechKey(stringResource(R.string.key_next), Icons.Default.SkipNext, sk, width = 33.dp, height = 28.dp) { PlayerConnection.next() }
            }
            SystemVolumeFader(sk, Modifier.weight(1f).width(80.dp).padding(vertical = 8.dp))
            RoundKey(sk.accent, stringResource(R.string.key_menu)) { menu = true }
        }
    } }
    if (menu) DeckMenuSheet(sk, onDismiss = { menu = false })
}

/** Collects the meter levels here so only the needles recompose ~30×/s, not the whole deck. */
@OptIn(UnstableApi::class)
@Composable
private fun VuPair(playing: Boolean, engine: String, modifier: Modifier) {
    val real by AudioFx.vu.collectAsState()
    // Mo2 gives no PCM access: animate the needles from the playing state instead.
    var fake by remember { mutableStateOf(0f to 0f) }
    LaunchedEffect(playing, engine) {
        while (playing && engine == "VLC") {
            fake = (0.35f + Random.nextFloat() * 0.5f) to (0.35f + Random.nextFloat() * 0.5f)
            delay(140)
        }
        if (!playing) fake = 0f to 0f
    }
    val vu = if (!playing) 0f to 0f else if (engine == "VLC") fake else real
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        VuMeter(vu.first * 1.25f, "L", Modifier.weight(1f).fillMaxHeight())
        VuMeter(vu.second * 1.25f, "R", Modifier.weight(1f).fillMaxHeight())
    }
}

@Composable
private fun PhoneJack(sk: DeckSkin) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Canvas(Modifier.size(20.dp)) {
            drawCircle(Color(0xFF9A9AA2), size.minDimension / 2)
            drawCircle(Color(0xFF0B0B0D), size.minDimension / 4)
        }
        Text(stringResource(R.string.deck_phones), fontSize = 8.sp, fontFamily = RetroFonts.brand, color = sk.keyText.copy(alpha = 0.6f))
    }
}

@Composable
private fun SystemVolumeFader(sk: DeckSkin, modifier: Modifier) {
    val ctx = LocalContext.current
    val am = remember { ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    val max = remember { am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1) }
    var v by remember { mutableFloatStateOf(am.getStreamVolume(AudioManager.STREAM_MUSIC) / max.toFloat()) }
    LaunchedEffect(Unit) {
        while (true) { delay(1000); v = am.getStreamVolume(AudioManager.STREAM_MUSIC) / max.toFloat() }
    }
    val ver by Prefs.version.collectAsState()
    val style = remember(ver) { Prefs.volumeStyle }
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Text(stringResource(R.string.deck_volume), fontSize = 9.sp, fontFamily = RetroFonts.brand, color = sk.keyText.copy(alpha = 0.7f))
        val set: (Float) -> Unit = {
            v = it
            am.setStreamVolume(AudioManager.STREAM_MUSIC, kotlin.math.round(it * max).toInt().coerceIn(0, max), 0)
        }
        when (style) {
            1 -> VolumeKnob(v, max, set, sk, Modifier.requiredSize(80.dp).padding(top = 4.dp))
            2 -> VolumeWheel(v, max, set, sk, Modifier.weight(1f).width(64.dp))
            else -> Fader(v, { nv ->
                val ns = kotlin.math.round(nv * max).toInt(); val os = kotlin.math.round(v * max).toInt()
                if (ns != os) Clicker.tick()
                set(nv)
            }, sk, Modifier.weight(1f).width(48.dp))
        }
    }
}

@Composable
private fun DeckToggles(st: DeckState, sk: DeckSkin, engine: String, uri: String?) {
    val mixes by net.iegy.cassette.core.Mixtapes.all.collectAsState()
    val fav = remember(mixes, uri) { net.iegy.cassette.core.Mixtapes.isFavorite(uri) }
    Column(horizontalAlignment = Alignment.End) {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Chip(if (fav) "♥" else "♡", fav, sk) { uri?.let { net.iegy.cassette.core.Mixtapes.toggleFavorite(it) } }
            Chip(when (st.repeat) { Player.REPEAT_MODE_ONE -> "RPT 1"; Player.REPEAT_MODE_ALL -> "RPT ∞"; else -> "RPT" }, st.repeat != Player.REPEAT_MODE_OFF, sk) { PlayerConnection.cycleRepeat() }
            Chip("SHUF", st.shuffle, sk) { PlayerConnection.toggleShuffle() }
            Chip(if (st.abA >= 0 && st.abB < 0) "A-…" else "A-B", st.abA >= 0, sk) { PlayerConnection.abRepeat() }
        }
        Spacer(Modifier.height(3.dp))
        val extra = buildString {
            when (Prefs.deckMode) { 1 -> append("📖 "); 2 -> append("۞ ") }
            if (st.memoCount != 0 && st.abB > 0) append("⟲").append(st.memoDone + 1).append(if (st.memoCount > 0) "/${st.memoCount} " else " ")
            append(engineLabel(engine))
            if (st.speed != 1f) append("  ×").append(String.format(java.util.Locale.US, "%.2f", st.speed))
            if (st.sleepAt > 0) append("  ☾").append(((st.sleepAt - System.currentTimeMillis()) / 60000 + 1).coerceAtLeast(0)).append("m")
        }
        Text(extra, color = sk.ink.copy(alpha = 0.6f), fontFamily = RetroFonts.vcr, fontSize = 13.sp)
    }
}

@Composable
private fun Chip(text: String, on: Boolean, sk: DeckSkin, onClick: () -> Unit) {
    Text(
        text, fontFamily = RetroFonts.brand, fontSize = 11.sp, letterSpacing = 1.sp,
        color = if (on) Color(0xFF221505) else sk.ink.copy(alpha = 0.8f),
        modifier = Modifier.clip(RoundedCornerShape(4.dp)).background(if (on) sk.accent else Color.Black.copy(alpha = 0.25f))
            .clickable { Clicker.click(); onClick() }.padding(horizontal = 6.dp, vertical = 2.dp),
    )
}

/** Tape-position bar: drag or tap to seek, A/B markers shown. */
@Composable
private fun TapeScrubber(progress: Float, durationMs: Long, sk: DeckSkin, a: Long, b: Long, onSeek: (Float) -> Unit) {
    var dragging by remember { mutableStateOf<Float?>(null) }
    val p = dragging ?: progress
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(Formats.time((p * durationMs).toLong()), color = sk.ink.copy(alpha = 0.85f), fontFamily = RetroFonts.vcr, fontSize = 15.sp)
        Canvas(
            Modifier.weight(1f).height(22.dp).padding(horizontal = 8.dp)
                .pointerInput(durationMs) {
                    detectTapGestures { onSeek((it.x / size.width).coerceIn(0f, 1f)) }
                }
                .pointerInput(durationMs) {
                    detectHorizontalDragGestures(
                        onDragStart = { dragging = (it.x / size.width).coerceIn(0f, 1f) },
                        onDragEnd = { dragging?.let(onSeek); dragging = null },
                        onDragCancel = { dragging = null },
                    ) { change, _ -> dragging = (change.position.x / size.width).coerceIn(0f, 1f) }
                }
        ) {
            val y = size.height / 2
            drawRoundRect(Color.Black.copy(alpha = 0.45f), Offset(0f, y - 4f), Size(size.width, 8f), CornerRadius(4f))
            drawRoundRect(sk.accent, Offset(0f, y - 4f), Size(size.width * p, 8f), CornerRadius(4f))
            if (durationMs > 0) {
                if (a >= 0) drawLine(Color.White, Offset(size.width * a / durationMs, 0f), Offset(size.width * a / durationMs, size.height), 3f)
                if (b >= 0) drawLine(Color.White, Offset(size.width * b / durationMs, 0f), Offset(size.width * b / durationMs, size.height), 3f)
            }
            drawCircle(Color.White, 9f, Offset(size.width * p, y))
        }
        Text(Formats.time(durationMs), color = sk.ink.copy(alpha = 0.85f), fontFamily = RetroFonts.vcr, fontSize = 15.sp)
    }
}
