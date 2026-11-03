package net.iegy.cassette.core

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import net.iegy.cassette.BuildConfig
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Saves the reason of a crash so the next launch can offer to e-mail it. No third-party service. */
object Crash {
    private fun file(ctx: Context) = File(ctx.filesDir, "last_crash.txt")

    fun install(ctx: Context) {
        val app = ctx.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, e ->
            runCatching {
                val sw = StringWriter(); e.printStackTrace(PrintWriter(sw))
                file(app).writeText(buildString {
                    appendLine("Cassette ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
                    appendLine("Time: " + SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date()))
                    appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
                    appendLine("ABI: ${Build.SUPPORTED_ABIS.joinToString()}")
                    appendLine("Thread: ${thread.name}")
                    appendLine()
                    append(sw.toString().take(12000))
                })
            }
            previous?.uncaughtException(thread, e)
        }
    }

    fun pending(ctx: Context): String? = file(ctx).takeIf { it.exists() }?.readText()
    fun clear(ctx: Context) { file(ctx).delete() }

    fun send(ctx: Context, report: String) {
        val i = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:")).apply {
            putExtra(Intent.EXTRA_EMAIL, arrayOf("info@iegy.net"))
            putExtra(Intent.EXTRA_SUBJECT, "Cassette crash report ${BuildConfig.VERSION_NAME}")
            putExtra(Intent.EXTRA_TEXT, report)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { ctx.startActivity(i) }.onFailure {
            ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain")
                .putExtra(Intent.EXTRA_EMAIL, arrayOf("info@iegy.net")).putExtra(Intent.EXTRA_TEXT, report), "Cassette").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
        clear(ctx)
    }
}
