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
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.LibraryResult
import androidx.media3.common.MediaMetadata
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.flow.MutableStateFlow
import net.iegy.cassette.MainActivity
import net.iegy.cassette.core.Formats

@UnstableApi
class AudioService : MediaLibraryService() {
    private lateinit var exo: ExoPlayer
    private var vlc: VlcPlayer? = null
    private lateinit var session: MediaLibrarySession
    /** Parent list of each browsed item, so picking a song in the car plays its album/mixtape. */
    private val browseContext = HashMap<String, List<MediaItem>>()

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
        session = MediaLibrarySession.Builder(this, exo, object : MediaLibrarySession.Callback {
                override fun onGetLibraryRoot(s: MediaLibrarySession, browser: MediaSession.ControllerInfo, params: LibraryParams?): ListenableFuture<LibraryResult<MediaItem>> =
                    Futures.immediateFuture(LibraryResult.ofItem(folder("root", "Cassette"), params))

                override fun onGetItem(s: MediaLibrarySession, browser: MediaSession.ControllerInfo, mediaId: String): ListenableFuture<LibraryResult<MediaItem>> =
                    Futures.immediateFuture(LibraryResult.ofItem(browseContext.values.flatten().firstOrNull { it.mediaId == mediaId } ?: folder(mediaId, mediaId), null))

                override fun onGetChildren(
                    s: MediaLibrarySession, browser: MediaSession.ControllerInfo, parentId: String, page: Int, pageSize: Int, params: LibraryParams?,
                ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
                    val all = children(parentId)
                    val from = (page * pageSize).coerceAtMost(all.size)
                    val to = (from + pageSize).coerceAtMost(all.size)
                    return Futures.immediateFuture(LibraryResult.ofItemList(ImmutableList.copyOf(all.subList(from, to)), params))
                }
                override fun onAddMediaItems(
                    mediaSession: MediaSession, controller: MediaSession.ControllerInfo, mediaItems: MutableList<MediaItem>,
                ): ListenableFuture<MutableList<MediaItem>> = Futures.immediateFuture(mediaItems.map(::resolve).toMutableList())

                override fun onSetMediaItems(
                    mediaSession: MediaSession, controller: MediaSession.ControllerInfo, mediaItems: MutableList<MediaItem>,
                    startIndex: Int, startPositionMs: Long,
                ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
                    // A single song picked from the car's browser: play it within its album / mixtape.
                    val ctxList = if (mediaItems.size == 1) browseContext[mediaItems[0].mediaId] else null
                    if (ctxList != null) {
                        val idx = ctxList.indexOfFirst { it.mediaId == mediaItems[0].mediaId }.coerceAtLeast(0)
                        return onSetMediaItems(mediaSession, controller, ctxList.toMutableList(), idx, 0)
                    }
                    val resolved = mediaItems.map(::resolve)
                    val needVlc = resolved.any {
                        val u = it.localConfiguration?.uri ?: return@any false
                        Formats.preferVlc(u, it.requestMetadata.extras?.getString("name"), false)
                    }
                    useEngine(needVlc)
                    return Futures.immediateFuture(MediaSession.MediaItemsWithStartPosition(resolved, startIndex, startPositionMs))
                }
            })
            .setSessionActivity(open)
            .build()
        running = true
        registerDeviceWatch()
        instance = this
        handler.post(fadeLoop)
        exo.addListener(widgetListener)
    }

    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    private var countedFor = ""
    private var heardMs = 0L
    private var counted = false

    /** Fade-in at the start and fade-out at the end of each track, plus the sleep-timer duck. */
    private val fadeLoop = object : Runnable {
        override fun run() {
            val p = session.player
            if (p.isPlaying) {
                // Count a play once a track has been heard for 30 s.
                val id = p.currentMediaItem?.mediaId ?: ""
                if (id != countedFor) { countedFor = id; heardMs = 0; counted = false }
                heardMs += 80
                if (!counted && heardMs >= 30_000) { counted = true; net.iegy.cassette.core.Stats.recordPlay(id) }
                // Books / Quran: remember the place every few seconds.
                if (net.iegy.cassette.core.Prefs.deckMode != 0 && heardMs % 4000 < 80) net.iegy.cassette.core.Prefs.saveResume(id, p.currentPosition, p.duration)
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
            if (events.contains(Player.EVENT_MEDIA_ITEM_TRANSITION) && net.iegy.cassette.core.Prefs.deckMode != 0) {
                val id = player.currentMediaItem?.mediaId ?: ""
                val sp = net.iegy.cassette.core.Prefs.speedFor(id)
                if (sp > 0f) player.playbackParameters = androidx.media3.common.PlaybackParameters(sp)
                val pos = net.iegy.cassette.core.Prefs.resumePos(id)
                if (pos > 0 && player.currentPosition < 2000) player.seekTo(pos)
            }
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

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession = session

    // ---------- Android Auto / browser tree ----------
    private fun folder(id: String, title: String) = MediaItem.Builder().setMediaId(id).setMediaMetadata(
        MediaMetadata.Builder().setTitle(title).setIsBrowsable(true).setIsPlayable(false)
            .setMediaType(MediaMetadata.MEDIA_TYPE_FOLDER_MIXED).build()
    ).build()

    private fun trackItems(list: List<net.iegy.cassette.core.Track>): List<MediaItem> = list.map { t ->
        PlayerConnection.toMediaItem(net.iegy.cassette.core.Playable(
            net.iegy.cassette.core.MediaRepository.playUri(t.uri, t.path), t.title, t.artist,
            artUri = android.net.Uri.parse("content://media/external/audio/albumart/${t.albumId}"),
        ))
    }.also { items -> items.forEach { browseContext[it.mediaId] = items } }

    private fun children(parent: String): List<MediaItem> {
        val repo = net.iegy.cassette.core.MediaRepository
        if (repo.tracks.value.isEmpty()) kotlinx.coroutines.runBlocking { repo.refresh(this@AudioService) }
        val tracks = repo.tracks.value
        val byKey by lazy { tracks.associateBy { net.iegy.cassette.core.MediaRepository.playUri(it.uri, it.path).toString() } }
        return when {
            parent == "root" -> listOf(
                folder("mixes", getString(net.iegy.cassette.R.string.rack_mixtapes)),
                folder("albums", getString(net.iegy.cassette.R.string.rack_albums)),
                folder("artists", getString(net.iegy.cassette.R.string.rack_artists)),
                folder("songs", getString(net.iegy.cassette.R.string.rack_songs)),
            )
            parent == "albums" -> repo.albums(tracks).map { folder("al:${it.id}", it.title) }
            parent == "artists" -> tracks.map { it.artist }.distinct().sortedBy { it.lowercase() }.map { folder("ar:$it", it) }
            parent == "songs" -> trackItems(tracks.take(500))
            parent == "mixes" -> {
                val stats = net.iegy.cassette.core.Stats.all.value
                listOf(folder("mx:recent", getString(net.iegy.cassette.R.string.auto_recent)), folder("mx:top", getString(net.iegy.cassette.R.string.auto_top))) +
                    net.iegy.cassette.core.Mixtapes.all.value.map { folder("mx:${it.id}", if (it.id == net.iegy.cassette.core.Mixtapes.FAV) getString(net.iegy.cassette.R.string.favorites) else it.name) }
                        .also { stats.size }
            }
            parent == "mx:recent" -> trackItems(net.iegy.cassette.core.Stats.all.value.entries.sortedByDescending { it.value.last }.mapNotNull { byKey[it.key] }.take(60))
            parent == "mx:top" -> trackItems(net.iegy.cassette.core.Stats.all.value.entries.sortedByDescending { it.value.count }.mapNotNull { byKey[it.key] }.take(60))
            parent.startsWith("mx:") -> trackItems(net.iegy.cassette.core.Mixtapes.all.value.firstOrNull { it.id == parent.removePrefix("mx:") }?.uris?.mapNotNull { byKey[it] }.orEmpty())
            parent.startsWith("al:") -> trackItems(repo.albums(tracks).firstOrNull { it.id.toString() == parent.removePrefix("al:") }?.tracks.orEmpty())
            parent.startsWith("ar:") -> trackItems(tracks.filter { it.artist == parent.removePrefix("ar:") })
            else -> emptyList()
        }
    }

    // ---------- Bluetooth / headphones auto-resume ----------
    private var lastPlayingAt = 0L
    private var resumeCandidateAt = 0L
    private val deviceCb = object : android.media.AudioDeviceCallback() {
        private fun isHeadset(d: android.media.AudioDeviceInfo) = d.type in setOf(
            android.media.AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, android.media.AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
            android.media.AudioDeviceInfo.TYPE_WIRED_HEADSET, android.media.AudioDeviceInfo.TYPE_USB_HEADSET,
        )
        override fun onAudioDevicesRemoved(removed: Array<out android.media.AudioDeviceInfo>) {
            if (removed.any(::isHeadset) && System.currentTimeMillis() - lastPlayingAt < 3000) resumeCandidateAt = System.currentTimeMillis()
        }
        override fun onAudioDevicesAdded(added: Array<out android.media.AudioDeviceInfo>) {
            if (!net.iegy.cassette.core.Prefs.btResume) return
            if (added.none { it.type == android.media.AudioDeviceInfo.TYPE_BLUETOOTH_A2DP }) return
            if (resumeCandidateAt == 0L || System.currentTimeMillis() - resumeCandidateAt > 60 * 60_000L) return
            resumeCandidateAt = 0L
            // Give the headset a moment to finish connecting before resuming.
            handler.postDelayed({ val p = session.player; if (p.mediaItemCount > 0 && !p.isPlaying) { p.prepare(); p.play() } }, 1500)
        }
    }

    private fun registerDeviceWatch() {
        (getSystemService(AUDIO_SERVICE) as android.media.AudioManager).registerAudioDeviceCallback(deviceCb, handler)
        handler.post(object : Runnable {
            override fun run() { if (session.player.isPlaying) lastPlayingAt = System.currentTimeMillis(); handler.postDelayed(this, 1000) }
        })
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val p = session.player
        if (!p.playWhenReady || p.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        runCatching {
            val p = session.player
            if (net.iegy.cassette.core.Prefs.deckMode != 0) p.currentMediaItem?.mediaId?.let { net.iegy.cassette.core.Prefs.saveResume(it, p.currentPosition, p.duration) }
        }
        running = false
        instance = null
        handler.removeCallbacksAndMessages(null)
        runCatching { (getSystemService(AUDIO_SERVICE) as android.media.AudioManager).unregisterAudioDeviceCallback(deviceCb) }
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
