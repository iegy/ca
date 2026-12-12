package net.iegy.cassette

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.util.UnstableApi
import com.google.android.gms.cast.framework.CastSession
import com.google.android.gms.cast.framework.SessionManagerListener
import kotlinx.coroutines.launch
import net.iegy.cassette.cast.CastButton
import net.iegy.cassette.cast.CastHelper
import net.iegy.cassette.core.MediaRepository
import net.iegy.cassette.core.Prefs
import net.iegy.cassette.playback.PlayerConnection
import net.iegy.cassette.ui.audio.AudioMode
import net.iegy.cassette.ui.common.CassetteTheme
import net.iegy.cassette.ui.common.Clicker
import net.iegy.cassette.ui.common.P
import net.iegy.cassette.ui.common.RetroFonts
import net.iegy.cassette.ui.net.NetworkScreen
import net.iegy.cassette.ui.settings.SettingsScreen
import net.iegy.cassette.ui.video.VhsLibrary
import net.iegy.cassette.update.Release
import net.iegy.cassette.update.Updater
import net.iegy.cassette.update.notesFor

@OptIn(UnstableApi::class)
class MainActivity : AppCompatActivity() {

    private val castListener = object : SessionManagerListener<CastSession> {
        override fun onSessionStarted(s: CastSession, id: String) {
            // Send the tape that's playing in the deck to the TV.
            val uri = PlayerConnection.currentUri() ?: return
            if (CastHelper.cast(this@MainActivity, uri, PlayerConnection.state.value.title, false, PlayerConnection.currentPosition())) PlayerConnection.pause()
        }
        override fun onSessionResumed(s: CastSession, wasSuspended: Boolean) {}
        override fun onSessionEnded(s: CastSession, error: Int) {}
        override fun onSessionStarting(s: CastSession) {}
        override fun onSessionStartFailed(s: CastSession, error: Int) {}
        override fun onSessionEnding(s: CastSession) {}
        override fun onSessionResuming(s: CastSession, id: String) {}
        override fun onSessionResumeFailed(s: CastSession, error: Int) {}
        override fun onSessionSuspended(s: CastSession, reason: Int) {}
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        Clicker.init(this)
        PlayerConnection.connect(this)
        setContent { CassetteTheme { MainScreen() } }
    }

    override fun onResume() {
        super.onResume()
        CastHelper.context(this)?.sessionManager?.addSessionManagerListener(castListener, CastSession::class.java)
    }

    override fun onPause() {
        super.onPause()
        CastHelper.context(this)?.sessionManager?.removeSessionManagerListener(castListener, CastSession::class.java)
    }

    fun hasMediaPermission(): Boolean {
        val perms = if (Build.VERSION.SDK_INT >= 33) listOf(Manifest.permission.READ_MEDIA_AUDIO, Manifest.permission.READ_MEDIA_VIDEO)
        else listOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        return perms.all { ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED }
    }

    val tourRequest = androidx.compose.runtime.mutableStateOf(false)
    val tabState = androidx.compose.runtime.mutableIntStateOf(Prefs.lastTab.coerceIn(0, 4))
    fun switchTab(t: Int) { tabState.intValue = t; Prefs.lastTab = t }

    fun loadLibrary() { lifecycleScope.launch { MediaRepository.refresh(this@MainActivity) } }
}

