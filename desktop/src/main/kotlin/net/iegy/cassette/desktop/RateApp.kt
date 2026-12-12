package net.iegy.cassette.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import kotlinx.coroutines.delay
import net.iegy.cassette.R
import net.iegy.cassette.core.Prefs
import net.iegy.cassette.core.Stats
import net.iegy.cassette.ui.common.Clicker
import net.iegy.cassette.ui.common.P
import net.iegy.cassette.ui.common.Platform
import net.iegy.cassette.ui.common.RetroFonts
import javax.swing.SwingUtilities

/**
 * «Enjoying Cassette?» — asked once, only in the Microsoft Store build, only after Cassette has really
 * been used (a few launches over a few days and some songs played), never over a video. «Later» asks
 * again in two weeks; rating or «No thanks» never asks again.
 */
object RateApp {
    private const val DAY = 24L * 3600 * 1000
    const val STORE_ID = "9PB2KKQS6QL5"

    fun countLaunch() {
        if (!Platform.store || Prefs.rateState != 0) return
        if (Prefs.rateFirstSeen == 0L) Prefs.rateFirstSeen = System.currentTimeMillis()
        Prefs.rateLaunches = Prefs.rateLaunches + 1
    }

    fun due(): Boolean {
        if (!Platform.store || Prefs.rateState != 0) return false
        val now = System.currentTimeMillis()
        val plays = Stats.all.value.values.sumOf { it.count }
        return Prefs.rateLaunches >= 5 && now - Prefs.rateFirstSeen >= 3 * DAY && now >= Prefs.rateNotBefore && plays >= 10
    }

    fun later() { Prefs.rateNotBefore = System.currentTimeMillis() + 14 * DAY }
    fun never() { Prefs.rateState = 1 }

    /** The Store's own rating dialog; the Store page if that can't be shown here. */
    fun rate() {
        Prefs.rateState = 1
        val hwnd = MainWindow.frame?.let { runCatching { com.sun.jna.Pointer.nativeValue(com.sun.jna.Native.getWindowPointer(it)) }.getOrNull() } ?: 0L
        SystemMedia.requestRating(hwnd) { r -> if (r == "error") SwingUtilities.invokeLater { openStorePage() } }
    }

    private fun openStorePage() {
        runCatching { java.awt.Desktop.getDesktop().browse(java.net.URI("ms-windows-store://review/?ProductId=$STORE_ID")) }
            .onFailure { runCatching { java.awt.Desktop.getDesktop().browse(java.net.URI("https://apps.microsoft.com/detail/$STORE_ID")) } }
    }
}

@Composable
fun RatePrompt() {
    var show by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        // Not at start-up: after a few minutes of use, and not while a video is on screen.
        delay(4 * 60_000L)
        while (!RateApp.due() || VideoWindows.current.value != null) delay(60_000L)
        show = true
    }
    if (!show) return
    Dialog(onDismissRequest = { RateApp.later(); show = false }) {
        Column(
            Modifier.width(380.dp).background(P.surface, RoundedCornerShape(18.dp)).border(1.dp, P.line, RoundedCornerShape(18.dp)).padding(22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("📼", fontSize = 40.sp)
            Text(stringResource(R.string.rate_title), color = P.text, fontFamily = RetroFonts.ui, fontSize = 19.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp))
            Text(stringResource(R.string.rate_body), color = P.muted, fontFamily = RetroFonts.ui, fontSize = 14.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp, bottom = 16.dp))
            Box(
                Modifier.fillMaxWidth().background(P.accent, RoundedCornerShape(12.dp)).clickable { Clicker.click(); show = false; RateApp.rate() }.padding(vertical = 11.dp),
                contentAlignment = Alignment.Center,
            ) { Text(stringResource(R.string.rate_yes), color = P.onAccent, fontFamily = RetroFonts.ui, fontSize = 15.sp) }
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(stringResource(R.string.rate_never), color = P.muted, fontFamily = RetroFonts.ui, fontSize = 14.sp,
                    modifier = Modifier.clickable { Clicker.click(); RateApp.never(); show = false }.padding(10.dp))
                Text(stringResource(R.string.later), color = P.text, fontFamily = RetroFonts.ui, fontSize = 14.sp,
                    modifier = Modifier.clickable { Clicker.click(); RateApp.later(); show = false }.padding(10.dp))
            }
        }
    }
}
