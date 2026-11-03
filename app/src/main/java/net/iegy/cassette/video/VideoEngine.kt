package net.iegy.cassette.video

import android.content.Context
import android.graphics.Color as AColor
import android.graphics.Typeface
import android.media.audiofx.LoudnessEnhancer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.PlayerView
import net.iegy.cassette.core.Formats
import net.iegy.cassette.core.Prefs
import net.iegy.cassette.core.SubtitleUtil
import net.iegy.cassette.playback.ExoFactory
import net.iegy.cassette.playback.Vlc
import org.videolan.libvlc.LibVLC
import org.videolan.libvlc.MediaPlayer
import org.videolan.libvlc.interfaces.IMedia
import org.videolan.libvlc.util.VLCVideoLayout
import java.io.File

data class TrackOption(val id: String, val label: String, val selected: Boolean)

enum class ScaleMode(val label: String) { FIT("FIT"), CROP("CROP"), STRETCH("STRETCH"), R16_9("16:9"), R4_3("4:3"), R21_9("21:9"), ORIGINAL("100%") }

interface EngineListener {
    fun onStateChanged()
    fun onEnded()
    fun onError(message: String)
    fun onVideoSize(width: Int, height: Int)
    fun onTracksChanged()
}

/** One interface over ExoPlayer and libVLC for the video screen. */
interface VideoEngine {
    val name: String
    val view: View
    val isPlaying: Boolean
    val isBuffering: Boolean
    val position: Long
    val duration: Long
    fun open(uri: Uri, title: String, startMs: Long, subs: List<File>)
    fun play()
    fun pause()
    fun seek(ms: Long, exact: Boolean = true)
    fun setSpeed(speed: Float)
    fun audioTracks(): List<TrackOption>
    fun subtitleTracks(): List<TrackOption>
    fun selectAudio(id: String)
    fun selectSubtitle(id: String?)
    fun addSubtitle(file: File)
    val supportsDelay: Boolean
    fun setSubtitleDelay(ms: Long)
    fun setAudioDelay(ms: Long)
    fun scaleModes(): List<ScaleMode>
    fun setScale(mode: ScaleMode)
    fun setBoost(percent: Int)
    /** Applies [Picture] live. Returns false if the engine needs a reload to apply it. */
    fun applyPicture(): Boolean = false
    /** Re-applies the user's subtitle style without reloading. Returns false if a reload is needed. */
    fun applySubtitleStyle(): Boolean = false
    /** (start ms, name) — only Mo2 can read container chapters. */
    fun chapters(): List<Pair<Long, String>> = emptyList()
    fun release()
}

@OptIn(UnstableApi::class)
class ExoEngine(private val ctx: Context, private val listener: EngineListener) : VideoEngine {
    override val name = "EXO"
    private val player: ExoPlayer = ExoFactory.videoPlayer(ctx)
    private val pv = PlayerView(ctx).apply {
        useController = false
        player = this@ExoEngine.player
        setShutterBackgroundColor(AColor.BLACK)
        layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        keepScreenOn = true
    }
    private var item: MediaItem? = null
    private val sideSubs = mutableListOf<File>()
    private var enhancer: LoudnessEnhancer? = null

    override val view: View get() = pv

    init {
        styleSubtitles()
        player.addListener(object : Player.Listener {
            override fun onEvents(p: Player, events: Player.Events) = listener.onStateChanged()
            override fun onPlaybackStateChanged(state: Int) { if (state == Player.STATE_ENDED) listener.onEnded() }
            override fun onPlayerError(error: PlaybackException) = listener.onError(error.errorCodeName + ": " + (error.message ?: ""))
            override fun onVideoSizeChanged(videoSize: VideoSize) = listener.onVideoSize(videoSize.width, videoSize.height)
            override fun onTracksChanged(tracks: Tracks) = listener.onTracksChanged()
        })
    }

    override fun applySubtitleStyle(): Boolean { styleSubtitles(); return true }

    override fun applyPicture(): Boolean {
        runCatching {
            player.setVideoEffects(
                if (Picture.isDefault) emptyList() else listOf(
                    androidx.media3.effect.Brightness(Picture.brightness * 0.5f),
                    androidx.media3.effect.Contrast(Picture.contrast * 0.6f),
                    androidx.media3.effect.HslAdjustment.Builder().adjustSaturation(Picture.saturation * 100f).build(),
                )
            )
        }
        return true
    }