@Composable
private fun MainScreen() {
    val act = LocalContext.current as MainActivity
    val scope = rememberCoroutineScope()
    var tab by act.tabState
    var update by remember { mutableStateOf<Release?>(null) }
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { act.loadLibrary() }

    LaunchedEffect(Unit) {
        if (act.hasMediaPermission()) act.loadLibrary()
        val wanted = buildList {
            if (Build.VERSION.SDK_INT >= 33) { add(Manifest.permission.READ_MEDIA_AUDIO); add(Manifest.permission.READ_MEDIA_VIDEO); add(Manifest.permission.POST_NOTIFICATIONS) }
            else add(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
        permLauncher.launch(wanted.toTypedArray())
        // Daily silent update check.
        if (System.currentTimeMillis() - Prefs.lastUpdateCheck > 20 * 3600_000L) {
            Prefs.lastUpdateCheck = System.currentTimeMillis()
            update = Updater.check()
        }
    }

    var tour by remember { mutableStateOf(!Prefs.tourDone) }
    val tourReq by act.tourRequest
    if (tour || tourReq) {
        net.iegy.cassette.ui.tour.Tour { tour = false; act.tourRequest.value = false; Prefs.tourDone = true }
        return
    }
    var crash by remember { mutableStateOf(net.iegy.cassette.core.Crash.pending(act)) }
    crash?.let { report ->
        AlertDialog(
            onDismissRequest = { net.iegy.cassette.core.Crash.clear(act); crash = null },
            title = { Text(stringResource(R.string.crash_title)) },
            text = { Text(stringResource(R.string.crash_body)) },
            confirmButton = { TextButton(onClick = { net.iegy.cassette.core.Crash.send(act, report); crash = null }) { Text(stringResource(R.string.crash_send)) } },
            dismissButton = { TextButton(onClick = { net.iegy.cassette.core.Crash.clear(act); crash = null }) { Text(stringResource(R.string.later)) } },
        )
    }
    BoxWithConstraints(Modifier.fillMaxSize().background(P.bg)) {
        val wide = maxWidth >= 600.dp
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
            ModeBar(tab) { tab = it; Prefs.lastTab = it; Clicker.click() }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when (tab) {
                    0 -> AudioMode(wide)
                    1 -> VhsLibrary(wide)
                    2 -> net.iegy.cassette.ui.files.FilesScreen()
                    3 -> NetworkScreen()
                    else -> SettingsScreen()
                }
            }
        }
    }

    update?.let { r ->
        AlertDialog(
            onDismissRequest = { update = null },
            title = { Text(stringResource(R.string.update_available, r.version)) },
            text = { Text(r.notesFor(stringResource(R.string.notes_lang)).take(600)) },
            confirmButton = {
                TextButton(onClick = {
                    update = null
                    scope.launch { Updater.download(act, r) {}?.let { Updater.install(act, it) } }
                }) { Text(stringResource(R.string.update_install)) }
            },
            dismissButton = { TextButton(onClick = { update = null }) { Text(stringResource(R.string.later)) } },
        )
    }
}

/** Top selector styled like a deck's function slide-switch. */
@Composable
private fun ModeBar(tab: Int, onTab: (Int) -> Unit) {
    val labels = listOf(stringResource(R.string.mode_audio), stringResource(R.string.mode_video), stringResource(R.string.mode_files), stringResource(R.string.mode_net))
    val n = labels.size
    val pos by animateFloatAsState(tab.coerceAtMost(n - 1).toFloat(), label = "switch")
    Row(Modifier.fillMaxWidth().background(P.bg2).padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("◉ CASSETTE", color = P.accent, fontFamily = RetroFonts.brand, fontSize = 18.sp, letterSpacing = 2.sp)
        val acc = P.accent
        val rtl = androidx.compose.ui.platform.LocalLayoutDirection.current == androidx.compose.ui.unit.LayoutDirection.Rtl
        Box(Modifier.weight(1f).padding(horizontal = 10.dp).height(34.dp).clip(RoundedCornerShape(8.dp)).background(P.chip)) {
            Canvas(Modifier.fillMaxSize()) {
                val w = size.width / n
                // Row children are mirrored in Arabic, so the highlight must be too.
                val x = if (rtl) size.width - w * (pos + 1) else w * pos
                if (tab < n) drawRoundRect(acc, Offset(x + 3f, 3f), Size(w - 6f, size.height - 6f), CornerRadius(14f))
            }
            Row(Modifier.fillMaxSize()) {
                labels.forEachIndexed { i, l ->
                    Box(Modifier.weight(1f).fillMaxSize().clickable { onTab(i) }, contentAlignment = Alignment.Center) {
                        Text(l, fontFamily = RetroFonts.brand, fontSize = 14.sp, letterSpacing = 1.sp, maxLines = 1, color = if (i == tab) P.onAccent else P.muted)
                    }
                }
            }
        }
        CastButton(Modifier.size(40.dp))
        IconButton(onClick = { onTab(4) }) { Icon(Icons.Default.Settings, null, tint = if (tab == 4) P.accent else P.muted) }
    }
}
