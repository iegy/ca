package net.iegy.cassette.ui.settings

import android.content.Intent
import android.net.Uri
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.os.LocaleListCompat
import kotlinx.coroutines.launch
import net.iegy.cassette.BuildConfig
import net.iegy.cassette.R
import net.iegy.cassette.core.EngineMode
import net.iegy.cassette.core.MediaRepository
import net.iegy.cassette.core.Prefs
import net.iegy.cassette.ui.common.MoRobot
import net.iegy.cassette.ui.common.RetroFonts
import net.iegy.cassette.update.Release
import net.iegy.cassette.update.Updater

private val Amber = Color(0xFFF2A93B)

@Composable
fun SettingsScreen() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var tick by remember { mutableStateOf(0) }
    fun bump() { tick++ }
    var updateState by remember { mutableStateOf<String?>(null) }
    var release by remember { mutableStateOf<Release?>(null) }
    var progress by remember { mutableFloatStateOf(-1f) }
    @Suppress("UNUSED_EXPRESSION") tick

    Column(Modifier.fillMaxSize().background(Color(0xFF131217)).verticalScroll(rememberScrollState()).padding(16.dp)) {
        Text(stringResource(R.string.settings), color = Color.White, fontFamily = RetroFonts.brand, fontSize = 28.sp, letterSpacing = 4.sp)

        Section(stringResource(R.string.set_engines))
        Choice(stringResource(R.string.set_video_engine), EngineMode.entries.map { it.name }, Prefs.videoEngine.name) { Prefs.videoEngine = EngineMode.valueOf(it); bump() }
        Choice(stringResource(R.string.set_audio_engine), EngineMode.entries.map { it.name }, Prefs.audioEngine.name) { Prefs.audioEngine = EngineMode.valueOf(it); bump() }
        Hint(stringResource(R.string.set_engine_hint))
        Toggle(stringResource(R.string.set_hw), Prefs.hwDecoding) { Prefs.hwDecoding = it; bump() }

        Section(stringResource(R.string.subtitles))
        Choice(stringResource(R.string.set_sub_enc), listOf("windows-1256", "UTF-8", "ISO-8859-6", "windows-1252", "ISO-8859-1", "windows-1251", "GB18030", "Shift_JIS"), Prefs.subEncoding) { Prefs.subEncoding = it; bump() }
        Choice(stringResource(R.string.set_sub_size), listOf("16", "18", "20", "22", "26", "30", "36"), Prefs.subSize.toString()) { Prefs.subSize = it.toInt(); bump() }
        Toggle(stringResource(R.string.set_sub_bold), Prefs.subBold) { Prefs.subBold = it; bump() }
        Toggle(stringResource(R.string.set_sub_outline), Prefs.subOutline) { Prefs.subOutline = it; bump() }
        Toggle(stringResource(R.string.sub_background), Prefs.subBg) { Prefs.subBg = it; bump() }

        Section(stringResource(R.string.set_video))
        Toggle(stringResource(R.string.set_resume), Prefs.autoResume) { Prefs.autoResume = it; bump() }
        Toggle(stringResource(R.string.set_auto_pip), Prefs.autoPip) { Prefs.autoPip = it; bump() }
        Toggle(stringResource(R.string.bg_play), Prefs.bgPlay) { Prefs.bgPlay = it; bump() }
        Choice(stringResource(R.string.set_seek_step), listOf("5", "10", "15", "30"), Prefs.seekStep.toString()) { Prefs.seekStep = it.toInt(); bump() }
        Toggle(stringResource(R.string.crt_filter), Prefs.crtFilter) { Prefs.crtFilter = it; bump() }
        Toggle(stringResource(R.string.vcr_osd), Prefs.vcrOsd) { Prefs.vcrOsd = it; bump() }

        Section(stringResource(R.string.set_audio))
        Toggle(stringResource(R.string.look_silence), Prefs.skipSilence) { Prefs.skipSilence = it; bump() }
        Toggle(stringResource(R.string.look_click), Prefs.clickSound) { Prefs.clickSound = it; bump() }

        Section(stringResource(R.string.set_language))
        val current = AppCompatDelegate.getApplicationLocales().toLanguageTags().ifEmpty { "system" }
        Choice(stringResource(R.string.set_language), listOf("system", "ar", "en"), current, labels = listOf(stringResource(R.string.lang_system), "العربية", "English")) {
            AppCompatDelegate.setApplicationLocales(if (it == "system") LocaleListCompat.getEmptyLocaleList() else LocaleListCompat.forLanguageTags(it))
        }

        Section(stringResource(R.string.set_library))
        Btn(stringResource(R.string.set_rescan)) { scope.launch { MediaRepository.refresh(ctx) } }

        Section(stringResource(R.string.set_updates))
        Text("v${BuildConfig.VERSION_NAME}", color = Color.White, fontFamily = RetroFonts.vcr, fontSize = 22.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Btn(stringResource(R.string.set_check_update)) {
                updateState = "…"
                scope.launch {
                    val r = Updater.check()
                    release = r
                    updateState = if (r == null) ctx.getString(R.string.up_to_date) else ctx.getString(R.string.update_available, r.version)
                }
            }
            release?.let { r ->
                Btn(stringResource(R.string.update_install)) {
                    scope.launch {
                        progress = 0f
                        val f = Updater.download(ctx, r) { progress = it }
                        progress = -1f
                        if (f != null) Updater.install(ctx, f) else updateState = "✕"
                    }
                }
            }
        }
        updateState?.let { Text(it, color = Color(0xFFCFCBD8), fontFamily = RetroFonts.ui, fontSize = 14.sp) }
        if (progress >= 0f) LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp), color = Amber)

        Section(stringResource(R.string.about))
        Row(verticalAlignment = Alignment.CenterVertically) {
            MoRobot(Modifier.size(110.dp))
            Column(Modifier.padding(start = 12.dp)) {
                Text("CASSETTE", color = Color.White, fontFamily = RetroFonts.brand, fontSize = 26.sp, letterSpacing = 4.sp)
                Text(stringResource(R.string.about_by), color = Color(0xFFCFCBD8), fontFamily = RetroFonts.ui, fontSize = 13.sp)
                Text("iegy.net", color = Amber, fontFamily = RetroFonts.vcr, fontSize = 20.sp,
                    modifier = Modifier.clickable { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://iegy.net")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) })
                Text("info@iegy.net", color = Amber, fontFamily = RetroFonts.vcr, fontSize = 18.sp,
                    modifier = Modifier.clickable { ctx.startActivity(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:info@iegy.net")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) })
            }
        }
        Hint(stringResource(R.string.about_engines))
        Spacer(Modifier.height(40.dp))
    }
}

@Composable
private fun Section(t: String) = Text(t, color = Amber, fontFamily = RetroFonts.brand, fontSize = 18.sp, letterSpacing = 2.sp, modifier = Modifier.padding(top = 18.dp, bottom = 4.dp))

@Composable
private fun Hint(t: String) = Text(t, color = Color(0xFF8B8796), fontFamily = RetroFonts.ui, fontSize = 12.sp)

@Composable
private fun Toggle(label: String, value: Boolean, onChange: (Boolean) -> Unit) {
    var v by remember(value) { mutableStateOf(value) }
    Row(Modifier.fillMaxWidth().clickable { v = !v; onChange(v) }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = Color.White, fontFamily = RetroFonts.ui, fontSize = 15.sp, modifier = Modifier.weight(1f))
        Switch(v, { v = it; onChange(it) })
    }
}

@Composable
private fun Choice(label: String, options: List<String>, value: String, labels: List<String> = options, onPick: (String) -> Unit) {
    var sel by remember(value) { mutableStateOf(value) }
    Column(Modifier.padding(vertical = 4.dp)) {
        Text(label, color = Color.White, fontFamily = RetroFonts.ui, fontSize = 15.sp)
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            options.forEachIndexed { i, o ->
                val on = o.equals(sel, true)
                Text(
                    labels[i], fontFamily = RetroFonts.brand, fontSize = 14.sp,
                    color = if (on) Color(0xFF1B1A1F) else Color(0xFFCFCBD8),
                    modifier = Modifier.clip(RoundedCornerShape(5.dp)).background(if (on) Amber else Color(0xFF2B2A31))
                        .clickable { sel = o; onPick(o) }.padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun Btn(t: String, onClick: () -> Unit) {
    Text(
        t, color = Color(0xFF1B1A1F), fontFamily = RetroFonts.brand, fontSize = 16.sp,
        modifier = Modifier.padding(vertical = 4.dp).clip(RoundedCornerShape(6.dp)).background(Amber).clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 6.dp),
    )
}
