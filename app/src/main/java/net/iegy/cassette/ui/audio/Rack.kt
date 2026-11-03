package net.iegy.cassette.ui.audio

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import net.iegy.cassette.R
import net.iegy.cassette.core.MediaRepository
import net.iegy.cassette.core.Track
import net.iegy.cassette.ui.common.LabelColors
import net.iegy.cassette.ui.common.RetroFonts
import net.iegy.cassette.ui.common.Screw
import net.iegy.cassette.ui.common.handFont
import net.iegy.cassette.ui.common.labelInk
import net.iegy.cassette.ui.common.rememberArt

/** A "tape" on the rack: anything that can be dropped in the deck. */
data class Tape(
    val key: String,
    val title: String,
    val subtitle: String,
    val tracks: List<Track>,
    val start: Int = 0,
    val color: Color,
    val art: android.net.Uri? = null,
)

enum class RackTab(val res: Int) { ALBUMS(R.string.rack_albums), SONGS(R.string.rack_songs), ARTISTS(R.string.rack_artists), FOLDERS(R.string.rack_folders) }

private fun colorFor(seed: Long) = LabelColors[((seed % LabelColors.size + LabelColors.size) % LabelColors.size).toInt()]

fun buildTapes(tab: RackTab, all: List<Track>, query: String): List<Tape> {
    val q = query.trim().lowercase()
    val list = if (q.isEmpty()) all else all.filter {
        it.title.lowercase().contains(q) || it.artist.lowercase().contains(q) || it.album.lowercase().contains(q) || it.folder.lowercase().contains(q)
    }
    return when (tab) {
        RackTab.ALBUMS -> MediaRepository.albums(list).map {
            Tape("al${it.id}", "${it.artist} — ${it.title}", "${it.tracks.size} ♪", it.tracks, 0, colorFor(it.id), it.artUri)
        }
        RackTab.SONGS -> list.mapIndexed { i, t ->
            Tape("s${t.id}", "${t.artist} — ${t.title}", t.album, list, i, colorFor(t.albumId), android.net.Uri.parse("content://media/external/audio/albumart/${t.albumId}"))
        }
        RackTab.ARTISTS -> list.groupBy { it.artist }.toSortedMap(String.CASE_INSENSITIVE_ORDER).map { (a, t) ->
            Tape("ar$a", a, "${t.size} ♪", t.sortedBy { it.album + it.trackNo }, 0, colorFor(a.hashCode().toLong()), null)
        }
        RackTab.FOLDERS -> list.groupBy { it.folder }.toSortedMap(String.CASE_INSENSITIVE_ORDER).map { (f, t) ->
            Tape("f$f", f, "${t.size} ♪", t.sortedBy { it.title.lowercase() }, 0, colorFor(f.hashCode().toLong() + 3), null)
        }
    }
}

