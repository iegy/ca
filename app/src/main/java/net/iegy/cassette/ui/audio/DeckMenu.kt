package net.iegy.cassette.ui.audio

import androidx.annotation.OptIn
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.launch
import net.iegy.cassette.R
import net.iegy.cassette.core.Prefs
import net.iegy.cassette.playback.AudioFx
import net.iegy.cassette.playback.PlayerConnection
import net.iegy.cassette.ui.common.DeckSkin
import net.iegy.cassette.ui.common.Fader
import net.iegy.cassette.ui.common.P
import net.iegy.cassette.ui.common.RetroFonts
import net.iegy.cassette.ui.common.Skins
import net.iegy.cassette.ui.common.scrollWithBar
import net.iegy.cassette.ui.common.CassetteTape
import net.iegy.cassette.ui.common.TapeStyle

@OptIn(UnstableApi::class)
@kotlin.OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DeckMenuSheet(sk: DeckSkin, onDismiss: () -> Unit) {
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var tab by remember { mutableIntStateOf(0) }
    val tabs = listOf(R.string.menu_mode, R.string.menu_eq, R.string.menu_speed, R.string.menu_timer, R.string.menu_queue, R.string.menu_lyrics, R.string.menu_look)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheet, containerColor = P.sheet) {
        Column(Modifier.fillMaxWidth().scrollWithBar(rememberScrollState(), sk.accent).padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                tabs.forEachIndexed { i, r ->
                    val sel = i == tab
                    Text(
                        stringResource(r), fontFamily = RetroFonts.brand, fontSize = 16.sp, letterSpacing = 1.sp,
                        color = if (sel) P.bg else P.muted,
                        modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(if (sel) sk.accent else P.chip)
                            .clickable { tab = i }.padding(horizontal = 14.dp, vertical = 6.dp),
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
            when (tab) {
                0 -> ModePanel(sk)
                1 -> EqPanel(sk)
                2 -> SpeedPanel(sk)
                3 -> TimerPanel(sk)
                4 -> QueuePanel(sk)
                5 -> LyricsPanel(sk)
                else -> LookPanel()
            }
        }
    }
}

private fun saveEq(bands: FloatArray, pre: Float, bass: Int, on: Boolean) {
    Prefs.eqBands = bands; Prefs.eqPreamp = pre; Prefs.bassBoost = bass; Prefs.eqEnabled = on
    AudioFx.loadFromPrefs()
}

@Composable
private fun EqPanel(sk: DeckSkin) {
    var on by remember { mutableStateOf(Prefs.eqEnabled) }
    var bands by remember { mutableStateOf(Prefs.eqBands) }
    var pre by remember { mutableFloatStateOf(Prefs.eqPreamp) }
    var bass by remember { mutableIntStateOf(Prefs.bassBoost) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.eq_title), color = P.text, fontFamily = RetroFonts.brand, fontSize = 20.sp, modifier = Modifier.weight(1f))
        Switch(on, { on = it; saveEq(bands, pre, bass, on) })
    }
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        AudioFx.presets.forEach { (name, g) ->
            Text(
                name, color = P.text, fontFamily = RetroFonts.brand, fontSize = 14.sp,
                modifier = Modifier.clip(RoundedCornerShape(5.dp)).background(P.chip)
                    .clickable { bands = g.copyOf(); on = true; saveEq(bands, pre, bass, true) }.padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }
    }
    Row(
        Modifier.fillMaxWidth().height(200.dp).clip(RoundedCornerShape(10.dp)).background(P.bg2)
            .border(1.dp, P.line, RoundedCornerShape(10.dp)).padding(8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        for (i in 0 until 10) {
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(String.format(java.util.Locale.US, "%+.0f", bands[i]), color = sk.accent, fontFamily = RetroFonts.vcr, fontSize = 13.sp)
                Fader((bands[i] + 12f) / 24f, { v ->
                    val nb = bands.copyOf(); nb[i] = (v * 24f - 12f).let { kotlin.math.round(it * 2) / 2 }
                    bands = nb; saveEq(nb, pre, bass, on)
                }, sk, Modifier.weight(1f).width(30.dp))
                val f = AudioFx.bands[i]
                Text(if (f >= 1000) "${(f / 1000).toInt()}k" else f.toInt().toString(), color = P.faint, fontFamily = RetroFonts.vcr, fontSize = 13.sp)
            }
        }
    }
    LabeledSlider(stringResource(R.string.eq_preamp, String.format(java.util.Locale.US, "%+.1f dB", pre)), (pre + 12f) / 24f, sk) {
        pre = it * 24f - 12f; saveEq(bands, pre, bass, on)
    }
    LabeledSlider(stringResource(R.string.eq_bass, "+$bass dB"), bass / 12f, sk) {
        bass = (it * 12f).toInt(); saveEq(bands, pre, bass, on)
    }
    var bal by remember { mutableFloatStateOf(Prefs.balance) }
    var mono by remember { mutableStateOf(Prefs.mono) }
    var norm by remember { mutableStateOf(Prefs.normalize) }
    LabeledSlider(stringResource(R.string.balance_label, when { bal < -0.02f -> "L ${(-bal * 100).toInt()}%"; bal > 0.02f -> "R ${(bal * 100).toInt()}%"; else -> "◆" }), (bal + 1f) / 2f, sk) {
        bal = (it * 2f - 1f).let { v -> if (kotlin.math.abs(v) < 0.04f) 0f else v }; Prefs.balance = bal; AudioFx.loadFromPrefs()
    }
    ToggleRow(stringResource(R.string.mono_label), mono) { mono = it; Prefs.mono = it; AudioFx.loadFromPrefs() }
    ToggleRow(stringResource(R.string.normalize_label), norm) { norm = it; Prefs.normalize = it; AudioFx.loadFromPrefs() }
}

