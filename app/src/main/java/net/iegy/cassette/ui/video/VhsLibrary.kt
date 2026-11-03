package net.iegy.cassette.ui.video

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import net.iegy.cassette.R
import net.iegy.cassette.core.Formats
import net.iegy.cassette.core.MediaRepository
import net.iegy.cassette.core.Prefs
import net.iegy.cassette.core.Video
import net.iegy.cassette.ui.common.P
import net.iegy.cassette.ui.common.RetroFonts
import net.iegy.cassette.ui.common.VcrGreen
import net.iegy.cassette.ui.common.handFont
import net.iegy.cassette.ui.common.rememberArt
import net.iegy.cassette.video.VideoItem
import net.iegy.cassette.video.VideoQueue

private enum class Sort { DATE, NAME, LENGTH, SIZE }

fun Video.toItem() = VideoItem(MediaRepository.playUri(uri, path), title, path, mime)

@Composable
fun VhsLibrary(wide: Boolean) {
    val ctx = LocalContext.current
    val videos by MediaRepository.videos.collectAsState()
    val ver by Prefs.version.collectAsState()
    var folder by rememberSaveable { mutableStateOf<String?>(null) }
    var sort by rememberSaveable { mutableStateOf(Sort.DATE) }
    var query by rememberSaveable { mutableStateOf("") }
    var searching by remember { mutableStateOf(false) }
    val folders by androidx.compose.runtime.produceState(emptyList<Pair<String, Int>>(), videos) { value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { videos.groupBy { it.folder }.map { it.key to it.value.size }.sortedByDescending { it.second } } }
    val list by androidx.compose.runtime.produceState(emptyList<Video>(), videos, folder, sort, query) { value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
        videos.filter { (folder == null || it.folder == folder) && (query.isBlank() || it.title.contains(query, true)) }.let { l ->
            when (sort) {
                Sort.DATE -> l.sortedByDescending { it.dateAdded }
                Sort.NAME -> l.sortedBy { it.title.lowercase() }
                Sort.LENGTH -> l.sortedByDescending { it.durationMs }
                Sort.SIZE -> l.sortedByDescending { it.size }
            }
        }
    } }
    var continueList by remember { mutableStateOf<List<Video>>(emptyList()) }
    var laterList by remember { mutableStateOf<List<Video>>(emptyList()) }
    var edits by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    LaunchedEffect(videos, ver, edits) {
        continueList = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            videos.asSequence().filter { Prefs.resumePos(MediaRepository.playUri(it.uri, it.path).toString()) > 0 }.take(20).toList()
        }
        laterList = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            val byKey = videos.associateBy { MediaRepository.playUri(it.uri, it.path).toString() }
            Prefs.watchLater.mapNotNull { byKey[it] }
        }
    }
    val changed: () -> Unit = { edits++ }

    fun open(v: Video, from: List<Video>) {
        VideoQueue.open(ctx, from.map { it.toItem() }, from.indexOf(v))
    }

    Column(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(P.bg, P.bg2)))) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.vhs_title), color = P.text, fontFamily = RetroFonts.brand, fontSize = 28.sp, letterSpacing = 4.sp)
                Text("SP ▶ ${list.size} TAPES", color = P.vcr, fontFamily = RetroFonts.vcr, fontSize = 18.sp)
            }
            // Continuous (TikTok-style) viewing of the videos currently shown.
            Text(
                "▶ " + stringResource(R.string.reels), color = P.onAccent, fontFamily = RetroFonts.brand, fontSize = 15.sp,
                modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(P.accent)
                    .clickable { if (list.isNotEmpty()) net.iegy.cassette.video.ReelsActivity.open(ctx, list.map { it.toItem() }, 0) }
                    .padding(horizontal = 10.dp, vertical = 5.dp),
            )
            IconButton(onClick = { searching = !searching; if (!searching) query = "" }) {
                Icon(if (searching) Icons.Default.Close else Icons.Default.Search, null, tint = P.text)
            }
        }
        if (searching) {
            BasicTextField(
                query, { query = it }, singleLine = true,
                textStyle = TextStyle(color = P.text, fontSize = 16.sp, fontFamily = RetroFonts.ui), cursorBrush = SolidColor(VcrGreen),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp).clip(RoundedCornerShape(8.dp)).background(P.surface).padding(10.dp),
            )
        }
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Pill(stringResource(R.string.all), folder == null) { folder = null }
            folders.forEach { (f, n) -> Pill("$f · $n", folder == f) { folder = f } }
        }
        Row(Modifier.padding(horizontal = 14.dp, vertical = 2.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Sort.entries.forEach { s -> Pill(s.name, sort == s, small = true) { sort = s } }
        }
        if (videos.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(stringResource(R.string.no_videos), color = Color.Gray, fontFamily = RetroFonts.ui, modifier = Modifier.padding(30.dp))
            }
            return@Column
        }
        LazyVerticalGrid(
            GridCells.Adaptive(if (wide) 220.dp else 160.dp),
            Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (continueList.isNotEmpty() && folder == null && query.isBlank()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Shelf(stringResource(R.string.continue_watching), continueList,
                        onClear = { continueList.forEach { Prefs.clearResume(MediaRepository.playUri(it.uri, it.path).toString()) }; changed() },
                        onRemove = { v -> Prefs.clearResume(MediaRepository.playUri(v.uri, v.path).toString()); changed() },
                        onOpen = { v -> open(v, continueList) }, onChanged = changed)
                }
            }
            if (laterList.isNotEmpty() && folder == null && query.isBlank()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Shelf("⏱ " + stringResource(R.string.watch_later), laterList,
                        onClear = { Prefs.watchLater = emptyList(); changed() },
                        onRemove = { v -> Prefs.watchLater = Prefs.watchLater - MediaRepository.playUri(v.uri, v.path).toString(); changed() },
                        onOpen = { v -> open(v, laterList) }, onChanged = changed)
                }
            }
            items(list, key = { it.id }) { v -> VhsCard(v, onChanged = changed) { open(v, list) } }
        }
    }
}

