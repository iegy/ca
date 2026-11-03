package net.iegy.cassette.playback

import android.content.Context
import android.net.Uri
import androidx.media3.common.Player
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.swing.Swing
import net.iegy.cassette.core.Playable
import net.iegy.cassette.core.Prefs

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
    val memoCount: Int = 0,
    val memoDone: Int = 0,
    val memoGapSec: Int = 0,
    val memoAdvance: Boolean = false,
    val memoWaiting: Boolean = false,
    val sleepAt: Long = 0,
    val error: String? = null,
)

/** Same API as on Android; here it talks to [DeckPlayer] directly instead of a MediaController. */
object PlayerConnection {
    private val scope = CoroutineScope(SupervisorJob() + kotlinx.coroutines.Dispatchers.Swing)
    private val _state = MutableStateFlow(DeckState())
    val state: StateFlow<DeckState> = _state
    private var ticker: Job? = null
    @Volatile private var segmentGuardUntil = 0L
    private var sleepJob: Job? = null
    private val c = DeckPlayer

    fun connect(ctx: Context? = null) {
        if (ticker != null) return
        c.listeners += { refresh() }
        refresh()
        ticker = scope.launch {
            while (isActive) {
                val s0 = _state.value
                if (s0.abB > 0 && s0.abA >= 0 && !s0.memoWaiting && System.currentTimeMillis() > segmentGuardUntil && c.position >= s0.abB) {
                    segmentGuardUntil = System.currentTimeMillis() + 900
                    onSegmentEnd(s0)
                }
                val s = _state.value
                _state.value = s.copy(positionMs = c.position, durationMs = c.duration, isPlaying = c.isPlaying, buffering = c.buffering)
                delay(if (_state.value.isPlaying) 200 else 600)
            }
        }
    }

    private fun refresh() {
        val prev = _state.value
        val cur = c.current
        _state.value = prev.copy(
            connected = true,
            hasTape = c.items.isNotEmpty(),
            title = cur?.title ?: "",
            artist = cur?.subtitle ?: "",
            album = "",
            artUri = cur?.artUri,
            isPlaying = c.isPlaying,
            buffering = c.buffering,
            positionMs = c.position,
            durationMs = c.duration,
            index = c.index,
            queue = c.items.map { QueueItem(it.title, it.subtitle, it.uri.toString()) },
            repeat = c.repeatMode,
            shuffle = c.shuffle,
            speed = c.speed,
            pitch = c.pitch,
            error = c.error,
            abA = if (prev.index != c.index) -1 else prev.abA,
            abB = if (prev.index != c.index) -1 else prev.abB,
            memoDone = if (prev.index != c.index) 0 else prev.memoDone,
        )
    }

    private fun onSegmentEnd(s: DeckState) {
        if (s.memoCount == 0) { c.seekTo(s.abA); return }
        val done = s.memoDone + 1
        if (s.memoCount < 0 || done < s.memoCount) {
            if (s.memoGapSec > 0) {
                c.pause()
                _state.value = s.copy(memoDone = done, memoWaiting = true)
                scope.launch {
                    delay(s.memoGapSec * 1000L)
                    segmentGuardUntil = System.currentTimeMillis() + 900
                    c.seekTo(s.abA); c.play()
                    _state.value = _state.value.copy(memoWaiting = false)
                }
            } else { c.seekTo(s.abA); _state.value = s.copy(memoDone = done) }
        } else if (s.memoAdvance) {
            val len = s.abB - s.abA
            val dur = c.duration.takeIf { it > 0 } ?: Long.MAX_VALUE
            if (s.abB + 1000 >= dur) _state.value = s.copy(abA = -1, abB = -1, memoDone = 0)
            else if (s.memoGapSec > 0) {
                c.pause()
                _state.value = s.copy(abA = s.abB, abB = (s.abB + len).coerceAtMost(dur), memoDone = 0, memoWaiting = true)
                scope.launch {
                    delay(s.memoGapSec * 1000L)
                    segmentGuardUntil = System.currentTimeMillis() + 900
                    c.play(); _state.value = _state.value.copy(memoWaiting = false)
                }
            } else _state.value = s.copy(abA = s.abB, abB = (s.abB + len).coerceAtMost(dur), memoDone = 0)
        } else _state.value = s.copy(abA = -1, abB = -1, memoDone = 0)
    }

    fun markA() { _state.value = _state.value.copy(abA = c.position, abB = -1, memoDone = 0) }
    fun markB() {
        val s = _state.value
        if (s.abA >= 0 && c.position > s.abA + 500) {
            segmentGuardUntil = System.currentTimeMillis() + 900
            _state.value = s.copy(abB = c.position, memoDone = 0)
            c.seekTo(s.abA)
        }
    }
    fun setMemo(count: Int = _state.value.memoCount, gapSec: Int = _state.value.memoGapSec, advance: Boolean = _state.value.memoAdvance) {
        _state.value = _state.value.copy(memoCount = count, memoGapSec = gapSec, memoAdvance = advance, memoDone = 0)
    }
    fun clearMemo() { _state.value = _state.value.copy(abA = -1, abB = -1, memoDone = 0, memoWaiting = false, memoCount = 0) }

    fun play(ctx: Context?, list: List<Playable>, start: Int = 0, startPosMs: Long = 0) {
        if (list.isEmpty()) return
        connect(ctx)
        c.setItems(list, start, startPosMs, true)
        net.iegy.cassette.desktop.MainWindow.showDeck()
    }

    fun enqueue(ctx: Context?, list: List<Playable>) { connect(ctx); c.add(list) }
    fun playPause() { if (c.isPlaying) c.pause() else c.play() }
    fun pause() { c.pause() }
    fun next() { c.next() }
    fun previous() { if (c.position > 4000) c.seekTo(0) else c.previous() }
    fun seekTo(ms: Long) { c.seekTo(ms.coerceAtLeast(0)) }
    fun seekBy(ms: Long) { c.seekTo((c.position + ms).coerceIn(0, maxOf(0, c.duration))) }
    fun jumpTo(index: Int) { c.jumpTo(index) }
    fun removeAt(index: Int) { c.removeAt(index) }
    fun eject() { c.stop(); _state.value = _state.value.copy(abA = -1, abB = -1) }
    fun cycleRepeat() {
        c.setRepeat(when (c.repeatMode) { Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL; Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE; else -> Player.REPEAT_MODE_OFF })
    }
    fun setShuffle(on: Boolean) { c.setShuffleOn(on) }
    fun toggleShuffle() { c.setShuffleOn(!c.shuffle) }
    fun setSpeed(speed: Float, pitch: Float) {
        c.setRate(speed, pitch)
        if (Prefs.deckMode != 0) currentUri()?.let { Prefs.setSpeedFor(it.toString(), speed) }
    }
    fun setVolume(v: Float) { c.setVolumeLevel(v) }
    fun volume(): Float = c.volume

    fun abRepeat() {
        val s = _state.value
        val pos = c.position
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
            for (i in 1..16) { AudioService.duck = 1f - i / 16f; delay(500) }
            c.pause()
            delay(300)
            AudioService.duck = 1f
            _state.value = _state.value.copy(sleepAt = 0)
        }
    }

    fun previewState(s: DeckState) { _state.value = s }
    fun currentIsPlaying(): Boolean = c.isPlaying
    fun currentUri(): Uri? = c.current?.uri
    fun currentPosition(): Long = c.position
}
