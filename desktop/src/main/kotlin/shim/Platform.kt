@file:JvmName("DesktopLocalContext")
package androidx.compose.ui.platform

import androidx.compose.runtime.staticCompositionLocalOf

val LocalContext = staticCompositionLocalOf<android.content.Context> { net.iegy.cassette.desktop.App }
