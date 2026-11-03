package net.iegy.cassette.core

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import net.iegy.cassette.BuildConfig
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** One JSON file with settings, mixtapes, favourites, play history, bookmarks and resume points. */
object Backup {
    private val files = listOf("mixtapes.json", "stats.json")
    // Device-specific or secret values that should not travel between phones.
    private val skipKeys = setOf("os_token", "upd_check")

    suspend fun export(ctx: Context, target: Uri): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val prefs = ctx.getSharedPreferences("cassette", Context.MODE_PRIVATE)
            val p = JSONObject()
            prefs.all.forEach { (k, v) ->
                if (k in skipKeys) return@forEach
                val typed = when (v) {
                    is Boolean -> JSONObject().put("t", "b").put("v", v)
                    is Int -> JSONObject().put("t", "i").put("v", v)
                    is Long -> JSONObject().put("t", "l").put("v", v)
                    is Float -> JSONObject().put("t", "f").put("v", v.toDouble())
                    is String -> JSONObject().put("t", "s").put("v", v)
                    is Set<*> -> JSONObject().put("t", "ss").put("v", JSONArray(v.map { it.toString() }))
                    else -> null
                }
                typed?.let { p.put(k, it) }
            }
            val root = JSONObject()
                .put("app", "Cassette").put("version", BuildConfig.VERSION_NAME).put("created", System.currentTimeMillis())
                .put("prefs", p)
            files.forEach { name -> File(ctx.filesDir, name).takeIf { it.exists() }?.let { root.put(name, it.readText()) } }
            ctx.contentResolver.openOutputStream(target, "wt")?.use { it.write(root.toString(1).toByteArray()) } ?: error("cannot write")
        }
    }

    suspend fun import(ctx: Context, source: Uri): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val text = ctx.contentResolver.openInputStream(source)?.use { it.readBytes().toString(Charsets.UTF_8) } ?: error("cannot read")
            val root = JSONObject(text)
            require(root.optString("app") == "Cassette") { "Not a Cassette backup" }
            val p = root.getJSONObject("prefs")
            val ed = ctx.getSharedPreferences("cassette", Context.MODE_PRIVATE).edit()
            p.keys().forEach { k ->
                val o = p.getJSONObject(k)
                when (o.getString("t")) {
                    "b" -> ed.putBoolean(k, o.getBoolean("v"))
                    "i" -> ed.putInt(k, o.getInt("v"))
                    "l" -> ed.putLong(k, o.getLong("v"))
                    "f" -> ed.putFloat(k, o.getDouble("v").toFloat())
                    "s" -> ed.putString(k, o.getString("v"))
                    "ss" -> ed.putStringSet(k, o.getJSONArray("v").let { a -> (0 until a.length()).map { a.getString(it) }.toSet() })
                }
            }
            ed.commit()
            files.forEach { name -> root.optString(name).takeIf { it.isNotEmpty() }?.let { File(ctx.filesDir, name).writeText(it) } }
            withContext(Dispatchers.Main) {
                Mixtapes.init(ctx); Stats.init(ctx)
                net.iegy.cassette.playback.AudioFx.loadFromPrefs()
            }
        }
    }
}
