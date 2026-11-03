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
import net.iegy.cassette.R
import net.iegy.cassette.core.Prefs
import net.iegy.cassette.playback.AudioFx
import net.iegy.cassette.playback.PlayerConnection
import net.iegy.cassette.ui.common.DeckSkin
import net.iegy.cassette.ui.common.Fader
import net.iegy.cassette.ui.common.RetroFonts
import net.iegy.cassette.ui.common.Skins

@OptIn(UnstableApi::class)
@kotlin.OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DeckMenuSheet(sk: DeckSkin, onDismiss: () -> Unit) {
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var tab by remember { mutableIntStateOf(0) }
    val tabs = listOf(R.string.menu_eq, R.string.menu_speed, R.string.menu_timer, R.string.menu_queue, R.string.menu_look)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheet, containerColor = Color(0xFF1F1E24)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                tabs.forEachIndexed { i, r ->
                    val sel = i == tab
                    Text(
                        stringResource(r), fontFamily = RetroFonts.brand, fontSize = 16.sp, letterSpacing = 1.sp,
                        color = if (sel) Color(0xFF1B1A1F) else Color(0xFFCFCBD8),
                        modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(if (sel) sk.accent else Color(0xFF2E2D34))
                            .clickable { tab = i }.padding(horizontal = 14.dp, vertical = 6.dp),
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
            when (tab) {
                0 -> EqPanel(sk)
                1 -> SpeedPanel(sk)
                2 -> TimerPanel(sk)
                3 -> QueuePanel(sk)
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
        Text(stringResource(R.string.eq_title), color = Color.White, fontFamily = RetroFonts.brand, fontSize = 20.sp, modifier = Modifier.weight(1f))
        Switch(on, { on = it; saveEq(bands, pre, bass, on) })
    }
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        AudioFx.presets.forEach { (name, g) ->
            Text(
                name, color = Color(0xFFEDE9F5), fontFamily = RetroFonts.brand, fontSize = 14.sp,
                modifier = Modifier.clip(RoundedCornerShape(5.dp)).background(Color(0xFF34333B))
                    .clickable { bands = g.copyOf(); on = true; saveEq(bands, pre, bass, true) }.padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }
    }
    Row(
        Modifier.fillMaxWidth().height(200.dp).clip(RoundedCornerShape(10.dp)).background(Color(0xFF121116))
            .border(1.dp, Color(0xFF3A3842), RoundedCornerShape(10.dp)).padding(8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        for (i in 0 until 10) {
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(String.format("%+.0f", bands[i]), color = sk.accent, fontFamily = RetroFonts.vcr, fontSize = 13.sp)
                Fader((bands[i] + 12f) / 24f, { v ->
                    val nb = bands.copyOf(); nb[i] = (v * 24f - 12f).let { kotlin.math.round(it * 2) / 2 }
                    bands = nb; saveEq(nb, pre, bass, on)
                }, sk, Modifier.weight(1f).width(30.dp))
                val f = AudioFx.bands[i]
                Text(if (f >= 1000) "${(f / 1000).toInt()}k" else f.toInt().toString(), color = Color(0xFFAAA6B5), fontFamily = RetroFonts.vcr, fontSize = 13.sp)
            }
        }
    }
    LabeledSlider(stringResource(R.string.eq_preamp, String.format("%+.1f dB", pre)), (pre + 12f) / 24f, sk) {
        pre = it * 24f - 12f; saveEq(bands, pre, bass, on)
    }
    LabeledSlider(stringResource(R.string.eq_bass, "+$bass dB"), bass / 12f, sk) {
        bass = (it * 12f).toInt(); saveEq(bands, pre, bass, on)
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun SpeedPanel(sk: DeckSkin) {
    val st by PlayerConnection.state.collectAsState()
    var speed by remember { mutableFloatStateOf(st.speed) }
    var pitch by remember { mutableFloatStateOf(st.pitch) }
    LabeledSlider(stringResource(R.string.speed_label, String.format("×%.2f", speed)), (speed - 0.25f) / 2.75f, sk) {
        speed = (0.25f + it * 2.75f).let { v -> kotlin.math.round(v * 20) / 20 }
        PlayerConnection.setSpeed(speed, pitch)
    }
    LabeledSlider(stringResource(R.string.pitch_label, String.format("×%.2f", pitch)), (pitch - 0.5f) / 1.5f, sk) {
        pitch = (0.5f + it * 1.5f).let { v -> kotlin.math.round(v * 20) / 20 }
        PlayerConnection.setSpeed(speed, pitch)
    }
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f).forEach { v ->
            Text(
                "×$v", color = Color.White, fontFamily = RetroFonts.vcr, fontSize = 18.sp,
                modifier = Modifier.clip(RoundedCornerShape(5.dp)).background(if (v == speed) sk.accent.copy(alpha = 0.6f) else Color(0xFF34333B))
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
        color = Color.White, fontFamily = RetroFonts.ui, fontSize = 16.sp,
    )
    Spacer(Modifier.height(10.dp))
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(0, 10, 15, 30, 45, 60, 90, 120).forEach { m ->
            Text(
                if (m == 0) "OFF" else "${m}m", color = Color.White, fontFamily = RetroFonts.vcr, fontSize = 20.sp,
                modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(Color(0xFF34333B))
                    .clickable { PlayerConnection.sleepIn(m) }.padding(horizontal = 14.dp, vertical = 6.dp),
            )
        }
    }
    Spacer(Modifier.height(8.dp))
    Text(stringResource(R.string.timer_note), color = Color(0xFF9A96A6), fontFamily = RetroFonts.ui, fontSize = 13.sp)
}

@OptIn(UnstableApi::class)
@Composable
private fun QueuePanel(sk: DeckSkin) {
    val st by PlayerConnection.state.collectAsState()
    if (st.queue.isEmpty()) { Text(stringResource(R.string.queue_empty), color = Color(0xFF9A96A6), fontFamily = RetroFonts.ui); return }
    LazyColumn(Modifier.heightIn(max = 420.dp)) {
        itemsIndexed(st.queue) { i, q ->
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp))
                    .background(if (i == st.index) sk.accent.copy(alpha = 0.25f) else Color.Transparent)
                    .clickable { PlayerConnection.jumpTo(i) }.padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(String.format("%02d", i + 1), color = sk.accent, fontFamily = RetroFonts.vcr, fontSize = 18.sp, modifier = Modifier.width(34.dp))
                Column(Modifier.weight(1f)) {
                    Text(q.title, color = Color.White, fontFamily = RetroFonts.ui, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(q.artist, color = Color(0xFF9A96A6), fontFamily = RetroFonts.ui, fontSize = 12.sp, maxLines = 1)
                }
                IconButton(onClick = { PlayerConnection.removeAt(i) }) { Icon(Icons.Default.Close, null, tint = Color(0xFF9A96A6)) }
            }
        }
    }
}

@Composable
private fun LookPanel() {
    var sel by remember { mutableIntStateOf(Prefs.deckSkin) }
    var click by remember { mutableStateOf(Prefs.clickSound) }
    var silence by remember { mutableStateOf(Prefs.skipSilence) }
    Text(stringResource(R.string.look_skin), color = Color.White, fontFamily = RetroFonts.brand, fontSize = 18.sp)
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Skins.forEachIndexed { i, s ->
            Column(
                Modifier.clip(RoundedCornerShape(8.dp)).border(if (i == sel) 3.dp else 1.dp, if (i == sel) s.accent else Color(0xFF3A3842), RoundedCornerShape(8.dp))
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
                Text("${s.name} ${s.model}", color = Color.White, fontFamily = RetroFonts.brand, fontSize = 12.sp)
            }
        }
    }
    ToggleRow(stringResource(R.string.look_click), click) { click = it; Prefs.clickSound = it }
    ToggleRow(stringResource(R.string.look_silence), silence) { silence = it; Prefs.skipSilence = it }
}

@Composable
fun ToggleRow(label: String, value: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onChange(!value) }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = Color.White, fontFamily = RetroFonts.ui, fontSize = 15.sp, modifier = Modifier.weight(1f))
        Switch(value, onChange)
    }
}

@Composable
fun LabeledSlider(label: String, value: Float, sk: DeckSkin, onChange: (Float) -> Unit) {
    Column(Modifier.padding(vertical = 4.dp)) {
        Text(label, color = Color(0xFFDCD8E6), fontFamily = RetroFonts.ui, fontSize = 14.sp)
        Slider(
            value.coerceIn(0f, 1f), onChange,
            colors = SliderDefaults.colors(thumbColor = sk.accent, activeTrackColor = sk.accent, inactiveTrackColor = Color(0xFF3A3842)),
        )
    }
}

