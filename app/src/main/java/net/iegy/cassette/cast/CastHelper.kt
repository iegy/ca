package net.iegy.cassette.cast

import android.content.Context
import android.net.Uri
import android.view.ContextThemeWrapper
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.mediarouter.app.MediaRouteButton
import com.google.android.gms.cast.MediaInfo
import com.google.android.gms.cast.MediaLoadRequestData
import com.google.android.gms.cast.MediaMetadata
import com.google.android.gms.cast.framework.CastButtonFactory
import com.google.android.gms.cast.framework.CastContext
import com.google.android.gms.cast.framework.CastSession
import net.iegy.cassette.core.Formats

object CastHelper {
    fun context(ctx: Context): CastContext? = runCatching { CastContext.getSharedInstance(ctx.applicationContext) }.getOrNull()

    fun session(ctx: Context): CastSession? = context(ctx)?.sessionManager?.currentCastSession?.takeIf { it.isConnected }

    fun guessMime(uri: Uri, fallbackVideo: Boolean): String = when (Formats.ext(uri.toString())) {
        "mp4", "m4v", "mov" -> "video/mp4"
        "webm" -> "video/webm"
        "mkv" -> "video/x-matroska"
        "m3u8" -> "application/x-mpegURL"
        "mpd" -> "application/dash+xml"
        "mp3" -> "audio/mpeg"
        "m4a", "aac" -> "audio/mp4"
        "flac" -> "audio/flac"
        "ogg", "oga", "opus" -> "audio/ogg"
        "wav" -> "audio/wav"
        else -> if (fallbackVideo) "video/mp4" else "audio/mpeg"
    }

    fun likelySupported(uri: Uri): Boolean =
        Formats.ext(uri.toString()) in setOf("mp4", "m4v", "webm", "mp3", "m4a", "aac", "flac", "ogg", "oga", "opus", "wav", "m3u8", "mpd", "")

    /** Sends the media to the connected Cast device; local files are served over Wi-Fi. */
    fun cast(ctx: Context, uri: Uri, title: String, video: Boolean, positionMs: Long): Boolean {
        val s = session(ctx) ?: return false
        val client = s.remoteMediaClient ?: return false
        val mime = guessMime(uri, video)
        val url = if (uri.scheme == "http" || uri.scheme == "https") uri.toString()
        else LocalServer.publish(ctx, uri, mime) ?: return false
        val md = MediaMetadata(if (video) MediaMetadata.MEDIA_TYPE_MOVIE else MediaMetadata.MEDIA_TYPE_MUSIC_TRACK).apply {
            putString(MediaMetadata.KEY_TITLE, title)
        }
        val info = MediaInfo.Builder(url)
            .setContentType(mime)
            .setStreamType(if (uri.scheme?.startsWith("http") == true && Formats.ext(uri.toString()) == "m3u8") MediaInfo.STREAM_TYPE_LIVE else MediaInfo.STREAM_TYPE_BUFFERED)
            .setMetadata(md)
            .build()
        client.load(MediaLoadRequestData.Builder().setMediaInfo(info).setAutoplay(true).setCurrentTime(positionMs).build())
        return true
    }
}

@Composable
fun CastButton(modifier: Modifier = Modifier) {
    AndroidView(
        factory = { c ->
            MediaRouteButton(ContextThemeWrapper(c, androidx.mediarouter.R.style.Theme_MediaRouter)).also {
                runCatching { CastButtonFactory.setUpMediaRouteButton(c.applicationContext, it) }
            }
        },
        modifier = modifier,
    )
}