@Composable
private fun Pill(text: String, on: Boolean, small: Boolean = false, onClick: () -> Unit) {
    Text(
        text, fontFamily = RetroFonts.brand, fontSize = if (small) 12.sp else 14.sp, letterSpacing = 1.sp, maxLines = 1,
        color = if (on) Color(0xFF111111) else P.muted,
        modifier = Modifier.clip(RoundedCornerShape(5.dp)).background(if (on) VcrGreen else P.chip)
            .clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = if (small) 2.dp else 4.dp),
    )
}

/** A horizontal shelf (Continue watching / Watch later) the user can edit. */
@Composable
private fun Shelf(title: String, items: List<Video>, onClear: () -> Unit, onRemove: (Video) -> Unit, onOpen: (Video) -> Unit, onChanged: () -> Unit) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, color = P.accent, fontFamily = RetroFonts.brand, fontSize = 18.sp, letterSpacing = 2.sp, modifier = Modifier.weight(1f))
            Text(stringResource(R.string.clear_all), color = P.muted, fontFamily = RetroFonts.ui, fontSize = 13.sp,
                modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable(onClick = onClear).padding(horizontal = 10.dp, vertical = 4.dp))
        }
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items.forEach { v ->
                Box(Modifier.width(180.dp)) {
                    VhsCard(v, onChanged = onChanged) { onOpen(v) }
                    Text("✕", color = Color.White, fontSize = 14.sp,
                        modifier = Modifier.align(Alignment.TopStart).padding(6.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.7f))
                            .clickable { onRemove(v) }.padding(horizontal = 8.dp, vertical = 2.dp))
                }
            }
        }
    }
}

