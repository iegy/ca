package net.iegy.cassette.desktop

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.ApplicationScope
import androidx.compose.ui.window.Tray
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import net.iegy.cassette.MainActivity
import net.iegy.cassette.R
import net.iegy.cassette.cast.CastButton
import net.iegy.cassette.core.Prefs
import net.iegy.cassette.playback.AudioFx
import net.iegy.cassette.playback.PlayerConnection
import net.iegy.cassette.ui.audio.AudioMode
import net.iegy.cassette.ui.common.CassetteTheme
import net.iegy.cassette.ui.common.Clicker
import net.iegy.cassette.ui.common.P
import net.iegy.cassette.ui.common.RetroFonts
import net.iegy.cassette.ui.net.NetworkScreen
import net.iegy.cassette.ui.settings.SettingsScreen
import net.iegy.cassette.ui.video.VhsLibrary
import net.iegy.cassette.update.Release
import net.iegy.cassette.update.Updater
import net.iegy.cassette.update.notesFor
import net.iegy.cassette.video.VideoScreen

/**
 * The real arguments, in Unicode. The Windows launcher hands Java the command line in the system
 * code page, so an Arabic folder (D:\خاص) arrives as D:\???. Ask Windows for the original instead.
 */
private fun realArgs(args: Array<String>): Array<String> {
    if (!AppDirs.isWindows || args.isEmpty()) return args
    return runCatching {
        val line = WinCmd.k.GetCommandLineW()
        val n = com.sun.jna.ptr.IntByReference()
        val argv = com.sun.jna.platform.win32.Shell32.INSTANCE.CommandLineToArgvW(line, n) ?: return@runCatching args
        try {
            val all = argv.getPointerArray(0, n.value).map { it.getWideString(0) }
            // First entry is Cassette.exe itself; keep the same number of trailing arguments Java got.
            all.drop(1).takeLast(args.size).toTypedArray().takeIf { it.size == args.size } ?: args
        } finally { com.sun.jna.platform.win32.Kernel32.INSTANCE.LocalFree(argv) }
    }.getOrDefault(args)
}

@Suppress("FunctionName")
private interface WinCmd : com.sun.jna.Library {
    fun GetCommandLineW(): com.sun.jna.WString
    companion object { val k: WinCmd by lazy { com.sun.jna.Native.load("kernel32", WinCmd::class.java) } }
}

fun main(argv: Array<String>) {
    val args = realArgs(argv)
    System.setProperty("jna.encoding", "UTF-8")
    if (AppDirs.isWindows && System.getProperty("skiko.renderApi") == null) System.setProperty("skiko.renderApi", "DIRECT3D")
    if (SingleInstance.forward(args)) return
    // A log next to the settings, so problems on someone's PC can be read afterwards.
    runCatching {
        val f = java.io.File(AppDirs.data, "log.txt")
        if (f.length() > 2_000_000) f.delete()
        val out = java.io.PrintStream(java.io.FileOutputStream(f, true), true, "UTF-8")
        out.println("---- Cassette ${net.iegy.cassette.BuildConfig.VERSION_NAME} ${java.util.Date()} ${System.getProperty("os.name")} ${System.getProperty("os.version")} store=${net.iegy.cassette.ui.common.Platform.store}")
        System.setErr(out)
    }
    net.iegy.cassette.core.Crash.install()
    Prefs.init(App)
    net.iegy.cassette.core.Mixtapes.init(App)
    net.iegy.cassette.core.Stats.init(App)
    AudioFx.loadFromPrefs()
    Clicker.init()
    PlayerConnection.connect(App)
    MediaKeys.start()
    SystemMedia.start()
    RateApp.countLaunch()
    Runtime.getRuntime().addShutdownHook(Thread { android.content.JsonPrefs.flushAll() })
    SingleInstance.listen { files -> OpenFiles.open(files) }
    if (args.isNotEmpty()) OpenFiles.open(args.toList())
    application { CassetteApp(this) }
}

