package android.content

import net.iegy.cassette.desktop.AppDirs
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Timer
import kotlin.concurrent.schedule

interface SharedPreferences {
    fun getBoolean(k: String, d: Boolean): Boolean
    fun getInt(k: String, d: Int): Int
    fun getLong(k: String, d: Long): Long
    fun getFloat(k: String, d: Float): Float
    fun getString(k: String, d: String?): String?
    fun getStringSet(k: String, d: Set<String>?): Set<String>?
    fun contains(k: String): Boolean
    val all: Map<String, *>
    fun edit(): Editor
    fun registerOnSharedPreferenceChangeListener(l: OnSharedPreferenceChangeListener)
    fun unregisterOnSharedPreferenceChangeListener(l: OnSharedPreferenceChangeListener)

    interface Editor {
        fun putBoolean(k: String, v: Boolean): Editor
        fun putInt(k: String, v: Int): Editor
        fun putLong(k: String, v: Long): Editor
        fun putFloat(k: String, v: Float): Editor
        fun putString(k: String, v: String?): Editor
        fun putStringSet(k: String, v: Set<String>?): Editor
        fun remove(k: String): Editor
        fun clear(): Editor
        fun apply()
        fun commit(): Boolean
    }

    fun interface OnSharedPreferenceChangeListener {
        fun onSharedPreferenceChanged(sp: SharedPreferences, key: String?)
    }
}

/** SharedPreferences kept as one JSON file under %APPDATA%\Cassette, saved shortly after each change. */
class JsonPrefs private constructor(private val file: File) : SharedPreferences {
    private val map = java.util.concurrent.ConcurrentHashMap<String, Any>()
    private val listeners = java.util.concurrent.CopyOnWriteArrayList<SharedPreferences.OnSharedPreferenceChangeListener>()
    private val timer = Timer("prefs-save", true)
    @Volatile private var pending = false

    init {
        runCatching {
            val o = JSONObject(file.readText())
            o.keys().forEach { k ->
                val e = o.getJSONObject(k)
                val v: Any? = when (e.getString("t")) {
                    "b" -> e.getBoolean("v"); "i" -> e.getInt("v"); "l" -> e.getLong("v")
                    "f" -> e.getDouble("v").toFloat(); "s" -> e.getString("v")
                    "ss" -> e.getJSONArray("v").let { a -> (0 until a.length()).map { a.getString(it) }.toSet() }
                    else -> null
                }
                if (v != null) map[k] = v
            }
        }
    }

    private fun save() {
        if (pending) return
        pending = true
        timer.schedule(400) { pending = false; flush() }
    }

    @Synchronized fun flush() {
        val o = JSONObject()
        map.forEach { (k, v) ->
            val e = when (v) {
                is Boolean -> JSONObject().put("t", "b").put("v", v)
                is Int -> JSONObject().put("t", "i").put("v", v)
                is Long -> JSONObject().put("t", "l").put("v", v)
                is Float -> JSONObject().put("t", "f").put("v", v.toDouble())
                is String -> JSONObject().put("t", "s").put("v", v)
                is Set<*> -> JSONObject().put("t", "ss").put("v", JSONArray(v.map { it.toString() }))
                else -> null
            }
            if (e != null) o.put(k, e)
        }
        runCatching {
            file.parentFile?.mkdirs()
            val tmp = File(file.path + ".tmp"); tmp.writeText(o.toString())
            java.nio.file.Files.move(tmp.toPath(), file.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING, java.nio.file.StandardCopyOption.ATOMIC_MOVE)
        }
    }

    override fun getBoolean(k: String, d: Boolean) = map[k] as? Boolean ?: d
    override fun getInt(k: String, d: Int) = (map[k] as? Number)?.toInt() ?: d
    override fun getLong(k: String, d: Long) = (map[k] as? Number)?.toLong() ?: d
    override fun getFloat(k: String, d: Float) = (map[k] as? Number)?.toFloat() ?: d
    override fun getString(k: String, d: String?) = map[k] as? String ?: d
    @Suppress("UNCHECKED_CAST") override fun getStringSet(k: String, d: Set<String>?) = map[k] as? Set<String> ?: d
    override fun contains(k: String) = map.containsKey(k)
    override val all: Map<String, *> get() = HashMap(map)
    override fun registerOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener) { listeners += l }
    override fun unregisterOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener) { listeners -= l }

    override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
        val puts = LinkedHashMap<String, Any?>(); var clear = false
        override fun putBoolean(k: String, v: Boolean) = apply { puts[k] = v }
        override fun putInt(k: String, v: Int) = apply { puts[k] = v }
        override fun putLong(k: String, v: Long) = apply { puts[k] = v }
        override fun putFloat(k: String, v: Float) = apply { puts[k] = v }
        override fun putString(k: String, v: String?) = apply { puts[k] = v }
        override fun putStringSet(k: String, v: Set<String>?) = apply { puts[k] = v?.toSet() }
        override fun remove(k: String) = apply { puts[k] = null }
        override fun clear() = apply { clear = true }
        override fun commit(): Boolean { apply(); flush(); return true }
        override fun apply() {
            if (clear) map.clear()
            val changed = ArrayList<String>()
            puts.forEach { (k, v) -> if (v == null) { if (map.remove(k) != null) changed += k } else if (map.put(k, v) != v) changed += k }
            if (changed.isEmpty() && !clear) return
            save()
            val notify = { if (clear) listeners.forEach { it.onSharedPreferenceChanged(this@JsonPrefs, null) }; changed.forEach { k -> listeners.forEach { it.onSharedPreferenceChanged(this@JsonPrefs, k) } } }
            if (javax.swing.SwingUtilities.isEventDispatchThread()) notify() else javax.swing.SwingUtilities.invokeLater(notify)
        }
    }

    companion object {
        private val open = HashMap<String, JsonPrefs>()
        @Synchronized fun of(name: String) = open.getOrPut(name) { JsonPrefs(File(AppDirs.data, "$name.prefs.json")) }
        fun flushAll() = synchronized(this) { open.values.forEach { it.flush() } }
    }
}
