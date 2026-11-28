package family.ghost.vpn.boot

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import family.ghost.vpn.data.ProfileStore
import family.ghost.vpn.vpn.Schedule
import family.ghost.vpn.vpn.TunnelController
import kotlin.concurrent.thread

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        // Alarms don't survive a reboot or an update: set the schedule again.
        try { Schedule.apply(context) } catch (_: Exception) {}
        if (action != Intent.ACTION_BOOT_COMPLETED) return
        val store = ProfileStore(context)
        val config = store.effectiveConfig()
        if (!store.startOnBoot || config == null) return
        val pending = goAsync()
        thread(name = "ghostvpn-boot") {
            try {
                TunnelController.get(context).up(config)
            } catch (_: Exception) {
                // Android only allows this reliably when GhostVPN is the always-on VPN.
            } finally {
                pending.finish()
            }
        }
    }
}
