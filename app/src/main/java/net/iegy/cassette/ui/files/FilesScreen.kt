package net.iegy.cassette.ui.files

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.storage.StorageManager
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.runtime.collectAsState
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SdStorage
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import net.iegy.cassette.R
import net.iegy.cassette.core.Formats
import net.iegy.cassette.core.Playable
import net.iegy.cassette.playback.PlayerConnection
import net.iegy.cassette.ui.common.P
import net.iegy.cassette.ui.common.RetroFonts
import net.iegy.cassette.video.VideoItem
import net.iegy.cassette.video.VideoQueue
import java.io.File

private data class Entry(val file: File, val dir: Boolean, val kind: Int, val info: String) // kind 0 dir,1 audio,2 video,3 sub

private fun roots(ctx: Context): List<Pair<String, File>> {
    val out = ArrayList<Pair<String, File>>()
    val sm = ctx.getSystemService(Context.STORAGE_SERVICE) as StorageManager
    runCatching {
        sm.storageVolumes.forEach { v ->
            val dir = if (Build.VERSION.SDK_INT >= 30) v.directory else runCatching { v.javaClass.getMethod("getPathFile").invoke(v) as File }.getOrNull()
            if (dir != null) out += (v.getDescription(ctx) ?: dir.name) to dir
        }
    }
    if (out.isEmpty()) out += "Internal" to Environment.getExternalStorageDirectory()
    return out
}

private fun hasFullAccess() = Build.VERSION.SDK_INT < 30 || Environment.isExternalStorageManager()