@OptIn(UnstableApi::class)
@Composable
private fun SpeedPanel(sk: DeckSkin) {
    val st by PlayerConnection.state.collectAsState()
    var speed by remember { mutableFloatStateOf(st.speed) }
    var pitch by remember { mutableFloatStateOf(st.pitch) }
    LabeledSlider(stringResource(R.string.speed_label, String.format(java.util.Locale.US, "×%.2f", speed)), (speed - 0.25f) / 2.75f, sk) {
        speed = (0.25f + it * 2.75f).let { v -> kotlin.math.round(v * 20) / 20 }
        PlayerConnection.setSpeed(speed, pitch)
    }
    LabeledSlider(stringResource(R.string.pitch_label, String.format(java.util.Locale.US, "×%.2f", pitch)), (pitch - 0.5f) / 1.5f, sk) {
        pitch = (0.5f + it * 1.5f).let { v -> kotlin.math.round(v * 20) / 20 }
        PlayerConnection.setSpeed(speed, pitch)
    }
    var fade by remember { mutableIntStateOf(Prefs.fadeSeconds) }
    LabeledSlider(stringResource(R.string.fade_label, if (fade == 0) "OFF" else "${fade}s"), fade / 12f, sk) {
        fade = (it * 12).toInt(); Prefs.fadeSeconds = fade
    }
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f).forEach { v ->
            Text(
                "×$v", color = P.text, fontFamily = RetroFonts.vcr, fontSize = 18.sp,
                modifier = Modifier.clip(RoundedCornerShape(5.dp)).background(if (v == speed) sk.accent.copy(alpha = 0.6f) else P.chip)
                    .clickable { speed = v; pitch = 1f; PlayerConnection.setSpeed(v, 1f) }.padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun TimerPanel(sk: DeckSkin) {
    val st by PlayerConnection.state.collectAsState()
    Text(
        if (st.sleepAt > 0) stringResource(R.string.timer_on, ((st.sleepAt - System.currentTimeMillis()) / 60000 + 1).toInt())
        else stringResource(R.string.timer_off),
        color = P.text, fontFamily = RetroFonts.ui, fontSize = 16.sp,
    )
    Spacer(Modifier.height(10.dp))
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(0, 10, 15, 30, 45, 60, 90, 120).forEach { m ->
            Text(
                if (m == 0) "OFF" else "${m}m", color = P.text, fontFamily = RetroFonts.vcr, fontSize = 20.sp,
                modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(P.chip)
                    .clickable { PlayerConnection.sleepIn(m) }.padding(horizontal = 14.dp, vertical = 6.dp),
            )
        }
    }
    Spacer(Modifier.height(8.dp))
    Text(stringResource(R.string.timer_note), color = P.faint, fontFamily = RetroFonts.ui, fontSize = 13.sp)
}

@OptIn(UnstableApi::class)
@Composable
private fun QueuePanel(sk: DeckSkin) {
    val st by PlayerConnection.state.collectAsState()
    if (st.queue.isEmpty()) { Text(stringResource(R.string.queue_empty), color = P.faint, fontFamily = RetroFonts.ui); return }
    var naming by remember { mutableStateOf(false) }
    Text(
        "＋ " + stringResource(R.string.save_queue_mix), color = P.onAccent, fontFamily = RetroFonts.brand, fontSize = 15.sp,
        modifier = Modifier.padding(bottom = 8.dp).clip(RoundedCornerShape(6.dp)).background(P.accent).clickable { naming = true }.padding(horizontal = 12.dp, vertical = 5.dp),
    )
    if (naming) {
        var name by remember { mutableStateOf("") }
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { naming = false },
            title = { Text(stringResource(R.string.m_new_mix)) },
            text = { androidx.compose.material3.OutlinedTextField(name, { name = it }, singleLine = true, label = { Text(stringResource(R.string.m_name)) }) },
            confirmButton = { androidx.compose.material3.TextButton(onClick = {
                if (name.isNotBlank()) net.iegy.cassette.core.Mixtapes.create(name.trim(), st.queue.map { it.uri }.filter { it.isNotEmpty() })
                naming = false
            }) { Text("OK") } },
        )
    }
    LazyColumn(Modifier.heightIn(max = 420.dp)) {
        itemsIndexed(st.queue) { i, q ->
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp))
                    .background(if (i == st.index) sk.accent.copy(alpha = 0.25f) else Color.Transparent)
                    .clickable { PlayerConnection.jumpTo(i) }.padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(String.format(java.util.Locale.US, "%02d", i + 1), color = sk.accent, fontFamily = RetroFonts.vcr, fontSize = 18.sp, modifier = Modifier.width(34.dp))
                Column(Modifier.weight(1f)) {
                    Text(q.title, color = P.text, fontFamily = RetroFonts.ui, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(q.artist, color = P.faint, fontFamily = RetroFonts.ui, fontSize = 12.sp, maxLines = 1)
                }
                IconButton(onClick = { PlayerConnection.removeAt(i) }) { Icon(Icons.Default.Close, null, tint = P.faint) }
            }
        }
    }
}

