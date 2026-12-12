package net.iegy.cassette.desktop

import net.iegy.cassette.playback.PlayerConnection
import net.iegy.cassette.video.VideoQueue
import java.io.File
import java.io.OutputStreamWriter
import java.io.Writer
import javax.swing.SwingUtilities

/**
 * Windows' own media controls: the media card next to the volume / Quick Settings, the lock screen,
 * keyboard media keys and Bluetooth headset buttons. They are driven by a tiny helper, CassetteMedia.exe
 * (desktop/native), that Cassette starts and talks to over stdin / stdout. The same helper shows the
 * Microsoft Store's own rating dialog. Without the helper (or on old Windows) the keyboard keys fall back to
 * [MediaKeys].
 */
object SystemMedia {
    /** True once the helper has connected to Windows' media controls. */
    @Volatile var active = false; private set

    @Volatile private var out: Writer? = null
    @Volatile private var rateCallback: ((String) -> Unit)? = null
    private var restarts = 0

    private val exe: File? by lazy {
        System.getProperty("compose.application.resources.dir")?.let { File(it, "media/CassetteMedia.exe") }?.takeIf { it.exists() }
            ?: System.getenv("CASSETTE_MEDIA_EXE")?.let(::File)?.takeIf { it.exists() }
    }

    val available: Boolean get() = out != null

    fun start() {
        if (!AppDirs.isWindows || exe == null) return
        Thread({ runHelper() }, "system-media").apply { isDaemon = true }.start()
        Thread({ watch() }, "system-media-sync").apply { isDaemon = true }.start()
    }

    private fun runHelper() {
        while (restarts < 3) {
            runCatching {
                val p = ProcessBuilder(exe!!.absolutePath).redirectErrorStream(true).start()
                out = OutputStreamWriter(p.outputStream, Charsets.UTF_8)
                last = arrayOfNulls(3)
                p.inputStream.bufferedReader(Charsets.UTF_8).forEachLine { line -> handle(line.trim()) }
                p.waitFor()
            }.onFailure { System.err.println("CassetteMedia: ${it.message}") }
            active = false; out = null
            rateCallback?.invoke("error"); rateCallback = null
            restarts++
            Thread.sleep(2000)
        }
    }

    private fun handle(line: String) {
        when {
            line == "ready" -> { active = true; System.err.println("CassetteMedia: ready") }
            line == "nosmtc" -> System.err.println("CassetteMedia: no media controls")
            line.startsWith("rated") -> { val r = line.substringAfter('\t', "error"); rateCallback?.invoke(r); rateCallback = null }
            else -> SwingUtilities.invokeLater {
                val v = VideoWindows.current.value
                val playing = v?.isPlaying ?: PlayerConnection.currentIsPlaying()
                when (line) {
                    "play" -> if (!playing) { v?.togglePlay() ?: PlayerConnection.playPause() }
                    "pause" -> if (playing) { v?.togglePlay() ?: PlayerConnection.playPause() }
                    "stop" -> v?.engine?.pause() ?: PlayerConnection.pause()
                    "next" -> v?.next() ?: PlayerConnection.next()
                    "previous" -> v?.previous() ?: PlayerConnection.previous()
                }
            }
        }
    }

    private fun clean(s: String) = s.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ')

    @Synchronized private fun send(vararg fields: String) {
        val w = out ?: return
        runCatching { w.write(fields.joinToString("\t") { clean(it) } + "\n"); w.flush() }
    }

    @Volatile private var last: Array<String?> = arrayOfNulls(3)

    /** Keeps Windows' card in step with what is playing (the deck, or the video window on top of it). */
    private fun watch() {
        while (true) {
            runCatching {
                if (out != null) {
                    val v = VideoWindows.current.value
                    val st = PlayerConnection.state.value
                    val lines: Array<Array<String>?> = if (v != null && v.title.isNotBlank()) {
                        val i = VideoQueue.index; val n = VideoQueue.items.size
                        arrayOf<Array<String>?>(
                            arrayOf("meta", v.title, "", "", "video", ""),
                            arrayOf("state", if (v.isPlaying) "playing" else "paused"),
                            arrayOf("caps", if (i > 0) "1" else "0", if (i + 1 < n) "1" else "0"),
                        )
                    } else if (st.hasTape && st.title.isNotBlank()) {
                        val art = st.artUri?.toFile()?.takeIf { it.isFile }?.absolutePath.orEmpty()
                        arrayOf<Array<String>?>(
                            arrayOf("meta", st.title, st.artist, st.album, "music", art),
                            arrayOf("state", if (st.isPlaying) "playing" else "paused"),
                            arrayOf("caps", "1", if (st.index + 1 < st.queue.size || st.repeat != 0) "1" else "0"),
                        )
                    } else arrayOf<Array<String>?>(null, arrayOf("state", "closed"), null)
                    val keys = lines.map { it?.joinToString("\t") }
                    // A new title resends everything, since "closed" clears the card.
                    val fresh = keys[0] != null && keys[0] != last[0]
                    for (k in 0..2) {
                        val l = lines[k] ?: continue
                        if (fresh || keys[k] != last[k]) send(*l)
                    }
                    last = keys.toTypedArray()
                }
            }
            Thread.sleep(400)
        }
    }

    /**
     * Shows the Store's own «rate this app» dialog over [hwnd]. Calls [onResult] with "ok", "cancel" or "error"
     * (no helper, no Store identity…); on "error" the caller opens the Store page instead.
     */
    fun requestRating(hwnd: Long, onResult: (String) -> Unit) {
        if (out == null) { onResult("error"); return }
        rateCallback = onResult
        send("rate", hwnd.toString())
    }
}
