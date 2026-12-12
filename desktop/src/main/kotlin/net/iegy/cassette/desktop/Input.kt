package net.iegy.cassette.desktop

import android.net.Uri
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import net.iegy.cassette.core.Formats
import net.iegy.cassette.core.Playable
import net.iegy.cassette.core.Prefs
import net.iegy.cassette.playback.PlayerConnection
import net.iegy.cassette.video.VideoItem
import net.iegy.cassette.video.VideoPlayerActivity
import net.iegy.cassette.video.VideoQueue
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.SecureRandom

/** VLC / MPC-HC style keyboard control of the video window. */
object VideoKeys {
    fun handle(v: VideoPlayerActivity, e: KeyEvent): Boolean {
        if (e.type != KeyEventType.KeyDown) return false
        val step = Prefs.seekStep * 1000L
        when (e.key) {
            Key.Spacebar, Key.MediaPlayPause, Key.K -> v.togglePlay()
            Key.DirectionRight -> v.seekBy(if (e.isCtrlPressed) 60_000 else if (e.isShiftPressed) 3_000 else step)
            Key.DirectionLeft -> v.seekBy(if (e.isCtrlPressed) -60_000 else if (e.isShiftPressed) -3_000 else -step)
            Key.DirectionUp -> { v.setVolume((v.volume() + 0.05f).coerceAtMost(1f)); v.osdMessage = "🔊 ${(v.volume() * 100).toInt()}%" }
            Key.DirectionDown -> { v.setVolume((v.volume() - 0.05f).coerceAtLeast(0f)); v.osdMessage = "🔊 ${(v.volume() * 100).toInt()}%" }
            Key.F, Key.F11, Key.Enter -> v.fullscreen = !v.fullscreen
            Key.Escape -> if (v.fullscreen) v.fullscreen = false else if (!BackStack.back()) v.finish()
            Key.M -> v.toggleMute()
            Key.N, Key.PageDown, Key.MediaNext -> v.next()
            Key.P, Key.PageUp, Key.MediaPrevious -> v.previous()
            Key.S -> if (e.isCtrlPressed) v.screenshot() else return false
            Key.LeftBracket, Key.Minus -> v.setSpeedValue(((v.speed - 0.1f) * 20).let { kotlin.math.round(it) / 20f }.coerceAtLeast(0.25f)).also { v.osdMessage = "×${v.speed}" }
            Key.RightBracket, Key.Equals -> v.setSpeedValue(((v.speed + 0.1f) * 20).let { kotlin.math.round(it) / 20f }.coerceAtMost(4f)).also { v.osdMessage = "×${v.speed}" }
            Key.Backspace -> { v.setSpeedValue(1f); v.osdMessage = "×1" }
            Key.A -> { val t = v.engine?.audioTracks().orEmpty(); if (t.size > 1) { val i = (t.indexOfFirst { it.selected } + 1) % t.size; v.engine?.selectAudio(t[i].id); v.osdMessage = "♫ " + t[i].label } }
            Key.V -> { val t = v.engine?.subtitleTracks().orEmpty(); if (t.isNotEmpty()) { val i = (t.indexOfFirst { it.selected } + 1) % t.size; v.engine?.selectSubtitle(t[i].id); v.osdMessage = "CC " + t[i].label } }
            Key.G -> v.setSubtitleDelay(v.subDelay - 100).also { v.osdMessage = "CC ${v.subDelay}ms" }
            Key.H -> v.setSubtitleDelay(v.subDelay + 100).also { v.osdMessage = "CC ${v.subDelay}ms" }
            Key.B -> v.addBookmark()
            Key.L -> v.abRepeat()
            Key.R -> v.rotate()
            Key.Z -> v.cycleScale()
            Key.E -> v.switchEngine()
            Key.Home -> v.seekTo(0)
            Key.One, Key.Two, Key.Three, Key.Four, Key.Five, Key.Six, Key.Seven, Key.Eight, Key.Nine -> {
                val n = listOf(Key.One, Key.Two, Key.Three, Key.Four, Key.Five, Key.Six, Key.Seven, Key.Eight, Key.Nine).indexOf(e.key) + 1
                v.seekTo(v.duration * n / 10)
            }
            Key.Zero -> v.seekTo(0)
            else -> return false
        }
        return true
    }
}

