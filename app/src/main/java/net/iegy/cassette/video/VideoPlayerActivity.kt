package net.iegy.cassette.video

import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.content.BroadcastReceiver
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.drawable.Icon
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.Rational
import android.view.PixelCopy
import android.view.SurfaceView
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.annotation.OptIn
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.util.UnstableApi
import com.google.android.gms.cast.framework.CastSession
import com.google.android.gms.cast.framework.SessionManagerListener
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import net.iegy.cassette.R
import net.iegy.cassette.cast.CastHelper
import net.iegy.cassette.core.Formats
import net.iegy.cassette.core.Playable
import net.iegy.cassette.core.Prefs
import net.iegy.cassette.core.SubtitleUtil
import net.iegy.cassette.playback.PlayerConnection
import net.iegy.cassette.ui.common.CassetteTheme
import java.io.File

@OptIn(UnstableApi::class)
class VideoPlayerActivity : AppCompatActivity(), EngineListener {

    // ---- observable state for the Compose UI ----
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
    /** All subtitle files available for this video (sidecars + added). */
    var subFiles by mutableStateOf<List<File>>(emptyList()); private set
    var secondCues by mutableStateOf<List<net.iegy.cassette.core.Cue>>(emptyList()); private set
    var secondName by mutableStateOf<String?>(null); private set
    var introSkipped by mutableStateOf(false)
    /** Where playback of the current video began; skip-intro only makes sense from the start. */
    var startedFrom by mutableLongStateOf(0L); private set
    var nextCancelled by mutableStateOf(false)
    /** Asks the video screen to open one of its sheets (used by the Windows right-click menu). */
    var requestSheet by mutableIntStateOf(0)
    val preview by lazy { SeekPreview(this) }

    lateinit var host: FrameLayout
    private val handler = Handler(Looper.getMainLooper())
    private var orientationLocked = false
    private var appliedDelays = false
    private var handingOff = false

