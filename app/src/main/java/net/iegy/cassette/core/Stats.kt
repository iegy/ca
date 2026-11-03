package net.iegy.cassette.core

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONObject
import java.io.File

data class PlayStat(val count: Int, val last: Long)

/** Play counts and last-played times, keyed by track uri. */
object Stats {
    private lateinit var file: File
    private val _all = MutableStateFlow<Map<String, PlayStat>>(emptyMap())
    val all: StateFlow<Map<String, PlayStat>> = _all

    fun init(ctx: Context) {
        file = File(ctx.filesDir, "stats.json")
        _all.value = runCatching {
            val o = JSONObject(file.readText())
            o.keys().asSequence().associateWith { k -> o.getJSONArray(k).let { PlayStat(it.getInt(0), it.getLong(1)) } }
        }.getOrDefault(emptyMap())
    }

    fun recordPlay(uri: String) {
        if (uri.isEmpty()) return
        val cur = _all.value[uri]
        _all.value = _all.value + (uri to PlayStat((cur?.count ?: 0) + 1, System.currentTimeMillis()))
        runCatching {
            val o = JSONObject()
            _all.value.forEach { (k, v) -> o.put(k, org.json.JSONArray().put(v.count).put(v.last)) }
            file.writeText(o.toString())
        }
    }
}
