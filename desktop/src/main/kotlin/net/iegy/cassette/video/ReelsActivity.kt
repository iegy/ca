package net.iegy.cassette.video

import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import net.iegy.cassette.R
import net.iegy.cassette.core.Prefs
import net.iegy.cassette.desktop.MasterVolume
import net.iegy.cassette.desktop.engine.Natives
import net.iegy.cassette.playback.PlayerConnection
import net.iegy.cassette.ui.common.JisrPrompt
import net.iegy.cassette.ui.common.RetroFonts
import net.iegy.cassette.ui.common.rememberArt

/** Continuous viewing on Windows: wheel / arrow keys / drag for the next video, all local. */
class ReelsActivity {
    companion object {
        var items: List<VideoItem> = emptyList()
        var start = 0
        val open = MutableStateFlow(false)
        /** Page changes from the keyboard. */
        val step = MutableStateFlow(0 to 0L)
        fun open(ctx: Context, list: List<VideoItem>, startAt: Int) {
            items = list; start = startAt.coerceIn(0, (list.size - 1).coerceAtLeast(0))
            PlayerConnection.pause()
            open.value = true
        }
        fun close() { open.value = false }
    }
}

private class ReelsListener : EngineListener {
    @Volatile var ended = 0
    @Volatile var failed = false
    override fun onStateChanged() {}
    override fun onEnded() { ended++ }
    override fun onError(message: String) { failed = true }
    override fun onVideoSize(width: Int, height: Int) {}
    override fun onTracksChanged() {}
}

