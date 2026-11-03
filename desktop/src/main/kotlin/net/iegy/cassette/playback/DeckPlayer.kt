package net.iegy.cassette.playback

import android.net.Uri
import androidx.media3.common.Player
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.swing.Swing
import net.iegy.cassette.core.Formats
import net.iegy.cassette.core.Playable
import net.iegy.cassette.core.Prefs
import net.iegy.cassette.core.Stats
import net.iegy.cassette.desktop.MasterVolume
import net.iegy.cassette.desktop.engine.Natives

/**
 * The deck's queue and transport on Windows (what MediaSession + ExoPlayer/VlcPlayer do on Android):
 * repeat, shuffle, speed, per-file resume and speed for books/Quran, fades, play counts, engine fallback.
 */
object DeckPlayer {
    private val main = CoroutineScope(SupervisorJob() + Dispatchers.Swing)
    var items: List<Playable> = emptyList(); private set
    var index = 0; private set
    var repeatMode = Player.REPEAT_MODE_OFF; private set
    var shuffle = false; private set
    private var order: List<Int> = emptyList()
    var speed = 1f; private set
    var pitch = 1f; private set
    var volume = 1f; private set
    var error: String? = null; private set
    private var backend: AudioBackend? = null
    val listeners = mutableListOf<() -> Unit>()

    private fun changed() = main.launch { listeners.forEach { it() } }

    private fun wantVlc(p: Playable): Boolean = Natives.mpvDir == null || Formats.preferVlc(p.uri, p.uri.lastPathSegment ?: p.title, false)

    private fun backendFor(vlc: Boolean): AudioBackend {
        val cur = backend
        if (cur != null && (cur.name == "VLC") == vlc) return cur
        cur?.release()
        val b = runCatching { if (vlc) VlcAudio() else MpvAudio() }.getOrElse { if (vlc) MpvAudio() else VlcAudio() }
        b.onChanged = { changed() }
        b.onEnded = { main.launch { onEnded() } }
        b.onError = { msg -> main.launch { onError(msg) } }
        backend = b
        AudioService.engine.value = b.name
        b.setRate(speed, pitch)
        applyVolume()
        return b
    }

    fun setItems(list: List<Playable>, start: Int, startPos: Long, play: Boolean) {
        items = list
        index = start.coerceIn(0, (list.size - 1).coerceAtLeast(0))
        rebuildOrder()
        openCurrent(startPos, play)
    }

    fun add(list: List<Playable>) {
        if (items.isEmpty()) { setItems(list, 0, 0, false); return }
        items = items + list
        rebuildOrder(); changed()
    }

    fun removeAt(i: Int) {
        if (i !in items.indices) return
        val wasCurrent = i == index
        items = items.toMutableList().also { it.removeAt(i) }
        if (i < index) index--
        rebuildOrder()
        if (items.isEmpty()) stop() else if (wasCurrent) { index = index.coerceAtMost(items.size - 1); openCurrent(0, isPlaying) }
        changed()
    }

    private fun rebuildOrder() {
        order = if (shuffle) (items.indices - index).shuffled().let { listOf(index) + it } else items.indices.toList()
    }

    private var countedFor = ""
    private var heardMs = 0L
    private var counted = false

    private fun openCurrent(startPos: Long, play: Boolean) {
        val p = items.getOrNull(index) ?: return
        error = null
        val b = backendFor(wantVlc(p))
        // Books / Quran remember the speed of every file.
        if (Prefs.deckMode != 0) Prefs.speedFor(p.uri.toString()).takeIf { it > 0f }?.let { speed = it; b.setRate(speed, pitch) }
        val start = if (startPos == 0L && Prefs.deckMode != 0) Prefs.resumePos(p.uri.toString()) else startPos
        b.open(p.uri, start, play)
        countedFor = p.uri.toString(); heardMs = 0; counted = false
        changed()
    }

    private fun onEnded() {
        when {
            repeatMode == Player.REPEAT_MODE_ONE -> openCurrent(0, true)
            hasNext() -> { next(); }
            repeatMode == Player.REPEAT_MODE_ALL && items.isNotEmpty() -> { index = order.firstOrNull() ?: 0; openCurrent(0, true) }
            else -> changed()
        }
    }

    private fun onError(msg: String) {
        val b = backend ?: return
        // Mo1 failed: libVLC almost certainly can.
        if (b.name == "EXO") {
            val pos = b.position
            backendFor(true).open(items[index].uri, pos, true)
        } else { error = msg; changed() }
    }

    private fun pos(i: Int) = order.indexOf(i)
    fun hasNext() = pos(index) in 0 until order.size - 1
    fun next() {
        if (items.isEmpty()) return
        val p = pos(index)
        index = when {
            p in 0 until order.size - 1 -> order[p + 1]
            repeatMode == Player.REPEAT_MODE_ALL -> order.first()
            else -> return
        }
        openCurrent(0, true)
    }
    fun previous() {
        if (items.isEmpty()) return
        val p = pos(index)
        index = if (p > 0) order[p - 1] else if (repeatMode == Player.REPEAT_MODE_ALL) order.last() else { seekTo(0); return }
        openCurrent(0, true)
    }
    fun jumpTo(i: Int) { if (i in items.indices) { index = i; openCurrent(0, true) } }

    fun play() { val b = backend ?: return; if (items.isNotEmpty() && b.duration == 0L && !b.isPlaying && b.position == 0L) openCurrent(0, true) else b.play(); changed() }
    fun pause() { backend?.pause(); changed() }
    fun stop() { backend?.stop(); items = emptyList(); index = 0; changed() }
    fun seekTo(ms: Long) { backend?.seek(ms); changed() }

    fun setRepeat(m: Int) { repeatMode = m; changed() }
    fun setShuffleOn(on: Boolean) { shuffle = on; rebuildOrder(); changed() }
    fun setRate(s: Float, p: Float) { speed = s; pitch = p; backend?.setRate(s, p); changed() }
    fun setVolumeLevel(v: Float) { volume = v.coerceIn(0f, 1f); applyVolume() }

    @Volatile private var fade = 1f
    private fun applyVolume() { backend?.setVolume(volume * fade * AudioService.duck * MasterVolume.value.value) }

    val position: Long get() = backend?.position ?: 0
    val duration: Long get() = backend?.duration ?: 0
    val isPlaying: Boolean get() = backend?.isPlaying == true
    val buffering: Boolean get() = backend?.buffering == true
    val current: Playable? get() = items.getOrNull(index)

    init {
        MasterVolume.listeners += { applyVolume() }
        // Fades, play counts and the books/Quran bookmark — the Android AudioService loop.
        main.launch {
            while (isActive) {
                val b = backend
                if (b != null && b.isPlaying) {
                    heardMs += 80
                    if (!counted && heardMs >= 30_000) { counted = true; Stats.recordPlay(countedFor) }
                    if (Prefs.deckMode != 0 && heardMs % 4000 < 80) Prefs.saveResume(countedFor, b.position, b.duration)
                    val f = Prefs.fadeSeconds * 1000L
                    val dur = b.duration; val p = b.position
                    var v = 1f
                    if (f > 0 && dur > f * 3) {
                        if (p < f) v = (p.toFloat() / f).coerceIn(0.05f, 1f) else if (dur - p < f) v = ((dur - p).toFloat() / f).coerceIn(0f, 1f)
                    }
                    fade = v
                    applyVolume()
                }
                delay(80)
            }
        }
    }

    @Suppress("unused") private fun u(x: Uri) = x
}
