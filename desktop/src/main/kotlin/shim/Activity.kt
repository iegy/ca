@file:JvmName("DesktopActivityCompose")
package androidx.activity.compose

import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import net.iegy.cassette.desktop.BackStack

/** Esc / mouse "back" button on Windows. The newest enabled handler wins. */
@Composable
fun BackHandler(enabled: Boolean = true, onBack: () -> Unit) {
    val cb = rememberUpdatedState(onBack)
    val en = rememberUpdatedState(enabled)
    val entry = remember { BackStack.Entry({ en.value }, { cb.value() }) }
    DisposableEffect(entry) { BackStack.push(entry); onDispose { BackStack.remove(entry) } }
}

class ManagedActivityResultLauncher<I, O>(private val contract: ActivityResultContract<I, O>, private val onResult: (O) -> Unit) {
    fun launch(input: I) { contract.launchDesktop(input) { onResult(it) } }
}

@Composable
fun <I, O> rememberLauncherForActivityResult(contract: ActivityResultContract<I, O>, onResult: (O) -> Unit): ManagedActivityResultLauncher<I, O> {
    val cb = rememberUpdatedState(onResult)
    return remember(contract::class) { ManagedActivityResultLauncher(contract) { cb.value(it) } }
}