@OptIn(UnstableApi::class)
@Composable
fun FilesScreen() {
    val ctx = LocalContext.current
    var path by rememberSaveable { mutableStateOf<String?>(null) }
    var entries by remember { mutableStateOf<List<Entry>>(emptyList()) }
    var full by remember { mutableStateOf(hasFullAccess()) }
    val life = LocalLifecycleOwner.current
    LaunchedEffect(Unit) { life.repeatOnLifecycle(Lifecycle.State.RESUMED) { full = hasFullAccess() } }
    val rootList = remember { roots(ctx) }
    var vault by remember { mutableStateOf(false) }
    if (vault) { BackHandler { vault = false }; net.iegy.cassette.ui.vault.VaultScreen { vault = false }; return }
    val exVer by net.iegy.cassette.core.Prefs.version.collectAsState()
    val excluded = remember(exVer) { net.iegy.cassette.core.Prefs.excludedFolders }

    LaunchedEffect(path, full) {
        val p = path ?: return@LaunchedEffect
        entries = withContext(Dispatchers.IO) {
            (File(p).listFiles() ?: emptyArray()).asSequence()
                .filter { !it.name.startsWith(".") }
                .mapNotNull { f ->
                    if (f.isDirectory) Entry(f, true, 0, "")
                    else {
                        val e = Formats.ext(f.name)
                        val kind = when { e in Formats.audioExt -> 1; e in Formats.videoExt -> 2; e in Formats.subtitleExt && e != "txt" -> 3; else -> -1 }
                        if (kind < 0) null else Entry(f, false, kind, size(f.length()))
                    }
                }
                .sortedWith(compareBy({ !it.dir }, { it.file.name.lowercase() }))
                .toList()
        }
    }

    val rootPaths = rootList.map { it.second.absolutePath }
    BackHandler(path != null) { path = if (path in rootPaths) null else File(path!!).parent }

    Column(Modifier.fillMaxSize().background(P.bg)) {
        Row(Modifier.padding(horizontal = 6.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            if (path != null) IconButton(onClick = { path = if (path in rootPaths) null else File(path!!).parent }) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, null, tint = P.text)
            }
            Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
                Text(stringResource(R.string.files_title), color = P.text, fontFamily = RetroFonts.brand, fontSize = 26.sp, letterSpacing = 3.sp)
                if (path != null) Text(path!!, color = P.vcr, fontFamily = RetroFonts.vcr, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.StartEllipsis)
            }
            val media = entries.filter { it.kind == 1 || it.kind == 2 }
            if (path != null && media.isNotEmpty()) {
                val ex = path in excluded
                IconButton(onClick = {
                    net.iegy.cassette.core.Prefs.excludedFolders = if (ex) excluded - path!! else excluded + path!!
                    android.widget.Toast.makeText(ctx, ctx.getString(if (ex) R.string.folder_included else R.string.folder_excluded), android.widget.Toast.LENGTH_SHORT).show()
                }) { Icon(if (ex) Icons.Default.VisibilityOff else Icons.Default.Visibility, null, tint = if (ex) P.faint else P.muted) }
            }
            if (media.isNotEmpty()) IconButton(onClick = { playFrom(ctx, entries, media.first()) }) { Icon(Icons.Default.PlayArrow, null, tint = P.accent) }
            IconButton(onClick = { (ctx as? androidx.fragment.app.FragmentActivity)?.let { net.iegy.cassette.ui.vault.VaultLock.unlock(it) { vault = true } } }) {
                Icon(Icons.Default.Lock, null, tint = P.accent)
            }
        }
        if (!full) {
            Column(Modifier.fillMaxWidth().padding(12.dp).clip(RoundedCornerShape(10.dp)).background(P.surface).padding(12.dp)) {
                Text(stringResource(R.string.files_full_hint), color = P.text, fontFamily = RetroFonts.ui, fontSize = 13.sp)
                Text(
                    stringResource(R.string.files_allow), color = P.onAccent, fontFamily = RetroFonts.brand, fontSize = 15.sp,
                    modifier = Modifier.padding(top = 8.dp).clip(RoundedCornerShape(6.dp)).background(P.accent).clickable {
                        runCatching {
                            ctx.startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:${ctx.packageName}")))
                        }.onFailure { ctx.startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)) }
                    }.padding(horizontal = 12.dp, vertical = 5.dp),
                )
            }
        }
        if (path == null) {
            LazyColumn(Modifier.fillMaxSize().padding(horizontal = 10.dp)) {
                items(rootList) { (name, f) -> Line(Icons.Default.SdStorage, name, f.absolutePath) { path = f.absolutePath } }
                listOf(Environment.DIRECTORY_MUSIC, Environment.DIRECTORY_MOVIES, Environment.DIRECTORY_DOWNLOADS, Environment.DIRECTORY_PODCASTS).forEach { d ->
                    val f = Environment.getExternalStoragePublicDirectory(d)
                    if (f.exists()) item { Line(Icons.Default.Folder, d, f.absolutePath) { path = f.absolutePath } }
                }
            }
        } else {
            if (entries.isEmpty()) Text(stringResource(R.string.files_empty), color = P.faint, fontFamily = RetroFonts.ui, modifier = Modifier.padding(20.dp))
            LazyColumn(Modifier.fillMaxSize().padding(horizontal = 10.dp)) {
                items(entries, key = { it.file.absolutePath }) { e ->
                    val icon = when (e.kind) { 0 -> Icons.Default.Folder; 1 -> Icons.Default.MusicNote; 2 -> Icons.Default.Movie; else -> Icons.Default.Subtitles }
                    Line(icon, e.file.name, e.info) {
                        when (e.kind) {
                            0 -> path = e.file.absolutePath
                            1, 2 -> playFrom(ctx, entries, e)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(UnstableApi::class)
private fun playFrom(ctx: Context, entries: List<Entry>, e: Entry) {
    if (e.kind == 1) {
        val list = entries.filter { it.kind == 1 }
        PlayerConnection.play(ctx, list.map { Playable(Uri.fromFile(it.file), it.file.name.substringBeforeLast('.')) }, list.indexOf(e))
        net.iegy.cassette.core.Prefs.lastTab = 0
        (ctx as? net.iegy.cassette.MainActivity)?.switchTab(0)
    } else {
        val list = entries.filter { it.kind == 2 }
        VideoQueue.open(ctx, list.map { VideoItem(Uri.fromFile(it.file), it.file.name.substringBeforeLast('.'), it.file.absolutePath) }, list.indexOf(e))
    }
}

private fun size(b: Long): String = when {
    b > 1L shl 30 -> String.format(java.util.Locale.US, "%.1f GB", b / (1L shl 30).toFloat())
    b > 1L shl 20 -> String.format(java.util.Locale.US, "%.1f MB", b / (1L shl 20).toFloat())
    else -> "${b / 1024} KB"
}

@Composable
private fun Line(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, sub: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable(onClick = onClick).padding(vertical = 9.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = P.accent)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = P.text, fontFamily = RetroFonts.ui, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (sub.isNotEmpty()) Text(sub, color = P.faint, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Suppress("unused") private val keep = Arrangement.Start to Modifier.horizontalScroll(androidx.compose.foundation.ScrollState(0))
