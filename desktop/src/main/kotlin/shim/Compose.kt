@file:JvmName("DesktopComposeRes")
package androidx.compose.ui.res

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import net.iegy.cassette.desktop.Strings

@Composable
fun stringResource(id: Int): String {
    val lang by Strings.lang.collectAsState()
    lang.length
    return Strings.get(id)
}

@Composable
fun stringResource(id: Int, vararg formatArgs: Any): String {
    val lang by Strings.lang.collectAsState()
    lang.length
    return Strings.get(id, *formatArgs)
}
