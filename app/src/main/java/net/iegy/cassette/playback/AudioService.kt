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
    }

    /** Controllers strip local configuration; rebuild the playable uri from request metadata. */
    private fun resolve(item: MediaItem): MediaItem {
        if (item.localConfiguration != null) return item
        val uri: Uri = item.requestMetadata.mediaUri ?: Uri.parse(item.mediaId)
        return item.buildUpon().setUri(uri).build()
    }

    private fun useEngine(vlcWanted: Boolean) {
        if (vlcWanted) {
            val v = vlc ?: VlcPlayer(this).also { vlc = it }
            if (session.player !== v) { exo.stop(); exo.clearMediaItems(); session.player = v }
            engine.value = "VLC"
        } else {
            if (session.player !== exo) { vlc?.stop(); session.player = exo }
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
        val v = vlc ?: VlcPlayer(this).also { vlc = it }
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
        session.release()
        exo.release()
        vlc?.release()
        vlc = null
        super.onDestroy()
    }

    companion object {
        val engine = MutableStateFlow("EXO")
        @Volatile var running = false
    }
}
