package net.iegy.cassette.ui.net

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.launch
import net.iegy.cassette.R
import net.iegy.cassette.core.Formats
import net.iegy.cassette.core.Playable
import net.iegy.cassette.core.Prefs
import net.iegy.cassette.playback.PlayerConnection
import net.iegy.cassette.ui.common.RetroFonts
import net.iegy.cassette.ui.common.VcrGreen
import net.iegy.cassette.video.VideoItem
import net.iegy.cassette.video.VideoQueue

private val Amber = Color(0xFFF2A93B)

@OptIn(UnstableApi::class)
@Composable
fun NetworkScreen() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val browser = remember { NetBrowser(ctx) }
    DisposableEffect(Unit) { onDispose { browser.release() } }
    val entries by browser.entries.collectAsState()
    val loading by browser.loading.collectAsState()
    val path by browser.path.collectAsState()
    val login by browser.login.collectAsState()
    var url by rememberSaveable { mutableStateOf("") }
    var server by rememberSaveable { mutableStateOf("") }
    var lanActive by rememberSaveable { mutableStateOf(false) }
    var channels by remember { mutableStateOf<List<Channel>?>(null) }
    var group by remember { mutableStateOf<String?>(null) }
    var m3uError by remember { mutableStateOf<String?>(null) }
    var history by remember { mutableStateOf(Prefs.urlHistory) }
    var playlists by remember { mutableStateOf(Prefs.playlists) }
    var servers by remember { mutableStateOf(Prefs.servers) }

    fun play(link: String, title: String, asAudio: Boolean) {
        val u = Uri.parse(link.trim())
        history = (listOf(link.trim()) + history.filter { it != link.trim() }).take(30); Prefs.urlHistory = history
        if (asAudio || (Formats.isAudio(link) && !Formats.isVideo(link))) PlayerConnection.play(ctx, listOf(Playable(u, title)))
        else VideoQueue.open(ctx, listOf(VideoItem(u, title)), 0)
    }

    fun loadM3u(src: String) {
        m3uError = null
        scope.launch {
            runCatching { M3u.load(ctx, src) }
                .onSuccess { channels = it; group = null; if (src !in playlists) { playlists = playlists + src; Prefs.playlists = playlists } }
                .onFailure { m3uError = it.message }
        }
    }

    BackHandler(channels != null || path.isNotEmpty()) {
        if (channels != null) channels = null else browser.up()
    }

    // ── Channel list view ──
    channels?.let { list ->
        val groups = remember(list) { list.map { it.group }.filter { it.isNotBlank() }.distinct() }
        val shown = list.filter { group == null || it.group == group }
        Column(Modifier.fillMaxSize().background(Color(0xFF111015))) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { channels = null }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null, tint = Color.White) }
                Text("IPTV · ${shown.size}", color = VcrGreen, fontFamily = RetroFonts.vcr, fontSize = 24.sp)
            }
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Pill(stringResource(R.string.all), group == null) { group = null }
                groups.forEach { g -> Pill(g, group == g) { group = g } }
            }
            LazyColumn(Modifier.fillMaxSize().padding(8.dp)) {
                items(shown.size) { i ->
                    val c = shown[i]
                    Entry(Icons.Default.LiveTv, c.name, c.group) {
                        VideoQueue.open(ctx, shown.map { VideoItem(Uri.parse(it.url), it.name) }, i)
                    }
                }
            }
        }
        return
    }

    LazyColumn(Modifier.fillMaxSize().background(Color(0xFF111015)).padding(horizontal = 14.dp)) {
        item {
            Text(stringResource(R.string.net_title), color = Color.White, fontFamily = RetroFonts.brand, fontSize = 28.sp, letterSpacing = 4.sp, modifier = Modifier.padding(top = 10.dp))
            Section(stringResource(R.string.net_stream))
            Field(url, { url = it }, "https://…/stream.m3u8  ·  rtsp://  ·  rtmp://")
            Row(Modifier.padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Btn("▶ " + stringResource(R.string.net_play_video)) { if (url.isNotBlank()) play(url, url.substringAfterLast('/'), false) }
                Btn("♫ " + stringResource(R.string.net_play_audio)) { if (url.isNotBlank()) play(url, url.substringAfterLast('/'), true) }
                Btn("☰ M3U") { if (url.isNotBlank()) loadM3u(url.trim()) }
            }
            m3uError?.let { Text(it, color = Color(0xFFFF6B6B), fontSize = 12.sp) }
        }
        if (history.isNotEmpty()) {
            item { Section(stringResource(R.string.net_history)) }
            items(history.take(8)) { h -> Entry(Icons.Default.Movie, h.substringAfterLast('/').ifEmpty { h }, h, onRemove = { history = history - h; Prefs.urlHistory = history }) { play(h, h.substringAfterLast('/'), false) } }
        }
        if (playlists.isNotEmpty()) {
            item { Section(stringResource(R.string.net_playlists)) }
            items(playlists) { p -> Entry(Icons.Default.LiveTv, p.substringAfterLast('/'), p, onRemove = { playlists = playlists - p; Prefs.playlists = playlists }) { loadM3u(p) } }
        }
        item {
            Section(stringResource(R.string.net_lan))
            Text(stringResource(R.string.net_lan_hint), color = Color(0xFF9A96A6), fontFamily = RetroFonts.ui, fontSize = 13.sp)
            Row(Modifier.padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Btn(stringResource(R.string.net_scan)) { lanActive = true; browser.discover() }
            }
            Field(server, { server = it }, "smb://192.168.1.10/Movies  ·  ftp://…  ·  nfs://…")
            Row(Modifier.padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Btn(stringResource(R.string.net_connect)) {
                    if (server.isNotBlank()) {
                        lanActive = true
                        val s = server.trim()
                        if (s !in servers) { servers = servers + s; Prefs.servers = servers }
                        browser.openUri(s, Uri.parse(s))
                    }
                }
            }
        }
        if (servers.isNotEmpty() && path.isEmpty()) {
            items(servers) { s -> Entry(Icons.Default.Folder, s, "", onRemove = { servers = servers - s; Prefs.servers = servers }) { lanActive = true; browser.openUri(s, Uri.parse(s)) } }
        }
        if (lanActive) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                    if (path.isNotEmpty()) IconButton(onClick = { browser.up() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null, tint = Color.White) }
                    Text(
                        if (path.isEmpty()) "LAN" else path.joinToString(" › ") { it.name },
                        color = VcrGreen, fontFamily = RetroFonts.vcr, fontSize = 20.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    if (loading) Text("  ◌", color = VcrGreen, fontFamily = RetroFonts.vcr, fontSize = 20.sp)
                }
                if (!loading && entries.isEmpty()) Text(stringResource(R.string.net_nothing), color = Color.Gray, fontFamily = RetroFonts.ui, fontSize = 13.sp)
            }
            items(entries, key = { it.uri.toString() }) { e ->
                val icon = when { e.isDir -> Icons.Default.Folder; Formats.isAudio(e.uri.toString()) -> Icons.Default.MusicNote; else -> Icons.Default.Movie }
                Entry(icon, e.name, "") {
                    if (e.isDir) browser.open(e)
                    else if (Formats.isAudio(e.uri.toString())) {
                        val files = entries.filter { !it.isDir && Formats.isAudio(it.uri.toString()) }
                        PlayerConnection.play(ctx, files.map { Playable(it.uri, it.name) }, files.indexOf(e))
                    } else {
                        val files = entries.filter { !it.isDir && Formats.isVideo(it.uri.toString()) }
                        VideoQueue.open(ctx, files.map { VideoItem(it.uri, it.name) }, files.indexOf(e).coerceAtLeast(0))
                    }
                }
            }
        }
        item { Spacer(Modifier.height(40.dp)) }
    }

    login?.let { d ->
        var user by remember(d) { mutableStateOf(d.defaultUsername ?: "") }
        var pass by remember(d) { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { d.dismiss(); browser.login.value = null },
            title = { Text(d.title ?: "Login") },
            text = {
                Column {
                    Text(d.text ?: "", fontSize = 13.sp)
                    OutlinedTextField(user, { user = it }, label = { Text(stringResource(R.string.username)) }, singleLine = true)
                    OutlinedTextField(pass, { pass = it }, label = { Text(stringResource(R.string.password)) }, singleLine = true, visualTransformation = PasswordVisualTransformation())
                }
            },
            confirmButton = { TextButton(onClick = { d.postLogin(user, pass, true); browser.login.value = null }) { Text("OK") } },
            dismissButton = { TextButton(onClick = { d.dismiss(); browser.login.value = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun Section(t: String) = Text(t, color = Amber, fontFamily = RetroFonts.brand, fontSize = 18.sp, letterSpacing = 2.sp, modifier = Modifier.padding(top = 16.dp, bottom = 4.dp))

@Composable
private fun Field(v: String, on: (String) -> Unit, hint: String) {
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(Color(0xFF1F1E25)).padding(12.dp)) {
        if (v.isEmpty()) Text(hint, color = Color(0xFF6F6B7A), fontSize = 13.sp, maxLines = 1)
        BasicTextField(v, on, singleLine = true, textStyle = TextStyle(color = Color.White, fontSize = 15.sp), cursorBrush = SolidColor(Amber), modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun Btn(t: String, onClick: () -> Unit) {
    Text(
        t, color = Color(0xFF1B1A1F), fontFamily = RetroFonts.brand, fontSize = 16.sp, letterSpacing = 1.sp,
        modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(Amber).clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 6.dp),
    )
}

@Composable
private fun Pill(text: String, on: Boolean, onClick: () -> Unit) {
    Text(
        text, fontFamily = RetroFonts.brand, fontSize = 14.sp, maxLines = 1,
        color = if (on) Color.Black else Color(0xFFCFCBD8),
        modifier = Modifier.clip(RoundedCornerShape(5.dp)).background(if (on) VcrGreen else Color(0xFF26252C)).clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 4.dp),
    )
}

@Composable
private fun Entry(icon: ImageVector, title: String, sub: String, onRemove: (() -> Unit)? = null, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable(onClick = onClick).padding(vertical = 8.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = Amber)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = Color.White, fontFamily = RetroFonts.ui, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (sub.isNotEmpty() && sub != title) Text(sub, color = Color(0xFF8B8796), fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (onRemove != null) IconButton(onClick = onRemove) { Icon(Icons.Default.Close, null, tint = Color(0xFF6F6B7A)) }
    }
}