    private fun styleSubtitles() {
        val sv = pv.subtitleView ?: return
        sv.setApplyEmbeddedStyles(true)
        sv.setApplyEmbeddedFontSizes(false)
        sv.setFixedTextSize(TypedValue.COMPLEX_UNIT_SP, Prefs.subSize.toFloat())
        sv.setBottomPaddingFraction(0.02f + Prefs.subMargin / 200f)
        sv.setStyle(
            CaptionStyleCompat(
                Prefs.subColor,
                if (Prefs.subBg) 0x99000000.toInt() else AColor.TRANSPARENT,
                AColor.TRANSPARENT,
                if (Prefs.subOutline) CaptionStyleCompat.EDGE_TYPE_OUTLINE else CaptionStyleCompat.EDGE_TYPE_DROP_SHADOW,
                AColor.BLACK,
                if (Prefs.subBold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT,
            )
        )
    }

    private fun buildItem(uri: Uri, title: String): MediaItem {
        val subs = sideSubs.mapIndexed { i, f ->
            val ext = Formats.ext(f.name)
            MediaItem.SubtitleConfiguration.Builder(Uri.fromFile(f))
                .setMimeType(SubtitleUtil.mimeFor(ext))
                .setLabel(f.name.substringAfter('_').substringBeforeLast('.'))
                .setSelectionFlags(if (i == sideSubs.lastIndex) C.SELECTION_FLAG_DEFAULT else 0)
                .build()
        }
        return MediaItem.Builder().setUri(uri).setMediaId(uri.toString())
            .setMediaMetadata(androidx.media3.common.MediaMetadata.Builder().setTitle(title).build())
            .setSubtitleConfigurations(subs).build()
    }

    override fun open(uri: Uri, title: String, startMs: Long, subs: List<File>) {
        sideSubs.clear(); sideSubs += subs
        val it = buildItem(uri, title)
        item = it
        player.setMediaItem(it, startMs)
        if (!Picture.isDefault) applyPicture()
        player.prepare()
        player.play()
    }

    override val isPlaying get() = player.isPlaying
    override val isBuffering get() = player.playbackState == Player.STATE_BUFFERING
    override val position get() = player.currentPosition
    override val duration get() = player.duration.takeIf { it != C.TIME_UNSET } ?: 0
    override fun play() { if (player.playbackState == Player.STATE_ENDED) player.seekTo(0); player.play() }
    override fun pause() = player.pause()
    override fun seek(ms: Long, exact: Boolean) {
        player.setSeekParameters(if (exact) androidx.media3.exoplayer.SeekParameters.EXACT else androidx.media3.exoplayer.SeekParameters.CLOSEST_SYNC)
        player.seekTo(ms.coerceAtLeast(0))
    }
    override fun setSpeed(speed: Float) = player.setPlaybackSpeed(speed)

    private fun options(type: Int): List<TrackOption> {
        val out = ArrayList<TrackOption>()
        player.currentTracks.groups.forEachIndexed { gi, g ->
            if (g.type != type) return@forEachIndexed
            for (ti in 0 until g.length) {
                val f = g.getTrackFormat(ti)
                val parts = listOfNotNull(
                    f.label, f.language?.let { java.util.Locale.forLanguageTag(it).displayLanguage.takeIf { d -> d.isNotBlank() } ?: it },
                    f.sampleMimeType?.substringAfter('/')?.uppercase(),
                    if (f.channelCount > 0) "${f.channelCount}ch" else null,
                )
                out += TrackOption("$gi:$ti", parts.distinct().joinToString(" · ").ifEmpty { "#${out.size + 1}" }, g.isTrackSelected(ti))
            }
        }
        return out
    }

    override fun audioTracks() = options(C.TRACK_TYPE_AUDIO)
    override fun subtitleTracks(): List<TrackOption> {
        val disabled = player.trackSelectionParameters.disabledTrackTypes.contains(C.TRACK_TYPE_TEXT)
        return listOf(TrackOption("off", "OFF", disabled || options(C.TRACK_TYPE_TEXT).none { it.selected })) + options(C.TRACK_TYPE_TEXT)
    }

    private fun select(id: String, type: Int) {
        val (gi, ti) = id.split(':').map { it.toInt() }
        val g = player.currentTracks.groups.getOrNull(gi) ?: return
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(type, false)
            .setOverrideForType(TrackSelectionOverride(g.mediaTrackGroup, ti))
            .build()
    }

    override fun selectAudio(id: String) = select(id, C.TRACK_TYPE_AUDIO)
    override fun selectSubtitle(id: String?) {
        if (id == null || id == "off") {
            player.trackSelectionParameters = player.trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true).build()
        } else select(id, C.TRACK_TYPE_TEXT)
    }

