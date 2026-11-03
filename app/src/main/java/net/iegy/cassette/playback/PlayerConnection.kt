package net.iegy.cassette.playback

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.os.Bundle
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.MoreExecutors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import net.iegy.cassette.core.Playable

data class QueueItem(val title: String, val artist: String, val uri: String = "")

data class DeckState(
    val connected: Boolean = false,
    val hasTape: Boolean = false,
    val title: String = "",
    val artist: String = "",
    val album: String = "",
    val artUri: Uri? = null,
    val isPlaying: Boolean = false,
    val buffering: Boolean = false,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val index: Int = 0,
    val queue: List<QueueItem> = emptyList(),
    val repeat: Int = Player.REPEAT_MODE_OFF,
    val shuffle: Boolean = false,
    val speed: Float = 1f,
    val pitch: Float = 1f,
    val abA: Long = -1,
    val abB: Long = -1,
    val sleepAt: Long = 0,
    val error: String? = null,
)

@UnstableApi
object PlayerConnection {
    private var controller: MediaController? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val _state = MutableStateFlow(DeckState())
    val state: StateFlow<DeckState> = _state
    private var ticker: Job? = null
    private var sleepJob: Job? = null
    private var pending: (() -> Unit)? = null
    private var connecting = false

    fun connect(ctx: Context) {
        if (controller != null || connecting) return
        connecting = true
        val token = SessionToken(ctx.applicationContext, ComponentName(ctx.applicationContext, AudioService::class.java))
        val future = MediaController.Builder(ctx.applicationContext, token).buildAsync()
        future.addListener({
            connecting = false
            val c = runCatching { future.get() }.getOrNull() ?: return@addListener
            controller = c
            c.addListener(object : Player.Listener {
                override fun onEvents(player: Player, events: Player.Events) = refresh()
            })
            refresh()
            startTicker()
            pending?.invoke(); pending = null
        }, MoreExecutors.directExecutor())
    }

    private fun withController(ctx: Context? = null, block: (MediaController) -> Unit) {
        val c = controller
        if (c != null) block(c) else {
            pending = { controller?.let(block) }
            ctx?.let { connect(it) }
        }
    }

    private fun startTicker() {
        ticker?.cancel()
        ticker = scope.launch {
            while (isActive) {
                val c = controller
                if (c != null) {
                    val s = _state.value
                    if (s.abB > 0 && s.abA >= 0 && c.currentPosition >= s.abB) c.seekTo(s.abA)
                    _state.value = s.copy(
                        positionMs = c.currentPosition.coerceAtLeast(0),
                        durationMs = c.duration.takeIf { it != C.TIME_UNSET } ?: 0,
                    )
                }
                delay(if (_state.value.isPlaying) 200 else 600)
            }
        }
    }

    private fun refresh() {
        val c = controller ?: return
        val md = c.mediaMetadata
        val queue = (0 until c.mediaItemCount).map {
            val m = c.getMediaItemAt(it).mediaMetadata
            QueueItem(m.title?.toString() ?: "", m.artist?.toString() ?: "", c.getMediaItemAt(it).mediaId)
        }
        val prev = _state.value
        _state.value = prev.copy(
            connected = true,
            hasTape = c.mediaItemCount > 0,
            title = md.title?.toString() ?: "",
            artist = md.artist?.toString() ?: "",
            album = md.albumTitle?.toString() ?: "",
            artUri = md.artworkUri,
            isPlaying = c.isPlaying,
            buffering = c.playbackState == Player.STATE_BUFFERING,
            positionMs = c.currentPosition.coerceAtLeast(0),
            durationMs = c.duration.takeIf { it != C.TIME_UNSET } ?: 0,
            index = c.currentMediaItemIndex,
            queue = queue,
            repeat = c.repeatMode,
            shuffle = c.shuffleModeEnabled,
            speed = c.playbackParameters.speed,
            pitch = c.playbackParameters.pitch,
            error = c.playerError?.message,
            abA = if (prev.index != c.currentMediaItemIndex) -1 else prev.abA,
            abB = if (prev.index != c.currentMediaItemIndex) -1 else prev.abB,
        )
    }

