package net.iegy.cassette.playback

import android.content.Context
import android.os.Looper
import android.os.ParcelFileDescriptor
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.common.util.UnstableApi
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import org.videolan.libvlc.MediaPlayer
import kotlin.random.Random

/**
 * libVLC wrapped as a Media3 [Player] so the MediaSession, notification, lock screen
 * and the deck UI work identically whichever engine is decoding.
 */
@UnstableApi
class VlcPlayer(private val ctx: Context) : SimpleBasePlayer(Looper.getMainLooper()) {
    private val lib = Vlc.audio(ctx)
    private val mp = MediaPlayer(lib)
    private val fds = mutableListOf<ParcelFileDescriptor>()

    private var items: MutableList<MediaItem> = mutableListOf()
    private var index = 0
    private var playWhenReady = false
    private var playbackState = Player.STATE_IDLE
    private var repMode = Player.REPEAT_MODE_OFF
    private var shuffle = false
    private var speed = 1f
    private var volume = 1f
    private var durationMs = C.TIME_UNSET
    private var error: PlaybackException? = null
    private var pendingSeek = -1L
    private var eq: MediaPlayer.Equalizer? = null
    private val fxListener: () -> Unit = { applyEq() }

    init {
        mp.setEventListener { e ->
            when (e.type) {
                MediaPlayer.Event.Playing -> {
                    playbackState = Player.STATE_READY
                    if (pendingSeek > 0) { mp.setTime(pendingSeek, false); pendingSeek = -1 }
                    invalidateState()
                }
                MediaPlayer.Event.Buffering -> {
                    if (e.buffering < 100f && playbackState != Player.STATE_READY) {
                        playbackState = Player.STATE_BUFFERING; invalidateState()
                    }
                }
                MediaPlayer.Event.LengthChanged -> { durationMs = e.lengthChanged; invalidateState() }
                MediaPlayer.Event.Paused, MediaPlayer.Event.Stopped -> invalidateState()
                MediaPlayer.Event.EndReached -> onEnded()
                MediaPlayer.Event.EncounteredError -> {
                    error = PlaybackException("libVLC could not play this file", null, PlaybackException.ERROR_CODE_DECODING_FAILED)
                    playbackState = Player.STATE_IDLE
                    invalidateState()
                }
            }
        }
        AudioFx.listeners += fxListener
    }

    val engineName = "VLC"

    private fun commands() = Player.Commands.Builder().addAll(
        Player.COMMAND_PLAY_PAUSE, Player.COMMAND_PREPARE, Player.COMMAND_STOP,
        Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM, Player.COMMAND_SEEK_TO_DEFAULT_POSITION,
        Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM, Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
        Player.COMMAND_SEEK_TO_NEXT, Player.COMMAND_SEEK_TO_PREVIOUS, Player.COMMAND_SEEK_TO_MEDIA_ITEM,
        Player.COMMAND_SEEK_BACK, Player.COMMAND_SEEK_FORWARD,
        Player.COMMAND_SET_SPEED_AND_PITCH, Player.COMMAND_SET_SHUFFLE_MODE, Player.COMMAND_SET_REPEAT_MODE,
        Player.COMMAND_GET_CURRENT_MEDIA_ITEM, Player.COMMAND_GET_TIMELINE, Player.COMMAND_GET_METADATA,
        Player.COMMAND_SET_MEDIA_ITEM, Player.COMMAND_CHANGE_MEDIA_ITEMS, Player.COMMAND_RELEASE,
        Player.COMMAND_GET_VOLUME, Player.COMMAND_SET_VOLUME,
    ).build()