    override fun addSubtitle(file: File) {
        val cur = item ?: return
        val pos = player.currentPosition
        val playing = player.playWhenReady
        sideSubs += file
        val uri = cur.localConfiguration?.uri ?: return
        val it = buildItem(uri, cur.mediaMetadata.title?.toString() ?: "")
        item = it
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
            .clearOverridesOfType(C.TRACK_TYPE_TEXT).build()
        player.setMediaItem(it, pos)
        player.prepare()
        player.playWhenReady = playing
    }

    override val supportsDelay = false
    override fun setSubtitleDelay(ms: Long) {}
    override fun setAudioDelay(ms: Long) {}
    override fun scaleModes() = listOf(ScaleMode.FIT, ScaleMode.CROP, ScaleMode.STRETCH)
    override fun setScale(mode: ScaleMode) {
        pv.resizeMode = when (mode) {
            ScaleMode.CROP -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
            ScaleMode.STRETCH -> AspectRatioFrameLayout.RESIZE_MODE_FILL
            else -> AspectRatioFrameLayout.RESIZE_MODE_FIT
        }
    }

    override fun setBoost(percent: Int) {
        runCatching {
            if (percent <= 100) { enhancer?.enabled = false; return }
            val e = enhancer ?: LoudnessEnhancer(player.audioSessionId).also { enhancer = it }
            e.setTargetGain(((percent - 100) * 12)) // up to +12 dB at 200%
            e.enabled = true
        }
    }

    override fun release() {
        runCatching { enhancer?.release() }
        pv.player = null
        player.release()
    }
}

class VlcEngine(private val ctx: Context, private val listener: EngineListener) : VideoEngine {
    override val name = "VLC"
    private val lib = LibVLC(ctx, Vlc.videoOptions())
    private val mp = MediaPlayer(lib)
    private val layout = VLCVideoLayout(ctx).apply {
        layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        keepScreenOn = true
    }
    private val fds = mutableListOf<ParcelFileDescriptor>()
    private var buffering = false
    private var attached = false
    private var pendingStart = -1L
    private var ended = false

    override val view: View get() = layout

    init {
        mp.setEventListener { e ->
            when (e.type) {
                MediaPlayer.Event.Playing -> {
                    buffering = false; ended = false
                    if (pendingStart > 0) { mp.setTime(pendingStart, false); pendingStart = -1 }
                    listener.onStateChanged()
                }
                MediaPlayer.Event.Paused, MediaPlayer.Event.Stopped, MediaPlayer.Event.LengthChanged -> listener.onStateChanged()
                MediaPlayer.Event.Buffering -> { buffering = e.buffering < 100f; listener.onStateChanged() }
                MediaPlayer.Event.EndReached -> { ended = true; listener.onEnded() }
                MediaPlayer.Event.EncounteredError -> listener.onError("libVLC: cannot play this media")
                MediaPlayer.Event.Vout -> {
                    mp.currentVideoTrack?.let { t ->
                        val w = if (t.orientation == IMedia.VideoTrack.Orientation.LeftBottom || t.orientation == IMedia.VideoTrack.Orientation.RightTop) t.height else t.width
                        val h = if (w == t.height) t.width else t.height
                        listener.onVideoSize(w, h)
                    }
                }
                MediaPlayer.Event.ESAdded, MediaPlayer.Event.ESDeleted, MediaPlayer.Event.ESSelected -> listener.onTracksChanged()
            }
        }
    }