@Composable
fun RackPane(
    modifier: Modifier,
    onInsert: (Tape) -> Unit,
    onDragStart: (Tape, Offset) -> Unit,
    onDrag: (Offset) -> Unit,
    onDragEnd: () -> Unit,
    onClose: (() -> Unit)? = null,
) {
    val tracks by MediaRepository.tracks.collectAsState()
    var tab by rememberSaveable { mutableStateOf(RackTab.ALBUMS) }
    var query by rememberSaveable { mutableStateOf("") }
    var searching by remember { mutableStateOf(false) }
    val tapes = remember(tracks, tab, query) { buildTapes(tab, tracks, query) }
    val listState = rememberLazyListState()

    Column(
        modifier.background(Brush.verticalGradient(listOf(Color(0xFF2B2A31), Color(0xFF1B1A20))))
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.rack_title), color = Color(0xFFCFCBD8), fontFamily = RetroFonts.brand, fontSize = 20.sp, letterSpacing = 2.sp)
            Spacer(Modifier.weight(1f))
            Text(stringResource(R.string.rack_count, tapes.size), color = Color(0xFF8B8796), fontFamily = RetroFonts.brand, fontSize = 13.sp)
            IconButton(onClick = { searching = !searching; if (!searching) query = "" }) {
                Icon(if (searching) Icons.Default.Close else Icons.Default.Search, null, tint = Color(0xFFCFCBD8))
            }
            if (onClose != null) IconButton(onClick = onClose) { Icon(Icons.Default.Close, null, tint = Color(0xFFCFCBD8)) }
        }
        if (searching) {
            BasicTextField(
                query, { query = it }, singleLine = true,
                textStyle = TextStyle(color = Color.White, fontSize = 16.sp, fontFamily = RetroFonts.ui),
                cursorBrush = SolidColor(Color(0xFFF2A93B)),
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(8.dp))
                    .background(Color(0xFF111015)).padding(10.dp),
            )
        }
        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            RackTab.entries.forEach { t ->
                val sel = t == tab
                Text(
                    stringResource(t.res), fontFamily = RetroFonts.brand, fontSize = 14.sp, letterSpacing = 1.sp,
                    color = if (sel) Color(0xFF1B1A1F) else Color(0xFFBDB9C8),
                    modifier = Modifier.clip(RoundedCornerShape(5.dp))
                        .background(if (sel) Color(0xFFF2A93B) else Color(0xFF36343D))
                        .clickable { tab = t }.padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }
        }
        // Rack shelf.
        Box(
            Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Color(0xFF121116))
                .border(2.dp, Color(0xFF3A3842), RoundedCornerShape(10.dp)).padding(6.dp)
        ) {
            if (tapes.isEmpty()) {
                Text(stringResource(R.string.rack_empty), color = Color(0xFF8B8796), fontFamily = RetroFonts.ui, modifier = Modifier.align(Alignment.Center).padding(20.dp))
            }
            LazyColumn(state = listState, verticalArrangement = Arrangement.spacedBy(5.dp)) {
                items(tapes, key = { it.key }) { tape ->
                    TapeSpine(tape, onInsert, onDragStart, onDrag, onDragEnd)
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Screw(size = 12.dp)
            Text(
                stringResource(R.string.rack_hint), color = Color(0xFFF2A93B), fontFamily = RetroFonts.brand, fontSize = 12.sp,
                letterSpacing = 1.sp, modifier = Modifier.padding(horizontal = 8.dp), maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun TapeSpine(
    tape: Tape,
    onInsert: (Tape) -> Unit,
    onDragStart: (Tape, Offset) -> Unit,
    onDrag: (Offset) -> Unit,
    onDragEnd: () -> Unit,
) {
    var origin by remember { mutableStateOf(Offset.Zero) }
    val art by rememberArt(tape.art, 96)
    val ink = labelInk(tape.color)
    Row(
        Modifier.fillMaxWidth().height(50.dp)
            .onGloballyPositioned { origin = it.boundsInRoot().topLeft }
            .shadow(3.dp, RoundedCornerShape(4.dp))
            .clip(RoundedCornerShape(4.dp))
            .background(Brush.verticalGradient(listOf(tape.color, tape.color.copy(alpha = 0.92f))))
            .pointerInput(tape.key) {
                detectDragGesturesAfterLongPress(
                    onDragStart = { onDragStart(tape, origin + it) },
                    onDrag = { change, amount -> change.consume(); onDrag(amount) },
                    onDragEnd = onDragEnd,
                    onDragCancel = onDragEnd,
                )
            }
            .clickable { onInsert(tape) }
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(34.dp).clip(RoundedCornerShape(3.dp)).background(ink.copy(alpha = 0.15f)), contentAlignment = Alignment.Center) {
            art?.let { Image(it, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
                ?: Text("♫", color = ink.copy(alpha = 0.6f), fontSize = 16.sp)
        }
        Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
            Text(tape.title, color = ink, fontFamily = handFont(tape.title), fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(tape.subtitle.take(14), color = ink.copy(alpha = 0.6f), fontFamily = RetroFonts.brand, fontSize = 11.sp, maxLines = 1)
        Spacer(Modifier.width(4.dp))
        Text("C-60", color = ink.copy(alpha = 0.45f), fontFamily = RetroFonts.brand, fontSize = 10.sp)
    }
}
