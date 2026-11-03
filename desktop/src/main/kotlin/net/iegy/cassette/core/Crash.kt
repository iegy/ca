package net.iegy.cassette.core

import android.content.Context
import net.iegy.cassette.BuildConfig
import net.iegy.cassette.desktop.AppDirs
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Saves the reason of a crash so the next start can offer to e-mail it. No third-party service. */
object Crash {
    private fun file() = File(AppDirs.data, "last_crash.txt")

    fun install(@Suppress("UNUSED_PARAMETER") ctx: Context? = null) {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, e ->
            runCatching {
                val sw = StringWriter(); e.printStackTrace(PrintWriter(sw))
                file().writeText(buildString {
                    appendLine("Cassette for Windows ${BuildConfig.VERSION_NAME}")
                    appendLine("Time: " + SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date()))
                    appendLine("OS: ${System.getProperty("os.name")} ${System.getProperty("os.version")} · ${System.getProperty("os.arch")} · Java ${System.getProperty("java.version")}")
                    appendLine("Thread: ${thread.name}")
                    appendLine()
                    append(sw.toString().take(12000))
                })
            }
            previous?.uncaughtException(thread, e)
        }
    }

    fun pending(@Suppress("UNUSED_PARAMETER") ctx: Context?): String? = file().takeIf { it.exists() }?.readText()
    fun clear(@Suppress("UNUSED_PARAMETER") ctx: Context?) { file().delete() }

    fun send(ctx: Context?, report: String) {
        fun enc(s: String) = URLEncoder.encode(s, "UTF-8").replace("+", "%20")
        val uri = "mailto:info@iegy.net?subject=" + enc("Cassette for Windows crash report ${BuildConfig.VERSION_NAME}") + "&body=" + enc(report.take(1800))
        runCatching { java.awt.Desktop.getDesktop().mail(java.net.URI(uri)) }
        clear(ctx)
    }
}
