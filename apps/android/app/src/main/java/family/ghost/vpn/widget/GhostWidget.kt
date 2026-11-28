package family.ghost.vpn.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import family.ghost.vpn.MainActivity
import family.ghost.vpn.R
import family.ghost.vpn.util.formatBytes

class GhostWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val prefs = context.getSharedPreferences("ghostvpn-widget", Context.MODE_PRIVATE)
        ids.forEach { id ->
            manager.updateAppWidget(
                id,
                views(
                    context,
                    prefs.getBoolean("on", false),
                    prefs.getString("name", "London") ?: "London",
                    prefs.getInt("ping", -1).takeIf { it >= 0 },
                    prefs.getLong("bytes", 0),
                    prefs.getBoolean("ghost", false),
                ),
            )
        }
    }

    companion object {
        /** Builds the home-screen card. Also used by the screenshot test. */
        fun views(context: Context, on: Boolean, name: String, ping: Int?, bytes: Long, ghost: Boolean): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.ghost_widget)
            views.setImageViewResource(R.id.widget_emblem, if (on) R.drawable.widget_emblem else R.drawable.widget_emblem_off)
            views.setTextViewText(R.id.widget_title, if (on) "You're in" else "Standing by")
            views.setTextViewText(R.id.widget_subtitle, if (on) "Connected automatically" else "Tap to connect!")
            views.setTextViewText(R.id.widget_place, if (name == "GhostVPN") "London" else name.removePrefix("GhostVPN ").ifBlank { "London" })
            views.setTextViewText(R.id.widget_ping, if (on && ping != null) "$ping ms" else "—")
            views.setTextViewText(R.id.widget_data, if (on) formatBytes(bytes) else "")
            views.setViewVisibility(R.id.widget_chips, if (on) View.VISIBLE else View.GONE)
            views.setTextViewText(R.id.widget_chip_ghost, if (ghost) "Ghost Mode" else "Ad blocking")
            val intent = Intent(context, MainActivity::class.java).putExtra("ghost_action", "toggle").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val pending = PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            views.setOnClickPendingIntent(R.id.widget_root, pending)
            return views
        }

        fun push(context: Context, on: Boolean, name: String, ping: Int?, bytes: Long, ghost: Boolean) {
            context.getSharedPreferences("ghostvpn-widget", Context.MODE_PRIVATE).edit()
                .putBoolean("on", on).putString("name", name).putInt("ping", ping ?: -1).putLong("bytes", bytes).putBoolean("ghost", ghost)
                .apply()
            val manager = AppWidgetManager.getInstance(context) ?: return
            val ids = manager.getAppWidgetIds(ComponentName(context, GhostWidget::class.java))
            if (ids.isEmpty()) return
            val v = views(context, on, name, ping, bytes, ghost)
            ids.forEach { manager.updateAppWidget(it, v) }
            try {
                android.service.quicksettings.TileService.requestListeningState(context, ComponentName(context, family.ghost.vpn.tile.GhostTile::class.java))
            } catch (_: Exception) {
            }
        }
    }
}
