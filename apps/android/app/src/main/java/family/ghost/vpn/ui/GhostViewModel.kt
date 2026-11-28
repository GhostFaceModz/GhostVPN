package family.ghost.vpn.ui

import android.app.Application
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.google.zxing.BinaryBitmap
import com.google.zxing.MultiFormatReader
import com.google.zxing.NotFoundException
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.wireguard.android.backend.Tunnel
import family.ghost.vpn.data.InviteException
import family.ghost.vpn.data.ProfileStore
import family.ghost.vpn.data.ProductConfig
import family.ghost.vpn.data.enrollDevice
import family.ghost.vpn.data.redeemInvite
import family.ghost.vpn.util.parseInvite
import family.ghost.vpn.util.parseWgConfig
import family.ghost.vpn.vpn.TunnelController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

enum class Phase { Idle, Connecting, Connected, Error }

data class UiState(
    val phase: Phase = Phase.Idle,
    val name: String = "GhostVPN",
    val endpoint: String = "",
    val gateway: String = "",
    val fullTunnel: Boolean = false,
    val pingMs: Int? = null,
    val rx: Long = 0,
    val tx: Long = 0,
    val killSwitch: Boolean = false,
    val startOnBoot: Boolean = false,
    val message: String? = null,
    val hasProfile: Boolean = false,
    val enrolling: Boolean = false,
    val setupError: String? = null,
    val serverReady: Boolean = false,
    val askKillSwitch: Boolean = false,
    val askBoot: Boolean = false,
)

class GhostViewModel(app: Application) : AndroidViewModel(app) {
    private val store = ProfileStore(app)
    private val controller = TunnelController.get(app)
    private val _state = MutableStateFlow(readInitial().copy(serverReady = ProductConfig.load(app).ready))
    private var autoStarted = false
    val state: StateFlow<UiState> = _state

    init {
        controller.listener = { tunnelState ->
            _state.update {
                it.copy(phase = if (tunnelState == Tunnel.State.UP) Phase.Connected else Phase.Idle)
            }
        }
        if (controller.state() == Tunnel.State.UP) {
            _state.update { it.copy(phase = Phase.Connected) }
        }
        viewModelScope.launch(Dispatchers.IO) {
            while (isActive) {
                val current = _state.value
                if (current.phase == Phase.Connected) {
                    val (rx, tx) = controller.transfer()
                    val ping = ping(current.gateway)
                    _state.update { it.copy(rx = rx, tx = tx, pingMs = ping, phase = Phase.Connected) }
                }
                delay(3000)
            }
        }
    }