@Composable
private fun Providers(ctx: android.content.Context, content: @Composable () -> Unit) {
    val lang by Strings.lang.collectAsState()
    CompositionLocalProvider(
        LocalContext provides ctx,
        LocalLayoutDirection provides if (lang == "ar") LayoutDirection.Rtl else LayoutDirection.Ltr,
    ) { CassetteTheme(content) }
}

@Composable
private fun CassetteApp(app: ApplicationScope) {
    val act = remember { MainActivity() }
    val state = rememberWindowState(size = DpSize(1280.dp, 820.dp), position = WindowPosition(Alignment.Center))
    var visible by remember { mutableStateOf(true) }
    val front by MainWindow.bringToFront.collectAsState()
    LaunchedEffect(front) { if (front > 0) { visible = true; state.isMinimized = false } }
    val icon = painterResource("icon.png")
    val deck by PlayerConnection.state.collectAsState()

    Window(
        onCloseRequest = {
            // Music keeps playing from the tray, like a deck left running.
            if (deck.isPlaying) visible = false else { android.content.JsonPrefs.flushAll(); app.exitApplication() }
        },
        visible = visible, state = state, title = "Cassette", icon = icon,
        onKeyEvent = { mainKeys(it) },
    ) {
        LaunchedEffect(Unit) { FilePick.owner = window; MainWindow.frame = window; window.minimumSize = java.awt.Dimension(760, 560) }
        LaunchedEffect(front) { if (front > 0) { window.toFront(); window.requestFocus() } }
        Providers(act) {
            MainScreen(act)
            net.iegy.cassette.ui.vault.PinDialog()
            RatePrompt()
            ToastHost()
        }
    }

    VideoWindows.current.value?.let { v -> VideoWindow(v, icon) }
    val reels by net.iegy.cassette.video.ReelsActivity.open.collectAsState()
    if (reels) ReelsWindow(icon, act)

    if (androidx.compose.ui.window.isTraySupported) with(app) { Tray(icon = icon, tooltip = "Cassette" + if (deck.title.isNotEmpty()) " · ${deck.title}" else "", onAction = { visible = true; MainWindow.bringToFront.value++ }, menu = {
        Item(if (deck.isPlaying) "❚❚  Pause" else "▶  Play", onClick = { PlayerConnection.playPause() })
        Item("⏭  Next", onClick = { PlayerConnection.next() })
        Item("⏮  Previous", onClick = { PlayerConnection.previous() })
        Separator()
        Item("Cassette", onClick = { visible = true; MainWindow.bringToFront.value++ })
        Item("✕  Quit", onClick = { android.content.JsonPrefs.flushAll(); app.exitApplication() })
    }) }
}

/** Space, arrows, Ctrl+→ … for the deck when the main window has focus. */
private fun mainKeys(e: KeyEvent): Boolean {
    if (e.type != KeyEventType.KeyDown) return false
    return when (e.key) {
        Key.Escape -> BackStack.back()
        Key.MediaPlayPause -> { PlayerConnection.playPause(); true }
        Key.MediaNext -> { PlayerConnection.next(); true }
        Key.MediaPrevious -> { PlayerConnection.previous(); true }
        Key.DirectionRight -> if (e.isCtrlPressed) { PlayerConnection.next(); true } else false
        Key.DirectionLeft -> if (e.isCtrlPressed) { PlayerConnection.previous(); true } else false
        Key.F1 -> { MainWindow.tab.intValue = 0; true }
        Key.F2 -> { MainWindow.tab.intValue = 1; true }
        Key.F3 -> { MainWindow.tab.intValue = 2; true }
        Key.F4 -> { MainWindow.tab.intValue = 3; true }
        else -> false
    }
}

