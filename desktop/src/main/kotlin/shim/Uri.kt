package android.net

import java.io.File
import java.net.URLDecoder
import java.net.URLEncoder

/** Desktop stand-in for android.net.Uri: keeps the original string, parses lazily. */
class Uri private constructor(private val s: String) : Comparable<Uri> {
    val scheme: String? get() {
        val i = s.indexOf(':')
        if (i <= 1) return null // "C:\..." is a Windows drive, not a scheme
        val sc = s.substring(0, i)
        return sc.takeIf { it.all { c -> c.isLetterOrDigit() || c == '+' || c == '-' || c == '.' } }?.lowercase()
    }
    val host: String? get() = runCatching { java.net.URI(s.replace(" ", "%20")).host }.getOrNull()
    val port: Int get() = runCatching { java.net.URI(s.replace(" ", "%20")).port }.getOrDefault(-1)
    val path: String? get() = when (scheme) {
        null -> s
        "file" -> {
            var p = s.removePrefix("file:").let { if (it.startsWith("//")) it.removePrefix("//").let { r -> if (r.startsWith("/")) r else "/$r" } else it }
            p = dec(p)
            // file:///C:/x → C:/x on Windows
            if (Regex("^/[A-Za-z]:").containsMatchIn(p)) p = p.substring(1)
            p
        }
        else -> runCatching { java.net.URI(s.replace(" ", "%20")).path }.getOrNull()
    }
    val lastPathSegment: String? get() = (path ?: s).trimEnd('/', '\\').split('/', '\\').lastOrNull()?.takeIf { it.isNotEmpty() }
    val pathSegments: List<String> get() = (path ?: "").split('/', '\\').filter { it.isNotEmpty() }
    val query: String? get() = s.substringAfter('?', "").substringBefore('#').ifEmpty { null }
    fun getQueryParameter(k: String): String? = query?.split('&')?.map { it.split('=', limit = 2) }?.firstOrNull { it[0] == k }?.getOrNull(1)?.let(::dec)
    val isAbsolute: Boolean get() = scheme != null

    /** The local file behind a file:// uri or a plain path. */
    fun toFile(): File? = if (scheme == null || scheme == "file") path?.let(::File) else null

    override fun toString() = s
    override fun equals(other: Any?) = other is Uri && other.s == s
    override fun hashCode() = s.hashCode()
    override fun compareTo(other: Uri) = s.compareTo(other.s)

    fun buildUpon(): Builder = Builder(s)
    class Builder(private var b: String = "") {
        fun appendPath(p: String) = apply { b = b.trimEnd('/') + "/" + encode(p) }
        fun build() = Uri(b)
    }

    companion object {
        @JvmStatic val EMPTY = Uri("")
        @JvmStatic fun parse(s: String): Uri = Uri(s)
        @JvmStatic fun fromFile(f: File): Uri = Uri(f.absoluteFile.toURI().toString().replace("file:/", "file:///").replace("file:////", "file:///"))
        @JvmStatic fun encode(s: String): String = URLEncoder.encode(s, "UTF-8").replace("+", "%20")
        private fun dec(s: String) = runCatching { URLDecoder.decode(s.replace("+", "%2B"), "UTF-8") }.getOrDefault(s)
    }
}
