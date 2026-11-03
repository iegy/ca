package net.iegy.cassette.ui.tour

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import net.iegy.cassette.R
import net.iegy.cassette.ui.common.MoRobot
import net.iegy.cassette.ui.common.P
import net.iegy.cassette.ui.common.RetroFonts

private data class Page(val icon: String, val title: Int, val body: Int)

private val pages = listOf(
    Page("👋", R.string.tour_1_t, R.string.tour_1_b),
    Page("📼", R.string.tour_2_t, R.string.tour_2_b),
    Page("🎛", R.string.tour_3_t, R.string.tour_3_b),
    Page("♥", R.string.tour_4_t, R.string.tour_4_b),
    Page("🎚", R.string.tour_5_t, R.string.tour_5_b),
    Page("📖", R.string.tour_6_t, R.string.tour_6_b),
    Page("📺", R.string.tour_7_t, R.string.tour_7_b),
    Page("💬", R.string.tour_8_t, R.string.tour_8_b),
    Page("🗂", R.string.tour_9_t, R.string.tour_9_b),
    Page("📡", R.string.tour_10_t, R.string.tour_10_b),
    Page("🌉", R.string.tour_11_t, R.string.tour_11_b),
)

/** First-run walkthrough presented by Mo; can be replayed from Settings. */
@Composable
fun Tour(onDone: () -> Unit) {
    val state = rememberPagerState { pages.size }
    val scope = rememberCoroutineScope()
    Column(
        Modifier.fillMaxSize().background(P.bg).windowInsetsPadding(WindowInsets.safeDrawing).padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("◉ CASSETTE", color = P.accent, fontFamily = RetroFonts.brand, fontSize = 20.sp, letterSpacing = 2.sp, modifier = Modifier.weight(1f))
            Text(stringResource(R.string.tour_skip), color = P.muted, fontFamily = RetroFonts.ui, fontSize = 15.sp,
                modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable(onClick = onDone).padding(10.dp))
        }
        HorizontalPager(state, Modifier.weight(1f).fillMaxWidth()) { i ->
            val p = pages[i]
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
            ) {
                Box(contentAlignment = Alignment.BottomEnd) {
                    MoRobot(Modifier.size(150.dp))
                    Text(p.icon, fontSize = 40.sp)
                }
                Spacer(Modifier.height(10.dp))
                Text(stringResource(p.title), color = P.text, fontFamily = RetroFonts.ui, fontSize = 24.sp, textAlign = TextAlign.Center)
                Spacer(Modifier.height(10.dp))
                Text(
                    stringResource(p.body), color = P.muted, fontFamily = RetroFonts.ui, fontSize = 16.sp, lineHeight = 26.sp,
                    modifier = Modifier.widthIn(max = 560.dp).clip(RoundedCornerShape(12.dp)).background(P.surface).padding(16.dp),
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(vertical = 10.dp)) {
            repeat(pages.size) { i ->
                Box(Modifier.size(if (i == state.currentPage) 12.dp else 8.dp).clip(CircleShape).background(if (i == state.currentPage) P.accent else P.chip))
            }
        }
        val last = state.currentPage == pages.size - 1
        Text(
            stringResource(if (last) R.string.tour_start else R.string.tour_next), color = P.onAccent, fontFamily = RetroFonts.brand, fontSize = 20.sp, letterSpacing = 2.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().widthIn(max = 420.dp).clip(RoundedCornerShape(10.dp)).background(P.accent)
                .clickable { if (last) onDone() else scope.launch { state.animateScrollToPage(state.currentPage + 1) } }.padding(14.dp),
        )
    }
}
