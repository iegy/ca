package net.iegy.cassette.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import net.iegy.cassette.MainActivity
import net.iegy.cassette.R
import net.iegy.cassette.playback.AudioService

/** Home-screen cassette. Reels spin (ViewFlipper frames) only while the deck is playing. */
@OptIn(UnstableApi::class)
class CassetteWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val s = AudioService.instance
        val p = runCatching { s?.let { it.currentState() } }.getOrNull()
        push(context, p?.first ?: "", p?.second ?: "", p?.third ?: false)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        val action = intent.action ?: return
        if (action == AudioService.ACTION_TOGGLE || action == AudioService.ACTION_NEXT || action == AudioService.ACTION_PREV) {
            val svc = AudioService.instance
            if (svc != null) svc.command(action)
            else context.startActivity(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    companion object {
        fun push(ctx: Context, title: String, artist: String, playing: Boolean) {
            val mgr = AppWidgetManager.getInstance(ctx)
            val ids = runCatching { mgr.getAppWidgetIds(ComponentName(ctx, CassetteWidget::class.java)) }.getOrNull() ?: return
            if (ids.isEmpty()) return
            val v = RemoteViews(ctx.packageName, if (playing) R.layout.widget_playing else R.layout.widget_paused)
            v.setTextViewText(R.id.w_title, title.ifEmpty { ctx.getString(R.string.deck_insert) })
            v.setTextViewText(R.id.w_artist, artist)
            v.setImageViewResource(R.id.w_play, if (playing) R.drawable.ic_pause else R.drawable.ic_play)
            v.setOnClickPendingIntent(R.id.w_play, action(ctx, AudioService.ACTION_TOGGLE, 1))
            v.setOnClickPendingIntent(R.id.w_next, action(ctx, AudioService.ACTION_NEXT, 2))
            v.setOnClickPendingIntent(R.id.w_prev, action(ctx, AudioService.ACTION_PREV, 3))
            v.setOnClickPendingIntent(
                R.id.w_root,
                PendingIntent.getActivity(ctx, 4, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT),
            )
            mgr.updateAppWidget(ids, v)
        }

        private fun action(ctx: Context, a: String, code: Int) = PendingIntent.getBroadcast(
            ctx, code, Intent(ctx, CassetteWidget::class.java).setAction(a), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }
}
