package family.ghost.vpn.tile

import android.app.PendingIntent
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.wireguard.android.backend.GoBackend
import com.wireguard.android.backend.Tunnel
import family.ghost.vpn.MainActivity
import family.ghost.vpn.R
import family.ghost.vpn.data.ProfileStore
import family.ghost.vpn.vpn.TunnelController
import kotlin.concurrent.thread

/** Quick-settings tile: toggles the tunnel directly once VPN permission has been granted. */
class GhostTile : TileService() {
    override fun onStartListening() = refresh()

    private fun refresh(upOverride: Boolean? = null) {
        val up = upOverride ?: (TunnelController.get(this).state() == Tunnel.State.UP)
        qsTile?.apply {
            label = "GhostVPN"
            icon = Icon.createWithResource(this@GhostTile, R.drawable.ic_stat_ghost)
            state = if (up) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) subtitle = if (up) "Connected" else "Off"
            updateTile()
        }
    }

    override fun onClick() {
        val store = ProfileStore(this)
        val config = store.effectiveConfig()
        val controller = TunnelController.get(this)
        if (config == null || GoBackend.VpnService.prepare(this) != null) {
            openApp()
            return
        }
        val up = controller.state() == Tunnel.State.UP
        refresh(!up)
        thread(name = "ghostvpn-tile") {
            try {
                store.wantOn = !up
                if (up) controller.down() else controller.up(config)
            } catch (_: Exception) {
            }
            refresh()
        }
    }

    private fun openApp() {
        val intent = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra("ghost_action", "toggle")
        val pending = PendingIntent.getActivity(this, 1, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        if (Build.VERSION.SDK_INT >= 34) startActivityAndCollapse(pending) else @Suppress("DEPRECATION") startActivityAndCollapse(intent)
    }
}
