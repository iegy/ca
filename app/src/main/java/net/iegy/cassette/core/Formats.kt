package net.iegy.cassette.core

import android.net.Uri
import java.util.Locale

object Formats {
    /** Containers that the ExoPlayer path handles well (with FFmpeg audio decoders). */
    private val exoVideo = setOf("mp4", "m4v", "mov", "3gp", "3g2", "webm", "m3u8", "mpd", "ts", "m2ts", "mts", "flv")
    private val exoAudio = setOf(
        "mp3", "m4a", "m4b", "aac", "adts", "flac", "ogg", "oga", "opus", "wav", "amr", "awb",
        "mka", "ac3", "eac3", "ec3", "dts", "mp2", "mpa", "3ga", "weba"
    )
    val audioExt = exoAudio + setOf(
        "ape", "wma", "wv", "mpc", "tta", "aiff", "aif", "aifc", "dsf", "dff", "alac", "caf", "au", "snd",
        "mid", "midi", "mod", "xm", "it", "s3m", "spx", "ra", "ram", "voc", "shn", "ofr", "tak", "mlp", "thd", "truehd"
    )
    val videoExt = exoVideo + setOf(
        "mkv", "avi", "wmv", "asf", "mpg", "mpeg", "mpe", "m1v", "m2v", "vob", "divx", "xvid", "rm", "rmvb",
        "ogv", "ogm", "f4v", "dv", "mxf", "nut", "nsv", "y4m", "h264", "h265", "hevc", "264", "265", "tp", "trp", "evo", "iso"
    )
    val subtitleExt = setOf("srt", "ass", "ssa", "vtt", "sub", "idx", "smi", "sami", "ttml", "dfxp", "txt", "mpl", "usf", "jss", "lrc")

    fun ext(s: String?): String {
        if (s == null) return ""
        val clean = s.substringBefore('?').substringBefore('#')
        val name = clean.substringAfterLast('/')
        return if ('.' in name) name.substringAfterLast('.').lowercase(Locale.ROOT) else ""
    }

    fun isVideo(nameOrUri: String?, mime: String? = null): Boolean {
        if (mime != null) {
            if (mime.startsWith("video/")) return true
            if (mime.startsWith("audio/")) return false
        }
        val e = ext(nameOrUri)
        return e in videoExt
    }

    fun isAudio(nameOrUri: String?, mime: String? = null): Boolean {
        if (mime != null && mime.startsWith("audio/")) return true
        return ext(nameOrUri) in audioExt
    }

    /** Decide which engine should open this media first. */
    fun preferVlc(uri: Uri, displayName: String?, video: Boolean): Boolean {
        val mode = if (video) Prefs.videoEngine else Prefs.audioEngine
        if (mode == EngineMode.VLC) return true
        if (mode == EngineMode.EXO) return false
        val scheme = uri.scheme?.lowercase() ?: ""
        if (scheme in setOf("smb", "ftp", "sftp", "rtmp", "mms", "mmsh", "udp", "rtp", "upnp", "nfs", "dvd", "bluray")) return true
        val e = ext(displayName ?: uri.toString())
        return if (video) {
            // MKV usually carries styled ASS subtitles which libVLC (libass) renders faithfully.
            e !in exoVideo && !(scheme.startsWith("http") && e.isEmpty())
        } else {
            e.isNotEmpty() && e !in exoAudio
        }
    }

    fun time(ms: Long): String {
        if (ms < 0) return "--:--"
        val t = ms / 1000
        val h = t / 3600; val m = (t % 3600) / 60; val s = t % 60
        return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s) else String.format(Locale.US, "%02d:%02d", m, s)
    }
}

/** Public names of the two engines. */
fun engineLabel(internal: String?): String = when (internal) { "EXO" -> "Mo1"; "VLC" -> "Mo2"; else -> internal ?: "" }