    private val tick = object : Runnable {
        override fun run() {
            engine?.let { e ->
                position = e.position
                duration = e.duration
                isPlaying = e.isPlaying
                buffering = e.isBuffering
                if (abB > 0 && abA >= 0 && position >= abB) e.seek(abA)
                if (sleepAt in 1..System.currentTimeMillis()) { sleepAt = 0; e.pause() }
                if (isPlaying && position > 0 && position % 5000 < 300) saveResume()
            }
            handler.postDelayed(this, if (isPlaying) 250 else 700)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (Build.VERSION.SDK_INT >= 28) {
            window.attributes = window.attributes.apply { layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES }
        }
        hideSystemBars()
        NightProcessor.enabled = Prefs.nightAudio
        host = FrameLayout(this).apply { setBackgroundColor(android.graphics.Color.BLACK) }
        // Pause background audio: video takes over.
        PlayerConnection.pause()
        setContent { CassetteTheme { VideoScreen(this) } }
        if (VideoQueue.items.isEmpty()) { finish(); return }
        openCurrent(-1, null)
        handler.post(tick)
        registerPipReceiver()
    }

    private fun hideSystemBars() {
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }

    val current: VideoItem? get() = VideoQueue.items.getOrNull(VideoQueue.index)

    /** Subtitle files the user added for the current video; kept across engine switches/reloads. */
    private val extraSubs = mutableListOf<File>()
    private var extraFor: String? = null

    /** Opens the current queue item. [startMs] < 0 means "use saved resume point". */
    fun openCurrent(startMs: Long, forceEngine: String?) {
        val item = current ?: return
        saveResume()
        engine?.let { e -> host.removeView(e.view); e.release() }
        engine = null
        title = item.title
        bookmarks = Prefs.bookmarks(item.uri.toString())
        errorText = null
        appliedDelays = false
        abA = -1; abB = -1
        val useVlc = when (forceEngine) {
            "VLC" -> true
            "EXO" -> false
            else -> Formats.preferVlc(item.uri, item.path ?: item.title, true)
        }
        val texture = !Picture.isDefault
        val e: VideoEngine = if (useVlc) VlcEngine(this, this, texture) else ExoEngine(this, this, texture)
        host.addView(e.view, 0)
        if (texture) host.post { applyPaint() }
        engine = e
        e.setScale(if (scale in e.scaleModes()) scale else ScaleMode.FIT)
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
        lifecycleScope.launch {
            val subs = withContext(Dispatchers.IO) {
                SubtitleUtil.sidecars(item.path).mapNotNull { SubtitleUtil.normalize(this@VideoPlayerActivity, android.net.Uri.fromFile(it), it.name) }
            } + added
            subFiles = subs
            if (engine === e) {
                e.open(item.uri, item.title, start, subs)
                if (speed != 1f) e.setSpeed(speed)
                if (boost != 100) e.setBoost(boost)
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

    fun next() {
        if (VideoQueue.index + 1 < VideoQueue.items.size) { VideoQueue.index++; openCurrent(-1, null) }
    }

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
    fun cycleScale() {
        val modes = engine?.scaleModes() ?: return
        setScaleMode(modes[(modes.indexOf(scale) + 1) % modes.size])
    }
    fun setBoostValue(v: Int) { boost = v; engine?.setBoost(v) }

    fun setSubtitleDelay(ms: Long) {
        subDelay = ms
        val e = engine ?: return
        if (!e.supportsDelay) { switchEngine(); return }
        e.setSubtitleDelay(ms)
    }

    fun setAudioDelayValue(ms: Long) {
        audioDelay = ms
        val e = engine ?: return
        if (!e.supportsDelay) { switchEngine(); return }
        e.setAudioDelay(ms)
    }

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

    fun removeBookmark(ms: Long) {
        val item = current ?: return
        bookmarks = bookmarks - ms
        Prefs.setBookmarks(item.uri.toString(), bookmarks)
    }

    fun jumpTo(i: Int) {
        if (i !in VideoQueue.items.indices || i == VideoQueue.index) return
        VideoQueue.index = i
        openCurrent(-1, null)
    }

    /** External audio (e.g. a dub). Mo2 can't read content:// so it gets a cached copy. */
    fun addAudioTrack(uri: android.net.Uri) {
        val e = engine ?: return
        lifecycleScope.launch {
            val target = if (e.name == "VLC" && uri.scheme == "content") withContext(Dispatchers.IO) {
                runCatching {
                    val name = SubtitleUtil.displayName(this@VideoPlayerActivity, uri) ?: "audio"
                    val out = File(File(cacheDir, "audio").apply { mkdirs() }, name.replace(Regex("[^A-Za-z0-9._-]"), "_"))
                    contentResolver.openInputStream(uri)?.use { i -> out.outputStream().use { o -> i.copyTo(o) } }
                    android.net.Uri.fromFile(out)
                }.getOrNull()
            } else uri
            if (target == null) { toast("✕"); return@launch }
            e.addAudioTrack(target)
            osdMessage = "♫ " + getString(R.string.audio_added)
        }
    }

    /** Returns false when Jisr isn't installed. */
    fun shareCurrent(viaJisr: Boolean): Boolean {
        val item = current ?: return true
        val u = net.iegy.cassette.core.MediaRepository.playUri(item.uri, item.path)
        if (!viaJisr) { net.iegy.cassette.core.Share.any(this, listOf(u), item.mime ?: "video/*"); return true }
        engine?.pause()
        return net.iegy.cassette.core.Share.viaJisr(this, listOf(u), item.mime ?: "video/*")
    }

    fun setSecondSubtitle(f: File?) {
        if (f == null) { secondCues = emptyList(); secondName = null; return }
        lifecycleScope.launch {
            secondCues = withContext(Dispatchers.IO) { net.iegy.cassette.core.SubParser.parse(f) }
            secondName = f.name.substringAfter('_')
        }
    }

    /** Live colour correction; switches to a TextureView (one quick reload) the first time it's needed. */
    fun applyPicture() {
        val e = engine ?: return
        if (!Picture.isDefault && !e.usesTexture) { openCurrent(e.position, e.name); return }
        applyPaint()
    }

    private fun applyPaint() {
        val tv = findTexture(host) ?: return
        val p = Picture.paint()
        tv.setLayerPaint(p)
        tv.invalidate()
    }

    private fun findTexture(v: View): android.view.TextureView? {
        if (v is android.view.TextureView) return v
        if (v is ViewGroup) for (i in 0 until v.childCount) findTexture(v.getChildAt(i))?.let { return it }
        return null
    }

    fun setNight(on: Boolean) {
        Prefs.nightAudio = on
        NightProcessor.enabled = on
        val e = engine ?: return
        if (e.name == "VLC") openCurrent(e.position, e.name)
        osdMessage = if (on) "☾ NIGHT" else "☾ OFF"
    }

    fun applySubtitleStyle() {
        val e = engine ?: return
        if (e.applySubtitleStyle()) { osdMessage = getString(R.string.sub_style_applied); return }
        // Mo2 bakes the style in at start-up: reload in place, keeping position and subtitles.
        val pos = e.position
        openCurrent(pos, e.name)
        osdMessage = getString(R.string.sub_style_applied)
    }

    fun addSubtitleFile(f: File) {
        extraSubs += f
        subFiles = subFiles + f
        engine?.addSubtitle(f)
        osdMessage = getString(R.string.sub_loaded)
    }

    fun addSubtitle(uri: android.net.Uri) {
        lifecycleScope.launch {
            val f = withContext(Dispatchers.IO) { SubtitleUtil.normalize(this@VideoPlayerActivity, uri) }
            if (f == null) { toast(getString(R.string.sub_failed)); return@launch }
            extraSubs += f
            subFiles = subFiles + f
            engine?.addSubtitle(f)
            osdMessage = getString(R.string.sub_loaded)
        }
    }

    fun rotate() {
        orientationLocked = true
        requestedOrientation = if (resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE)
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT else ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
    }

    /** Phones are always full screen; the shared screen only shows this button on Windows. */
    fun toggleFullscreen() = rotate()

    fun playAsAudio() {
        val item = current ?: return
        val pos = engine?.position ?: 0
        handingOff = true
        PlayerConnection.play(this, listOf(Playable(item.uri, item.title, isVideo = true)), 0, pos)
        finish()
    }

    fun castNow() {
        val item = current ?: return
        if (!CastHelper.likelySupported(item.uri)) toast(getString(R.string.cast_format_warn))
        if (CastHelper.cast(this, item.uri, item.title, true, position)) {
            engine?.pause(); casting = true; osdMessage = "CAST ▸ TV"
        } else toast(getString(R.string.cast_connect_first))
    }

    // ---------- EngineListener ----------
    override fun onStateChanged() {
        val e = engine ?: return
        isPlaying = e.isPlaying
        buffering = e.isBuffering
        duration = e.duration
        if (isPlaying && !appliedDelays && e.supportsDelay) {
            appliedDelays = true
            if (subDelay != 0L) e.setSubtitleDelay(subDelay)
            if (audioDelay != 0L) e.setAudioDelay(audioDelay)
        }
        updatePipParams()
    }

    override fun onEnded() {
        saveResume()
        if (Prefs.autoNext && !nextCancelled && VideoQueue.index + 1 < VideoQueue.items.size) next() else { isPlaying = false }
    }

    override fun onError(message: String) {
        val e = engine
        if (e != null && e.name == "EXO") {
            // ExoPlayer could not handle it: libVLC almost certainly can.
            osdMessage = "Mo1 ✕ → Mo2"
            openCurrent(e.position, "VLC")
        } else errorText = message
    }

    override fun onVideoSize(width: Int, height: Int) {
        if (width <= 0 || height <= 0) return
        videoW = width; videoH = height
        if (!orientationLocked) {
            requestedOrientation = if (width >= height) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            else ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
        }
        updatePipParams()
    }

    override fun onTracksChanged() { tracksVersion++ }

    // ---------- brightness & volume ----------
    fun brightness(): Float {
        val b = window.attributes.screenBrightness
        return if (b < 0) runCatching { android.provider.Settings.System.getInt(contentResolver, android.provider.Settings.System.SCREEN_BRIGHTNESS) / 255f }.getOrDefault(0.5f) else b
    }

    fun setBrightness(v: Float) {
        window.attributes = window.attributes.apply { screenBrightness = v.coerceIn(0.01f, 1f) }
    }

    private val audio by lazy { getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    fun volume(): Float = audio.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
    fun setVolume(v: Float) {
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, (v * max).toInt().coerceIn(0, max), 0)
    }

    // ---------- screenshot ----------
    fun screenshot() {
        findTexture(host)?.bitmap?.let { b ->
            lifecycleScope.launch {
                val ok = withContext(Dispatchers.IO) { saveBitmap(b) }
                osdMessage = if (ok) getString(R.string.shot_saved) else "✕"
            }
            return
        }
        val sv = findSurface(host) ?: run { toast("✕"); return }
        if (sv.width <= 0) return
        val bmp = Bitmap.createBitmap(sv.width, sv.height, Bitmap.Config.ARGB_8888)
        PixelCopy.request(sv, bmp, { res ->
            if (res == PixelCopy.SUCCESS) lifecycleScope.launch {
                val ok = withContext(Dispatchers.IO) { saveBitmap(bmp) }
                osdMessage = if (ok) getString(R.string.shot_saved) else "✕"
            } else toast("✕")
        }, handler)
    }

    private fun findSurface(v: View): SurfaceView? {
        if (v is SurfaceView) return v
        if (v is ViewGroup) for (i in 0 until v.childCount) findSurface(v.getChildAt(i))?.let { return it }
        return null
    }

    private fun saveBitmap(bmp: Bitmap): Boolean = runCatching {
        val name = "Cassette_${System.currentTimeMillis()}.jpg"
        if (Build.VERSION.SDK_INT >= 29) {
            val cv = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, name)
                put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/Cassette")
            }
            val uri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cv) ?: return false
            contentResolver.openOutputStream(uri)?.use { bmp.compress(Bitmap.CompressFormat.JPEG, 95, it) }
        } else {
            val dir = getExternalFilesDir(Environment.DIRECTORY_PICTURES) ?: return false
            File(dir, name).outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 95, it) }
        }
        true
    }.getOrDefault(false)

    // ---------- resume ----------
    private fun saveResume() {
        val item = current ?: return
        val e = engine ?: return
        val d = e.duration
        if (d > 0) Prefs.saveResume(item.uri.toString(), e.position, d)
    }

    // ---------- picture in picture ----------
    private val pipReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context?, i: Intent?) {
            when (i?.getIntExtra("a", 0)) { 1 -> togglePlay(); 2 -> seekBy(-10_000); 3 -> seekBy(10_000) }
            handler.postDelayed({ updatePipParams() }, 150)
        }
    }

    private fun registerPipReceiver() {
        ContextCompat.registerReceiver(this, pipReceiver, IntentFilter(PIP_ACTION), ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    private fun pipParams(): PictureInPictureParams? {
        if (Build.VERSION.SDK_INT < 26) return null
        val ratio = Rational(videoW, videoH).let {
            val r = videoW.toFloat() / videoH
            when { r > 2.39f -> Rational(239, 100); r < 0.42f -> Rational(42, 100); else -> it }
        }
        fun action(code: Int, icon: Int, label: String) = RemoteAction(
            Icon.createWithResource(this, icon), label, label,
            PendingIntent.getBroadcast(this, code, Intent(PIP_ACTION).setPackage(packageName).putExtra("a", code), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT),
        )
        val b = PictureInPictureParams.Builder().setAspectRatio(ratio).setActions(
            listOf(
                action(2, R.drawable.ic_rew, "-10"),
                action(1, if (isPlaying) R.drawable.ic_pause else R.drawable.ic_play, "play"),
                action(3, R.drawable.ic_ff, "+10"),
            )
        )
        if (Build.VERSION.SDK_INT >= 31) b.setAutoEnterEnabled(Prefs.autoPip && isPlaying).setSeamlessResizeEnabled(true)
        return b.build()
    }

    private fun updatePipParams() {
        if (Build.VERSION.SDK_INT >= 26) runCatching { pipParams()?.let { setPictureInPictureParams(it) } }
    }

    fun enterPip() {
        if (Build.VERSION.SDK_INT >= 26 && packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_PICTURE_IN_PICTURE)) {
            runCatching { enterPictureInPictureMode(pipParams()!!) }
        } else toast(getString(R.string.pip_unsupported))
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (Build.VERSION.SDK_INT in 26..30 && Prefs.autoPip && isPlaying) enterPip()
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        inPip = isInPictureInPictureMode
    }

    // ---------- cast ----------
    private val castListener = object : SessionManagerListener<CastSession> {
        override fun onSessionStarted(s: CastSession, id: String) = castNow()
        override fun onSessionResumed(s: CastSession, wasSuspended: Boolean) {}
        override fun onSessionEnded(s: CastSession, error: Int) { casting = false }
        override fun onSessionStarting(s: CastSession) {}
        override fun onSessionStartFailed(s: CastSession, error: Int) {}
        override fun onSessionEnding(s: CastSession) {
            val remote = s.remoteMediaClient?.approximateStreamPosition ?: 0
            if (casting && remote > 0) seekTo(remote)
        }
        override fun onSessionResuming(s: CastSession, id: String) {}
        override fun onSessionResumeFailed(s: CastSession, error: Int) {}
        override fun onSessionSuspended(s: CastSession, reason: Int) {}
    }

    override fun onResume() {
        super.onResume()
        hideSystemBars()
        CastHelper.context(this)?.sessionManager?.addSessionManagerListener(castListener, CastSession::class.java)
    }

    override fun onPause() {
        super.onPause()
        saveResume()
        CastHelper.context(this)?.sessionManager?.removeSessionManagerListener(castListener, CastSession::class.java)
    }

    override fun onStop() {
        super.onStop()
        if (inPip || handingOff || isChangingConfigurations) return
        if (Prefs.bgPlay && engine?.isPlaying == true) { playAsAudio(); return }
        engine?.pause()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openCurrent(-1, null)
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        runCatching { unregisterReceiver(pipReceiver) }
        saveResume()
        engine?.release()
        engine = null
        runCatching { preview.release() }
        super.onDestroy()
    }

    fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    companion object { const val PIP_ACTION = "net.iegy.cassette.PIP" }
}
