package net.iegy.cassette.video

import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asSkiaBitmap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.swing.Swing
import kotlinx.coroutines.withContext
import net.iegy.cassette.R
import net.iegy.cassette.core.Formats
import net.iegy.cassette.core.Playable
import net.iegy.cassette.core.Prefs
import net.iegy.cassette.core.SubtitleUtil
import net.iegy.cassette.desktop.MasterVolume
import net.iegy.cassette.desktop.Toasts
import net.iegy.cassette.desktop.VideoWindows
import net.iegy.cassette.desktop.engine.Natives
import net.iegy.cassette.playback.PlayerConnection
import java.io.File

/**
 * Windows counterpart of the Android video activity: same observable state and actions,
 * so the shared VideoScreen (VideoUi.kt) drives it unchanged.
 */
class VideoPlayerActivity : android.content.Context(), EngineListener {
    var engine by mutableStateOf<VideoEngine?>(null); private set
    var isPlaying by mutableStateOf(false); private set
    var buffering by mutableStateOf(false); private set
    var position by mutableLongStateOf(0L); private set
    var duration by mutableLongStateOf(0L); private set
    var title by mutableStateOf(""); private set
    var errorText by mutableStateOf<String?>(null)
    var tracksVersion by mutableIntStateOf(0); private set
    var speed by mutableFloatStateOf(1f); private set
    var scale by mutableStateOf(ScaleMode.FIT); private set
    var subDelay by mutableLongStateOf(0L); private set
    var audioDelay by mutableLongStateOf(0L); private set
    var boost by mutableIntStateOf(100); private set
    var abA by mutableLongStateOf(-1L); private set
    var abB by mutableLongStateOf(-1L); private set
    var inPip by mutableStateOf(false); private set
    var resumedFrom by mutableLongStateOf(0L)
    var videoW by mutableIntStateOf(16); private set
    var videoH by mutableIntStateOf(9); private set
    var sleepAt by mutableLongStateOf(0L)
    var casting by mutableStateOf(false); private set
    var osdMessage by mutableStateOf<String?>(null)
    var bookmarks by mutableStateOf<List<Long>>(emptyList()); private set
    var subFiles by mutableStateOf<List<File>>(emptyList()); private set
    var secondCues by mutableStateOf<List<net.iegy.cassette.core.Cue>>(emptyList()); private set
    var secondName by mutableStateOf<String?>(null); private set
    var introSkipped by mutableStateOf(false)
    var startedFrom by mutableLongStateOf(0L); private set
    var nextCancelled by mutableStateOf(false)
    var requestSheet by mutableIntStateOf(0)
    /** Windows extras. */
    var rotation by mutableIntStateOf(0); private set
    var dim by mutableFloatStateOf(0f); private set
    var fullscreen by mutableStateOf(false)
    var muted by mutableStateOf(false); private set
    val preview by lazy { SeekPreview() }
    val host = VideoHost(this)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Swing)
    private var ticker: Job? = null
    private var appliedDelays = false
    private var handingOff = false

    val current: VideoItem? get() = VideoQueue.items.getOrNull(VideoQueue.index)
    private val extraSubs = mutableListOf<File>()
    private var extraFor: String? = null

    fun start() {
        NightProcessor.enabled = Prefs.nightAudio
        PlayerConnection.pause()
        openCurrent(-1, null)
        ticker = scope.launch {
            while (isActive) {
                engine?.let { e ->
                    position = e.position; e.duration.takeIf { it > 0 }?.let { duration = it }; isPlaying = e.isPlaying; buffering = e.isBuffering
                    if (abB > 0 && abA >= 0 && position >= abB) e.seek(abA)
                    if (sleepAt in 1..System.currentTimeMillis()) { sleepAt = 0; e.pause() }
                    if (isPlaying && position > 0 && position % 5000 < 300) saveResume()
                }
                delay(if (isPlaying) 200 else 600)
            }
        }
    }

    private fun newEngine(vlc: Boolean): VideoEngine? {
        val wantMpv = !vlc && Natives.mpvDir != null
        if (!vlc && Natives.mpvDir == null) osdMessage = "Mo1 ✕ (missing) → Mo2"
        return runCatching { if (wantMpv) MpvEngine(this) else VlcEngine(this) }
            .onFailure { System.err.println("engine start failed: $it"); it.printStackTrace(); osdMessage = (if (wantMpv) "Mo1" else "Mo2") + " ✕ " + (it.message ?: it.javaClass.simpleName).take(60) }
            .recoverCatching { if (wantMpv) VlcEngine(this) else MpvEngine(this) }
            .onFailure { errorText = "No media engine could start: ${it.message}" }
            .getOrNull()
    }

    fun openCurrent(startMs: Long, forceEngine: String?) {
        val item = current ?: return
        saveResume()
        engine?.release()
        engine = null
        title = item.title
        duration = 0; position = 0
        bookmarks = Prefs.bookmarks(item.uri.toString())
        errorText = null
        appliedDelays = false
        abA = -1; abB = -1
        val useVlc = when (forceEngine) { "VLC" -> true; "EXO" -> false; else -> Formats.preferVlc(item.uri, item.path ?: item.title, true) }
        val e = newEngine(useVlc) ?: return
        engine = e
        val saved = Prefs.resumePos(item.uri.toString())
        val start = when {
            startMs >= 0 -> startMs
            saved > 0 && Prefs.autoResume -> { resumedFrom = saved; saved }
            else -> 0L
        }
        if (extraFor != item.uri.toString()) {
            extraSubs.clear(); extraFor = item.uri.toString()
            secondCues = emptyList(); secondName = null; introSkipped = false; nextCancelled = false
        }
        val added = extraSubs.toList()
        startedFrom = start
        System.err.println("video: ${e.name} from $start · ${item.uri}")
        VideoWindows.title.value = item.title
        scope.launch {
            val subs = withContext(Dispatchers.IO) {
                SubtitleUtil.sidecars(item.path).mapNotNull { SubtitleUtil.normalize(this@VideoPlayerActivity, Uri.fromFile(it), it.name) }
            } + added
            subFiles = subs
            if (engine === e) {
                e.open(item.uri, item.title, start, subs)
                // Watchdog: Mo1 that hasn't started within 9 s hands the file to Mo2.
                if (e.name == "EXO") launch {
                    delay(9000)
                    if (engine === e && e.duration <= 0 && !e.isPlaying && errorText == null) {
                        System.err.println("Mo1 did not start: ${item.uri}")
                        onError("Mo1 did not start")
                    }
                }
                // Opens the file in the scrub-preview decoder now, so the first hover preview is instant.
                launch { runCatching { preview.frame(net.iegy.cassette.core.MediaRepository.playUri(item.uri, item.path), start + 5000, 320) } }
                if (speed != 1f) e.setSpeed(speed)
                e.setBoost(boost)
            }
        }
    }

    fun switchEngine() {
        val e = engine ?: return
        val pos = e.position
        resumedFrom = 0
        openCurrent(pos, if (e.name == "VLC") "EXO" else "VLC")
        osdMessage = "ENGINE → ${net.iegy.cassette.core.engineLabel(engine?.name)}"
    }

    fun next() { if (VideoQueue.index + 1 < VideoQueue.items.size) { VideoQueue.index++; openCurrent(-1, null) } }
    fun previous() {
        val e = engine
        if (e != null && e.position > 5000) e.seek(0)
        else if (VideoQueue.index > 0) { VideoQueue.index--; openCurrent(-1, null) }
    }

    fun togglePlay() { engine?.let { if (it.isPlaying) it.pause() else it.play() } }
    fun seekTo(ms: Long, exact: Boolean = true) { engine?.seek(ms.coerceIn(0, maxOf(duration, 0)), exact); position = ms }
    fun seekBy(ms: Long) = seekTo(position + ms, true)
    fun setSpeedValue(v: Float) { speed = v; engine?.setSpeed(v) }
    fun setScaleMode(m: ScaleMode) { scale = m; engine?.setScale(m); osdMessage = m.label }
    fun cycleScale() { val modes = engine?.scaleModes() ?: return; setScaleMode(modes[(modes.indexOf(scale) + 1) % modes.size]) }
    fun setBoostValue(v: Int) { boost = v; engine?.setBoost(v) }
    fun setSubtitleDelay(ms: Long) { subDelay = ms; engine?.setSubtitleDelay(ms) }
    fun setAudioDelayValue(ms: Long) { audioDelay = ms; engine?.setAudioDelay(ms) }

    fun abRepeat() {
        when {
            abA < 0 -> { abA = position; osdMessage = "A ▸ ${Formats.time(abA)}" }
            abB < 0 && position > abA + 500 -> { abB = position; osdMessage = "A-B ⟲" }
            else -> { abA = -1; abB = -1; osdMessage = "A-B OFF" }
        }
    }

    fun addBookmark() {
        val item = current ?: return
        bookmarks = (bookmarks + position).distinct().sorted()
        Prefs.setBookmarks(item.uri.toString(), bookmarks)
        osdMessage = "★ ${Formats.time(position)}"
    }
    fun removeBookmark(ms: Long) { val item = current ?: return; bookmarks = bookmarks - ms; Prefs.setBookmarks(item.uri.toString(), bookmarks) }

    fun jumpTo(i: Int) { if (i !in VideoQueue.items.indices || i == VideoQueue.index) return; VideoQueue.index = i; openCurrent(-1, null) }

    fun addAudioTrack(uri: Uri) { engine?.addAudioTrack(uri); osdMessage = "♫ " + getString(R.string.audio_added) }

    fun shareCurrent(viaJisr: Boolean): Boolean {
        val item = current ?: return true
        val u = net.iegy.cassette.core.MediaRepository.playUri(item.uri, item.path)
        if (!viaJisr) { net.iegy.cassette.core.Share.any(this, listOf(u), item.mime ?: "video/*"); return true }
        engine?.pause()
        return net.iegy.cassette.core.Share.viaJisr(this, listOf(u), item.mime ?: "video/*")
    }

    fun setSecondSubtitle(f: File?) {
        if (f == null) { secondCues = emptyList(); secondName = null; return }
        scope.launch {
            secondCues = withContext(Dispatchers.IO) { net.iegy.cassette.core.SubParser.parse(f) }
            secondName = f.name.substringAfter('_')
        }
    }

    /** Colour correction is applied while drawing: nothing to reload on Windows. */
    fun applyPicture() { host.hashCode(); engine?.frames?.version?.let { it.longValue++ } }

    fun setNight(on: Boolean) {
        Prefs.nightAudio = on; NightProcessor.enabled = on
        val e = engine ?: return
        if (e.name == "VLC") openCurrent(e.position, e.name) else e.setNight(on)
        osdMessage = if (on) "☾ NIGHT" else "☾ OFF"
    }

    fun applySubtitleStyle() {
        val e = engine ?: return
        if (e.applySubtitleStyle()) { osdMessage = getString(R.string.sub_style_applied); return }
        openCurrent(e.position, e.name)
        osdMessage = getString(R.string.sub_style_applied)
    }

    fun addSubtitleFile(f: File) { extraSubs += f; subFiles = subFiles + f; engine?.addSubtitle(f); osdMessage = getString(R.string.sub_loaded) }

    fun addSubtitle(uri: Uri) {
        scope.launch {
            val f = withContext(Dispatchers.IO) { SubtitleUtil.normalize(this@VideoPlayerActivity, uri) }
            if (f == null) { toast(getString(R.string.sub_failed)); return@launch }
            addSubtitleFile(f)
        }
    }

    fun rotate() { rotation = (rotation + 90) % 360; osdMessage = "⟳ $rotation°" }

    fun toggleFullscreen() { if (inPip) enterPip(); fullscreen = !fullscreen }

    fun playAsAudio() {
        val item = current ?: return
        val pos = engine?.position ?: 0
        handingOff = true
        PlayerConnection.play(this, listOf(Playable(item.uri, item.title, isVideo = true)), 0, pos)
        finish()
    }

    fun castNow() {
        val item = current ?: return
        val ok = net.iegy.cassette.cast.CastHelper.cast(this, item.uri, item.title, true, position)
        if (ok) { engine?.pause(); casting = true; osdMessage = "CAST ▸ TV" } else toast(getString(R.string.cast_connect_first))
    }

    // ---------- EngineListener (called from engine threads) ----------
    override fun onStateChanged() { scope.launch {
        val e = engine ?: return@launch
        isPlaying = e.isPlaying; buffering = e.isBuffering; e.duration.takeIf { it > 0 }?.let { duration = it }
        if (isPlaying && !appliedDelays && e.supportsDelay) {
            appliedDelays = true
            if (subDelay != 0L) e.setSubtitleDelay(subDelay)
            if (audioDelay != 0L) e.setAudioDelay(audioDelay)
        }
    } }

    override fun onEnded() { scope.launch {
        saveResume()
        if (Prefs.autoNext && !nextCancelled && VideoQueue.index + 1 < VideoQueue.items.size) next() else isPlaying = false
    } }

    override fun onError(message: String) { System.err.println("engine error: $message"); scope.launch {
        val e = engine
        if (e != null && e.name == "EXO") { osdMessage = "Mo1 ✕ → Mo2"; openCurrent(e.position, "VLC") } else errorText = message
    } }

    override fun onVideoSize(width: Int, height: Int) { scope.launch { if (width > 0 && height > 0) { videoW = width; videoH = height } } }
    override fun onTracksChanged() { scope.launch { tracksVersion++ } }

    // ---------- brightness & volume ----------
    fun brightness(): Float = 1f - dim
    fun setBrightness(v: Float) { dim = (1f - v).coerceIn(0f, 0.9f) }
    fun volume(): Float = MasterVolume.value.value
    fun setVolume(v: Float) { MasterVolume.set(v); if (muted && v > 0) muted = false }
    private var beforeMute = 0.8f
    fun toggleMute() {
        if (muted) { MasterVolume.set(beforeMute); muted = false; osdMessage = "🔊" }
        else { beforeMute = MasterVolume.value.value; MasterVolume.set(0f); muted = true; osdMessage = "🔇" }
    }

    fun screenshot() {
        val img = engine?.frames?.latest ?: run { toast("✕"); return }
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    val dir = File(System.getProperty("user.home"), "Pictures/Cassette").apply { mkdirs() }
                    val data = org.jetbrains.skia.Image.makeFromBitmap(img.asSkiaBitmap()).encodeToData(org.jetbrains.skia.EncodedImageFormat.JPEG, 95)!!
                    File(dir, "Cassette_${System.currentTimeMillis()}.jpg").writeBytes(data.bytes)
                    true
                }.getOrDefault(false)
            }
            osdMessage = if (ok) getString(R.string.shot_saved) else "✕"
        }
    }

    private fun saveResume() {
        val item = current ?: return
        val e = engine ?: return
        val d = e.duration
        if (d > 0) Prefs.saveResume(item.uri.toString(), e.position, d)
    }

    /** Mini player: a small always-on-top window. */
    fun enterPip() { inPip = !inPip; VideoWindows.pip.value = inPip }

    fun finish() {
        saveResume()
        if (!handingOff && Prefs.bgPlay && engine?.isPlaying == true) { handingOff = true; playAsAudio(); return }
        ticker?.cancel()
        engine?.release(); engine = null
        runCatching { preview.release() }
        scope.cancel()
        VideoWindows.close(this)
    }

    fun toast(s: String) = Toasts.show(s)
}
