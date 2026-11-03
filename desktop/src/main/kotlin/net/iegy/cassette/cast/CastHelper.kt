package net.iegy.cassette.cast

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import net.iegy.cassette.core.Formats
import net.iegy.cassette.desktop.Toasts
import su.litvak.chromecast.api.v2.ChromeCast
import su.litvak.chromecast.api.v2.ChromeCasts
import su.litvak.chromecast.api.v2.ChromeCastsListener

data class CastDevice(val name: String, val cc: ChromeCast)

/** Chromecast from Windows: mDNS discovery, the default media receiver, files served by [LocalServer]. */
object CastHelper {
    val devices = MutableStateFlow<List<CastDevice>>(emptyList())
    val active = MutableStateFlow<CastDevice?>(null)
    private val io = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var discovering = false
    /** Called when a TV gets selected (the deck sends its tape, the player its video). */
    var onSelected: (() -> Unit)? = null

    fun discover() {
        if (discovering) return
        discovering = true
        io.launch {
            runCatching {
                ChromeCasts.registerListener(object : ChromeCastsListener {
                    override fun newChromeCastDiscovered(c: ChromeCast) {
                        val name = c.title ?: c.name ?: c.address
                        if (devices.value.none { it.cc.address == c.address }) devices.value = devices.value + CastDevice(name, c)
                    }
                    override fun chromeCastRemoved(c: ChromeCast) { devices.value = devices.value.filterNot { it.cc.address == c.address } }
                })
                ChromeCasts.startDiscovery()
            }.onFailure { discovering = false }
        }
    }

    fun select(d: CastDevice) {
        io.launch {
            runCatching { if (!d.cc.isConnected) d.cc.connect() }
                .onSuccess { active.value = d; onSelected?.invoke() }
                .onFailure { Toasts.show("Cast ✕ ${it.message}") }
        }
    }

    fun disconnect() {
        val d = active.value ?: return
        active.value = null
        io.launch { runCatching { d.cc.stopApp() }; runCatching { d.cc.disconnect() } }
    }

    private fun mimeFor(s: String, video: Boolean): String = when (Formats.ext(s)) {
        "mp4", "m4v" -> "video/mp4"; "webm" -> "video/webm"; "mkv" -> "video/x-matroska"; "m3u8" -> "application/x-mpegURL"
        "mp3" -> "audio/mpeg"; "m4a", "aac" -> "audio/mp4"; "ogg", "opus" -> "audio/ogg"; "flac" -> "audio/flac"; "wav" -> "audio/wav"
        else -> if (video) "video/mp4" else "audio/mpeg"
    }

    fun likelySupported(uri: Uri): Boolean = Formats.ext(uri.toString()) in setOf("mp4", "m4v", "webm", "mp3", "m4a", "aac", "ogg", "opus", "flac", "wav", "m3u8", "")

    /** Sends [uri] to the selected TV. Returns false when no TV is selected. */
    fun cast(ctx: Context, uri: Uri, title: String, video: Boolean, positionMs: Long): Boolean {
        val d = active.value ?: return false
        io.launch {
            runCatching {
                val mime = mimeFor(uri.toString(), video)
                val url = uri.toFile()?.let { LocalServer.publish(it, mime) } ?: uri.toString()
                if (!d.cc.isAppAvailable("CC1AD845")) error("no media receiver")
                if (d.cc.runningApp?.id != "CC1AD845") d.cc.launchApp("CC1AD845")
                d.cc.load(title, null, url, mime)
                if (positionMs > 3000) d.cc.seek(positionMs / 1000.0)
            }.onFailure { Toasts.show("Cast ✕ ${it.message}") }
        }
        return true
    }
}
