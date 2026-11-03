package net.iegy.cassette.ui.net

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

data class Channel(val name: String, val url: String, val group: String, val logo: String?)

object M3u {
    suspend fun load(ctx: Context, source: String): List<Channel> = withContext(Dispatchers.IO) {
        val text = if (source.startsWith("http")) {
            val c = URL(source).openConnection() as HttpURLConnection
            c.connectTimeout = 15000; c.readTimeout = 30000
            c.setRequestProperty("User-Agent", "Cassette/1.0 (Android) VLC")
            c.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
        } else {
            ctx.contentResolver.openInputStream(Uri.parse(source))?.use { it.readBytes().toString(Charsets.UTF_8) } ?: ""
        }
        parse(text)
    }

    fun parse(text: String): List<Channel> {
        val out = ArrayList<Channel>()
        var name: String? = null; var group = ""; var logo: String? = null
        val attr = Regex("([a-zA-Z-]+)=\"([^\"]*)\"")
        text.lineSequence().map { it.trim() }.forEach { line ->
            when {
                line.startsWith("#EXTINF", true) -> {
                    val attrs = attr.findAll(line).associate { it.groupValues[1].lowercase() to it.groupValues[2] }
                    group = attrs["group-title"] ?: ""
                    logo = attrs["tvg-logo"]
                    name = line.substringAfterLast(',').trim().ifEmpty { attrs["tvg-name"] }
                }
                line.startsWith("#EXTGRP", true) -> group = line.substringAfter(':').trim()
                line.isNotEmpty() && !line.startsWith("#") -> {
                    out += Channel(name ?: line.substringAfterLast('/'), line, group, logo)
                    name = null; logo = null
                }
            }
        }
        return out
    }
}
