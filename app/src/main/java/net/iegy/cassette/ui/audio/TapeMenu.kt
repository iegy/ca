package net.iegy.cassette.ui.audio

import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.LibraryAdd
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.util.UnstableApi
import net.iegy.cassette.R
import net.iegy.cassette.core.Mixtapes
import net.iegy.cassette.core.key
import net.iegy.cassette.playback.PlayerConnection
import net.iegy.cassette.ui.common.P
import net.iegy.cassette.ui.common.RetroFonts
import net.iegy.cassette.ui.common.scrollWithBar
import net.iegy.cassette.ui.common.handFont

/** Long-press menu for a tape on the rack. */
@OptIn(UnstableApi::class)
@kotlin.OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TapeMenu(tape: Tape, onInsert: (Tape) -> Unit, onOpen: () -> Unit = {}, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val mixes by Mixtapes.all.collectAsState()
    var naming by remember { mutableStateOf<String?>(null) } // "new" or "rename"
    var noJisr by remember { mutableStateOf(false) }
    if (noJisr) net.iegy.cassette.ui.common.JisrPrompt { noJisr = false; onDismiss() }
    val single = tape.key.startsWith("s")
    val uris = if (single) listOf(tape.tracks[tape.start].key()) else tape.tracks.map { it.key() }
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = P.sheet) {
        Column(Modifier.fillMaxWidth().scrollWithBar(androidx.compose.foundation.rememberScrollState(), P.accent).padding(horizontal = 18.dp).padding(bottom = 26.dp)) {
            Text(tape.title, color = P.text, fontFamily = handFont(tape.title), fontSize = 20.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(tape.subtitle, color = P.muted, fontSize = 13.sp)
            Spacer(Modifier.height(10.dp))
            if (tape.tracks.isNotEmpty()) {
                Item(Icons.Default.PlayArrow, stringResource(R.string.m_play)) { onInsert(tape); onDismiss() }
                if (!single) Item(Icons.AutoMirrored.Filled.List, stringResource(R.string.m_open)) { onOpen() }
                Item(Icons.AutoMirrored.Filled.PlaylistAdd, stringResource(R.string.m_queue)) {
                    PlayerConnection.enqueue(ctx, if (single) tape.toPlayables().subList(tape.start, tape.start + 1) else tape.toPlayables()); onDismiss()
                }
                val fav = uris.all { Mixtapes.isFavorite(it) }
                if (tape.mixId != Mixtapes.FAV) Item(Icons.Default.Favorite, stringResource(if (fav) R.string.m_unfav else R.string.m_fav)) {
                    if (fav) uris.forEach { Mixtapes.remove(Mixtapes.FAV, it) } else Mixtapes.add(Mixtapes.FAV, uris); onDismiss()
                }
                Text(stringResource(R.string.m_add_to), color = P.accent, fontFamily = RetroFonts.brand, fontSize = 16.sp, modifier = Modifier.padding(top = 10.dp, bottom = 4.dp))
                mixes.filter { it.id != Mixtapes.FAV && it.id != tape.mixId }.forEach { m ->
                    Item(Icons.Default.LibraryAdd, m.name) { Mixtapes.add(m.id, uris); onDismiss() }
                }
                Item(Icons.Default.LibraryAdd, stringResource(R.string.m_new_mix)) { naming = "new" }
            }
            if (tape.tracks.isNotEmpty()) {
                val shareUris = (if (single) listOf(tape.tracks[tape.start]) else tape.tracks).map { net.iegy.cassette.core.MediaRepository.playUri(it.uri, it.path) }
                Item(Icons.Default.Share, stringResource(R.string.share_jisr)) {
                    if (net.iegy.cassette.core.Share.viaJisr(ctx, shareUris, "audio/*")) onDismiss() else noJisr = true
                }
                Item(Icons.Default.Share, stringResource(R.string.share_other)) { net.iegy.cassette.core.Share.any(ctx, shareUris, "audio/*"); onDismiss() }
            }
            if (single) Item(androidx.compose.material.icons.Icons.Default.Lock, stringResource(R.string.vault_hide)) {
                net.iegy.cassette.core.MediaRepository.setHidden(uris.first(), true); onDismiss()
            }
            if (tape.mixId != null && tape.mixId != Mixtapes.FAV) {
                Item(Icons.Default.Edit, stringResource(R.string.m_rename)) { naming = "rename" }
                Item(Icons.Default.Delete, stringResource(R.string.m_delete)) { Mixtapes.delete(tape.mixId); onDismiss() }
            }
        }
    }
    naming?.let { mode ->
        var name by remember { mutableStateOf(if (mode == "rename") tape.title else "") }
        AlertDialog(
            onDismissRequest = { naming = null },
            title = { Text(stringResource(if (mode == "rename") R.string.m_rename else R.string.m_new_mix)) },
            text = { OutlinedTextField(name, { name = it }, singleLine = true, label = { Text(stringResource(R.string.m_name)) }) },
            confirmButton = {
                TextButton(onClick = {
                    if (name.isNotBlank()) {
                        if (mode == "rename") Mixtapes.rename(tape.mixId!!, name.trim()) else Mixtapes.create(name.trim(), uris)
                    }
                    naming = null; onDismiss()
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { naming = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun Item(icon: ImageVector, text: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable(onClick = onClick).padding(vertical = 10.dp, horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = P.accent)
        Spacer(Modifier.width(14.dp))
        Text(text, color = P.text, fontFamily = RetroFonts.ui, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Suppress("unused") private val keep = Modifier.background(androidx.compose.ui.graphics.Color.Transparent)

/** The inside of a tape (album / folder / mixtape …): every track, pick one to start from. */
@OptIn(UnstableApi::class)
@kotlin.OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TapeContents(tape: Tape, onInsert: (Tape) -> Unit, onDismiss: () -> Unit) {
    val st by PlayerConnection.state.collectAsState()
    val playing = st.queue.getOrNull(st.index)?.uri
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = P.sheet) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 20.dp)) {
            Text(tape.title, color = P.text, fontFamily = handFont(tape.title), fontSize = 20.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Row(Modifier.padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill("▶ " + stringResource(R.string.m_play_all)) { onInsert(tape.copy(start = 0)); onDismiss() }
                Pill("🔀 " + stringResource(R.string.m_shuffle)) {
                    onInsert(tape.copy(start = (tape.tracks.indices).random())); PlayerConnection.setShuffle(true); onDismiss()
                }
            }
            androidx.compose.foundation.lazy.LazyColumn(Modifier.heightIn(max = 520.dp)) {
                itemsIndexed(tape.tracks, key = { i, t -> "$i-${t.id}" }) { i, t ->
                    val now = playing == t.key()
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                            .background(if (now) P.accent.copy(alpha = 0.2f) else androidx.compose.ui.graphics.Color.Transparent)
                            .clickable { onInsert(tape.copy(start = i)); onDismiss() }
                            .padding(vertical = 9.dp, horizontal = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(if (now) "▶" else String.format(java.util.Locale.US, "%02d", i + 1), color = P.accent, fontFamily = RetroFonts.vcr, fontSize = 18.sp, modifier = Modifier.width(36.dp))
                        Column(Modifier.weight(1f)) {
                            Text(t.title, color = P.text, fontFamily = RetroFonts.ui, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (t.artist.isNotBlank() && t.artist != "—") Text(t.artist, color = P.faint, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Text(net.iegy.cassette.core.Formats.time(t.durationMs), color = P.muted, fontFamily = RetroFonts.vcr, fontSize = 16.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun Pill(t: String, onClick: () -> Unit) {
    Text(t, color = P.onAccent, fontFamily = RetroFonts.brand, fontSize = 15.sp,
        modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(P.accent).clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 6.dp))
}
