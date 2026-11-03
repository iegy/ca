@file:JvmName("DesktopViewInterop")
package androidx.compose.ui.viewinterop

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier

/** Anything the shared UI hosts with AndroidView implements this on Windows. */
interface DesktopView { @Composable fun Content(modifier: Modifier) }

@Composable
fun <T : Any> AndroidView(factory: (android.content.Context) -> T, modifier: Modifier = Modifier, update: (T) -> Unit = {}) {
    val v = remember { factory(net.iegy.cassette.desktop.App) }
    update(v)
    (v as? DesktopView)?.Content(modifier)
}
