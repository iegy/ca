package net.iegy.cassette.ui.common

import androidx.compose.runtime.Composable

/** Windows: the title bar follows the theme in [net.iegy.cassette.desktop.Main]; nothing to do here. */
@Composable
fun SystemBars(dark: Boolean) { net.iegy.cassette.desktop.WindowLook.dark.value = dark }