@Composable
private fun VideoWindow(v: net.iegy.cassette.video.VideoPlayerActivity, icon: androidx.compose.ui.graphics.painter.Painter) {
    val title by VideoWindows.title.collectAsState()
    val pip by VideoWindows.pip.collectAsState()
    val state = rememberWindowState(size = DpSize(1280.dp, 760.dp), position = WindowPosition(Alignment.Center))
    var awt by remember { mutableStateOf<java.awt.Window?>(null) }
    /** Bounds of the monitor the player is on, read at the moment of going full screen. */
    val screen = remember(v.fullscreen) {
        awt?.graphicsConfiguration?.bounds
            ?: java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment().defaultScreenDevice.defaultConfiguration.bounds
    }
    LaunchedEffect(pip) {
        if (pip) { v.fullscreen = false; state.placement = WindowPlacement.Floating; state.size = DpSize(480.dp, 290.dp) }
        else state.size = DpSize(1280.dp, 760.dp)
    }
    val content: @Composable androidx.compose.ui.window.FrameWindowScope.() -> Unit = {
        LaunchedEffect(Unit) { FilePick.owner = window; awt = window; window.minimumSize = java.awt.Dimension(320, 200) }
        Providers(v) {
            VideoContextMenu(v) { VideoScreen(v) }
            ToastHost()
        }
    }
    if (v.fullscreen) {
        // True full screen: a borderless window over the whole monitor, above the taskbar.
        val fs = rememberWindowState(
            placement = WindowPlacement.Floating,
            position = WindowPosition(screen.x.dp, screen.y.dp),
            size = DpSize(screen.width.dp, screen.height.dp),
        )
        Window(
            onCloseRequest = { v.finish() }, state = fs, title = title.ifEmpty { "Cassette" }, icon = icon,
            undecorated = true, alwaysOnTop = true, resizable = false, onKeyEvent = { VideoKeys.handle(v, it) }, content = content,
        )
    } else {
        Window(
            onCloseRequest = { v.finish() }, state = state, title = title.ifEmpty { "Cassette" }, icon = icon,
            alwaysOnTop = pip, onKeyEvent = { VideoKeys.handle(v, it) }, content = content,
        )
    }
}

@Composable
private fun ReelsWindow(icon: androidx.compose.ui.graphics.painter.Painter, act: MainActivity) {
    val state = rememberWindowState(size = DpSize(520.dp, 900.dp), position = WindowPosition(Alignment.Center))
    Window(onCloseRequest = { net.iegy.cassette.video.ReelsActivity.close() }, state = state, title = "Cassette ▶", icon = icon, onKeyEvent = { e ->
        if (e.type != KeyEventType.KeyDown) false else when (e.key) {
            Key.DirectionDown, Key.PageDown, Key.J -> { net.iegy.cassette.video.ReelsActivity.step.value = 1 to System.nanoTime(); true }
            Key.DirectionUp, Key.PageUp, Key.K -> { net.iegy.cassette.video.ReelsActivity.step.value = -1 to System.nanoTime(); true }
            Key.Escape -> { net.iegy.cassette.video.ReelsActivity.close(); true }
            else -> false
        }
    }) { Providers(act) { net.iegy.cassette.video.Reels() } }
}

@Composable
private fun ToastHost() {
    val msg by Toasts.message.collectAsState()
    var shown by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(msg) { val m = msg ?: return@LaunchedEffect; shown = m.second; delay(2200); shown = null }
    shown?.let { t ->
        Box(Modifier.fillMaxSize().padding(bottom = 36.dp), contentAlignment = Alignment.BottomCenter) {
            Text(t, color = Color.White, fontFamily = RetroFonts.ui, fontSize = 14.sp,
                modifier = Modifier.clip(RoundedCornerShape(18.dp)).background(Color(0xE61B1A1F)).padding(horizontal = 18.dp, vertical = 9.dp))
        }
    }
}

