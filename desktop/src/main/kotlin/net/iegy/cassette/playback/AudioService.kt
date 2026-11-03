package net.iegy.cassette.playback

import kotlinx.coroutines.flow.MutableStateFlow

/** Windows: engine label + sleep-timer duck, read by the deck UI (playback lives in [DeckPlayer]). */
object AudioService {
    val engine = MutableStateFlow("VLC")
    @Volatile var duck = 1f
    const val ACTION_TOGGLE = "net.iegy.cassette.TOGGLE"
    const val ACTION_NEXT = "net.iegy.cassette.NEXT"
    const val ACTION_PREV = "net.iegy.cassette.PREV"
}
