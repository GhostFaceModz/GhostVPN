package family.ghost.vpn.vpn

import android.content.Context
import com.wireguard.android.backend.GoBackend
import com.wireguard.android.backend.Tunnel
import com.wireguard.config.Config
import java.io.ByteArrayInputStream

class TunnelController private constructor(context: Context) {
    private val app = context.applicationContext
    private val backend = GoBackend(context.applicationContext)
    private val tunnel = object : Tunnel {
        override fun getName(): String = "ghostvpn"

        override fun onStateChange(newState: Tunnel.State) {
            // Notification, tile and widget follow the tunnel no matter who changed it.
            try { VpnStatus.onState(app, newState == Tunnel.State.UP) } catch (_: Exception) {}
            listener?.invoke(newState)
        }
    }

    var listener: ((Tunnel.State) -> Unit)? = null

    fun state(): Tunnel.State = try {
        backend.getState(tunnel)
    } catch (_: Exception) {
        Tunnel.State.DOWN
    }

    fun up(configText: String) {
        val config = Config.parse(ByteArrayInputStream(configText.toByteArray()))
        backend.setState(tunnel, Tunnel.State.UP, config)
    }

    fun down() {
        backend.setState(tunnel, Tunnel.State.DOWN, null)
    }

    fun transfer(): Pair<Long, Long> {
        val stats = try {
            backend.getStatistics(tunnel)
        } catch (_: Exception) {
            return 0L to 0L
        }
        return stats.totalRx() to stats.totalTx()
    }

    /** Milliseconds since the last WireGuard handshake, or null before the first one. */
    fun handshakeAgeMs(): Long? {
        return try {
            val stats = backend.getStatistics(tunnel)
            val latest = stats.peers().maxOfOrNull { stats.peer(it)?.latestHandshakeEpochMillis() ?: 0L } ?: 0L
            if (latest <= 0L) null else System.currentTimeMillis() - latest
        } catch (_: Exception) {
            null
        }
    }

    fun lockdown(): Boolean = try {
        backend.isLockdownEnabled
    } catch (_: Exception) {
        false
    }

    companion object {
        @Volatile private var instance: TunnelController? = null

        fun get(context: Context): TunnelController {
            return instance ?: synchronized(this) {
                instance ?: TunnelController(context.applicationContext).also { instance = it }
            }
        }
    }
}
