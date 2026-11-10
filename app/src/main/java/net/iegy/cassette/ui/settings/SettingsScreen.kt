package net.iegy.cassette.ui.settings

import android.content.Intent
import android.net.Uri
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import net.iegy.cassette.ui.common.DarkPalette
import net.iegy.cassette.ui.common.LightPalette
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
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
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
import net.iegy.cassette.ui.common.P
import net.iegy.cassette.ui.common.RetroFonts
import net.iegy.cassette.update.Release
import net.iegy.cassette.update.Updater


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

    Column(Modifier.fillMaxSize().background(P.bg).verticalScroll(rememberScrollState()).padding(16.dp)) {
        Text(stringResource(R.string.settings), color = P.text, fontFamily = RetroFonts.brand, fontSize = 28.sp, letterSpacing = 4.sp)

        Section(stringResource(R.string.set_look))
        ThemePicker()
        Choice(stringResource(R.string.set_rack_style), listOf("0", "1"), Prefs.rackStyle.toString(),
            labels = listOf(stringResource(R.string.rack_classic), stringResource(R.string.rack_colorful))) { Prefs.rackStyle = it.toInt() }

        Section(stringResource(R.string.set_engines))
        val engineLabels = listOf(stringResource(R.string.engine_auto), "Mo1", "Mo2")
        Choice(stringResource(R.string.set_video_engine), EngineMode.entries.map { it.name }, Prefs.videoEngine.name, labels = engineLabels) { Prefs.videoEngine = EngineMode.valueOf(it); bump() }
        Choice(stringResource(R.string.set_audio_engine), EngineMode.entries.map { it.name }, Prefs.audioEngine.name, labels = engineLabels) { Prefs.audioEngine = EngineMode.valueOf(it); bump() }
        Hint(stringResource(R.string.set_engine_hint))
        Toggle(stringResource(R.string.set_hw), Prefs.hwDecoding) { Prefs.hwDecoding = it; bump() }

        Section(stringResource(R.string.subtitles))
        Choice(stringResource(R.string.set_sub_enc), listOf("windows-1256", "UTF-8", "ISO-8859-6", "windows-1252", "ISO-8859-1", "windows-1251", "GB18030", "Shift_JIS"), Prefs.subEncoding) { Prefs.subEncoding = it; bump() }
        Choice(stringResource(R.string.set_sub_size), listOf("16", "18", "20", "22", "26", "30", "36"), Prefs.subSize.toString()) { Prefs.subSize = it.toInt(); bump() }
        Toggle(stringResource(R.string.set_sub_bold), Prefs.subBold) { Prefs.subBold = it; bump() }
        Toggle(stringResource(R.string.set_sub_outline), Prefs.subOutline) { Prefs.subOutline = it; bump() }
        Toggle(stringResource(R.string.sub_background), Prefs.subBg) { Prefs.subBg = it; bump() }

        Section(stringResource(R.string.set_os))
        Hint(stringResource(R.string.set_os_hint))
        var langs by remember { mutableStateOf(Prefs.subLangs) }
        Text(stringResource(R.string.set_os_langs), color = P.text, fontFamily = RetroFonts.ui, fontSize = 15.sp)
        OutlinedTextField(langs, { langs = it.lowercase().filter { c -> c.isLetter() || c == ',' || c == '-' }; Prefs.subLangs = langs }, singleLine = true)
        if (Prefs.osToken.isNotBlank()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.os_logged, Prefs.osUser), color = P.vcr, fontFamily = RetroFonts.ui, fontSize = 14.sp, modifier = Modifier.weight(1f))
                Btn(stringResource(R.string.os_logout)) { net.iegy.cassette.core.OpenSubs.logout(); bump() }
            }
        } else {
            var user by remember { mutableStateOf("") }
            var pass by remember { mutableStateOf("") }
            var err by remember { mutableStateOf<String?>(null) }
            OutlinedTextField(user, { user = it }, singleLine = true, label = { Text(stringResource(R.string.username)) })
            OutlinedTextField(pass, { pass = it }, singleLine = true, label = { Text(stringResource(R.string.password)) },
                visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation())
            Btn(stringResource(R.string.os_login)) {
                scope.launch {
                    net.iegy.cassette.core.OpenSubs.login(user.trim(), pass).onSuccess { err = null; pass = ""; bump() }.onFailure { err = it.message }
                }
            }
            err?.let { Text(it, color = Color(0xFFE5482F), fontSize = 13.sp) }
        }

        Section(stringResource(R.string.set_video))
        Toggle(stringResource(R.string.set_resume), Prefs.autoResume) { Prefs.autoResume = it; bump() }
        Toggle(stringResource(R.string.set_auto_pip), Prefs.autoPip) { Prefs.autoPip = it; bump() }
        Toggle(stringResource(R.string.bg_play), Prefs.bgPlay) { Prefs.bgPlay = it; bump() }
        Choice(stringResource(R.string.set_seek_step), listOf("5", "10", "15", "30"), Prefs.seekStep.toString()) { Prefs.seekStep = it.toInt(); bump() }
        Toggle(stringResource(R.string.crt_filter), Prefs.crtFilter) { Prefs.crtFilter = it; bump() }
        Toggle(stringResource(R.string.vcr_osd), Prefs.vcrOsd) { Prefs.vcrOsd = it; bump() }

        Section(stringResource(R.string.set_audio))
        Toggle(stringResource(R.string.bt_resume), Prefs.btResume) { Prefs.btResume = it; bump() }
        Toggle(stringResource(R.string.look_silence), Prefs.skipSilence) { Prefs.skipSilence = it; bump() }
        Toggle(stringResource(R.string.look_click), Prefs.clickSound) { Prefs.clickSound = it; bump() }
        Choice(stringResource(R.string.vol_style), listOf("0", "1", "2"), Prefs.volumeStyle.toString(),
            labels = listOf(stringResource(R.string.vol_slider), stringResource(R.string.vol_knob), stringResource(R.string.vol_wheel))) { Prefs.volumeStyle = it.toInt(); bump() }
        Toggle(stringResource(R.string.vol_sound), Prefs.volumeSound) { Prefs.volumeSound = it; bump() }

        Section(stringResource(R.string.set_language))
        val current = AppCompatDelegate.getApplicationLocales().toLanguageTags().ifEmpty { "system" }
        Choice(stringResource(R.string.set_language), listOf("system", "ar", "en"), current, labels = listOf(stringResource(R.string.lang_system), "العربية", "English")) {
            AppCompatDelegate.setApplicationLocales(if (it == "system") LocaleListCompat.getEmptyLocaleList() else LocaleListCompat.forLanguageTags(it))
        }

        Section(stringResource(R.string.set_library))
        val ex = Prefs.excludedFolders
        Hint(stringResource(R.string.excluded_hint))
        ex.forEach { p ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(p, color = P.muted, fontSize = 12.sp, maxLines = 1, modifier = Modifier.weight(1f))
                Text("✕", color = P.accent, fontSize = 18.sp, modifier = Modifier.clickable { Prefs.excludedFolders = ex - p; bump() }.padding(8.dp))
            }
        }
        val scanning by MediaRepository.loading.collectAsState()
        var scanResult by remember { mutableStateOf<String?>(null) }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Btn(if (scanning) stringResource(R.string.scanning) else stringResource(R.string.set_rescan)) {
                if (scanning) return@Btn
                scanResult = null
                scope.launch {
                    val perm = (ctx as? net.iegy.cassette.MainActivity)?.hasMediaPermission() ?: true
                    MediaRepository.refresh(ctx)
                    scanResult = if (!perm) ctx.getString(R.string.scan_no_permission)
                    else ctx.getString(R.string.scan_done, MediaRepository.tracks.value.size, MediaRepository.videos.value.size)
                }
            }
            if (scanning) CircularProgressIndicator(Modifier.padding(start = 12.dp).size(22.dp), color = P.accent, strokeWidth = 3.dp)
        }
        scanResult?.let { Text(it, color = P.vcr, fontFamily = RetroFonts.ui, fontSize = 14.sp) }

        Section(stringResource(R.string.backup))
        Hint(stringResource(R.string.backup_hint))
        var bmsg by remember { mutableStateOf<String?>(null) }
        val exporter = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/json")) { uri ->
            uri ?: return@rememberLauncherForActivityResult
            scope.launch { net.iegy.cassette.core.Backup.export(ctx, uri).onSuccess { bmsg = ctx.getString(R.string.backup_saved) }.onFailure { bmsg = it.message } }
        }
        val importer = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenDocument()) { uri ->
            uri ?: return@rememberLauncherForActivityResult
            scope.launch { net.iegy.cassette.core.Backup.import(ctx, uri).onSuccess { bmsg = ctx.getString(R.string.backup_restored); bump() }.onFailure { bmsg = it.message } }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Btn(stringResource(R.string.backup_export)) {
                exporter.launch("cassette-backup-" + java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.US).format(java.util.Date()) + ".json")
            }
            Btn(stringResource(R.string.backup_import)) { importer.launch(arrayOf("application/json", "application/octet-stream", "text/plain", "*/*")) }
        }
        bmsg?.let { Text(it, color = P.vcr, fontFamily = RetroFonts.ui, fontSize = 14.sp) }

        Section(stringResource(R.string.tour_title))
        Btn(stringResource(R.string.tour_replay)) { (ctx as? net.iegy.cassette.MainActivity)?.tourRequest?.value = true }

        Section(stringResource(R.string.set_updates))
        Text("v${BuildConfig.VERSION_NAME}", color = P.text, fontFamily = RetroFonts.vcr, fontSize = 22.sp)
        if (net.iegy.cassette.ui.common.Platform.store) Text(stringResource(R.string.store_updates), color = P.muted, fontFamily = RetroFonts.ui, fontSize = 14.sp)
        else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
        updateState?.let { Text(it, color = P.muted, fontFamily = RetroFonts.ui, fontSize = 14.sp) }
        if (progress >= 0f) LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp), color = P.accent)

        Section(stringResource(R.string.about))
        Row(verticalAlignment = Alignment.CenterVertically) {
            MoRobot(Modifier.size(110.dp))
            Column(Modifier.padding(start = 12.dp)) {
                Text("CASSETTE", color = P.text, fontFamily = RetroFonts.brand, fontSize = 26.sp, letterSpacing = 4.sp)
                Text(stringResource(R.string.about_by), color = P.muted, fontFamily = RetroFonts.ui, fontSize = 13.sp)
                Text("iegy.net", color = P.accent, fontFamily = RetroFonts.vcr, fontSize = 20.sp,
                    modifier = Modifier.clickable { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://iegy.net")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) })
                Text("info@iegy.net", color = P.accent, fontFamily = RetroFonts.vcr, fontSize = 18.sp,
                    modifier = Modifier.clickable { ctx.startActivity(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:info@iegy.net")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) })
            }
        }
        net.iegy.cassette.ui.common.OtherPlatformCard()
        Spacer(Modifier.height(40.dp))
    }
}

@Composable
private fun Section(t: String) = Text(t, color = P.accent, fontFamily = RetroFonts.brand, fontSize = 18.sp, letterSpacing = 2.sp, modifier = Modifier.padding(top = 18.dp, bottom = 4.dp))

@Composable
private fun Hint(t: String) = Text(t, color = P.faint, fontFamily = RetroFonts.ui, fontSize = 12.sp)

@Composable
private fun Toggle(label: String, value: Boolean, onChange: (Boolean) -> Unit) {
    var v by remember(value) { mutableStateOf(value) }
    Row(Modifier.fillMaxWidth().clickable { v = !v; onChange(v) }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = P.text, fontFamily = RetroFonts.ui, fontSize = 15.sp, modifier = Modifier.weight(1f))
        Switch(v, { v = it; onChange(it) })
    }
}

@Composable
private fun Choice(label: String, options: List<String>, value: String, labels: List<String> = options, onPick: (String) -> Unit) {
    var sel by remember(value) { mutableStateOf(value) }
    Column(Modifier.padding(vertical = 4.dp)) {
        Text(label, color = P.text, fontFamily = RetroFonts.ui, fontSize = 15.sp)
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            options.forEachIndexed { i, o ->
                val on = o.equals(sel, true)
                Text(
                    labels[i], fontFamily = RetroFonts.brand, fontSize = 14.sp,
                    color = if (on) P.bg else P.muted,
                    modifier = Modifier.clip(RoundedCornerShape(5.dp)).background(if (on) P.accent else P.chip)
                        .clickable { sel = o; onPick(o) }.padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun Btn(t: String, onClick: () -> Unit) {
    Text(
        t, color = P.bg, fontFamily = RetroFonts.brand, fontSize = 16.sp,
        modifier = Modifier.padding(vertical = 4.dp).clip(RoundedCornerShape(6.dp)).background(P.accent).clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 6.dp),
    )
}

@Composable
private fun ThemePicker() {
    val names = listOf(
        R.string.theme_system, R.string.theme_dark, R.string.theme_light, R.string.theme_amoled, R.string.theme_vhs,
        R.string.theme_amber, R.string.theme_sepia, R.string.theme_ocean, R.string.theme_rose, R.string.theme_forest, R.string.theme_studio,
    ).map { stringResource(it) }
    val systemDark = androidx.compose.foundation.isSystemInDarkTheme()
    var sel by remember { mutableStateOf(Prefs.theme) }
    Column(Modifier.padding(vertical = 4.dp)) {
        Text(stringResource(R.string.set_theme), color = P.text, fontFamily = RetroFonts.ui, fontSize = 15.sp)
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            names.forEachIndexed { i, n ->
                val sw = net.iegy.cassette.ui.common.themeSwatch(i, systemDark)
                val on = i == sel
                Column(
                    Modifier.width(64.dp).clip(RoundedCornerShape(8.dp)).clickable { sel = i; Prefs.theme = i }.padding(vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        Modifier.size(46.dp).clip(androidx.compose.foundation.shape.CircleShape).background(sw.bg)
                            .border(if (on) 3.dp else 1.dp, if (on) P.accent else P.line, androidx.compose.foundation.shape.CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(Modifier.size(18.dp).clip(androidx.compose.foundation.shape.CircleShape).background(sw.accent))
                        if (i == 0) Box(Modifier.size(46.dp).padding(start = 23.dp).background((if (systemDark) LightPalette else DarkPalette).bg.copy(alpha = 0.55f)))
                    }
                    Text(n, color = if (on) P.accent else P.muted, fontFamily = RetroFonts.ui, fontSize = 11.sp, maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.padding(top = 3.dp))
                }
            }
        }
    }
}