    fun toMediaItem(p: Playable): MediaItem {
        val extras = Bundle().apply {
            putString("name", if (net.iegy.cassette.core.Formats.ext(p.uri.toString()).isNotEmpty()) p.uri.lastPathSegment else p.title)
        }
        return MediaItem.Builder()
            .setMediaId(p.uri.toString())
            .setUri(p.uri)
            .setRequestMetadata(MediaItem.RequestMetadata.Builder().setMediaUri(p.uri).setExtras(extras).build())
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(p.title)
                    .setArtist(p.subtitle)
                    .setArtworkUri(p.artUri)
                    .setIsPlayable(true)
                    .setIsBrowsable(false)
                    .build()
            ).build()
    }

    fun play(ctx: Context, list: List<Playable>, start: Int = 0, startPosMs: Long = 0) {
        if (list.isEmpty()) return
        withController(ctx) { c ->
            c.setMediaItems(list.map(::toMediaItem), start.coerceIn(0, list.size - 1), startPosMs)
            c.prepare()
            c.play()
        }
    }

    fun enqueue(ctx: Context, list: List<Playable>) = withController(ctx) { c ->
        if (c.mediaItemCount == 0) { c.setMediaItems(list.map(::toMediaItem)); c.prepare() }
        else c.addMediaItems(list.map(::toMediaItem))
    }

    fun playPause() { controller?.let { if (it.isPlaying) it.pause() else { if (it.playbackState == Player.STATE_IDLE) it.prepare(); it.play() } } }
    fun pause() { controller?.pause() }
    fun next() { controller?.seekToNextMediaItem() }
    fun previous() {
        controller?.let { if (it.currentPosition > 4000) it.seekTo(0) else it.seekToPreviousMediaItem() }
    }
    fun seekTo(ms: Long) { controller?.seekTo(ms.coerceAtLeast(0)) }
    fun seekBy(ms: Long) { controller?.let { it.seekTo((it.currentPosition + ms).coerceIn(0, maxOf(0, it.duration))) } }
    fun jumpTo(index: Int) { controller?.let { it.seekTo(index, 0); it.play() } }
    fun removeAt(index: Int) { controller?.removeMediaItem(index) }

    fun eject() {
        controller?.let { it.stop(); it.clearMediaItems() }
        _state.value = _state.value.copy(abA = -1, abB = -1)
    }

    fun cycleRepeat() {
        controller?.let {
            it.repeatMode = when (it.repeatMode) {
                Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                else -> Player.REPEAT_MODE_OFF
            }
        }
    }

    fun toggleShuffle() { controller?.let { it.shuffleModeEnabled = !it.shuffleModeEnabled } }
    fun setSpeed(speed: Float, pitch: Float) { controller?.playbackParameters = PlaybackParameters(speed, pitch) }
    fun setVolume(v: Float) { controller?.volume = v.coerceIn(0f, 1f) }
    fun volume(): Float = controller?.volume ?: 1f

    /** A-B repeat: first call marks A, second B, third clears. */
    fun abRepeat() {
        val s = _state.value
        val pos = controller?.currentPosition ?: return
        _state.value = when {
            s.abA < 0 -> s.copy(abA = pos, abB = -1)
            s.abB < 0 && pos > s.abA + 500 -> s.copy(abB = pos)
            else -> s.copy(abA = -1, abB = -1)
        }
    }

    fun sleepIn(minutes: Int) {
        sleepJob?.cancel()
        if (minutes <= 0) { _state.value = _state.value.copy(sleepAt = 0); return }
        val at = System.currentTimeMillis() + minutes * 60_000L
        _state.value = _state.value.copy(sleepAt = at)
        sleepJob = scope.launch {
            delay(minutes * 60_000L - 8000)
            // Gentle 8-second fade like a deck winding down.
            for (i in 1..16) { AudioService.duck = 1f - i / 16f; delay(500) }
            controller?.pause()
            delay(300)
            AudioService.duck = 1f
            _state.value = _state.value.copy(sleepAt = 0)
        }
    }

    /** For screenshot tests only. */
    fun previewState(s: DeckState) { _state.value = s }

    fun currentIsPlaying(): Boolean = controller?.isPlaying == true
    fun currentUri(): Uri? = controller?.currentMediaItem?.mediaId?.let { Uri.parse(it) }
    fun currentPosition(): Long = controller?.currentPosition ?: 0
}