    fun connect() {
        _state.update { it.copy(phase = Phase.Connecting, message = null) }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val config = store.readConfig() ?: enrollFresh()
                controller.up(config)
                notifyStatus(true)
                _state.update { it.copy(phase = Phase.Connected, hasProfile = true, message = null, name = store.name) }
            } catch (error: Exception) {
                _state.update {
                    it.copy(phase = Phase.Error, message = friendlyError(error, "The tunnel didn't come up."))
                }
            }
        }
    }

    /**
     * Runs on every launch. If this phone has no tunnel yet and the build knows the
     * server, enrol now (no VPN permission needed for that), then hand back to the UI
     * so it can ask for VPN permission once and connect.
     */
    fun autoSetup(connectNow: () -> Unit) {
        if (autoStarted) return
        autoStarted = true
        viewModelScope.launch {
            if (store.readConfig() == null && _state.value.serverReady) {
                if (!enrol()) return@launch
            }
            if (store.readConfig() != null && store.autoConnect && _state.value.phase != Phase.Connected) connectNow()
        }
    }

    /** Tapped "Add a tunnel" / "Try again": enrol, then connect. */
    fun retrySetup(connectNow: () -> Unit) {
        viewModelScope.launch {
            if (store.readConfig() == null && !enrol()) return@launch
            connectNow()
        }
    }

    private suspend fun enrol(): Boolean {
        _state.update { it.copy(enrolling = true, setupError = null, message = null) }
        return try {
            withContext(Dispatchers.IO) { enrollFresh() }
            val summary = store.readConfig()?.let { parseWgConfig(it) }
            _state.update {
                it.copy(
                    enrolling = false, setupError = null, hasProfile = true, name = store.name,
                    endpoint = summary?.endpoint.orEmpty(), gateway = summary?.gateway.orEmpty(),
                    fullTunnel = summary?.fullTunnel == true,
                )
            }
            true
        } catch (error: Exception) {
            _state.update { it.copy(enrolling = false, setupError = friendlyError(error, "Couldn't set up your tunnel.")) }
            false
        }
    }

    private fun friendlyError(error: Throwable, fallback: String): String = when (error) {
        is InviteException -> error.message ?: fallback
        is javax.net.ssl.SSLException, is java.security.cert.CertificateException ->
            "GhostVPN couldn't verify the server's identity, so it stopped. Don't continue; update the app."
        is java.net.UnknownHostException, is java.net.ConnectException, is java.net.SocketTimeoutException ->
            "Couldn't reach the GhostVPN London server. Check your connection and try again."
        is java.io.IOException -> "Couldn't reach the GhostVPN London server. Check your connection and try again."
        else -> error.message ?: fallback
    }

    private fun enrollFresh(): String {
        val config = ProductConfig.load(getApplication())
        if (!config.ready) throw InviteException("This build isn't linked to the London server yet. Update GhostVPN.")
        val keys = com.wireguard.crypto.KeyPair()
        val session = enrollDevice(config.host, config.port, config.certPin, config.groupCode, keys.publicKey.toBase64(), android.os.Build.MODEL ?: "phone")
        val dns = if (store.adBlock) session.optString("dns", "10.8.0.1") else "1.1.1.1"
        val mtu = if (store.gamingMode) 1280 else session.optInt("mtu", 1420)
        val text = buildString {
            append("[Interface]\nPrivateKey = ").append(keys.privateKey.toBase64())
            append("\nAddress = ").append(session.optString("address"))
            append("\nDNS = ").append(dns)
            append("\nMTU = ").append(mtu).append("\n\n[Peer]\nPublicKey = ")
            append(session.optString("serverPublicKey"))
            val psk = session.optString("presharedKey")
            if (psk.isNotBlank()) append("\nPresharedKey = ").append(psk)
            append("\nEndpoint = ").append(session.optString("endpoint"))
            append("\nAllowedIPs = ").append(session.optString("allowedIps", "0.0.0.0/0, ::/0"))
            append("\nPersistentKeepalive = ").append(session.optInt("persistentKeepalive", 25)).append('\n')
        }
        store.writeConfig(text, session.optString("serverName", config.serverName))
        return text
    }

    private fun notifyStatus(up: Boolean) {
        val context = getApplication<android.app.Application>()
        val manager = context.getSystemService(android.app.NotificationManager::class.java)
        if (android.os.Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(android.app.NotificationChannel("ghostvpn", "GhostVPN", android.app.NotificationManager.IMPORTANCE_LOW))
        }
        if (!up) {
            manager.cancel(7)
            return
        }
        val notification = androidx.core.app.NotificationCompat.Builder(context, "ghostvpn")
            .setSmallIcon(family.ghost.vpn.R.drawable.ic_stat_ghost)
            .setContentTitle("GhostVPN")
            .setContentText("Connected · ${store.name}")
            .setOngoing(true)
            .build()
        manager.notify(7, notification)
    }

    fun disconnect() {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                controller.down()
                val holding = store.killSwitch
                _state.update {
                    it.copy(
                        phase = Phase.Idle,
                        pingMs = null,
                        message = if (holding) {
                            "Disconnected. If Block connections without VPN is on, the phone stays quiet until you connect again."
                        } else {
                            null
                        },
                    )
                }
            } catch (error: Exception) {
                _state.update { it.copy(message = error.message ?: "Couldn't close the tunnel.", phase = Phase.Error) }
            }
        }
    }

    fun importText(text: String) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { importBlocking(text) }
            _state.update { result }
        }
    }

    fun importQr(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            val text = decodeQr(uri)
            if (text == null) {
                _state.update { it.copy(message = "That image doesn't have a QR code GhostVPN can read.", phase = Phase.Error) }
            } else {
                importText(text)
            }
        }
    }

    fun setKillSwitch(enabled: Boolean) {
        store.killSwitch = enabled
        _state.update { it.copy(killSwitch = enabled, askKillSwitch = enabled) }
    }

    fun setStartOnBoot(enabled: Boolean) {
        store.startOnBoot = enabled
        _state.update { it.copy(startOnBoot = enabled, askBoot = enabled) }
    }

    fun dismissPrompts() {
        _state.update { it.copy(askKillSwitch = false, askBoot = false, message = null, phase = if (it.phase == Phase.Error) Phase.Idle else it.phase) }
    }

    private fun readInitial(): UiState {
        val summary = store.readConfig()?.let { parseWgConfig(it) }
        return UiState(
            name = store.name,
            endpoint = summary?.endpoint.orEmpty(),
            gateway = summary?.gateway.orEmpty(),
            fullTunnel = summary?.fullTunnel == true,
            killSwitch = store.killSwitch,
            startOnBoot = store.startOnBoot,
            hasProfile = summary?.valid == true,
        )
    }

    private fun importBlocking(text: String): UiState {
        return try {
            val trimmed = text.trim()
            val (config, name) = if (trimmed.contains("ghostvpn://", ignoreCase = true)) {
                val invite = parseInvite(trimmed) ?: throw InviteException("That isn't a GhostVPN invite. Paste the whole link.")
                redeemInvite(invite, Build.MODEL ?: "android")
            } else {
                trimmed to _state.value.name
            }
            val summary = parseWgConfig(config)
            if (!summary.valid) throw InviteException("That file isn't a WireGuard config GhostVPN can use.")
            if (store.killSwitch && !summary.fullTunnel) {
                throw InviteException("The kill switch needs a full tunnel (AllowedIPs 0.0.0.0/0).")
            }
            store.writeConfig(config, name)
            _state.value.copy(
                phase = if (_state.value.phase == Phase.Connected) Phase.Connected else Phase.Idle,
                name = name,
                endpoint = summary.endpoint,
                gateway = summary.gateway,
                fullTunnel = summary.fullTunnel,
                hasProfile = true,
                message = null,
            )
        } catch (error: Exception) {
            val message = when (error) {
                is InviteException -> error.message
                is java.security.cert.CertificateException -> "This server's certificate doesn't match the invite. Don't continue."
                else -> error.message ?: "That invite didn't work."
            }
            _state.value.copy(
                message = message,
                phase = if (_state.value.phase == Phase.Connected) Phase.Connected else Phase.Error,
            )
        }
    }

    private fun decodeQr(uri: Uri): String? {
        val stream = getApplication<Application>().contentResolver.openInputStream(uri) ?: return null
        val bitmap = stream.use { BitmapFactory.decodeStream(it) } ?: return null
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        val source = RGBLuminanceSource(bitmap.width, bitmap.height, pixels)
        return try {
            MultiFormatReader().decode(BinaryBitmap(HybridBinarizer(source))).text
        } catch (_: NotFoundException) {
            null
        }
    }

    private fun ping(host: String): Int? {
        if (host.isBlank()) return null
        return try {
            val process = ProcessBuilder("/system/bin/ping", "-c", "1", "-W", "1", host).start()
            val finished = process.waitFor(2, TimeUnit.SECONDS)
            if (!finished || process.exitValue() != 0) return null
            val output = process.inputStream.bufferedReader().readText()
            Regex("time[=<]([0-9.]+)").find(output)?.groupValues?.get(1)?.toFloat()?.toInt()
        } catch (_: Exception) {
            null
        }
    }
}
