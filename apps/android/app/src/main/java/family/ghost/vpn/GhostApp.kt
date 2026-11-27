package family.ghost.vpn

import android.app.Application
import com.wireguard.android.backend.GoBackend
import family.ghost.vpn.data.ProfileStore
import family.ghost.vpn.vpn.TunnelController
import kotlin.concurrent.thread

class GhostApp : Application() {
    override fun onCreate() {
        super.onCreate()
        GoBackend.setAlwaysOnCallback {
            bringSavedTunnelUp()
        }
    }

    fun bringSavedTunnelUp() {
        val store = ProfileStore(this)
        val config = store.readConfig() ?: return
        thread(name = "ghostvpn-up") {
            try {
                TunnelController.get(this).up(config)
            } catch (_: Exception) {
                // Always-on can fire before the user has granted the VPN consent.
            }
        }
    }
}