@Composable
private fun VhsCard(v: Video, onChanged: () -> Unit = {}, onClick: () -> Unit) {
    var ask by remember { mutableStateOf(false) }
    var noJisr by remember { mutableStateOf(false) }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    if (noJisr) net.iegy.cassette.ui.common.JisrPrompt { noJisr = false }
    if (ask) androidx.compose.material3.AlertDialog(
        onDismissRequest = { ask = false },
        title = { Text(v.title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        text = {
            Column {
                val share = listOf(MediaRepository.playUri(v.uri, v.path))
                androidx.compose.material3.TextButton(onClick = { ask = false; if (!net.iegy.cassette.core.Share.viaJisr(ctx, share, "video/*")) noJisr = true }) { Text("🌉 " + stringResource(R.string.share_jisr)) }
                androidx.compose.material3.TextButton(onClick = { ask = false; net.iegy.cassette.core.Share.any(ctx, share, "video/*") }) { Text("↗ " + stringResource(R.string.share_other)) }
                val key = MediaRepository.playUri(v.uri, v.path).toString()
                val later = key in Prefs.watchLater
                androidx.compose.material3.TextButton(onClick = {
                    ask = false
                    Prefs.watchLater = if (later) Prefs.watchLater - key else listOf(key) + Prefs.watchLater
                    onChanged()
                }) { Text("⏱ " + stringResource(if (later) R.string.later_remove else R.string.later_add)) }
                if (Prefs.resumePos(key) > 0) androidx.compose.material3.TextButton(onClick = { ask = false; Prefs.clearResume(key); onChanged() }) {
                    Text("↺ " + stringResource(R.string.continue_remove))
                }
                androidx.compose.material3.TextButton(onClick = { ask = false; MediaRepository.setHidden(MediaRepository.playUri(v.uri, v.path).toString(), true) }) { Text("🔒 " + stringResource(R.string.vault_hide)) }
            }
        },
        confirmButton = {},
        dismissButton = { androidx.compose.material3.TextButton(onClick = { ask = false }) { Text(stringResource(R.string.cancel)) } },
    )
    val thumb by rememberArt(v.uri, 240, v.id)
    val resume = Prefs.resumePos(MediaRepository.playUri(v.uri, v.path).toString())
    val badge = when {
        v.height >= 2000 || v.width >= 3800 -> "4K"
        v.height >= 1000 || v.width >= 1900 -> "FHD"
        v.height >= 700 || v.width >= 1270 -> "HD"
        v.height > 0 -> "SD"
        else -> ""
    }
    Column(Modifier.combinedClickable(onLongClick = { ask = true }, onClick = onClick)) {
        // TV screen with rounded CRT corners.
        Box(
            Modifier.fillMaxWidth().aspectRatio(16 / 10f).clip(RoundedCornerShape(14.dp)).background(Color(0xFF2A2930))
                .padding(5.dp).clip(RoundedCornerShape(11.dp)).background(Color.Black)
        ) {
            thumb?.let { Image(it, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
            Canvas(Modifier.fillMaxSize()) {
                var y = 0f
                while (y < size.height) { drawRect(Color.Black.copy(alpha = 0.12f), Offset(0f, y), Size(size.width, 1f)); y += 3f }
                drawRect(Brush.radialGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.45f)), center, size.maxDimension * 0.7f))
            }
            if (badge.isNotEmpty()) Text(
                badge, color = Color.Black, fontFamily = RetroFonts.brand, fontSize = 11.sp,
                modifier = Modifier.align(Alignment.TopEnd).padding(5.dp).clip(RoundedCornerShape(3.dp)).background(VcrGreen).padding(horizontal = 4.dp),
            )
            Text(
                Formats.time(v.durationMs), color = Color.White, fontFamily = RetroFonts.vcr, fontSize = 16.sp,
                modifier = Modifier.align(Alignment.BottomEnd).padding(5.dp).clip(RoundedCornerShape(3.dp)).background(Color.Black.copy(alpha = 0.6f)).padding(horizontal = 4.dp),
            )
            if (resume > 0 && v.durationMs > 0) {
                Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(3.dp).background(Color.White.copy(alpha = 0.2f)))
                Box(Modifier.align(Alignment.BottomStart).fillMaxWidth((resume.toFloat() / v.durationMs).coerceIn(0f, 1f)).height(3.dp).background(Color(0xFFE5482F)))
            }
        }
        // VHS spine label.
        Row(
            Modifier.fillMaxWidth().padding(top = 6.dp).clip(RoundedCornerShape(3.dp)).background(Color(0xFF141416))
                .border(1.dp, Color(0xFF2E2D33), RoundedCornerShape(3.dp)).padding(3.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.width(4.dp).height(22.dp).background(Color(0xFFE5482F)))
            Text(
                v.title, color = Color(0xFF1F1D22), fontFamily = handFont(v.title), fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).padding(start = 4.dp).clip(RoundedCornerShape(2.dp)).background(Color(0xFFF4EFE6)).padding(horizontal = 6.dp, vertical = 1.dp),
            )
        }
        Spacer(Modifier.height(2.dp))
    }
}
