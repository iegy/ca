package net.iegy.cassette.core

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File

/** Sharing, with a shortcut to Mohammed's file-transfer app Jisr (جسر). */
object Share {
    const val JISR_PAGE = "https://iegy.net/jisr"

    private fun shareable(ctx: Context, uri: Uri): Uri =
        if (uri.scheme == "file") runCatching { FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", File(uri.path!!)) }.getOrDefault(uri) else uri

    /** Finds Jisr among the apps that accept shared files (by package or name). */
    fun jisr(ctx: Context): android.content.pm.ResolveInfo? {
        val pm = ctx.packageManager
        val q = Intent(Intent.ACTION_SEND).setType("*/*")
        return runCatching { pm.queryIntentActivities(q, 0) }.getOrDefault(emptyList()).firstOrNull { ri ->
            val label = runCatching { ri.loadLabel(pm).toString() }.getOrDefault("")
            ri.activityInfo.packageName.contains("jisr", true) || label.contains("jisr", true) || label.contains("جسر")
        }
    }

    private fun intent(ctx: Context, uris: List<Uri>, mime: String): Intent {
        val list = uris.map { shareable(ctx, it) }
        return (if (list.size == 1) Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, list[0])
        else Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(list)))
            .setType(mime)
            .apply {
                clipData = ClipData.newRawUri("", list[0]).also { c -> list.drop(1).forEach { c.addItem(ClipData.Item(it)) } }
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
    }

    /** Returns false when Jisr is not installed (the caller then offers the download page). */
    fun viaJisr(ctx: Context, uris: List<Uri>, mime: String): Boolean {
        if (uris.isEmpty()) return true
        val ri = jisr(ctx) ?: return false
        val i = intent(ctx, uris, mime).setClassName(ri.activityInfo.packageName, ri.activityInfo.name)
        return runCatching { ctx.startActivity(i) }.isSuccess
    }

    fun any(ctx: Context, uris: List<Uri>, mime: String) {
        if (uris.isEmpty()) return
        ctx.startActivity(Intent.createChooser(intent(ctx, uris, mime), null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    fun openJisrPage(ctx: Context) {
        ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(JISR_PAGE)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
