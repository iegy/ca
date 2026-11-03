package net.iegy.cassette.playback

import android.app.PendingIntent
import android.content.Intent
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.flow.MutableStateFlow
import net.iegy.cassette.MainActivity
import net.iegy.cassette.core.Formats

@UnstableApi
class AudioService : MediaSessionService() {
    private lateinit var exo: ExoPlayer
    private var vlc: VlcPlayer? = null
    private lateinit var session: MediaSession

    override fun onCreate() {
        super.onCreate()
        AudioFx.loadFromPrefs()
        exo = ExoFactory.audioPlayer(this)
        exo.addListener(object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) = fallbackToVlc()
        })
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        session = MediaSession.Builder(this, exo)
            .setSessionActivity(open)
            .setCallback(object : MediaSession.Callback {
                override fun onAddMediaItems(
                    mediaSession: MediaSession, controller: MediaSession.ControllerInfo, mediaItems: MutableList<MediaItem>,
                ): ListenableFuture<MutableList<MediaItem>> = Futures.immediateFuture(mediaItems.map(::resolve).toMutableList())

                override fun onSetMediaItems(
                    mediaSession: MediaSession, controller: MediaSession.ControllerInfo, mediaItems: MutableList<MediaItem>,
                    startIndex: Int, startPositionMs: Long,
                ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
                    val resolved = mediaItems.map(::resolve)
                    val needVlc = resolved.any {
                        val u = it.localConfiguration?.uri ?: return@any false
                        Formats.preferVlc(u, it.requestMetadata.extras?.getString("name"), false)
                    }
                    useEngine(needVlc)
                    return Futures.immediateFuture(MediaSession.MediaItemsWithStartPosition(resolved, startIndex, startPositionMs))
                }
            })
            .build()
        running = true
        instance = this
        handler.post(fadeLoop)
        exo.addListener(widgetListener)
    }

    private val handler = android.os.Handler(android.os.Looper.getMainLooper())

    /** Fade-in at the start and fade-out at the end of each track, plus the sleep-timer duck. */
    private val fadeLoop = object : Runnable {
        override fun run() {
            val p = session.player
            if (p.isPlaying) {
                val f = net.iegy.cassette.core.Prefs.fadeSeconds * 1000L
                val dur = p.duration
                val pos = p.currentPosition
                var v = 1f
                if (f > 0 && dur > f * 3) {
                    if (pos < f) v = (pos.toFloat() / f).coerceIn(0.05f, 1f)
                    else if (dur - pos < f) v = ((dur - pos).toFloat() / f).coerceIn(0f, 1f)
                }
                v *= duck
                if (kotlin.math.abs(p.volume - v) > 0.01f) p.volume = v
            }
            handler.postDelayed(this, 80)
        }
    }

    private val widgetListener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            if (events.containsAny(Player.EVENT_IS_PLAYING_CHANGED, Player.EVENT_MEDIA_METADATA_CHANGED, Player.EVENT_MEDIA_ITEM_TRANSITION)) {
                net.iegy.cassette.widget.CassetteWidget.push(this@AudioService, player.mediaMetadata.title?.toString() ?: "",
                    player.mediaMetadata.artist?.toString() ?: "", player.isPlaying)
            }
        }
    }

    fun currentState(): Triple<String, String, Boolean> {
        val p = session.player
        return Triple(p.mediaMetadata.title?.toString() ?: "", p.mediaMetadata.artist?.toString() ?: "", p.isPlaying)
    }

    /** Called by the widget buttons. */
    fun command(action: String) {
        val p = session.player
        when (action) {
            ACTION_TOGGLE -> if (p.isPlaying) p.pause() else { if (p.playbackState == Player.STATE_IDLE) p.prepare(); p.play() }
            ACTION_NEXT -> p.seekToNextMediaItem()
            ACTION_PREV -> if (p.currentPosition > 4000) p.seekTo(0) else p.seekToPreviousMediaItem()
        }
    }

    /** Controllers strip local configuration; rebuild the playable uri from request metadata. */
    private fun resolve(item: MediaItem): MediaItem {
        if (item.localConfiguration != null) return item
        val uri: Uri = item.requestMetadata.mediaUri ?: Uri.parse(item.mediaId)
        return item.buildUpon().setUri(uri).build()
    }

    private fun useEngine(vlcWanted: Boolean) {
        if (vlcWanted) {
            val v = vlc ?: VlcPlayer(this).also { vlc = it; it.addListener(widgetListener) }
            if (session.player !== v) { exo.stop(); exo.clearMediaItems(); session.player = v }
            engine.value = "VLC"
        } else {
            if (session.player !== exo) { vlc?.stop(); vlc?.removeListener(widgetListener); session.player = exo }
            engine.value = "EXO"
        }
    }

    /** ExoPlayer refused the file: hand the same queue/position to libVLC. */
    private fun fallbackToVlc() {
        val count = exo.mediaItemCount
        if (count == 0) return
        val list = (0 until count).map { exo.getMediaItemAt(it) }
        val idx = exo.currentMediaItemIndex
        val pos = exo.currentPosition
        val repeat = exo.repeatMode
        val shuffle = exo.shuffleModeEnabled
        val speed = exo.playbackParameters
        exo.stop(); exo.clearMediaItems()
        val v = vlc ?: VlcPlayer(this).also { vlc = it; it.addListener(widgetListener) }
        v.setMediaItems(list, idx, pos)
        v.repeatMode = repeat
        v.shuffleModeEnabled = shuffle
        v.playbackParameters = speed
        v.prepare()
        v.play()
        session.player = v
        engine.value = "VLC"
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        val p = session.player
        if (!p.playWhenReady || p.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        running = false
        instance = null
        handler.removeCallbacksAndMessages(null)
        net.iegy.cassette.widget.CassetteWidget.push(this, "", "", false)
        session.release()
        exo.release()
        vlc?.release()
        vlc = null
        super.onDestroy()
    }

    companion object {
        val engine = MutableStateFlow("EXO")
        @Volatile var running = false
        @Volatile var instance: AudioService? = null
        /** 0..1 multiplier used by the sleep timer's gentle fade. */
        @Volatile var duck = 1f
        const val ACTION_TOGGLE = "net.iegy.cassette.TOGGLE"
        const val ACTION_NEXT = "net.iegy.cassette.NEXT"
        const val ACTION_PREV = "net.iegy.cassette.PREV"
    }
}
