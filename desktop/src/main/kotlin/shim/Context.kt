package android.content

import android.net.Uri
import android.os.ParcelFileDescriptor
import net.iegy.cassette.desktop.AppDirs
import net.iegy.cassette.desktop.Strings
import java.io.File
import java.io.InputStream
import java.io.OutputStream

/** Desktop stand-in for android.content.Context: one app-wide instance (see [net.iegy.cassette.desktop.App]). */
open class Context {
    open val filesDir: File get() = AppDirs.data
    open val cacheDir: File get() = AppDirs.cache
    open val packageName: String get() = "net.iegy.cassette"
    open val applicationContext: Context get() = this
    open val contentResolver: ContentResolver = ContentResolver()

    fun getString(id: Int): String = Strings.get(id)
    fun getString(id: Int, vararg args: Any?): String = Strings.get(id, *args)

    open fun getSystemService(name: String): Any? = if (name == AUDIO_SERVICE) audio else null
    private val audio by lazy { android.media.AudioManager() }

    /** Links open in the browser, mailto: in the mail app. */
    open fun startActivity(i: Intent) {
        val u = i.data?.toString() ?: return
        runCatching {
            val d = java.awt.Desktop.getDesktop()
            if (u.startsWith("mailto:")) d.mail(java.net.URI(u)) else d.browse(java.net.URI(u))
        }
    }

    fun getSharedPreferences(name: String, mode: Int): SharedPreferences = JsonPrefs.of(name)

    companion object { const val MODE_PRIVATE = 0; const val AUDIO_SERVICE = "audio" }
}

class ContentResolver {
    private fun file(uri: Uri): File = uri.toFile() ?: error("Not a local file: $uri")

    fun openInputStream(uri: Uri): InputStream? {
        uri.toFile()?.let { return it.inputStream() }
        return when (uri.scheme) {
            "http", "https" -> java.net.URI(uri.toString()).toURL().openStream()
            else -> null
        }
    }
    fun openOutputStream(uri: Uri, mode: String = "w"): OutputStream? = file(uri).let { f ->
        f.parentFile?.mkdirs(); java.io.FileOutputStream(f, mode.contains('a'))
    }
    fun openFileDescriptor(uri: Uri, mode: String): ParcelFileDescriptor? =
        uri.toFile()?.takeIf { it.exists() }?.let { ParcelFileDescriptor(it, mode) }
    fun getType(uri: Uri): String? = null
    fun query(uri: Uri, projection: Array<String>?, sel: String?, args: Array<String>?, sort: String?): android.database.Cursor? = null
    fun takePersistableUriPermission(uri: Uri, flags: Int) {}
}
