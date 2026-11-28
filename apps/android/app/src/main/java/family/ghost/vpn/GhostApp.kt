package family.ghost.vpn

import android.app.Application
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import com.wireguard.android.backend.GoBackend
import com.wireguard.android.backend.Tunnel
import family.ghost.vpn.data.ProfileStore
import family.ghost.vpn.vpn.TunnelController
import kotlin.concurrent.thread

class GhostApp : Application() {
    override fun onCreate() {
        super.onCreate()
        GoBackend.setAlwaysOnCallback {
            bringSavedTunnelUp()
        }
        watchWifi()
    }

    fun bringSavedTunnelUp() {
        val store = ProfileStore(this)
        val config = store.effectiveConfig() ?: return
        thread(name = "ghostvpn-up") {
            try {
                TunnelController.get(this).up(config)
                store.wantOn = true
            } catch (_: Exception) {
                // Always-on can fire before the user has granted the VPN consent.
            }
        }
    }

    /** "Public Wi-Fi": connect when the phone joins a Wi-Fi network, while GhostVPN is running. */
    private fun watchWifi() {
        val manager = getSystemService(ConnectivityManager::class.java) ?: return
        try {
            manager.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                    if (!caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) || caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) return
                    val store = ProfileStore(this@GhostApp)
                    if (!store.publicWifi || store.readConfig() == null) return
                    if (GoBackend.VpnService.prepare(this@GhostApp) != null) return
                    if (TunnelController.get(this@GhostApp).state() == Tunnel.State.UP) return
                    bringSavedTunnelUp()
                }
            })
        } catch (_: Exception) {
        }
    }
}
