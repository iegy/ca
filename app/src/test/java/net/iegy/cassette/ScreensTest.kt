package net.iegy.cassette

import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.media3.common.util.UnstableApi
import net.iegy.cassette.core.MediaRepository
import net.iegy.cassette.core.Prefs
import net.iegy.cassette.core.Track
import net.iegy.cassette.core.Video
import net.iegy.cassette.playback.DeckState
import net.iegy.cassette.playback.PlayerConnection
import net.iegy.cassette.playback.QueueItem
import net.iegy.cassette.ui.audio.AudioMode
import net.iegy.cassette.ui.common.CassetteTheme
import net.iegy.cassette.ui.settings.SettingsScreen
import net.iegy.cassette.ui.video.VhsLibrary
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@UnstableApi
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = CassetteApp::class)
class ScreensTest {

    private fun seed() {
        val names = listOf(
            Triple("Daughtry", "Daughtry", "It's Not Over"), Triple("David Guetta", "Listen", "Lovers on the Sun"),
            Triple("فيروز", "وطني", "بحبك يا لبنان"), Triple("Queen", "A Night at the Opera", "Bohemian Rhapsody"),
            Triple("محمد منير", "شبابيك", "شبابيك"), Triple("Daft Punk", "Discovery", "One More Time"),
            Triple("Adele", "25", "Hello"), Triple("عمرو دياب", "تملي معاك", "تملي معاك"),
        )
        val tracks = names.mapIndexed { i, (a, al, t) ->
            Track(i.toLong(), Uri.parse("file:///x/$i.mp3"), null, t, a, al, i.toLong(), 240_000, i, "Music", "audio/mpeg")
        }
        val vids = (0 until 6).map {
            Video(it.toLong(), Uri.parse("file:///v/$it.mkv"), null, listOf("Interstellar", "رحلة إلى القمر", "Home Video 1998", "Lecture 04", "Cairo Nights", "Trip")[it],
                5_400_000L + it * 100_000, 1920, 1080, 1, "Movies", 0, "video/x-matroska")
        }
        MediaRepository.preview(tracks, vids)
    }

    private fun shot(name: String, wDp: Int, hDp: Int, content: @Composable () -> Unit) {
        seed()
        val ctrl = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val act = ctrl.get()
        act.setContent { CassetteTheme { content() } }
        val d = act.resources.displayMetrics.density
        val w = (wDp * d).toInt(); val h = (hDp * d).toInt()
        val root: View = act.window.decorView
        repeat(6) {
            root.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
            root.layout(0, 0, w, h)
            Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(400))
        }
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bmp))
        val out = File(System.getProperty("shots.dir") ?: "build/shots").apply { mkdirs() }
        File(out, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun playing() = PlayerConnection.previewState(
        DeckState(
            connected = true, hasTape = true, title = "Bohemian Rhapsody", artist = "Queen", album = "A Night at the Opera",
            isPlaying = true, positionMs = 132_000, durationMs = 355_000, index = 3,
            queue = List(8) { QueueItem("Track $it", "Artist") },
        )
    )

    @Test fun phoneDeckEmpty() { Prefs.deckSkin = 0; PlayerConnection.previewState(DeckState()); shot("phone_deck_empty", 393, 851) { AudioMode(false) } }
    @Test fun phoneDeckPlaying() { Prefs.deckSkin = 0; playing(); shot("phone_deck_playing", 393, 851) { AudioMode(false) } }
    @Test fun phoneDeckMustard() { Prefs.deckSkin = 1; playing(); shot("phone_deck_mustard", 393, 851) { AudioMode(false) } }
    @Test fun tabletDeck() { Prefs.deckSkin = 0; playing(); shot("tablet_deck", 1280, 800) { AudioMode(true) } }
    @Test fun landscapePhone() { Prefs.deckSkin = 2; playing(); shot("phone_landscape", 851, 393) { AudioMode(false) } }
    @Test fun vhs() { shot("vhs_library", 393, 851) { VhsLibrary(false) } }
    @Test fun settings() { shot("settings", 393, 851) { SettingsScreen() } }
}