@Composable
private fun MainScreen(act: MainActivity) {
    val scope = rememberCoroutineScope()
    var tab by act.tabState
    var update by remember { mutableStateOf<Release?>(null) }
    LaunchedEffect(Unit) {
        act.loadLibrary()
        if (!net.iegy.cassette.ui.common.Platform.store && System.currentTimeMillis() - Prefs.lastUpdateCheck > 20 * 3600_000L) {
            Prefs.lastUpdateCheck = System.currentTimeMillis()
            update = Updater.check()
        }
    }
    var tour by remember { mutableStateOf(!Prefs.tourDone) }
    val tourReq by act.tourRequest
    if (tour || tourReq) {
        net.iegy.cassette.ui.tour.Tour { tour = false; act.tourRequest.value = false; Prefs.tourDone = true }
        return
    }
    var crash by remember { mutableStateOf(net.iegy.cassette.core.Crash.pending(act)) }
    crash?.let { report ->
        AlertDialog(
            onDismissRequest = { net.iegy.cassette.core.Crash.clear(act); crash = null },
            title = { Text(stringResource(R.string.crash_title)) },
            text = { Text(stringResource(R.string.crash_body)) },
            confirmButton = { TextButton(onClick = { net.iegy.cassette.core.Crash.send(act, report); crash = null }) { Text(stringResource(R.string.crash_send)) } },
            dismissButton = { TextButton(onClick = { net.iegy.cassette.core.Crash.clear(act); crash = null }) { Text(stringResource(R.string.later)) } },
        )
    }
    BoxWithConstraints(Modifier.fillMaxSize().background(P.bg)) {
        val wide = maxWidth >= 600.dp
        Column(Modifier.fillMaxSize()) {
            ModeBar(tab) { tab = it; Prefs.lastTab = it; Clicker.click() }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when (tab) {
                    0 -> AudioMode(wide)
                    1 -> VhsLibrary(wide)
                    2 -> net.iegy.cassette.ui.files.FilesScreen()
                    3 -> NetworkScreen()
                    else -> SettingsScreen()
                }
            }
        }
    }
    update?.let { r ->
        AlertDialog(
            onDismissRequest = { update = null },
            title = { Text(stringResource(R.string.update_available, r.version)) },
            text = { Text(r.notesFor(stringResource(R.string.notes_lang)).take(600)) },
            confirmButton = { TextButton(onClick = { update = null; scope.launch { Updater.download(act, r) {}?.let { Updater.install(act, it) } } }) { Text(stringResource(R.string.update_install)) } },
            dismissButton = { TextButton(onClick = { update = null }) { Text(stringResource(R.string.later)) } },
        )
    }
}

/** Top selector styled like a deck's function slide-switch. */
@Composable
private fun ModeBar(tab: Int, onTab: (Int) -> Unit) {
    val labels = listOf(stringResource(R.string.mode_audio), stringResource(R.string.mode_video), stringResource(R.string.mode_files), stringResource(R.string.mode_net))
    val n = labels.size
    val pos by animateFloatAsState(tab.coerceAtMost(n - 1).toFloat(), label = "switch")
    Row(Modifier.fillMaxWidth().background(P.bg2).padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("◉ CASSETTE", color = P.accent, fontFamily = RetroFonts.brand, fontSize = 18.sp, letterSpacing = 2.sp)
        val acc = P.accent
        val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
        Box(Modifier.weight(1f).padding(horizontal = 10.dp).height(34.dp).clip(RoundedCornerShape(8.dp)).background(P.chip)) {
            Canvas(Modifier.fillMaxSize()) {
                val w = size.width / n
                val x = if (rtl) size.width - w * (pos + 1) else w * pos
                if (tab < n) drawRoundRect(acc, Offset(x + 3f, 3f), Size(w - 6f, size.height - 6f), CornerRadius(14f))
            }
            Row(Modifier.fillMaxSize()) {
                labels.forEachIndexed { i, l ->
                    Box(Modifier.weight(1f).fillMaxSize().clickable { onTab(i) }, contentAlignment = Alignment.Center) {
                        Text(l, fontFamily = RetroFonts.brand, fontSize = 14.sp, letterSpacing = 1.sp, maxLines = 1, color = if (i == tab) P.onAccent else P.muted)
                    }
                }
            }
        }
        CastButton(Modifier.size(40.dp))
        IconButton(onClick = { onTab(4) }) { Icon(Icons.Default.Settings, null, tint = if (tab == 4) P.accent else P.muted) }
    }
}
