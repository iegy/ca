package net.iegy.cassette.ui.files

import android.content.Context
import android.net.Uri
import androidx.activity.compose.BackHandler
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
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.LibraryAdd
import androidx.compose.material.icons.filled.LibraryAddCheck
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SdStorage
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import net.iegy.cassette.R
import net.iegy.cassette.core.Formats
import net.iegy.cassette.core.MediaRepository
import net.iegy.cassette.core.Playable
import net.iegy.cassette.core.Prefs
import net.iegy.cassette.desktop.Toasts
import net.iegy.cassette.playback.PlayerConnection
import net.iegy.cassette.ui.common.P
import net.iegy.cassette.ui.common.RetroFonts
import net.iegy.cassette.video.VideoItem
import net.iegy.cassette.video.VideoQueue
import java.io.File

private data class Entry(val file: File, val dir: Boolean, val kind: Int, val info: String)

/** Windows file browser: drives, user folders, network paths (\\server\share), library folders and the vault. */
@kotlin.OptIn(ExperimentalFoundationApi::class)
@Composable
fun FilesScreen() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var path by remember { mutableStateOf<String?>(null) }
    var entries by remember { mutableStateOf<List<Entry>>(emptyList()) }
    var vault by remember { mutableStateOf(false) }
    if (vault) { BackHandler { vault = false }; net.iegy.cassette.ui.vault.VaultScreen { vault = false }; return }
    val ver by Prefs.version.collectAsState()
    val excluded = remember(ver) { Prefs.excludedFolders }
    val library = remember(ver) { MediaRepository.folders() }

    LaunchedEffect(path) {
        val p = path ?: return@LaunchedEffect
        entries = withContext(Dispatchers.IO) {
            (File(p).listFiles() ?: emptyArray()).asSequence()
                .filter { !it.isHidden && !it.name.startsWith(".") && !it.name.startsWith("$") }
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

    fun up() { val p = path ?: return; path = File(p).parent }
    BackHandler(path != null) { up() }

    Column(Modifier.fillMaxSize().background(P.bg)) {
        Row(Modifier.padding(horizontal = 6.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            if (path != null) IconButton(onClick = { up() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null, tint = P.text) }
            Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
                Text(stringResource(R.string.files_title), color = P.text, fontFamily = RetroFonts.brand, fontSize = 26.sp, letterSpacing = 3.sp)
                if (path != null) Text(path!!, color = P.vcr, fontFamily = RetroFonts.vcr, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.StartEllipsis)
            }
            val media = entries.filter { it.kind == 1 || it.kind == 2 }
            path?.let { p ->
                val inLib = library.any { it.equals(p, true) }
                IconButton(onClick = {
                    Prefs.libraryFolders = if (inLib) library.filterNot { it.equals(p, true) } else library + p
                    Toasts.show(ctx.getString(if (inLib) R.string.lib_removed else R.string.lib_added))
                    scope.launch { MediaRepository.refresh(ctx) }
                }) { Icon(if (inLib) Icons.Default.LibraryAddCheck else Icons.Default.LibraryAdd, null, tint = if (inLib) P.accent else P.muted) }
                if (media.isNotEmpty()) {
                    val ex = p in excluded
                    IconButton(onClick = {
                        Prefs.excludedFolders = if (ex) excluded - p else excluded + p
                        Toasts.show(ctx.getString(if (ex) R.string.folder_included else R.string.folder_excluded))
                    }) { Icon(if (ex) Icons.Default.VisibilityOff else Icons.Default.Visibility, null, tint = if (ex) P.faint else P.muted) }
                }
                IconButton(onClick = { runCatching { java.awt.Desktop.getDesktop().open(File(p)) } }) { Icon(Icons.Default.FolderOpen, null, tint = P.muted) }
            }
            if (media.isNotEmpty()) IconButton(onClick = { playFrom(ctx, entries, media.first()) }) { Icon(Icons.Default.PlayArrow, null, tint = P.accent) }
            IconButton(onClick = { net.iegy.cassette.ui.vault.VaultLock.unlock { vault = true } }) { Icon(Icons.Default.Lock, null, tint = P.accent) }
        }
        if (path == null) {
            var unc by remember { mutableStateOf("") }
            LazyColumn(Modifier.fillMaxSize().padding(horizontal = 10.dp)) {
                item { Header(stringResource(R.string.lib_folders)) }
                items(library) { f -> Line(Icons.Default.Star, File(f).name.ifEmpty { f }, f) { path = f } }
                item { Header(stringResource(R.string.drives)) }
                items(File.listRoots().toList()) { r ->
                    val label = runCatching { javax.swing.filechooser.FileSystemView.getFileSystemView().getSystemDisplayName(r) }.getOrNull()?.ifBlank { null } ?: r.path
                    val free = if (r.totalSpace > 0) "${size(r.freeSpace)} / ${size(r.totalSpace)}" else ""
                    Line(Icons.Default.SdStorage, label, free) { path = r.absolutePath }
                }
                item { Header(stringResource(R.string.folders)) }
                val home = System.getProperty("user.home")
                items(listOf("Music", "Videos", "Downloads", "Desktop", "Documents").map { File(home, it) }.filter { it.isDirectory }) { f ->
                    Line(Icons.Default.Folder, f.name, f.path) { path = f.path }
                }
                item {
                    Header(stringResource(R.string.net_path))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        androidx.compose.material3.OutlinedTextField(unc, { unc = it }, singleLine = true, placeholder = { Text("\\\\192.168.1.10\\Movies") }, modifier = Modifier.weight(1f))
                        IconButton(onClick = { if (unc.isNotBlank()) path = unc.trim() }) { Icon(Icons.Default.Computer, null, tint = P.accent) }
                    }
                }
            }
        } else {
            if (entries.isEmpty()) Text(stringResource(R.string.files_empty), color = P.faint, fontFamily = RetroFonts.ui, modifier = Modifier.padding(20.dp))
            LazyColumn(Modifier.fillMaxSize().padding(horizontal = 10.dp)) {
                items(entries, key = { it.file.absolutePath }) { e ->
                    val icon = when (e.kind) { 0 -> Icons.Default.Folder; 1 -> Icons.Default.MusicNote; 2 -> Icons.Default.Movie; else -> Icons.Default.Subtitles }
                    Line(icon, e.file.name, e.info) {
                        when (e.kind) { 0 -> path = e.file.absolutePath; 1, 2 -> playFrom(ctx, entries, e) }
                    }
                }
            }
        }
    }
}

@Composable
private fun Header(t: String) = Text(t, color = P.accent, fontFamily = RetroFonts.brand, fontSize = 17.sp, letterSpacing = 2.sp, modifier = Modifier.padding(top = 14.dp, bottom = 2.dp))

private fun playFrom(ctx: Context, entries: List<Entry>, e: Entry) {
    if (e.kind == 1) {
        val list = entries.filter { it.kind == 1 }
        PlayerConnection.play(ctx, list.map { Playable(Uri.fromFile(it.file), it.file.name.substringBeforeLast('.')) }, list.indexOf(e))
        Prefs.lastTab = 0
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
        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).combinedClickable(onClick = onClick).padding(vertical = 9.dp, horizontal = 4.dp),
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