@Composable
fun Reels() {
    val items = ReelsActivity.items
    if (items.isEmpty()) return
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val pager = rememberPagerState(ReelsActivity.start) { items.size }
    val scope = rememberCoroutineScope()
    val listener = remember { ReelsListener() }
    val engine = remember { runCatching<VideoEngine> { if (Natives.mpvDir != null) MpvEngine(listener) else VlcEngine(listener) }.getOrNull() }
    DisposableEffect(Unit) { onDispose { engine?.release() } }
    var playing by remember { mutableStateOf(true) }
    var muted by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }
    var autoNext by remember { mutableStateOf(Prefs.reelsAutoNext) }
    var laterVer by remember { mutableIntStateOf(0) }
    var failed by remember { mutableStateOf(false) }
    var noJisr by remember { mutableStateOf(false) }
    if (noJisr) JisrPrompt { noJisr = false }

    LaunchedEffect(pager.settledPage) {
        val it = items[pager.settledPage]
        failed = false; listener.failed = false
        engine?.open(it.uri, it.title, 0, emptyList())
        playing = true
    }
    val stepReq by ReelsActivity.step.let { androidx.compose.runtime.produceState(0 to 0L) { it.collect { v -> value = v } } }
    LaunchedEffect(stepReq) {
        val (d, _) = stepReq
        if (d != 0) pager.animateScrollToPage((pager.currentPage + d).coerceIn(0, items.size - 1))
    }
    LaunchedEffect(Unit) {
        var seenEnd = 0
        while (true) {
            val e = engine
            if (e != null) {
                val d = e.duration
                progress = if (d > 0) (e.position.toFloat() / d).coerceIn(0f, 1f) else 0f
                failed = listener.failed
                if (listener.ended != seenEnd) {
                    seenEnd = listener.ended
                    if (autoNext && pager.currentPage + 1 < items.size) scope.launch { pager.animateScrollToPage(pager.currentPage + 1) }
                    else { e.seek(0); e.play() }
                }
            }
            delay(200)
        }
    }
    LaunchedEffect(muted) { engine?.setBoost(if (muted) 0 else 100) }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        VerticalPager(pager, Modifier.fillMaxSize(), beyondViewportPageCount = 1) { page ->
            val item = items[page]
            Box(Modifier.fillMaxSize().background(Color.Black)
                .pointerInput(page) {
                    detectTapGestures(
                        onTap = { engine?.let { if (it.isPlaying) { it.pause(); playing = false } else { it.play(); playing = true } } },
                        onLongPress = { engine?.setSpeed(2f) },
                        onPress = { tryAwaitRelease(); engine?.setSpeed(1f) },
                    )
                }
            ) {
                if (page == pager.settledPage && engine != null) {
                    Canvas(Modifier.fillMaxSize()) {
                        engine.frames.version.longValue
                        val img = engine.frames.latest ?: return@Canvas
                        val s = minOf(size.width / img.width, size.height / img.height)
                        val w = img.width * s; val h = img.height * s
                        drawImage(img, IntOffset.Zero, IntSize(img.width, img.height), IntOffset(((size.width - w) / 2).toInt(), ((size.height - h) / 2).toInt()), IntSize(w.toInt(), h.toInt()))
                    }
                } else {
                    val thumb by rememberArt(item.uri, 480, 0)
                    thumb?.let { Image(it, null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize()) }
                }
                if (page == pager.settledPage && failed) {
                    Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(stringResource(R.string.reels_failed), color = Color.White, fontSize = 15.sp)
                        Text(stringResource(R.string.reels_open_full), color = Color(0xFF1B1A1F), fontFamily = RetroFonts.brand, fontSize = 16.sp,
                            modifier = Modifier.padding(top = 10.dp).clip(RoundedCornerShape(8.dp)).background(Color(0xFFF2A93B))
                                .clickable { ReelsActivity.close(); VideoQueue.open(ctx, items, page) }.padding(horizontal = 14.dp, vertical = 6.dp))
                    }
                }
                Column(Modifier.align(Alignment.BottomStart).padding(start = 16.dp, end = 80.dp, bottom = 28.dp)) {
                    Text(item.title, color = Color.White, fontFamily = RetroFonts.ui, fontSize = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    item.path?.let { p -> Text(java.io.File(p).parentFile?.name ?: "", color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp) }
                }
            }
        }
        AnimatedVisibility(!playing, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.align(Alignment.Center)) {
            Icon(Icons.Default.PlayArrow, null, tint = Color.White.copy(alpha = 0.85f), modifier = Modifier.size(96.dp))
        }
        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { ReelsActivity.close() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null, tint = Color.White) }
            Text("${pager.currentPage + 1}/${items.size}", color = Color.White, fontFamily = RetroFonts.vcr, fontSize = 20.sp, modifier = Modifier.weight(1f))
            Text(
                if (autoNext) stringResource(R.string.reels_auto) else stringResource(R.string.reels_loop),
                color = Color.White, fontFamily = RetroFonts.ui, fontSize = 13.sp,
                modifier = Modifier.clip(RoundedCornerShape(14.dp)).background(Color.White.copy(alpha = 0.18f))
                    .clickable { autoNext = !autoNext; Prefs.reelsAutoNext = autoNext }.padding(horizontal = 12.dp, vertical = 5.dp),
            )
        }
        val cur = items.getOrNull(pager.currentPage)
        Column(
            Modifier.align(Alignment.BottomEnd).padding(end = 10.dp, bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp), horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val key = cur?.let { net.iegy.cassette.core.MediaRepository.playUri(it.uri, it.path).toString() }
            val later = remember(laterVer, key) { key != null && key in Prefs.watchLater }
            Side(Icons.Default.Schedule, if (later) Color(0xFFF2A93B) else Color.White, stringResource(R.string.watch_later)) {
                key?.let { Prefs.watchLater = if (later) Prefs.watchLater - it else listOf(it) + Prefs.watchLater; laterVer++ }
            }
            Side(if (muted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp, Color.White, "") { muted = !muted }
            Side(Icons.Default.Share, Color.White, stringResource(R.string.share_jisr)) {
                cur?.let { if (!net.iegy.cassette.core.Share.viaJisr(ctx, listOf(it.uri), it.mime ?: "video/*")) noJisr = true }
            }
            Side(Icons.Default.Fullscreen, Color.White, stringResource(R.string.reels_open_full)) {
                engine?.pause(); ReelsActivity.close(); VideoQueue.open(ctx, items, pager.currentPage)
            }
        }
        Canvas(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(18.dp)
                .pointerInput(Unit) { detectTapGestures { o -> engine?.let { e -> val d = e.duration; if (d > 0) e.seek((o.x / size.width * d).toLong()) } } }
        ) {
            val y = size.height - 4f
            drawRect(Color.White.copy(alpha = 0.25f), Offset(0f, y), Size(size.width, 3f))
            drawRect(Color(0xFFF2A93B), Offset(0f, y), Size(size.width * progress, 3f))
        }
    }
    @Suppress("unused") val keep = MasterVolume
}

@Composable
private fun Side(icon: ImageVector, tint: Color, label: String, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        IconButton(onClick = onClick, modifier = Modifier.size(50.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.35f))) {
            Icon(icon, null, tint = tint, modifier = Modifier.size(28.dp))
        }
        if (label.isNotEmpty()) Text(label, color = Color.White, fontSize = 10.sp, maxLines = 1)
    }
}
