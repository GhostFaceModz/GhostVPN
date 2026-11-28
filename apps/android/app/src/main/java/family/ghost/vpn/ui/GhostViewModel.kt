package family.ghost.vpn.ui

import android.app.Application
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.wireguard.android.backend.Tunnel
import family.ghost.vpn.data.InviteException
import family.ghost.vpn.data.ProductConfig
import family.ghost.vpn.data.ProfileStore
import family.ghost.vpn.data.enrollDevice
import family.ghost.vpn.data.publicIp
import family.ghost.vpn.data.redeemInvite
import family.ghost.vpn.data.requestPinned
import family.ghost.vpn.data.speedTest
import family.ghost.vpn.util.parseInvite
import family.ghost.vpn.util.parseWgConfig
import family.ghost.vpn.vpn.TunnelController
import family.ghost.vpn.widget.GhostWidget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.InetAddress
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

enum class Phase { Idle, Connecting, Connected, Disconnecting, Error }

data class Peer(
    val clientId: String,
    val name: String,
    val bytes: Long,
    val online: Boolean,
    val blocked: Boolean,
)

data class UiState(
    val phase: Phase = Phase.Idle,
    val name: String = "GhostVPN",
    val location: String = "London, United Kingdom",
    val endpoint: String = "",
    val gateway: String = "",
    val fullTunnel: Boolean = false,
    val pingMs: Int? = null,
    val rx: Long = 0,
    val tx: Long = 0,
    val downBps: Long = 0,
    val upBps: Long = 0,
    val history: List<Float> = emptyList(),
    val connectedAt: Long = 0,
    val monthBytes: Long = 0,
    val message: String? = null,
    val hasProfile: Boolean = false,
    val enrolling: Boolean = false,
    val setupError: String? = null,
    val serverReady: Boolean = false,
    // Settings
    val autoConnect: Boolean = true,
    val publicWifi: Boolean = true,
    val killSwitch: Boolean = false,
    val ghostMode: Boolean = false,
    val adBlock: Boolean = true,
    val startOnBoot: Boolean = false,
    val dataAlerts: Boolean = true,
    val dataAlertGb: Int = 10,
    val gamingMode: Boolean = false,
    val askKillSwitch: Boolean = false,
    val askBoot: Boolean = false,
    // Server counters (GET /v1/stats)
    val online: Int? = null,
    val blocked: Long? = null,
    val queries: Long? = null,
    // Leak check
    val leakChecking: Boolean = false,
    val ipHidden: Boolean? = null,
    val dnsHidden: Boolean? = null,
    val seenIp: String = "",
    // Speed test
    val speedRunning: Boolean = false,
    val speedDown: Double? = null,
    val speedUp: Double? = null,
    val speedPing: Int? = null,
    // Admin
    val adminUnlocked: Boolean = false,
    val peers: List<Peer> = emptyList(),
    val adminBusy: Boolean = false,
    val adminError: String? = null,
) {
    val connected get() = phase == Phase.Connected
    val sessionBytes get() = rx + tx
}

const val DOWNLOAD_LINK = "https://github.com/GhostFaceModz/GhostVPN/releases/latest"

class GhostViewModel(app: Application) : AndroidViewModel(app) {
    private val store = ProfileStore(app)
    private val controller = TunnelController.get(app)
    private val product = ProductConfig.load(app)
    private val _state = MutableStateFlow(readInitial())
    val state: StateFlow<UiState> = _state
    private var autoStarted = false
    private var lastRx = -1L
    private var lastTx = -1L
    private var lastSample = 0L

    init {
        controller.listener = { tunnelState ->
            if (tunnelState == Tunnel.State.UP) {
                markConnected()
            } else {
                store.connectedAt = 0
                _state.update { it.copy(phase = Phase.Idle, connectedAt = 0, downBps = 0, upBps = 0) }
            }
            pushWidget()
        }
        if (controller.state() == Tunnel.State.UP) markConnected()
        viewModelScope.launch(Dispatchers.IO) {
            var tick = 0
            while (isActive) {
                if (_state.value.connected) {
                    sample()
                    if (tick % 3 == 0) _state.update { it.copy(pingMs = ping(it.gateway)) }
                    if (tick % 20 == 0) refreshServerStats()
                    if (tick % 5 == 0) pushWidget()
                }
                tick += 1
                delay(1000)
            }
        }
        viewModelScope.launch(Dispatchers.IO) { refreshServerStats() }
    }