    override fun open(uri: Uri, title: String, startMs: Long, subs: List<File>) {
        if (!attached) { mp.attachViews(layout, null, true, false); attached = true }
        val m = Vlc.media(ctx, lib, uri, fds)
        // Start exactly where we left off (more reliable than seeking after "Playing").
        if (startMs > 0) m.addOption(":start-time=" + String.format(java.util.Locale.US, "%.3f", startMs / 1000.0))
        if (!Picture.isDefault) {
            m.addOption(":video-filter=adjust")
            m.addOption(":brightness=" + String.format(java.util.Locale.US, "%.2f", 1f + Picture.brightness * 0.6f))
            m.addOption(":contrast=" + String.format(java.util.Locale.US, "%.2f", 1f + Picture.contrast * 0.8f))
            m.addOption(":saturation=" + String.format(java.util.Locale.US, "%.2f", 1f + Picture.saturation))
        }
        if (NightProcessor.enabled) {
            m.addOption(":audio-filter=compressor")
            m.addOption(":compressor-ratio=4")
            m.addOption(":compressor-threshold=-20")
            m.addOption(":compressor-makeup-gain=8")
        }
        mp.media = m
        m.release()
        pendingStart = -1
        buffering = true
        mp.play()
        subs.forEachIndexed { i, f -> mp.addSlave(IMedia.Slave.Type.Subtitle, Uri.fromFile(f), i == subs.lastIndex) }
    }

    override val isPlaying get() = mp.isPlaying
    override val isBuffering get() = buffering
    override val position get() = mp.time.coerceAtLeast(0)
    override val duration get() = mp.length.coerceAtLeast(0)
    override fun play() {
        if (ended) { ended = false; mp.stop(); mp.play() } else mp.play()
    }
    override fun pause() = mp.pause()
    override fun seek(ms: Long, exact: Boolean) { mp.setTime(ms.coerceAtLeast(0), !exact) }
    override fun setSpeed(speed: Float) { mp.rate = speed }

    override fun audioTracks(): List<TrackOption> {
        val cur = mp.audioTrack
        return mp.audioTracks?.filter { it.id >= 0 }?.map { TrackOption(it.id.toString(), it.name, it.id == cur) } ?: emptyList()
    }

    override fun subtitleTracks(): List<TrackOption> {
        val cur = mp.spuTrack
        val list = mp.spuTracks?.filter { it.id >= 0 }?.map { TrackOption(it.id.toString(), it.name, it.id == cur) } ?: emptyList()
        return listOf(TrackOption("off", "OFF", cur < 0)) + list
    }

    override fun selectAudio(id: String) { mp.setAudioTrack(id.toInt()) }
    override fun selectSubtitle(id: String?) { mp.setSpuTrack(if (id == null || id == "off") -1 else id.toInt()) }
    override fun addSubtitle(file: File) { mp.addSlave(IMedia.Slave.Type.Subtitle, Uri.fromFile(file), true) }
    override val supportsDelay = true
    override fun setSubtitleDelay(ms: Long) { mp.spuDelay = ms * 1000 }
    override fun setAudioDelay(ms: Long) { mp.audioDelay = ms * 1000 }
    override fun scaleModes() = ScaleMode.entries
    override fun setScale(mode: ScaleMode) {
        mp.videoScale = when (mode) {
            ScaleMode.FIT -> MediaPlayer.ScaleType.SURFACE_BEST_FIT
            ScaleMode.CROP -> MediaPlayer.ScaleType.SURFACE_FIT_SCREEN
            ScaleMode.STRETCH -> MediaPlayer.ScaleType.SURFACE_FILL
            ScaleMode.R16_9 -> MediaPlayer.ScaleType.SURFACE_16_9
            ScaleMode.R4_3 -> MediaPlayer.ScaleType.SURFACE_4_3
            ScaleMode.R21_9 -> MediaPlayer.ScaleType.SURFACE_221_1
            ScaleMode.ORIGINAL -> MediaPlayer.ScaleType.SURFACE_ORIGINAL
        }
    }
    override fun setBoost(percent: Int) { mp.volume = percent.coerceIn(0, 200) }
    override fun chapters(): List<Pair<Long, String>> =
        runCatching { mp.getChapters(-1)?.mapIndexed { i, c -> c.timeOffset to (c.name?.takeIf { it.isNotBlank() } ?: "Chapter ${i + 1}") } }.getOrNull() ?: emptyList()

    override fun release() {
        mp.setEventListener(null)
        mp.stop()
        if (attached) mp.detachViews()
        mp.release()
        lib.release()
        fds.forEach { runCatching { it.close() } }
    }
}
