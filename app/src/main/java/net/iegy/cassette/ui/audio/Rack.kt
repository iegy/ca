package net.iegy.cassette.ui.audio

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.material.icons.filled.DragIndicator
import androidx.compose.ui.input.pointer.positionChange
import net.iegy.cassette.core.Prefs
import net.iegy.cassette.ui.common.P
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import net.iegy.cassette.core.key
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
    val mixId: String? = null,
)

enum class RackTab(val res: Int) { MIXTAPES(R.string.rack_mixtapes), ALBUMS(R.string.rack_albums), SONGS(R.string.rack_songs), ARTISTS(R.string.rack_artists), FOLDERS(R.string.rack_folders) }

private fun colorFor(seed: Long) = LabelColors[((seed % LabelColors.size + LabelColors.size) % LabelColors.size).toInt()]

private fun known(s: String) = s.isNotBlank() && s != "—" && !s.equals("<unknown>", true)
private fun join(artist: String, title: String) = if (known(artist) && !artist.equals(title, true)) "$artist — $title" else title

fun buildTapes(
    tab: RackTab, all: List<Track>, query: String, mixes: List<net.iegy.cassette.core.Mixtape> = emptyList(), favName: String = "★",
    stats: Map<String, net.iegy.cassette.core.PlayStat> = emptyMap(), autoNames: List<String> = listOf("Recent", "Most played", "New"),
): List<Tape> {
    if (tab == RackTab.MIXTAPES) {
        val byKey = all.associateBy { it.key() }
        val recent = stats.entries.sortedByDescending { it.value.last }.mapNotNull { byKey[it.key] }.take(60)
        val top = stats.entries.filter { it.value.count >= 2 }.sortedByDescending { it.value.count }.mapNotNull { byKey[it.key] }.take(60)
        val newest = all.sortedByDescending { it.dateAdded }.take(60)
        val auto = listOf(
            Tape("auto_recent", autoNames[0], "${recent.size} ♪", recent, 0, Color(0xFF2F5D8C)),
            Tape("auto_top", autoNames[1], "${top.size} ♪", top, 0, Color(0xFFE76F51)),
            Tape("auto_new", autoNames[2], "${newest.size} ♪", newest, 0, Color(0xFF2A8C82)),
        ).filter { it.tracks.isNotEmpty() && (query.isBlank() || it.title.contains(query, true)) }
        return auto + mixes.filter { query.isBlank() || it.name.contains(query, true) }.map { m ->
            val tr = m.uris.mapNotNull { byKey[it] }
            val name = if (m.id == net.iegy.cassette.core.Mixtapes.FAV) favName else m.name
            Tape("mx${m.id}", name, "${tr.size} ♪", tr, 0, if (m.id == net.iegy.cassette.core.Mixtapes.FAV) Color(0xFFD1495B) else LabelColors[m.color % LabelColors.size], null, m.id)
        }
    }
    val q = query.trim().lowercase()
    val list = if (q.isEmpty()) all else all.filter {
        it.title.lowercase().contains(q) || it.artist.lowercase().contains(q) || it.album.lowercase().contains(q) || it.folder.lowercase().contains(q)
    }
    return when (tab) {
        RackTab.ALBUMS -> MediaRepository.albums(list).map {
            Tape("al${it.id}", join(it.artist, it.title), "${it.tracks.size} ♪", it.tracks, 0, colorFor(it.id), it.artUri)
        }
        RackTab.SONGS -> list.mapIndexed { i, t ->
            Tape("s${t.id}", join(t.artist, t.title), t.album, list, i, colorFor(t.albumId), android.net.Uri.parse("content://media/external/audio/albumart/${t.albumId}"))
        }
        RackTab.ARTISTS -> list.groupBy { it.artist }.toSortedMap(String.CASE_INSENSITIVE_ORDER).map { (a, t) ->
            Tape("ar$a", a, "${t.size} ♪", t.sortedBy { it.album + it.trackNo }, 0, colorFor(a.hashCode().toLong()), null)
        }
        RackTab.MIXTAPES -> emptyList()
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
    val mixes by net.iegy.cassette.core.Mixtapes.all.collectAsState()
    var menuTape by remember { mutableStateOf<Tape?>(null) }
    var openTape by remember { mutableStateOf<Tape?>(null) }
    val favName = stringResource(R.string.favorites)
    var query by rememberSaveable { mutableStateOf("") }
    var searching by remember { mutableStateOf(false) }
    val stats by net.iegy.cassette.core.Stats.all.collectAsState()
    val autoNames = listOf(stringResource(R.string.auto_recent), stringResource(R.string.auto_top), stringResource(R.string.auto_new))
    val tapes = remember(tracks, tab, query, mixes, if (tab == RackTab.MIXTAPES) stats else null) { buildTapes(tab, tracks, query, mixes, favName, stats, autoNames) }
    val listState = rememberLazyListState()
    val ver by Prefs.version.collectAsState()
    val classic = remember(ver) { Prefs.rackStyle == 0 }

    Column(
        modifier.background(Brush.verticalGradient(listOf(P.bg, P.bg2)))
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.rack_title), color = P.text, fontFamily = RetroFonts.brand, fontSize = 20.sp, letterSpacing = 2.sp)
            Spacer(Modifier.weight(1f))
            Text(stringResource(R.string.rack_count, tapes.size), color = P.muted, fontFamily = RetroFonts.brand, fontSize = 13.sp)
            IconButton(onClick = { searching = !searching; if (!searching) query = "" }) {
                Icon(if (searching) Icons.Default.Close else Icons.Default.Search, null, tint = P.text)
            }
            if (onClose != null) IconButton(onClick = onClose) { Icon(Icons.Default.Close, null, tint = P.text) }
        }
        if (searching) {
            BasicTextField(
                query, { query = it }, singleLine = true,
                textStyle = TextStyle(color = P.text, fontSize = 16.sp, fontFamily = RetroFonts.ui),
                cursorBrush = SolidColor(Color(0xFFF2A93B)),
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(8.dp))
                    .background(P.surface).padding(10.dp),
            )
        }
        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            RackTab.entries.forEach { t ->
                val sel = t == tab
                Text(
                    stringResource(t.res), fontFamily = RetroFonts.brand, fontSize = 14.sp, letterSpacing = 1.sp,
                    color = if (sel) P.onAccent else P.muted,
                    modifier = Modifier.clip(RoundedCornerShape(5.dp))
                        .background(if (sel) P.accent else P.chip)
                        .clickable { tab = t }.padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }
        }
        // Rack shelf.
        Box(
            Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(10.dp))
                .background(if (P.dark) Color(0xFF121116) else Color(0xFF6B4A32))
                .border(2.dp, if (P.dark) Color(0xFF3A3842) else Color(0xFF4A3121), RoundedCornerShape(10.dp)).padding(6.dp)
        ) {
            if (tapes.isEmpty()) {
                Text(stringResource(R.string.rack_empty), color = if (P.dark) P.muted else Color(0xFFEFE5CF), fontFamily = RetroFonts.ui, modifier = Modifier.align(Alignment.Center).padding(20.dp))
            }
            LazyColumn(state = listState, verticalArrangement = Arrangement.spacedBy(5.dp)) {
                items(tapes, key = { it.key }) { tape ->
                    TapeSpine(tape, classic, { if (it.tracks.isNotEmpty()) onInsert(it) }, { menuTape = it }, { openTape = it }, onDragStart, onDrag, onDragEnd)
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Screw(size = 12.dp)
            Text(
                stringResource(R.string.rack_hint_long), color = P.accent, fontFamily = RetroFonts.brand, fontSize = 12.sp,
                letterSpacing = 1.sp, modifier = Modifier.padding(horizontal = 8.dp), maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
    }
    menuTape?.let { t -> TapeMenu(t, onInsert, onOpen = { openTape = t; menuTape = null }) { menuTape = null } }
    openTape?.let { t -> TapeContents(t, onInsert) { openTape = null } }
}

@Composable
private fun TapeSpine(
    tape: Tape,
    classic: Boolean,
    onInsert: (Tape) -> Unit,
    onMenu: (Tape) -> Unit,
    onOpen: (Tape) -> Unit,
    onDragStart: (Tape, Offset) -> Unit,
    onDrag: (Offset) -> Unit,
    onDragEnd: () -> Unit,
) {
    var origin by remember { mutableStateOf(Offset.Zero) }
    val art by rememberArt(tape.art, 96)
    val paper = Color(0xFFF4EDE0)
    val bg = if (classic) paper else tape.color
    val ink = labelInk(bg)
    Row(
        Modifier.fillMaxWidth().height(50.dp)
            .onGloballyPositioned { origin = it.boundsInRoot().topLeft }
            .shadow(3.dp, RoundedCornerShape(4.dp))
            .clip(RoundedCornerShape(4.dp))
            .background(bg)
            .combinedClickable(onLongClick = { onMenu(tape) }) { onInsert(tape) },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Colour band (the J-card stripe).
        Box(Modifier.width(if (classic) 10.dp else 0.dp).fillMaxHeight().background(tape.color))
        Spacer(Modifier.width(8.dp))
        // Tapping the cover opens the tape to see and pick its tracks.
        Box(Modifier.size(34.dp).clip(RoundedCornerShape(3.dp)).background(ink.copy(alpha = 0.12f)).clickable { onOpen(tape) }, contentAlignment = Alignment.Center) {
            art?.let { Image(it, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
                ?: Text("♫", color = if (classic) tape.color else ink.copy(alpha = 0.6f), fontSize = 16.sp)
        }
        Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
            Text(tape.title, color = ink, fontFamily = handFont(tape.title), fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(tape.subtitle.take(14), color = ink.copy(alpha = 0.6f), fontFamily = RetroFonts.brand, fontSize = 11.sp, maxLines = 1)
        Spacer(Modifier.width(6.dp))
        // Grab handle: dragging starts only from here, so taps and long-presses on the label stay precise.
        var handleOrigin by remember { mutableStateOf(Offset.Zero) }
        Box(
            Modifier.width(40.dp).fillMaxHeight()
                .background(if (classic) tape.color else Color.Black.copy(alpha = 0.22f))
                .onGloballyPositioned { handleOrigin = it.boundsInRoot().topLeft }
                .pointerInput(tape.key) {
                    detectDragGestures(
                        onDragStart = { onDragStart(tape, handleOrigin + it) },
                        onDrag = { change, amount -> change.consume(); onDrag(amount) },
                        onDragEnd = onDragEnd,
                        onDragCancel = onDragEnd,
                    )
                },
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Default.DragIndicator, stringResource(R.string.drag_handle), tint = if (classic) labelInk(tape.color) else ink.copy(alpha = 0.8f))
        }
    }
}