    override fun getState(): State {
        val playlist = items.mapIndexed { i, item ->
            MediaItemData.Builder(item.mediaId.ifEmpty { "item$i" } + "#" + i)
                .setMediaItem(item)
                .setMediaMetadata(item.mediaMetadata)
                .setIsSeekable(true)
                .setDurationUs(if (i == index && durationMs > 0) durationMs * 1000 else C.TIME_UNSET)
                .build()
        }
        val b = State.Builder()
            .setAvailableCommands(commands())
            .setPlayWhenReady(playWhenReady, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
            .setPlaybackState(if (items.isEmpty()) Player.STATE_IDLE else playbackState)
            .setRepeatMode(repMode)
            .setShuffleModeEnabled(shuffle)
            .setPlaybackParameters(PlaybackParameters(speed))
            .setVolume(volume)
            .setPlayerError(error)
            .setPlaylist(playlist)
        if (items.isNotEmpty()) {
            b.setCurrentMediaItemIndex(index.coerceIn(0, items.size - 1))
            b.setContentPositionMs { if (pendingSeek >= 0) pendingSeek else mp.time.coerceAtLeast(0) }
        }
        return b.build()
    }

    private fun load(i: Int, startMs: Long, play: Boolean) {
        if (items.isEmpty()) return
        index = i.coerceIn(0, items.size - 1)
        error = null
        durationMs = C.TIME_UNSET
        val uri = items[index].localConfiguration?.uri ?: items[index].requestMetadata.mediaUri ?: return
        val old = fds.toList()
        fds.clear()
        try {
            val m = Vlc.media(ctx, lib, uri, fds)
            if (AudioFx.normalize) m.addOption(":audio-filter=normvol")
            mp.media = m
            m.release()
            old.forEach { runCatching { it.close() } }
            applyEq()
            mp.rate = speed
            mp.volume = (volume * 100).toInt()
            pendingSeek = if (startMs > 0) startMs else -1
            playbackState = Player.STATE_BUFFERING
            if (play) mp.play()
        } catch (t: Throwable) {
            error = PlaybackException(t.message, t, PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND)
            playbackState = Player.STATE_IDLE
        }
    }

    private fun onEnded() {
        val next = when {
            repMode == Player.REPEAT_MODE_ONE -> index
            shuffle && items.size > 1 -> {
                var r: Int
                do { r = Random.nextInt(items.size) } while (r == index)
                r
            }
            index + 1 < items.size -> index + 1
            repMode == Player.REPEAT_MODE_ALL -> 0
            else -> -1
        }
        if (next < 0) {
            playbackState = Player.STATE_ENDED
            playWhenReady = false
        } else {
            load(next, 0, true)
        }
        invalidateState()
    }

    fun applyEq() {
        if (!AudioFx.enabled) { mp.setEqualizer(null); return }
        val e = eq ?: MediaPlayer.Equalizer.create().also { eq = it }
        val n = MediaPlayer.Equalizer.getBandCount()
        for (b in 0 until n) {
            val f = MediaPlayer.Equalizer.getBandFrequency(b)
            // Nearest of our 10 bands.
            var best = 0
            var bestD = Float.MAX_VALUE
            AudioFx.bands.forEachIndexed { k, fr -> val d = kotlin.math.abs(kotlin.math.ln(fr / f)); if (d < bestD) { bestD = d; best = k } }
            var g = AudioFx.gainsDb.getOrElse(best) { 0f }
            if (f < 200f) g += AudioFx.bassDb * (if (f < 100f) 1f else 0.5f)
            e.setAmp(b, g.coerceIn(-20f, 20f))
        }
        e.setPreAmp(AudioFx.preampDb.coerceIn(-20f, 20f))
        mp.setEqualizer(e)
    }

    override fun handleSetMediaItems(mediaItems: MutableList<MediaItem>, startIndex: Int, startPositionMs: Long): ListenableFuture<*> {
        items = mediaItems.toMutableList()
        index = if (startIndex == C.INDEX_UNSET) 0 else startIndex
        mp.stop()
        playbackState = Player.STATE_IDLE
        pendingSeek = if (startPositionMs == C.TIME_UNSET) -1 else startPositionMs
        return Futures.immediateVoidFuture()
    }

    override fun handlePrepare(): ListenableFuture<*> {
        load(index, pendingSeek, playWhenReady)
        return Futures.immediateVoidFuture()
    }

    override fun handleSetPlayWhenReady(playWhenReady: Boolean): ListenableFuture<*> {
        this.playWhenReady = playWhenReady
        if (playWhenReady) {
            if (playbackState == Player.STATE_ENDED) load(index, 0, true)
            else if (!mp.hasMedia()) load(index, pendingSeek, true)
            else mp.play()
        } else if (mp.isPlaying) mp.pause()
        return Futures.immediateVoidFuture()
    }

    override fun handleSeek(mediaItemIndex: Int, positionMs: Long, seekCommand: Int): ListenableFuture<*> {
        val pos = if (positionMs == C.TIME_UNSET) 0 else positionMs
        if (mediaItemIndex != index || !mp.hasMedia() || playbackState == Player.STATE_ENDED) {
            load(mediaItemIndex, pos, playWhenReady)
        } else {
            mp.setTime(pos, false)
        }
        return Futures.immediateVoidFuture()
    }

    override fun handleStop(): ListenableFuture<*> {
        mp.stop()
        playbackState = Player.STATE_IDLE
        return Futures.immediateVoidFuture()
    }

    override fun handleRelease(): ListenableFuture<*> {
        AudioFx.listeners -= fxListener
        mp.stop()
        mp.setEventListener(null)
        mp.release()
        closeFds()
        return Futures.immediateVoidFuture()
    }

    override fun handleSetRepeatMode(repeatMode: Int): ListenableFuture<*> { repMode = repeatMode; return Futures.immediateVoidFuture() }
    override fun handleSetShuffleModeEnabled(shuffleModeEnabled: Boolean): ListenableFuture<*> { shuffle = shuffleModeEnabled; return Futures.immediateVoidFuture() }
    override fun handleSetPlaybackParameters(playbackParameters: PlaybackParameters): ListenableFuture<*> {
        speed = playbackParameters.speed; mp.rate = speed; return Futures.immediateVoidFuture()
    }
    override fun handleSetVolume(volume: Float, volumeOperationType: Int): ListenableFuture<*> {
        this.volume = volume; mp.volume = (volume * 100).toInt(); return Futures.immediateVoidFuture()
    }

    override fun handleAddMediaItems(index: Int, mediaItems: MutableList<MediaItem>): ListenableFuture<*> {
        val at = index.coerceIn(0, items.size)
        items.addAll(at, mediaItems)
        if (at <= this.index && items.size > mediaItems.size) this.index += mediaItems.size
        return Futures.immediateVoidFuture()
    }

    override fun handleRemoveMediaItems(fromIndex: Int, toIndex: Int): ListenableFuture<*> {
        val removingCurrent = index in fromIndex until toIndex
        repeat(toIndex - fromIndex) { items.removeAt(fromIndex) }
        if (items.isEmpty()) { mp.stop(); index = 0; playbackState = Player.STATE_IDLE }
        else if (removingCurrent) load(fromIndex.coerceAtMost(items.size - 1), 0, playWhenReady)
        else if (index >= toIndex) index -= (toIndex - fromIndex)
        return Futures.immediateVoidFuture()
    }

    override fun handleMoveMediaItems(fromIndex: Int, toIndex: Int, newIndex: Int): ListenableFuture<*> {
        val cur = items[index]
        val moved = items.subList(fromIndex, toIndex).toList()
        repeat(toIndex - fromIndex) { items.removeAt(fromIndex) }
        items.addAll(newIndex.coerceIn(0, items.size), moved)
        index = items.indexOf(cur).coerceAtLeast(0)
        return Futures.immediateVoidFuture()
    }

    private fun closeFds() {
        fds.forEach { runCatching { it.close() } }
        fds.clear()
    }
}
