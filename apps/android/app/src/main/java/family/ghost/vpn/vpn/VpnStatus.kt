package family.ghost.vpn.vpn

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.service.quicksettings.TileService
import androidx.core.app.NotificationCompat
import com.wireguard.android.backend.GoBackend
import com.wireguard.android.backend.Tunnel
import family.ghost.vpn.MainActivity
import family.ghost.vpn.R
import family.ghost.vpn.data.ProfileStore
import family.ghost.vpn.tile.GhostTile
import family.ghost.vpn.widget.GhostWidget
import java.util.Calendar
import kotlin.concurrent.thread

/**
 * The persistent "Connected" notification (with a Disconnect button), and keeping the
 * quick-settings tile and widget in step with the tunnel, whoever changed it.
 */
object VpnStatus {
    const val ACTION_DISCONNECT = "family.ghost.vpn.DISCONNECT"
    const val ACTION_CONNECT = "family.ghost.vpn.CONNECT"
    const val ACTION_SCHEDULE = "family.ghost.vpn.SCHEDULE"
    private const val ID = 7

    fun onState(context: Context, up: Boolean) {
        show(context, up)
        try { TileService.requestListeningState(context, ComponentName(context, GhostTile::class.java)) } catch (_: Exception) {}
        if (!up) try { GhostWidget.push(context, false, ProfileStore(context).name, null, 0, ProfileStore(context).ghostMode) } catch (_: Exception) {}
    }

    fun show(context: Context, up: Boolean) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (!up) {
            manager.cancel(ID)
            return
        }
        if (Build.VERSION.SDK_INT >= 26) manager.createNotificationChannel(NotificationChannel("ghostvpn", "GhostVPN", NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(
            context, 3, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification = NotificationCompat.Builder(context, "ghostvpn")
            .setSmallIcon(R.drawable.ic_stat_ghost)
            .setContentTitle("GhostVPN")
            .setContentText("Connected · ${ProfileStore(context).name}")
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .addAction(R.drawable.ic_stat_ghost, "Disconnect", broadcast(context, ACTION_DISCONNECT, 11))
            .build()
        try { manager.notify(ID, notification) } catch (_: SecurityException) {}
    }

    fun broadcast(context: Context, action: String, code: Int): PendingIntent = PendingIntent.getBroadcast(
        context, code, Intent(context, ActionReceiver::class.java).setAction(action),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /** Cleanly stops the tunnel: no auto-reconnect, notification gone, tile and widget updated. */
    fun disconnect(context: Context) {
        val store = ProfileStore(context)
        store.wantOn = false
        store.connectedAt = 0
        try { TunnelController.get(context).down() } catch (_: Exception) {}
        onState(context, false)
    }

    /** Brings the tunnel up from the background. False if Android still needs the VPN consent. */
    fun connect(context: Context): Boolean {
        val store = ProfileStore(context)
        val config = store.effectiveConfig() ?: return false
        if (GoBackend.VpnService.prepare(context) != null) return false
        store.wantOn = true
        TunnelController.get(context).up(config)
        onState(context, true)
        return true
    }
}

/** Scheduled VPN: on at the start time, off at the end time, every day. */
object Schedule {
    fun inWindow(start: Int, end: Int, minute: Int): Boolean =
        if (start == end) false else if (start < end) minute in start until end else minute >= start || minute < end

    /** Milliseconds until the next start or end boundary. */
    fun nextBoundary(start: Int, end: Int, now: Calendar = Calendar.getInstance()): Long {
        val minute = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE)
        fun until(target: Int): Int = ((target - minute) + 1440) % 1440
        var wait = listOf(until(start), until(end)).filter { it > 0 }.minOrNull() ?: 1440
        if (wait <= 0) wait = 1440
        return wait * 60_000L - now.get(Calendar.SECOND) * 1000L
    }

    fun apply(context: Context) {
        val store = ProfileStore(context)
        val alarms = context.getSystemService(AlarmManager::class.java) ?: return
        val pending = VpnStatus.broadcast(context, VpnStatus.ACTION_SCHEDULE, 12)
        alarms.cancel(pending)
        if (!store.scheduleOn) return
        val at = System.currentTimeMillis() + nextBoundary(store.scheduleStart, store.scheduleEnd)
        // Inexact but Doze-safe: fires within a few minutes of the time.
        alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
    }

    fun runNow(context: Context) {
        val store = ProfileStore(context)
        if (!store.scheduleOn) return
        val now = Calendar.getInstance()
        val minute = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE)
        val want = inWindow(store.scheduleStart, store.scheduleEnd, minute)
        val up = TunnelController.get(context).state() == Tunnel.State.UP
        try {
            if (want && !up) VpnStatus.connect(context) else if (!want && up) VpnStatus.disconnect(context)
        } catch (_: Exception) {
        }
    }
}

class ActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        val pending = goAsync()
        thread(name = "ghostvpn-action") {
            try {
                when (action) {
                    VpnStatus.ACTION_DISCONNECT -> VpnStatus.disconnect(context)
                    VpnStatus.ACTION_CONNECT -> VpnStatus.connect(context)
                    VpnStatus.ACTION_SCHEDULE -> { Schedule.runNow(context); Schedule.apply(context) }
                }
            } catch (_: Exception) {
            } finally {
                pending.finish()
            }
        }
    }
}
