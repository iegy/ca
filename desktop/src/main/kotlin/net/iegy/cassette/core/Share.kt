package net.iegy.cassette.core

import android.content.Context
import android.net.Uri
import net.iegy.cassette.desktop.AppDirs
import net.iegy.cassette.desktop.Toasts
import java.awt.Toolkit
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.Transferable
import java.io.File

/** Windows sharing: straight into Jisr for Windows, or the files go to the clipboard / Explorer. */
object Share {
    const val JISR_PAGE = "https://iegy.net/jisr"

    /** Jisr.exe: the path the user picked, its "start with Windows" entry, or the usual folders. */
    fun jisrExe(): File? {
        val sp = android.content.JsonPrefs.of("cassette")
        sp.getString("jisr_exe", null)?.let(::File)?.takeIf { it.exists() }?.let { return it }
        // Jisr for Windows records where it runs from.
        System.getenv("APPDATA")?.let { File(it, "Jisr/exe.path") }?.takeIf { it.exists() }
            ?.let { runCatching { File(it.readText().trim()) }.getOrNull() }?.takeIf { it.exists() && it.name.endsWith(".exe", true) }?.let { return it }
        runCatching {
            val v = com.sun.jna.platform.win32.Advapi32Util.registryGetValues(
                com.sun.jna.platform.win32.WinReg.HKEY_CURRENT_USER, "Software\\Microsoft\\Windows\\CurrentVersion\\Run",
            )
            v.values.map { it.toString() }.firstOrNull { it.contains("Jisr", true) }
                ?.trim()?.removePrefix("\"")?.substringBefore("\"")?.substringBefore(" --")?.let(::File)?.takeIf { it.exists() }
        }.getOrNull()?.let { return it }
        val home = System.getProperty("user.home")
        val roots = listOfNotNull(
            System.getenv("LOCALAPPDATA")?.let { File(it, "Programs") }, System.getenv("LOCALAPPDATA")?.let(::File),
            System.getenv("ProgramFiles")?.let(::File), File(home, "Desktop"), File(home, "Downloads"), File(home, "Documents"), File(home),
        )
        for (r in roots) {
            File(r, "Jisr/Jisr.exe").takeIf { it.exists() }?.let { return it }
            r.listFiles()?.filter { it.isDirectory && it.name.contains("Jisr", true) }?.forEach { d ->
                File(d, "Jisr.exe").takeIf { it.exists() }?.let { return it }
                File(d, "Jisr/Jisr.exe").takeIf { it.exists() }?.let { return it }
            }
        }
        return null
    }

    fun rememberJisr(f: File) { android.content.JsonPrefs.of("cassette").edit().putString("jisr_exe", f.path).apply() }

    private fun files(uris: List<Uri>): List<File> = uris.mapNotNull { it.toFile() }.filter { it.exists() }

    /** Returns false when Jisr isn't found (the caller then offers the download page). */
    fun viaJisr(ctx: Context, uris: List<Uri>, mime: String): Boolean {
        if (uris.isEmpty()) return true
        val exe = jisrExe() ?: return false
        val list = files(uris)
        if (list.isEmpty()) return true
        return runCatching {
            ProcessBuilder(listOf(exe.path, "--send") + list.map { it.path }).directory(exe.parentFile).start()
            Toasts.show("🌉 Jisr ▸ ${list.size}")
            true
        }.getOrDefault(false)
    }

    /** Puts the files on the clipboard (paste in WhatsApp, Telegram, mail, Explorer…) and shows them in Explorer. */
    fun any(ctx: Context, uris: List<Uri>, mime: String) {
        val list = files(uris)
        if (list.isEmpty()) {
            // Network streams: copy the link.
            Toolkit.getDefaultToolkit().systemClipboard.setContents(java.awt.datatransfer.StringSelection(uris.joinToString("\n")), null)
            Toasts.show(ctx.getString(net.iegy.cassette.R.string.copied)); return
        }
        val t = object : Transferable {
            override fun getTransferDataFlavors() = arrayOf(DataFlavor.javaFileListFlavor)
            override fun isDataFlavorSupported(f: DataFlavor) = f == DataFlavor.javaFileListFlavor
            override fun getTransferData(f: DataFlavor): Any = list
        }
        Toolkit.getDefaultToolkit().systemClipboard.setContents(t, null)
        if (AppDirs.isWindows) runCatching { ProcessBuilder("explorer.exe", "/select,", list.first().path).start() }
        Toasts.show(ctx.getString(net.iegy.cassette.R.string.copied))
    }

    fun openJisrPage(ctx: Context) { runCatching { java.awt.Desktop.getDesktop().browse(java.net.URI(JISR_PAGE)) } }
}
