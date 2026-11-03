package net.iegy.cassette

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import net.iegy.cassette.core.Formats
import net.iegy.cassette.core.Playable
import net.iegy.cassette.core.SubtitleUtil
import net.iegy.cassette.playback.PlayerConnection
import net.iegy.cassette.video.VideoItem
import net.iegy.cassette.video.VideoQueue

/** Entry point for "Open with Cassette" from file managers, browsers and share sheets. */
@OptIn(UnstableApi::class)
class OpenActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val uri: Uri? = when (intent.action) {
            Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)?.let { t ->
                Regex("(https?|rtsp|rtmp)://\\S+").find(t)?.value?.let(Uri::parse)
            }
            else -> intent.data
        }
        if (uri == null) { finish(); return }
        if (uri.scheme == "content") {
            runCatching { grantUriPermission(packageName, uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            runCatching { contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        }
        val name = SubtitleUtil.displayName(this, uri) ?: uri.lastPathSegment ?: "media"
        val mime = intent.type ?: runCatching { contentResolver.getType(uri) }.getOrNull()
        val audio = Formats.isAudio(name, mime) && !Formats.isVideo(name, mime)
        val path = if (uri.scheme == "file") uri.path else null
        if (audio) {
            PlayerConnection.play(this, listOf(Playable(uri, name, mime = mime)))
            net.iegy.cassette.core.Prefs.lastTab = 0
            startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP))
        } else {
            VideoQueue.open(this, listOf(VideoItem(uri, name, path, mime)), 0)
        }
        finish()
    }
}
