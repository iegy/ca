package net.iegy.cassette.ui.common

import androidx.compose.runtime.Composable

/** Shared UI asks this when phone and PC should differ (the Windows build has its own copy). */
object Platform {
    const val desktop = false
    /** Installed from the Microsoft Store (updates come from the Store). Never on Android. */
    val store = false
}

/** On Windows: a card pointing to the Android version. Nothing on the phone. */
@Composable
fun OtherPlatformCard() {}