    // ----- Connect, enrol, disconnect -----

    fun connect() {
        if (_state.value.phase == Phase.Connecting) return
        _state.update { it.copy(phase = Phase.Connecting, message = null) }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val config = store.readConfig() ?: enrollFresh()
                controller.up(applyPreferences(config))
                notifyStatus(true)
                markConnected()
                _state.update { it.copy(hasProfile = true, message = null, name = store.name) }
                delay(2500)
                runLeakCheck()
            } catch (error: Exception) {
                _state.update {
                    it.copy(phase = Phase.Error, message = friendlyError(error, "The tunnel didn't come up."))
                }
            }
        }
    }

    private fun markConnected() {
        if (store.connectedAt == 0L) store.connectedAt = System.currentTimeMillis()
        lastRx = -1
        lastTx = -1
        _state.update { it.copy(phase = Phase.Connected, connectedAt = store.connectedAt) }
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

    /** Tapped the orb with no tunnel, or "Try again": enrol, then connect. */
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
        if (!product.ready) throw InviteException("This build isn't linked to the London server yet. Update GhostVPN.")
        val keys = com.wireguard.crypto.KeyPair()
        val session = enrollDevice(product.host, product.port, product.certPin, product.groupCode, keys.publicKey.toBase64(), Build.MODEL ?: "phone")
        val text = buildString {
            append("[Interface]\nPrivateKey = ").append(keys.privateKey.toBase64())
            append("\nAddress = ").append(session.optString("address"))
            append("\nDNS = ").append(session.optString("dns", "10.8.0.1"))
            append("\nMTU = ").append(session.optInt("mtu", 1420)).append("\n\n[Peer]\nPublicKey = ")
            append(session.optString("serverPublicKey"))
            val psk = session.optString("presharedKey")
            if (psk.isNotBlank()) append("\nPresharedKey = ").append(psk)
            append("\nEndpoint = ").append(session.optString("endpoint"))
            append("\nAllowedIPs = ").append(session.optString("allowedIps", "0.0.0.0/0, ::/0"))
            append("\nPersistentKeepalive = ").append(session.optInt("persistentKeepalive", 25)).append('\n')
        }
        store.writeConfig(text, session.optString("serverName", product.serverName))
        return text
    }

    /** Ad blocking picks the DNS server; gaming mode picks a smaller MTU. */
    private fun applyPreferences(config: String): String {
        val dns = if (store.adBlock || store.ghostMode) "10.8.0.1" else "1.1.1.1"
        val mtu = if (store.gamingMode) "1280" else "1420"
        return config.lines().joinToString("\n") { line ->
            when {
                line.trimStart().startsWith("DNS", ignoreCase = true) && line.contains("=") -> "DNS = $dns"
                line.trimStart().startsWith("MTU", ignoreCase = true) && line.contains("=") -> "MTU = $mtu"
                else -> line
            }
        }
    }

    private fun reconnectIfUp() {
        if (!_state.value.connected) return
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val config = store.readConfig() ?: return@launch
                controller.up(applyPreferences(config))
            } catch (error: Exception) {
                _state.update { it.copy(message = friendlyError(error, "Couldn't apply that change.")) }
            }
        }
    }

    fun disconnect() {
        _state.update { it.copy(phase = Phase.Disconnecting) }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                controller.down()
                notifyStatus(false)
                store.connectedAt = 0
                _state.update {
                    it.copy(
                        phase = Phase.Idle, pingMs = null, downBps = 0, upBps = 0, connectedAt = 0,
                        ipHidden = null, dnsHidden = null,
                        message = if (store.killSwitch) {
                            "Disconnected. If Block connections without VPN is on, the phone stays quiet until you connect again."
                        } else {
                            null
                        },
                    )
                }
                pushWidget()
            } catch (error: Exception) {
                _state.update { it.copy(message = error.message ?: "Couldn't close the tunnel.", phase = Phase.Error) }
            }
        }
    }

    // ----- Live numbers -----

    private fun sample() {
        val (rx, tx) = controller.transfer()
        val now = System.currentTimeMillis()
        var down = 0L
        var up = 0L
        if (lastRx >= 0 && now > lastSample) {
            val seconds = (now - lastSample) / 1000.0
            down = ((rx - lastRx).coerceAtLeast(0) / seconds).toLong()
            up = ((tx - lastTx).coerceAtLeast(0) / seconds).toLong()
            addMonthBytes((rx - lastRx).coerceAtLeast(0) + (tx - lastTx).coerceAtLeast(0))
        }
        lastRx = rx
        lastTx = tx
        lastSample = now
        _state.update {
            it.copy(
                rx = rx, tx = tx, downBps = down, upBps = up,
                history = (it.history + (down * 8 / 1e6).toFloat()).takeLast(40),
                monthBytes = store.monthBytes,
            )
        }
    }

    private fun addMonthBytes(delta: Long) {
        val month = SimpleDateFormat("yyyy-MM", Locale.UK).format(Date())
        if (store.monthKey != month) {
            store.monthKey = month
            store.monthBytes = 0
            store.alerted = false
        }
        store.monthBytes = store.monthBytes + delta
        if (store.dataAlerts && !store.alerted && store.monthBytes > store.dataAlertGb * 1_000_000_000L) {
            store.alerted = true
            notifyAlert()
        }
    }

    private fun refreshServerStats() {
        if (!product.ready) return
        try {
            val json = requestPinned(product.host, product.port, product.certPin, "GET", "/v1/stats", null, null)
            _state.update {
                it.copy(
                    online = json.optInt("online"),
                    blocked = if (json.isNull("blocked")) null else json.optLong("blocked"),
                    queries = if (json.isNull("queries")) null else json.optLong("queries"),
                )
            }
        } catch (_: Exception) {
            // Counters are a nice-to-have; the tunnel doesn't depend on them.
        }
    }

    // ----- Leak check and speed test -----

    fun runLeakCheck() {
        if (_state.value.leakChecking) return
        _state.update { it.copy(leakChecking = true) }
        viewModelScope.launch(Dispatchers.IO) {
            val ip = try { publicIp() } catch (_: Exception) { "" }
            val ipHidden = ip.isNotBlank() && ip == product.host
            // AdGuard on the server answers 0.0.0.0 for ad domains. Seeing that proves the
            // phone's DNS goes through the tunnel to our resolver.
            val dnsHidden = try {
                val answer = InetAddress.getByName("doubleclick.net").hostAddress
                answer == "0.0.0.0" || (!store.adBlock && !store.ghostMode && ipHidden)
            } catch (_: Exception) {
                false
            }
            _state.update { it.copy(leakChecking = false, ipHidden = ipHidden, dnsHidden = dnsHidden, seenIp = ip) }
        }
    }

    fun runSpeedTest() {
        if (_state.value.speedRunning || !product.ready) return
        _state.update { it.copy(speedRunning = true) }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val result = speedTest(product.host, product.port, product.certPin)
                _state.update { it.copy(speedRunning = false, speedDown = result.downMbps, speedUp = result.upMbps, speedPing = result.pingMs) }
            } catch (error: Exception) {
                _state.update { it.copy(speedRunning = false, message = friendlyError(error, "The speed test didn't finish.")) }
            }
        }
    }

    // ----- Settings -----

    fun setAutoConnect(enabled: Boolean) { store.autoConnect = enabled; _state.update { it.copy(autoConnect = enabled) } }
    fun setPublicWifi(enabled: Boolean) { store.publicWifi = enabled; _state.update { it.copy(publicWifi = enabled) } }
    fun setDataAlerts(enabled: Boolean) { store.dataAlerts = enabled; store.alerted = false; _state.update { it.copy(dataAlerts = enabled) } }

    fun setAdBlock(enabled: Boolean) {
        store.adBlock = enabled
        _state.update { it.copy(adBlock = enabled) }
        reconnectIfUp()
    }

    fun setGamingMode(enabled: Boolean) {
        store.gamingMode = enabled
        _state.update { it.copy(gamingMode = enabled) }
        reconnectIfUp()
    }

    /** Ghost Mode: ad and tracker blocking on, leak check, and the kill switch prompt. */
    fun setGhostMode(enabled: Boolean) {
        store.ghostMode = enabled
        if (enabled) store.adBlock = true
        _state.update { it.copy(ghostMode = enabled, adBlock = store.adBlock, askKillSwitch = enabled && !store.killSwitch) }
        reconnectIfUp()
        if (enabled && _state.value.connected) runLeakCheck()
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
        _state.update {
            it.copy(askKillSwitch = false, askBoot = false, message = null, phase = if (it.phase == Phase.Error) Phase.Idle else it.phase)
        }
    }

    // ----- Admin -----

    fun unlockAdmin(token: String) {
        store.adminToken = token.trim()
        _state.update { it.copy(adminUnlocked = store.adminToken.isNotBlank()) }
        refreshPeers()
    }

    fun lockAdmin() {
        store.adminToken = ""
        _state.update { it.copy(adminUnlocked = false, peers = emptyList(), adminError = null) }
    }

    fun refreshPeers() {
        if (store.adminToken.isBlank() || !product.ready) return
        _state.update { it.copy(adminBusy = true, adminError = null) }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val json = requestPinned(product.host, product.port, product.certPin, "GET", "/v1/admin/peers", null, store.adminToken)
                val rows = json.optJSONArray("peers")
                val peers = (0 until (rows?.length() ?: 0)).map { index -> peerFrom(rows!!.getJSONObject(index)) }
                _state.update { it.copy(adminBusy = false, peers = peers) }
            } catch (error: Exception) {
                _state.update { it.copy(adminBusy = false, adminError = friendlyError(error, "Couldn't load your network.")) }
            }
        }
    }

    fun kick(clientId: String, block: Boolean) {
        if (store.adminToken.isBlank()) return
        _state.update { it.copy(adminBusy = true) }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val action = if (block) "block" else "kick"
                requestPinned(product.host, product.port, product.certPin, "POST", "/v1/admin/peers/$clientId/$action", JSONObject(), store.adminToken)
            } catch (error: Exception) {
                _state.update { it.copy(adminError = friendlyError(error, "That didn't work.")) }
            }
            refreshPeers()
        }
    }

    private fun peerFrom(row: JSONObject): Peer {
        val seen = row.optString("lastHandshake")
        val online = try {
            val stamp = java.time.Instant.parse(seen).toEpochMilli()
            System.currentTimeMillis() - stamp < 180_000
        } catch (_: Exception) {
            false
        }
        return Peer(
            clientId = row.optString("clientId"),
            name = row.optString("name", "device"),
            bytes = row.optLong("transferRx") + row.optLong("transferTx"),
            online = online,
            blocked = row.optBoolean("blocked"),
        )
    }

    // ----- Deep links (ghostvpn://) and notifications -----

    fun importText(text: String) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val trimmed = text.trim()
                val invite = parseInvite(trimmed) ?: throw InviteException("That isn't a GhostVPN invite.")
                val (config, name) = redeemInvite(invite, Build.MODEL ?: "android")
                if (!parseWgConfig(config).valid) throw InviteException("The server didn't return a tunnel.")
                store.writeConfig(config, name)
                _state.update { it.copy(hasProfile = true, name = name, message = null) }
            } catch (error: Exception) {
                _state.update { it.copy(message = friendlyError(error, "That invite didn't work.")) }
            }
        }
    }

    private fun notifyStatus(up: Boolean) {
        val context = getApplication<Application>()
        val manager = context.getSystemService(android.app.NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) {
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

    private fun notifyAlert() {
        val context = getApplication<Application>()
        val manager = context.getSystemService(android.app.NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(android.app.NotificationChannel("alerts", "Data alerts", android.app.NotificationManager.IMPORTANCE_DEFAULT))
        }
        val notification = androidx.core.app.NotificationCompat.Builder(context, "alerts")
            .setSmallIcon(family.ghost.vpn.R.drawable.ic_stat_ghost)
            .setContentTitle("Data alert")
            .setContentText("GhostVPN passed ${store.dataAlertGb} GB this month.")
            .build()
        manager.notify(8, notification)
    }

    private fun pushWidget() {
        val s = _state.value
        GhostWidget.push(getApplication(), s.connected, s.name, s.pingMs, s.sessionBytes, s.ghostMode)
    }

    private fun readInitial(): UiState {
        val summary = store.readConfig()?.let { parseWgConfig(it) }
        return UiState(
            name = store.name,
            location = product.location.ifBlank { "London, United Kingdom" },
            endpoint = summary?.endpoint.orEmpty(),
            gateway = summary?.gateway.orEmpty(),
            fullTunnel = summary?.fullTunnel == true,
            hasProfile = summary?.valid == true,
            serverReady = product.ready,
            autoConnect = store.autoConnect,
            publicWifi = store.publicWifi,
            killSwitch = store.killSwitch,
            ghostMode = store.ghostMode,
            adBlock = store.adBlock,
            startOnBoot = store.startOnBoot,
            dataAlerts = store.dataAlerts,
            dataAlertGb = store.dataAlertGb,
            gamingMode = store.gamingMode,
            monthBytes = store.monthBytes,
            adminUnlocked = store.adminToken.isNotBlank(),
        )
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
