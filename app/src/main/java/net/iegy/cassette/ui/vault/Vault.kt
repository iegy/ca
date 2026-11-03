package net.iegy.cassette.ui.vault

import androidx.annotation.OptIn
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.media3.common.util.UnstableApi
import net.iegy.cassette.R
import net.iegy.cassette.core.MediaRepository
import net.iegy.cassette.core.Playable
import net.iegy.cassette.playback.PlayerConnection
import net.iegy.cassette.ui.common.P
import net.iegy.cassette.ui.common.RetroFonts
import net.iegy.cassette.ui.video.toItem
import net.iegy.cassette.video.VideoQueue

object VaultLock {
    @Volatile var unlockedUntil = 0L

    /** Fingerprint / face / device PIN. Falls back to opening if the device has no lock at all. */
    fun unlock(act: FragmentActivity, onOk: () -> Unit) {
        if (System.currentTimeMillis() < unlockedUntil) { onOk(); return }
        val auth = BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL
        val can = BiometricManager.from(act).canAuthenticate(auth)
        if (can != BiometricManager.BIOMETRIC_SUCCESS) { onOk(); return }
        val prompt = BiometricPrompt(act, ContextCompat.getMainExecutor(act), object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                unlockedUntil = System.currentTimeMillis() + 5 * 60_000
                onOk()
            }
        })
        prompt.authenticate(
            BiometricPrompt.PromptInfo.Builder()
                .setTitle(act.getString(R.string.vault_title))
                .setSubtitle(act.getString(R.string.vault_unlock))
                .setAllowedAuthenticators(auth)
                .build()
        )
    }
}

@OptIn(UnstableApi::class)
@kotlin.OptIn(ExperimentalFoundationApi::class)
@Composable
fun VaultScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val videos by MediaRepository.vaultVideos.collectAsState()
    val tracks by MediaRepository.vaultTracks.collectAsState()
    Column(Modifier.fillMaxSize().background(P.bg)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(6.dp)) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null, tint = P.text) }
            Text("🔒 " + stringResource(R.string.vault_title), color = P.text, fontFamily = RetroFonts.brand, fontSize = 24.sp, letterSpacing = 2.sp)
        }
        Text(stringResource(R.string.vault_hint), color = P.faint, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 16.dp))
        if (videos.isEmpty() && tracks.isEmpty()) {
            Text(stringResource(R.string.vault_empty), color = P.muted, fontFamily = RetroFonts.ui, modifier = Modifier.padding(24.dp))
        }
        LazyColumn(Modifier.fillMaxSize().padding(horizontal = 10.dp)) {
            items(videos, key = { "v" + it.id }) { v ->
                Line(Icons.Default.Movie, v.title, { VideoQueue.open(ctx, videos.map { it.toItem() }, videos.indexOf(v)) }) {
                    MediaRepository.setHidden(MediaRepository.playUri(v.uri, v.path).toString(), false)
                }
            }
            items(tracks, key = { "a" + it.id }) { t ->
                Line(Icons.Default.MusicNote, t.title, {
                    PlayerConnection.play(ctx, tracks.map { Playable(MediaRepository.playUri(it.uri, it.path), it.title, it.artist) }, tracks.indexOf(t))
                }) { MediaRepository.setHidden(MediaRepository.playUri(t.uri, t.path).toString(), false) }
            }
        }
    }
}

@kotlin.OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Line(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, onClick: () -> Unit, onUnhide: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).combinedClickable(onLongClick = onUnhide, onClick = onClick).padding(vertical = 10.dp, horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = P.accent)
        Spacer(Modifier.width(12.dp))
        Text(title, color = P.text, fontFamily = RetroFonts.ui, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
