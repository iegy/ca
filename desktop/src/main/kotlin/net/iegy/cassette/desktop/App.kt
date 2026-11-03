package net.iegy.cassette.desktop

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import net.iegy.cassette.R
import java.io.File
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory

/** The single desktop "Context". */
object App : android.content.Context()

object AppDirs {
    val root: File by lazy {
        val base = System.getenv("APPDATA")?.takeIf { it.isNotBlank() } ?: (System.getProperty("user.home") + "/.config")
        File(base, "Cassette").apply { mkdirs() }
    }
    val data: File by lazy { File(root, "data").apply { mkdirs() } }
    val cache: File by lazy {
        val base = System.getenv("LOCALAPPDATA")?.takeIf { it.isNotBlank() }?.let { File(it, "Cassette") } ?: File(root, "cache-root")
        File(base, "cache").apply { mkdirs() }
    }
    val isWindows = System.getProperty("os.name").orEmpty().startsWith("Windows")
}

/** Android string resources (values/ and values-ar/) read at runtime. */
object Strings {
    private val _lang = MutableStateFlow(initialLang())
    val lang: StateFlow<String> = _lang
    private val tables = HashMap<String, Map<String, String>>()

    /** "system", "ar" or "en". */
    fun choice(): String = runCatching { android.content.JsonPrefs.of("cassette").getString("ui_lang", "system") }.getOrNull() ?: "system"

    private fun resolve(c: String) = when (c) { "ar", "en" -> c; else -> if (Locale.getDefault().language == "ar") "ar" else "en" }
    private fun initialLang(): String = resolve(choice())

    fun choose(c: String) {
        android.content.JsonPrefs.of("cassette").edit().putString("ui_lang", c).apply()
        _lang.value = resolve(c)
    }

    val rtl: Boolean get() = _lang.value == "ar"

    private fun table(l: String): Map<String, String> = synchronized(tables) {
        tables.getOrPut(l) {
            val path = if (l == "ar") "strings/values-ar/strings.xml" else "strings/values/strings.xml"
            val stream = Strings::class.java.classLoader.getResourceAsStream(path) ?: return@getOrPut emptyMap()
            val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(stream)
            val nodes = doc.getElementsByTagName("string")
            (0 until nodes.length).associate { i ->
                val e = nodes.item(i) as org.w3c.dom.Element
                e.getAttribute("name") to unescape(e.textContent)
            }
        }
    }

    private fun unescape(s: String): String {
        var t = s.trim()
        if (t.length >= 2 && t.startsWith('"') && t.endsWith('"')) t = t.substring(1, t.length - 1)
        return t.replace("\\'", "'").replace("\\\"", "\"").replace("\\n", "\n").replace("\\t", "\t").replace("\\@", "@").replace("\\?", "?")
    }

    /** Windows wording where the phone text would be wrong (permissions, pull to refresh…). */
    private val desktop = mapOf(
        "ar" to mapOf(
            "rack_empty" to "مفيش أغاني لسه. كاسيت بيدوّر في Music وVideos وDownloads — ضيف أي فولدر تاني من تبويب «ملفات» بزرار ⊕ المكتبة.",
            "no_videos" to "مفيش فيديوهات لسه. كاسيت بيدوّر في Videos وDownloads — ضيف أي فولدر تاني من تبويب «ملفات» بزرار ⊕ المكتبة.",
        ),
        "en" to mapOf(
            "rack_empty" to "No music yet. Cassette looks in Music, Videos and Downloads — add any other folder from the Files tab with the ⊕ library button.",
            "no_videos" to "No videos yet. Cassette looks in Videos and Downloads — add any other folder from the Files tab with the ⊕ library button.",
        ),
    )

    fun byName(name: String): String = desktop[_lang.value]?.get(name) ?: table(_lang.value)[name] ?: table("en")[name] ?: name
    fun get(id: Int): String = byName(R.stringNames.getOrElse(id) { "?" })
    fun get(id: Int, vararg args: Any?): String = runCatching { String.format(Locale.US, get(id), *args) }.getOrDefault(get(id))
}

object WindowLook { val dark = MutableStateFlow(true) }
