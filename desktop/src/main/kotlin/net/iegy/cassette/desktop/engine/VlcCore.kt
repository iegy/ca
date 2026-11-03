package net.iegy.cassette.desktop.engine

import net.iegy.cassette.core.Prefs
import uk.co.caprica.vlcj.factory.MediaPlayerFactory
import uk.co.caprica.vlcj.factory.discovery.NativeDiscovery

/** libVLC (Mo2) for Windows. One factory for audio, a fresh one per video session (it carries the subtitle style). */
object VlcCore {
    val available: Boolean by lazy {
        runCatching {
            Natives.vlcDir?.let { System.setProperty("jna.library.path", it.absolutePath) }
            NativeDiscovery().discover()
        }.getOrDefault(false)
    }

    // Find the bundled libVLC before any MediaPlayerFactory is made.
    init { available }

    fun baseOptions(): List<String> = listOf(
        "--audio-time-stretch", "--no-sub-autodetect-file", "--network-caching=1500", "--file-caching=600",
        "--http-reconnect", "--no-stats", "--no-video-title-show", "--no-snapshot-preview", "--quiet",
        "--avcodec-hw=${if (Prefs.hwDecoding) "any" else "none"}",
    )

    fun videoOptions(): List<String> = baseOptions() + buildList {
        val size = Prefs.subSize
        val rel = when { size <= 16 -> 20; size <= 20 -> 18; size <= 24 -> 16; size <= 30 -> 12; else -> 6 }
        add("--freetype-rel-fontsize=$rel")
        add("--freetype-color=${Prefs.subColor and 0xFFFFFF}")
        if (Prefs.subBold) add("--freetype-bold")
        add("--freetype-outline-thickness=${if (Prefs.subOutline) 4 else 0}")
        if (Prefs.subBg) { add("--freetype-background-opacity=150"); add("--freetype-background-color=0") }
        add("--sub-margin=${Prefs.subMargin * 4}")
        add("--subsdec-encoding=${Prefs.subEncoding}")
        add("--freetype-font=Segoe UI")
    }

    private var audioFactory: MediaPlayerFactory? = null
    fun audio(): MediaPlayerFactory = audioFactory ?: MediaPlayerFactory(baseOptions()).also { audioFactory = it }

    fun mrl(uri: android.net.Uri): String {
        val f = uri.toFile()
        return if (f != null) f.toURI().toASCIIString().replaceFirst("file:/", "file:///").replace("file:////", "file:///") else uri.toString()
    }
}