@Composable
private fun LookPanel() {
    var sel by remember { mutableIntStateOf(Prefs.deckSkin) }
    var click by remember { mutableStateOf(Prefs.clickSound) }
    var silence by remember { mutableStateOf(Prefs.skipSilence) }
    Text(stringResource(R.string.look_skin), color = P.text, fontFamily = RetroFonts.brand, fontSize = 18.sp)
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Skins.forEachIndexed { i, s ->
            Column(
                Modifier.clip(RoundedCornerShape(8.dp)).border(if (i == sel) 3.dp else 1.dp, if (i == sel) s.accent else P.line, RoundedCornerShape(8.dp))
                    .clickable { sel = i; Prefs.deckSkin = i }.padding(6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Canvas(Modifier.size(70.dp, 90.dp)) {
                    drawRect(Brush.verticalGradient(listOf(s.body, s.bodyDark)))
                    drawRect(s.panel, Offset(size.width * 0.72f, 0f), androidx.compose.ui.geometry.Size(size.width * 0.28f, size.height))
                    drawRect(Color.Black.copy(alpha = 0.5f), Offset(size.width * 0.08f, size.height * 0.2f), androidx.compose.ui.geometry.Size(size.width * 0.56f, size.height * 0.45f))
                    drawRect(s.shell, Offset(size.width * 0.14f, size.height * 0.27f), androidx.compose.ui.geometry.Size(size.width * 0.44f, size.height * 0.3f))
                    for (k in 0..3) drawRect(if (k == 0) s.accent else s.key, Offset(size.width * 0.77f, size.height * (0.1f + k * 0.14f)), androidx.compose.ui.geometry.Size(size.width * 0.18f, size.height * 0.09f))
                }
                Text("${s.name} ${s.model}", color = P.text, fontFamily = RetroFonts.brand, fontSize = 12.sp)
            }
        }
    }
    var tape by remember { mutableIntStateOf(Prefs.tapeStyle) }
    Text(stringResource(R.string.look_tape), color = P.text, fontFamily = RetroFonts.brand, fontSize = 18.sp)
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        (0..TapeStyle.entries.size).forEach { i ->
            val st = if (i == 0) TapeStyle.CLASSIC else TapeStyle.entries[i - 1]
            Column(
                Modifier.clip(RoundedCornerShape(8.dp)).border(if (i == tape) 3.dp else 1.dp, if (i == tape) P.accent else P.line, RoundedCornerShape(8.dp))
                    .clickable { tape = i; Prefs.tapeStyle = i }.padding(6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (i == 0) Box(Modifier.size(110.dp, 70.dp), contentAlignment = Alignment.Center) {
                    Text("🎲", fontSize = 30.sp)
                } else CassetteTape(Modifier.size(110.dp, 70.dp), shell = Color(0xFFF1EEE8), label = Color(0xFFC8323B), title = "Side A", style = st)
                Text(if (i == 0) stringResource(R.string.tape_mix) else st.label, color = P.text, fontFamily = RetroFonts.brand, fontSize = 12.sp)
            }
        }
    }
    var vstyle by remember { mutableIntStateOf(Prefs.volumeStyle) }
    var vsound by remember { mutableStateOf(Prefs.volumeSound) }
    Text(stringResource(R.string.vol_style), color = P.text, fontFamily = RetroFonts.brand, fontSize = 18.sp, modifier = Modifier.padding(top = 8.dp))
    Row(Modifier.padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf(R.string.vol_slider, R.string.vol_knob, R.string.vol_wheel).forEachIndexed { i, r ->
            Text(
                stringResource(r), fontFamily = RetroFonts.brand, fontSize = 15.sp, color = if (i == vstyle) P.onAccent else P.text,
                modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(if (i == vstyle) P.accent else P.chip)
                    .clickable { vstyle = i; Prefs.volumeStyle = i }.padding(horizontal = 12.dp, vertical = 5.dp),
            )
        }
    }
    ToggleRow(stringResource(R.string.vol_sound), vsound) { vsound = it; Prefs.volumeSound = it }
    ToggleRow(stringResource(R.string.look_click), click) { click = it; Prefs.clickSound = it }
    ToggleRow(stringResource(R.string.look_silence), silence) { silence = it; Prefs.skipSilence = it }
}