/** Opens files given on the command line / from Explorer ("Open with Cassette", drag onto the icon). */
object OpenFiles {
    fun open(paths: List<String>) {
        val files = paths.filterNot { it.startsWith("--") }.map { p ->
            if (Regex("^[a-z]+://", RegexOption.IGNORE_CASE).containsMatchIn(p)) Uri.parse(p) else Uri.fromFile(File(p))
        }
        if (files.isEmpty()) return
        val first = files.first().toString()
        val audio = Formats.isAudio(first) && !Formats.isVideo(first)
        javax.swing.SwingUtilities.invokeLater {
            if (audio) {
                PlayerConnection.play(App, files.filter { Formats.isAudio(it.toString()) }.map { Playable(it, it.lastPathSegment?.substringBeforeLast('.') ?: "") })
                MainWindow.bringToFront.value++
            } else {
                VideoQueue.open(App, files.map { VideoItem(it, it.lastPathSegment?.substringBeforeLast('.') ?: it.toString(), it.toFile()?.path) }, 0)
            }
        }
    }
}

/** One Cassette at a time: a second launch hands its files to the running one over localhost. */
object SingleInstance {
    private val portFile get() = File(AppDirs.data, "instance.port")

    fun forward(args: Array<String>): Boolean = runCatching {
        val (port, token) = portFile.readText().trim().split(':').let { it[0].toInt() to it[1] }
        Socket(InetAddress.getLoopbackAddress(), port).use { s ->
            s.soTimeout = 2000
            val w = s.getOutputStream().bufferedWriter(Charsets.UTF_8)
            w.write(token + "\n"); args.forEach { w.write(it.replace("\n", "") + "\n") }; w.write("\n"); w.flush()
            s.getInputStream().read() // ack
        }
        true
    }.getOrDefault(false)

    fun listen(onFiles: (List<String>) -> Unit) {
        val ss = runCatching { ServerSocket(0, 4, InetAddress.getLoopbackAddress()) }.getOrNull() ?: return
        val token = ByteArray(16).also(SecureRandom()::nextBytes).joinToString("") { "%02x".format(it) }
        runCatching { portFile.writeText("${ss.localPort}:$token") }
        Thread({
            while (true) {
                val s = runCatching { ss.accept() }.getOrNull() ?: break
                runCatching {
                    s.soTimeout = 3000
                    val r = s.getInputStream().bufferedReader(Charsets.UTF_8)
                    if (r.readLine() != token) return@runCatching
                    val lines = generateSequence { r.readLine()?.takeIf { it.isNotEmpty() } }.take(500).toList()
                    s.getOutputStream().write(1)
                    MainWindow.bringToFront.value++
                    onFiles(lines)
                }
                runCatching { s.close() }
            }
        }, "single-instance").apply { isDaemon = true }.start()
    }
}

/**
 * Keyboard media keys work even when Cassette is in the background — but only while Cassette has
 * something to play, so they go back to the browser / other players the rest of the time.
 */
object MediaKeys {
    fun start() {
        if (!AppDirs.isWindows) return
        Thread({
            runCatching {
                val u = com.sun.jna.platform.win32.User32.INSTANCE
                val keys = mapOf(1 to 0xB3, 2 to 0xB0, 3 to 0xB1, 4 to 0xB2) // play/pause, next, previous, stop
                val msg = com.sun.jna.platform.win32.WinUser.MSG()
                var registered = false
                while (true) {
                    val want = !SystemMedia.active && (PlayerConnection.state.value.hasTape || VideoWindows.current.value != null)
                    if (want != registered) {
                        if (want) keys.forEach { (id, vk) -> u.RegisterHotKey(null, id, 0x4000 /* MOD_NOREPEAT */, vk) }
                        else keys.keys.forEach { u.UnregisterHotKey(null, it) }
                        registered = want
                    }
                    while (u.PeekMessage(msg, null, 0, 0, 1 /* PM_REMOVE */)) {
                        if (msg.message == 0x0312 /* WM_HOTKEY */) {
                            val id = msg.wParam.toInt()
                            javax.swing.SwingUtilities.invokeLater {
                                val v = VideoWindows.current.value
                                when (id) {
                                    1 -> v?.togglePlay() ?: PlayerConnection.playPause()
                                    2 -> v?.next() ?: PlayerConnection.next()
                                    3 -> v?.previous() ?: PlayerConnection.previous()
                                    4 -> v?.engine?.pause() ?: PlayerConnection.pause()
                                }
                            }
                        }
                    }
                    Thread.sleep(60)
                }
            }
        }, "media-keys").apply { isDaemon = true }.start()
    }
}
