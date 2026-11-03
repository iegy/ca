package net.iegy.cassette.core

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** A user-made tape. Tracks are referenced by their stable playback uri. */
data class Mixtape(val id: String, val name: String, val color: Int, val uris: List<String>)

object Mixtapes {
    const val FAV = "fav"
    private lateinit var file: File
    private val _all = MutableStateFlow<List<Mixtape>>(emptyList())
    val all: StateFlow<List<Mixtape>> = _all

    fun init(ctx: Context) {
        file = File(ctx.filesDir, "mixtapes.json")
        _all.value = runCatching { parse(file.readText()) }.getOrDefault(emptyList())
        if (_all.value.none { it.id == FAV }) _all.value = listOf(Mixtape(FAV, "★", 0, emptyList())) + _all.value
    }

    private fun parse(t: String): List<Mixtape> {
        val a = JSONArray(t)
        return (0 until a.length()).map { i ->
            val o = a.getJSONObject(i)
            val u = o.getJSONArray("uris")
            Mixtape(o.getString("id"), o.getString("name"), o.optInt("color"), (0 until u.length()).map { u.getString(it) })
        }
    }

    private fun save(list: List<Mixtape>) {
        _all.value = list
        val a = JSONArray()
        list.forEach { m ->
            a.put(JSONObject().put("id", m.id).put("name", m.name).put("color", m.color).put("uris", JSONArray(m.uris)))
        }
        runCatching { file.writeText(a.toString()) }
    }

    fun favorites(): Mixtape = _all.value.first { it.id == FAV }
    fun isFavorite(uri: String?) = uri != null && favorites().uris.contains(uri)

    fun toggleFavorite(uri: String): Boolean {
        val f = favorites()
        val on = !f.uris.contains(uri)
        update(f.copy(uris = if (on) f.uris + uri else f.uris - uri))
        return on
    }

    fun create(name: String, uris: List<String>): Mixtape {
        val m = Mixtape(System.currentTimeMillis().toString(36), name, (_all.value.size * 3) % 10, uris.distinct())
        save(_all.value + m)
        return m
    }

    fun add(id: String, uris: List<String>) {
        val m = _all.value.firstOrNull { it.id == id } ?: return
        update(m.copy(uris = (m.uris + uris).distinct()))
    }

    fun remove(id: String, uri: String) {
        val m = _all.value.firstOrNull { it.id == id } ?: return
        update(m.copy(uris = m.uris - uri))
    }

    fun rename(id: String, name: String) {
        val m = _all.value.firstOrNull { it.id == id } ?: return
        update(m.copy(name = name))
    }

    fun delete(id: String) { if (id != FAV) save(_all.value.filterNot { it.id == id }) }

    private fun update(m: Mixtape) = save(_all.value.map { if (it.id == m.id) m else it })
}

/** Stable key used to identify a track across the library, queue and mixtapes. */
fun Track.key(): String = MediaRepository.playUri(uri, path).toString()
