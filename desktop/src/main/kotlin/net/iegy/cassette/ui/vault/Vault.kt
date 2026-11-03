package net.iegy.cassette.ui.vault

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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.MutableStateFlow
import net.iegy.cassette.R
import net.iegy.cassette.core.MediaRepository
import net.iegy.cassette.core.Playable
import net.iegy.cassette.playback.PlayerConnection
import net.iegy.cassette.ui.common.P
import net.iegy.cassette.ui.common.RetroFonts
import net.iegy.cassette.ui.video.toItem
import net.iegy.cassette.video.VideoQueue
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/** Windows vault lock: a PIN of the user's choice (stored only as a salted PBKDF2 hash). */
object VaultLock {
    @Volatile var unlockedUntil = 0L
    /** Set while the PIN dialog is showing; the main window draws [PinDialog]. */
    val request = MutableStateFlow<(() -> Unit)?>(null)
    private val sp get() = android.content.JsonPrefs.of("cassette")

    fun unlock(onOk: () -> Unit) {
        if (System.currentTimeMillis() < unlockedUntil) { onOk(); return }
        request.value = onOk
    }

    val hasPin: Boolean get() = !sp.getString("vault_pin", null).isNullOrEmpty()

    private fun hash(pin: String, salt: ByteArray): String {
        val f = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val k = f.generateSecret(PBEKeySpec(pin.toCharArray(), salt, 120_000, 256)).encoded
        return k.joinToString("") { "%02x".format(it) }
    }

    fun setPin(pin: String) {
        val salt = ByteArray(16).also(SecureRandom()::nextBytes)
        sp.edit().putString("vault_pin", salt.joinToString("") { "%02x".format(it) } + ":" + hash(pin, salt)).commit()
    }

    fun check(pin: String): Boolean {
        val v = sp.getString("vault_pin", null) ?: return false
        val (s, h) = v.split(':').takeIf { it.size == 2 } ?: return false
        val salt = s.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        return java.security.MessageDigest.isEqual(hash(pin, salt).toByteArray(), h.toByteArray())
    }

    fun granted() {
        unlockedUntil = System.currentTimeMillis() + 5 * 60_000
        val cb = request.value; request.value = null; cb?.invoke()
    }
}

@Composable
fun PinDialog() {
    val req by VaultLock.request.collectAsState()
    if (req == null) return
    val creating = remember { !VaultLock.hasPin }
    var pin by remember { mutableStateOf("") }
    var again by remember { mutableStateOf("") }
    var err by remember { mutableStateOf<String?>(null) }
    var fails by remember { mutableStateOf(0) }
    val ctx = LocalContext.current
    fun submit() {
        if (creating) {
            if (pin.length < 4) { err = ctx.getString(R.string.vault_pin_short); return }
            if (pin != again) { err = ctx.getString(R.string.vault_pin_mismatch); return }
            VaultLock.setPin(pin); VaultLock.granted()
        } else if (VaultLock.check(pin)) VaultLock.granted()
        else { fails++; pin = ""; err = ctx.getString(R.string.vault_pin_wrong); if (fails >= 5) VaultLock.request.value = null }
    }
    AlertDialog(
        onDismissRequest = { VaultLock.request.value = null },
        title = { Text("🔒 " + stringResource(R.string.vault_title)) },
        text = {
            Column {
                Text(stringResource(if (creating) R.string.vault_pin_create else R.string.vault_unlock))
                OutlinedTextField(pin, { pin = it.filter(Char::isDigit).take(12) }, singleLine = true, visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword), label = { Text("PIN") })
                if (creating) OutlinedTextField(again, { again = it.filter(Char::isDigit).take(12) }, singleLine = true, visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword), label = { Text(stringResource(R.string.vault_pin_again)) })
                err?.let { Text(it, color = androidx.compose.ui.graphics.Color(0xFFE5482F), fontSize = 13.sp) }
            }
        },
        confirmButton = { TextButton(onClick = { submit() }) { Text("OK") } },
        dismissButton = { TextButton(onClick = { VaultLock.request.value = null }) { Text(stringResource(R.string.cancel)) } },
    )
}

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
        if (videos.isEmpty() && tracks.isEmpty()) Text(stringResource(R.string.vault_empty), color = P.muted, fontFamily = RetroFonts.ui, modifier = Modifier.padding(24.dp))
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