@Composable
fun ToggleRow(label: String, value: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onChange(!value) }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = P.text, fontFamily = RetroFonts.ui, fontSize = 15.sp, modifier = Modifier.weight(1f))
        Switch(value, onChange)
    }
}

@Composable
fun LabeledSlider(label: String, value: Float, sk: DeckSkin, onChange: (Float) -> Unit) {
    Column(Modifier.padding(vertical = 4.dp)) {
        Text(label, color = P.text, fontFamily = RetroFonts.ui, fontSize = 14.sp)
        Slider(
            value.coerceIn(0f, 1f), onChange,
            colors = SliderDefaults.colors(thumbColor = sk.accent, activeTrackColor = sk.accent, inactiveTrackColor = P.line),
        )
    }
}


@Composable
private fun LyricsPanel(sk: DeckSkin) {
    val st by PlayerConnection.state.collectAsState()
    val lyrics by net.iegy.cassette.core.LyricsRepo.current.collectAsState()
    var online by remember { mutableStateOf(Prefs.onlineLyrics) }
    val l = lyrics
    if (l == null) {
        Text(stringResource(R.string.lyrics_none), color = P.faint, fontFamily = RetroFonts.ui, fontSize = 14.sp)
    } else {
        val cur = l.indexAt(st.positionMs)
        val list = androidx.compose.foundation.lazy.rememberLazyListState()
        androidx.compose.runtime.LaunchedEffect(cur) { if (cur > 2) list.animateScrollToItem(cur - 2) }
        LazyColumn(Modifier.heightIn(max = 380.dp), state = list) {
            itemsIndexed(l.lines) { i, line ->
                Text(
                    line.text.ifBlank { "♪" },
                    color = if (i == cur) sk.accent else P.text.copy(alpha = if (l.synced) 0.6f else 0.9f),
                    fontFamily = RetroFonts.ui, fontSize = if (i == cur) 19.sp else 16.sp,
                    modifier = Modifier.fillMaxWidth().clickable(enabled = l.synced) { PlayerConnection.seekTo(line.timeMs) }.padding(vertical = 4.dp),
                )
            }
        }
        Text(stringResource(R.string.lyrics_source, l.source), color = P.faint, fontSize = 11.sp)
    }
    LyricsFix(sk, st.title, st.artist, st.durationMs, hasLyrics = l != null, online = online)
    ToggleRow(stringResource(R.string.lyrics_online), online) { online = it; Prefs.onlineLyrics = it }
}

