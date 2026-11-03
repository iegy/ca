package net.iegy.cassette.desktop.engine

import java.io.File

/**
 * Where the bundled engines live. In the installed app they sit next to the jars
 * (compose "appResources": <app>/vlc and <app>/mpv); in development CASSETTE_VLC_DIR / CASSETTE_MPV_DIR.
 */
object Natives {
    private val resDir: File? get() = System.getProperty("compose.application.resources.dir")?.let(::File)

    val vlcDir: File? by lazy {
        listOfNotNull(System.getenv("CASSETTE_VLC_DIR")?.let(::File), resDir?.let { File(it, "vlc") })
            .firstOrNull { File(it, "libvlc.dll").exists() || File(it, "libvlc.so").exists() || File(it, "libvlc.so.5").exists() }
    }

    val mpvDir: File? by lazy {
        listOfNotNull(System.getenv("CASSETTE_MPV_DIR")?.let(::File), resDir?.let { File(it, "mpv") })
            .firstOrNull { d -> d.listFiles()?.any { it.name.startsWith("libmpv") || it.name.startsWith("mpv-2") } == true }
    }

    fun mpvLibName(): String {
        val d = mpvDir ?: return "mpv"
        val f = d.listFiles()!!.first { it.name.startsWith("libmpv") || it.name.startsWith("mpv-2") }
        return f.absolutePath
    }
}
