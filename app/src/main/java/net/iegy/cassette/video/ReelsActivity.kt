package net.iegy.cassette.video

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.ViewGroup
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.annotation.OptIn
import androidx.appcompat.app.AppCompatActivity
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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import net.iegy.cassette.R
import net.iegy.cassette.core.Prefs
import net.iegy.cassette.playback.ExoFactory
import net.iegy.cassette.playback.PlayerConnection
import net.iegy.cassette.ui.common.CassetteTheme
import net.iegy.cassette.ui.common.JisrPrompt
import net.iegy.cassette.ui.common.RetroFonts
import net.iegy.cassette.ui.common.rememberArt

/** Continuous viewing: swipe up for the next of your own videos (TikTok-style, all local). */
@OptIn(UnstableApi::class)
class ReelsActivity : AppCompatActivity() {
    private lateinit var player: ExoPlayer
    private lateinit var pv: PlayerView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        if (items.isEmpty()) { finish(); return }
        PlayerConnection.pause()
        player = ExoFactory.videoPlayer(this)
        pv = PlayerView(this).apply {
            useController = false
            player = this@ReelsActivity.player
            resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
            setShutterBackgroundColor(android.graphics.Color.BLACK)
        }
        setContent { CassetteTheme { Reels(this, player, pv) } }
    }

    override fun onStop() { super.onStop(); if (::player.isInitialized) player.pause() }
    override fun onStart() { super.onStart(); if (::player.isInitialized && player.mediaItemCount > 0) player.play() }
    override fun onDestroy() { if (::player.isInitialized) player.release(); super.onDestroy() }

    companion object {
        var items: List<VideoItem> = emptyList()
        var start = 0
        fun open(ctx: Context, list: List<VideoItem>, startAt: Int) {
            items = list; start = startAt.coerceIn(0, (list.size - 1).coerceAtLeast(0))
            ctx.startActivity(Intent(ctx, ReelsActivity::class.java))
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun Reels(act: ReelsActivity, player: ExoPlayer, pv: PlayerView) {
    val items = ReelsActivity.items
    val pager = rememberPagerState(ReelsActivity.start) { items.size }
    val scope = rememberCoroutineScope()
    var playing by remember { mutableStateOf(true) }
    var muted by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }
    var autoNext by remember { mutableStateOf(Prefs.reelsAutoNext) }
    var laterVer by remember { mutableIntStateOf(0) }
    var failed by remember { mutableStateOf(false) }
    var noJisr by remember { mutableStateOf(false) }
    if (noJisr) JisrPrompt { noJisr = false }

    // Load the video of the page that settled.
    LaunchedEffect(pager.settledPage) {
        val it = items[pager.settledPage]
        failed = false
        player.setMediaItem(MediaItem.fromUri(it.uri))
        player.repeatMode = if (autoNext) Player.REPEAT_MODE_OFF else Player.REPEAT_MODE_ONE
        player.prepare()
        player.play()
        playing = true
    }
    LaunchedEffect(autoNext) { player.repeatMode = if (autoNext) Player.REPEAT_MODE_OFF else Player.REPEAT_MODE_ONE }
    LaunchedEffect(Unit) {
        player.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_ENDED && autoNext && pager.currentPage + 1 < items.size)
                    scope.launch { pager.animateScrollToPage(pager.currentPage + 1) }
            }
            override fun onPlayerError(error: PlaybackException) { failed = true }
        })
        while (true) {
            val d = player.duration
            progress = if (d > 0) (player.currentPosition.toFloat() / d).coerceIn(0f, 1f) else 0f
            delay(200)
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        VerticalPager(pager, Modifier.fillMaxSize(), beyondViewportPageCount = 1) { page ->
            val item = items[page]
            Box(Modifier.fillMaxSize().background(Color.Black)
                .pointerInput(page) {
                    detectTapGestures(
                        onTap = { if (player.isPlaying) { player.pause(); playing = false } else { player.play(); playing = true } },
                        onLongPress = { player.setPlaybackSpeed(2f) },
                        onPress = { tryAwaitRelease(); player.setPlaybackSpeed(1f) },
                    )
                }
            ) {
                if (page == pager.settledPage) {
                    AndroidView(factory = { (pv.parent as? ViewGroup)?.removeView(pv); pv }, modifier = Modifier.fillMaxSize())
                } else {
                    val thumb by rememberArt(item.uri, 480, 0)
                    thumb?.let { Image(it, null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize()) }
                }
                if (page == pager.settledPage && failed) {
                    Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(stringResource(R.string.reels_failed), color = Color.White, fontSize = 15.sp)
                        Text(stringResource(R.string.reels_open_full), color = Color(0xFF1B1A1F), fontFamily = RetroFonts.brand, fontSize = 16.sp,
                            modifier = Modifier.padding(top = 10.dp).clip(RoundedCornerShape(8.dp)).background(Color(0xFFF2A93B))
                                .clickable { VideoQueue.open(act, items, page) }.padding(horizontal = 14.dp, vertical = 6.dp))
                    }
                }
                // Title & folder, bottom-left.
                Column(Modifier.align(Alignment.BottomStart).windowInsetsPadding(WindowInsets.safeDrawing).padding(start = 16.dp, end = 80.dp, bottom = 28.dp)) {
                    Text(item.title, color = Color.White, fontFamily = RetroFonts.ui, fontSize = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    item.path?.let { p -> Text(java.io.File(p).parentFile?.name ?: "", color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp) }
                }
            }
        }

        AnimatedVisibility(!playing, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.align(Alignment.Center)) {
            Icon(Icons.Default.PlayArrow, null, tint = Color.White.copy(alpha = 0.85f), modifier = Modifier.size(96.dp))
        }

        // Top bar.
        Row(Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing).padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { act.finish() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null, tint = Color.White) }
            Text("${pager.currentPage + 1}/${items.size}", color = Color.White, fontFamily = RetroFonts.vcr, fontSize = 20.sp, modifier = Modifier.weight(1f))
            Text(
                if (autoNext) stringResource(R.string.reels_auto) else stringResource(R.string.reels_loop),
                color = Color.White, fontFamily = RetroFonts.ui, fontSize = 13.sp,
                modifier = Modifier.clip(RoundedCornerShape(14.dp)).background(Color.White.copy(alpha = 0.18f))
                    .clickable { autoNext = !autoNext; Prefs.reelsAutoNext = autoNext }.padding(horizontal = 12.dp, vertical = 5.dp),
            )
        }

        // Side actions.
        val cur = items.getOrNull(pager.currentPage)
        Column(
            Modifier.align(Alignment.BottomEnd).windowInsetsPadding(WindowInsets.safeDrawing).padding(end = 10.dp, bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp), horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val key = cur?.let { net.iegy.cassette.core.MediaRepository.playUri(it.uri, it.path).toString() }
            val later = remember(laterVer, key) { key != null && key in Prefs.watchLater }
            Side(Icons.Default.Schedule, if (later) Color(0xFFF2A93B) else Color.White, stringResource(R.string.watch_later)) {
                key?.let { Prefs.watchLater = if (later) Prefs.watchLater - it else listOf(it) + Prefs.watchLater; laterVer++ }
            }
            Side(if (muted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp, Color.White, "") {
                muted = !muted; player.volume = if (muted) 0f else 1f
            }
            Side(Icons.Default.Share, Color.White, stringResource(R.string.share_jisr)) {
                cur?.let { if (!net.iegy.cassette.core.Share.viaJisr(act, listOf(it.uri), it.mime ?: "video/*")) noJisr = true }
            }
            Side(Icons.Default.Fullscreen, Color.White, stringResource(R.string.reels_open_full)) {
                player.pause(); VideoQueue.open(act, items, pager.currentPage)
            }
        }

        // Thin progress line at the very bottom; tap to seek.
        Canvas(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(18.dp)
                .pointerInput(Unit) { detectTapGestures { o -> val d = player.duration; if (d > 0) player.seekTo((o.x / size.width * d).toLong()) } }
        ) {
            val y = size.height - 4f
            drawRect(Color.White.copy(alpha = 0.25f), Offset(0f, y), Size(size.width, 3f))
            drawRect(Color(0xFFF2A93B), Offset(0f, y), Size(size.width * progress, 3f))
        }
    }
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