/** «Other lyrics…» (pick the right ones from lrclib) and «Wrong lyrics» (hide them for this song). */
@Composable
private fun LyricsFix(sk: DeckSkin, title: String, artist: String, durationMs: Long, hasLyrics: Boolean, online: Boolean) {
    if (title.isBlank()) return
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var picking by remember { mutableStateOf(false) }
    var results by remember(title, artist) { mutableStateOf<List<net.iegy.cassette.core.LyricsRepo.Candidate>?>(null) }
    Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (online) Text(
            "↻ " + stringResource(R.string.lyrics_other), color = P.onAccent, fontFamily = RetroFonts.ui, fontSize = 13.sp,
            modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(sk.accent).clickable {
                picking = true; results = null
                scope.launch { results = net.iegy.cassette.core.LyricsRepo.alternatives(title, artist, durationMs) }
            }.padding(horizontal = 10.dp, vertical = 5.dp),
        )
        if (hasLyrics) Text(
            "✕ " + stringResource(R.string.lyrics_wrong), color = P.text, fontFamily = RetroFonts.ui, fontSize = 13.sp,
            modifier = Modifier.clip(RoundedCornerShape(6.dp)).border(1.dp, P.line, RoundedCornerShape(6.dp)).clickable {
                scope.launch { net.iegy.cassette.core.LyricsRepo.choose(ctx, title, artist, null) }
            }.padding(horizontal = 10.dp, vertical = 5.dp),
        )
    }
    if (picking) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { picking = false },
            confirmButton = {},
            dismissButton = { androidx.compose.material3.TextButton({ picking = false }) { Text(stringResource(R.string.cancel)) } },
            title = { Text(stringResource(R.string.lyrics_pick)) },
            text = {
                val r = results
                when {
                    r == null -> Text(stringResource(R.string.lyrics_searching), color = P.faint)
                    r.isEmpty() -> Text(stringResource(R.string.lyrics_no_other), color = P.faint)
                    else -> LazyColumn(Modifier.heightIn(max = 420.dp)) {
                        itemsIndexed(r) { _, c ->
                            val len = if (c.durationMs > 0) String.format(java.util.Locale.US, " · %d:%02d", c.durationMs / 60000, c.durationMs / 1000 % 60) else ""
                            val first = c.text.orEmpty().lineSequence().map { it.replace(Regex("""\[[^\]]*]"""), "").trim() }.firstOrNull { it.isNotEmpty() }.orEmpty()
                            Column(Modifier.fillMaxWidth().clickable {
                                picking = false
                                scope.launch { net.iegy.cassette.core.LyricsRepo.choose(ctx, title, artist, c) }
                            }.padding(vertical = 8.dp)) {
                                Text(c.track + " — " + c.artist, color = P.text, fontFamily = RetroFonts.ui, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    (if (c.album.isNotBlank()) c.album else "") + len + (if (c.synced != null) " · " + stringResource(R.string.lyrics_synced) else ""),
                                    color = P.faint, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                )
                                if (first.isNotEmpty()) Text("“$first”", color = P.faint, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            },
        )
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun ModePanel(sk: DeckSkin) {
    var mode by remember { mutableIntStateOf(Prefs.deckMode) }
    val st by PlayerConnection.state.collectAsState()
    listOf(
        Triple("🎵", R.string.mode_music, R.string.mode_music_d),
        Triple("📖", R.string.mode_books, R.string.mode_books_d),
        Triple("۞", R.string.mode_quran, R.string.mode_quran_d),
    ).forEachIndexed { i, (icon, t, d) ->
        Row(
            Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(10.dp))
                .background(if (i == mode) sk.accent.copy(alpha = 0.22f) else P.surface)
                .border(if (i == mode) 2.dp else 1.dp, if (i == mode) sk.accent else P.line, RoundedCornerShape(10.dp))
                .clickable { mode = i; Prefs.deckMode = i; if (i == 2) { Prefs.eqBands = AudioFx.presets.first { it.first == "Quran" }.second; Prefs.eqEnabled = true; AudioFx.loadFromPrefs() } }
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(icon, fontSize = 26.sp, modifier = Modifier.width(40.dp))
            Column {
                Text(stringResource(t), color = P.text, fontFamily = RetroFonts.ui, fontSize = 16.sp)
                Text(stringResource(d), color = P.muted, fontFamily = RetroFonts.ui, fontSize = 12.sp)
            }
        }
    }
    if (mode == 2 || mode == 1) {
        Text(stringResource(R.string.memo_title), color = sk.accent, fontFamily = RetroFonts.brand, fontSize = 18.sp, modifier = Modifier.padding(top = 12.dp))
        Text(stringResource(R.string.memo_hint), color = P.muted, fontSize = 12.sp)
        Row(Modifier.padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MemoBtn(stringResource(R.string.memo_a), sk) { PlayerConnection.markA() }
            MemoBtn(stringResource(R.string.memo_b), sk) { PlayerConnection.markB() }
            MemoBtn("✕", sk) { PlayerConnection.clearMemo() }
        }
        Text(
            if (st.abA >= 0 && st.abB > 0) "A ${net.iegy.cassette.core.Formats.time(st.abA)} → B ${net.iegy.cassette.core.Formats.time(st.abB)}  ·  ⟲ ${st.memoDone + 1}${if (st.memoCount > 0) "/" + st.memoCount else ""}"
            else if (st.abA >= 0) "A ${net.iegy.cassette.core.Formats.time(st.abA)} → …" else "—",
            color = P.vcr, fontFamily = RetroFonts.vcr, fontSize = 20.sp,
        )
        Text(stringResource(R.string.memo_repeat), color = P.text, fontSize = 14.sp, modifier = Modifier.padding(top = 6.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(0, 3, 5, 7, 10, 20, -1).forEach { n ->
                MemoChip(when (n) { 0 -> "⟲"; -1 -> "∞"; else -> "×$n" }, st.memoCount == n, sk) { PlayerConnection.setMemo(count = n) }
            }
        }
        Text(stringResource(R.string.memo_gap), color = P.text, fontSize = 14.sp, modifier = Modifier.padding(top = 6.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(0, 2, 3, 5, 8, 10, 15).forEach { g -> MemoChip(if (g == 0) "0" else "${g}s", st.memoGapSec == g, sk) { PlayerConnection.setMemo(gapSec = g) } }
        }
        ToggleRow(stringResource(R.string.memo_advance), st.memoAdvance) { PlayerConnection.setMemo(advance = it) }
    }
}

@Composable
private fun MemoBtn(t: String, sk: DeckSkin, onClick: () -> Unit) {
    Text(t, color = P.onAccent, fontFamily = RetroFonts.brand, fontSize = 16.sp,
        modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(sk.accent).clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 6.dp))
}

@Composable
private fun MemoChip(t: String, on: Boolean, sk: DeckSkin, onClick: () -> Unit) {
    Text(t, color = if (on) P.onAccent else P.text, fontFamily = RetroFonts.vcr, fontSize = 19.sp,
        modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(if (on) sk.accent else P.chip).clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 3.dp))
}
