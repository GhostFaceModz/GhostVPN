package family.ghost.vpn.boot

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import family.ghost.vpn.data.ProfileStore
import family.ghost.vpn.vpn.TunnelController
import kotlin.concurrent.thread

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != Intent.ACTION_BOOT_COMPLETED) return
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
