package net.iegy.cassette.playback

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import net.iegy.cassette.core.Prefs
import org.videolan.libvlc.LibVLC
import org.videolan.libvlc.Media

object Vlc {
    @Volatile private var audioLib: LibVLC? = null

    /** Long-lived instance for background audio. */
    fun audio(ctx: Context): LibVLC = audioLib ?: synchronized(this) {
        audioLib ?: LibVLC(ctx.applicationContext, baseOptions()).also { audioLib = it }
    }

    fun baseOptions(): ArrayList<String> = arrayListOf(
        "--audio-time-stretch",
        "--audio-resampler=soxr",
        "--no-sub-autodetect-file",
        "--network-caching=1500",
        "--file-caching=600",
        "--http-reconnect",
        "--no-stats",
    )

    /** Instance for the video screen, carrying the user's subtitle style. */
    fun videoOptions(): ArrayList<String> = baseOptions().apply {
        val size = Prefs.subSize
        val rel = when {
            size <= 16 -> 20; size <= 20 -> 18; size <= 24 -> 16; size <= 30 -> 12; else -> 6
        }
        add("--freetype-rel-fontsize=$rel")
        add("--freetype-color=${Prefs.subColor and 0xFFFFFF}")
        if (Prefs.subBold) add("--freetype-bold")
        add("--freetype-outline-thickness=${if (Prefs.subOutline) 4 else 0}")
        if (Prefs.subBg) { add("--freetype-background-opacity=150"); add("--freetype-background-color=0") }
        add("--sub-margin=${Prefs.subMargin * 4}")
        add("--subsdec-encoding=${Prefs.subEncoding}")
        add("--avcodec-skiploopfilter=1")
        add("--android-display-chroma=RV32")
    }

    /** Creates a libVLC Media; content:// uris are opened through a file descriptor. */
    fun media(ctx: Context, lib: LibVLC, uri: Uri, keep: MutableList<ParcelFileDescriptor>): Media {
        return if (uri.scheme == "content") {
            val pfd = ctx.contentResolver.openFileDescriptor(uri, "r")
                ?: throw IllegalStateException("cannot open $uri")
            keep += pfd
            Media(lib, pfd.fileDescriptor)
        } else {
            Media(lib, uri)
        }.apply {
            setHWDecoderEnabled(Prefs.hwDecoding, false)
        }
    }
}
