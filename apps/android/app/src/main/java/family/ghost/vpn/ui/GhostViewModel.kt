package family.ghost.vpn.ui

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.wireguard.android.backend.Tunnel
import family.ghost.vpn.BuildConfig
import family.ghost.vpn.MainActivity
import family.ghost.vpn.R
import family.ghost.vpn.data.Achievements
import family.ghost.vpn.data.AppEntry
import family.ghost.vpn.data.AppTraffic
import family.ghost.vpn.data.Progress
import family.ghost.vpn.data.Traffic
import family.ghost.vpn.data.geoLookup
import family.ghost.vpn.overlay.PingOverlayService
import family.ghost.vpn.tools.Breach
import family.ghost.vpn.tools.EmailVerdict
import family.ghost.vpn.tools.GameApp
import family.ghost.vpn.tools.GameBoost
import family.ghost.vpn.tools.LinkCheck
import family.ghost.vpn.tools.LinkVerdict
import family.ghost.vpn.tools.PasswordVerdict
import family.ghost.vpn.tools.PermScan
import family.ghost.vpn.tools.RiskyApp
import family.ghost.vpn.tools.WifiNetwork
import family.ghost.vpn.tools.WifiScan
import family.ghost.vpn.vpn.Schedule
import family.ghost.vpn.vpn.VpnStatus
import family.ghost.vpn.data.DeviceAuth
import family.ghost.vpn.data.InviteException
import family.ghost.vpn.data.ProductConfig
import family.ghost.vpn.data.ProfileStore
import family.ghost.vpn.data.Release
import family.ghost.vpn.data.ServerEntry
import family.ghost.vpn.data.Updater
import family.ghost.vpn.data.enrollDevice
import family.ghost.vpn.data.launchableApps
import family.ghost.vpn.data.publicIpAny
import family.ghost.vpn.data.redeemInvite
import family.ghost.vpn.data.requestPinned
import family.ghost.vpn.data.speedTest
import family.ghost.vpn.util.InviteLink
import family.ghost.vpn.util.parseInvite
import family.ghost.vpn.util.parseWebInvite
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
import java.io.File
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

enum class Phase { Idle, Connecting, Connected, Disconnecting, Error }

enum class Quality(val label: String, val bars: Int) { Excellent("Excellent", 4), Good("Good", 3), Fair("Fair", 2), Poor("Poor", 1), Unknown("Checking", 0) }

data class Peer(
    val clientId: String,
    val name: String,
    val bytes: Long,
    val online: Boolean,
    val blocked: Boolean,
    val displayName: String = "",
    val avatar: String = "ghost",
    val admin: Boolean = false,
    val capGb: Double = 0.0,
    val monthBytes: Long = 0,
    val capped: Boolean = false,
    val you: Boolean = false,
    val address: String = "",
    val paused: Boolean = false,
    val banned: Boolean = false,
) {
    val title get() = displayName.ifBlank { name }
}

data class ServerView(val entry: ServerEntry, val pingMs: Int? = null, val checking: Boolean = false)

data class UpdateState(
    val checking: Boolean = false,
    val latest: Release? = null,
    val upToDate: Boolean = false,
    val progress: Float? = null,
    val error: String? = null,
)

data class PendingInvite(val prefix: String, val label: String, val expiresAt: Double?, val uses: Int, val maxUses: Int, val expired: Boolean)

data class NewInvite(val label: String, val url: String, val deepLink: String, val message: String, val expiresAt: Double?)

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
    val reconnecting: Boolean = false,
    val handshakeAgeSec: Long? = null,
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
    val dropAlerts: Boolean = true,
    val theme: String = "violet",
    val appLock: Boolean = false,
    val askKillSwitch: Boolean = false,
    val askBoot: Boolean = false,
    val tourDone: Boolean = true,
    // Split tunnelling
    val excludedApps: Set<String> = emptySet(),
    val apps: List<AppEntry> = emptyList(),
    val appsLoading: Boolean = false,
    // Servers
    val servers: List<ServerView> = emptyList(),
    val serverId: String = "london",
    // Server counters (GET /v1/stats)
    val online: Int? = null,
    val blocked: Long? = null,
    val queries: Long? = null,
    val blockedSeries: List<Int> = emptyList(),
    // History (stored on this phone)
    val usageDaily: List<Pair<String, Long>> = emptyList(),
    val usageMonthly: List<Pair<String, Long>> = emptyList(),
    val adsDaily: List<Pair<String, Long>> = emptyList(),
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
    // This device's profile on the server
    val myName: String = "",
    val myAvatar: String = "ghost",
    val deviceAdmin: Boolean = false,
    // One-tap invites (admin devices)
    val invites: List<PendingInvite> = emptyList(),
    val inviteBusy: Boolean = false,
    val inviteError: String? = null,
    val newInvite: NewInvite? = null,
    // Bumps each time an invite was redeemed, so the screen can connect straight away.
    val joinedTick: Int = 0,
    // Admin
    val adminUnlocked: Boolean = false,
    val peers: List<Peer> = emptyList(),
    val adminBusy: Boolean = false,
    val adminError: String? = null,
    // Updates
    val update: UpdateState = UpdateState(),
    val installFile: String? = null,
    val version: String = BuildConfig.VERSION_NAME,
    // 1.6: live map
    val homeLat: Double? = null,
    val homeLon: Double? = null,
    val homeCity: String = "",
    // DNS and family filters
    val dnsMode: String = "ghost",
    val customDns: String = "",
    val familyFilter: Boolean = false,
    val safeSearch: Boolean = false,
    val malwareFilter: Boolean = true,
    val filtersBusy: Boolean = false,
    // Speed boost, schedule, overlay
    val speedBoost: Boolean = false,
    val mtu: Int = 1420,
    val scheduleOn: Boolean = false,
    val scheduleStart: Int = 22 * 60,
    val scheduleEnd: Int = 7 * 60,
    val overlay: Boolean = false,
    // Achievements and per-app traffic
    val achievements: Set<String> = emptySet(),
    val trafficAccess: Boolean = false,
    val trafficRange: Int = 0,
    val appTraffic: List<AppTraffic> = emptyList(),
    val trafficLoading: Boolean = false,
    val toast: String? = null,
    // Set by an admin on the server
    val myPaused: Boolean = false,
    val myBanned: Boolean = false,
    // 1.7 Tools
    val linkInput: String = "",
    val linkBusy: Boolean = false,
    val linkVerdict: LinkVerdict? = null,
    val wifiAccess: Boolean = false,
    val wifiBusy: Boolean = false,
    val wifiCurrent: WifiNetwork? = null,
    val wifiNearby: List<WifiNetwork> = emptyList(),
    val permsBusy: Boolean = false,
    val permsIncludeSystem: Boolean = false,
    val riskyApps: List<RiskyApp> = emptyList(),
    val breachBusy: Boolean = false,
    val breachError: String? = null,
    val breachEmail: String = "",
    val passwordVerdict: PasswordVerdict? = null,
    val emailVerdict: EmailVerdict? = null,
    val gamesBusy: Boolean = false,
    val games: List<GameApp> = emptyList(),
    val boostOn: Boolean = false,
    val boostGame: GameApp? = null,
    val dndAccess: Boolean = false,
    val boostRestoreOverlay: Boolean = false,
    val boostRestoreGaming: Boolean = false,
) {
    val connected get() = phase == Phase.Connected
    val sessionBytes get() = rx + tx
    val quality: Quality
        get() = when {
            !connected -> Quality.Unknown
            reconnecting -> Quality.Poor
            pingMs == null -> Quality.Unknown
            pingMs < 60 -> Quality.Excellent
            pingMs < 120 -> Quality.Good
            pingMs < 220 -> Quality.Fair
            else -> Quality.Poor
        }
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
    private var lastLeak = 0L
    private var failedPings = 0

    init {
        Ghost.theme = GhostTheme.of(store.theme)
        controller.listener = { tunnelState ->
            if (tunnelState == Tunnel.State.UP) {
                markConnected()
            } else {
                val wasUp = _state.value.connected
                store.connectedAt = 0
                _state.update { it.copy(phase = Phase.Idle, connectedAt = 0, downBps = 0, upBps = 0, pingMs = null, ipHidden = null, dnsHidden = null) }
                // Dropped by the system (not by the user): say so and bring it back.
                if (wasUp && store.wantOn) handleDrop("The tunnel closed unexpectedly.")
            }
            pushWidget()
        }
        if (controller.state() == Tunnel.State.UP) markConnected()
        viewModelScope.launch(Dispatchers.IO) {
            var tick = 0
            while (isActive) {
                if (_state.value.connected) {
                    sample()
                    if (tick % 3 == 0) checkHealth()
                    if (tick % 20 == 0) refreshServerStats()
                    if (tick % 5 == 0) pushWidget()
                    val leakEvery = if (_state.value.ipHidden == true) 300_000L else 20_000L
                    if (System.currentTimeMillis() - lastLeak > leakEvery) runLeakCheck()
                }
                tick += 1
                delay(1000)
            }
        }
        viewModelScope.launch(Dispatchers.IO) {
            refreshServerStats()
            refreshHistory()
            refreshMe()
            pingServers()
            refreshGeo()
            checkAchievements()
        }
        try { Schedule.apply(app) } catch (_: Exception) {}
        if (store.overlay && android.provider.Settings.canDrawOverlays(app)) {
            try { PingOverlayService.start(app) } catch (_: Exception) {}
        }
    }

    // ----- Connect, enrol, disconnect -----

    fun connect() {
        if (_state.value.phase == Phase.Connecting) return
        _state.update { it.copy(phase = Phase.Connecting, message = null) }
        store.wantOn = true
        viewModelScope.launch(Dispatchers.IO) {
            try {
                if (store.readConfig() == null) enrollFresh()
                controller.up(store.effectiveConfig() ?: throw InviteException("The tunnel isn't set up yet."))
                notifyStatus(true)
                markConnected()
                store.connects = store.connects + 1
                _state.update { it.copy(hasProfile = true, message = null, name = store.name, mtu = store.mtu()) }
                refreshMe()
                checkAchievements()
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
        failedPings = 0
        lastLeak = System.currentTimeMillis() - 17_000L // first leak check ~3s after connecting
        _state.update { it.copy(phase = Phase.Connected, connectedAt = store.connectedAt, reconnecting = false) }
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
        is InviteException ->
            if (error.message?.contains("no longer accepted") == true) "This version of GhostVPN can't join the server any more. Download the latest GhostVPN from the Releases page, then open it."
            else error.message ?: fallback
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
        val summary = parseWgConfig(text)
        _state.update { it.copy(gateway = summary.gateway, endpoint = summary.endpoint, fullTunnel = summary.fullTunnel) }
        return text
    }

    private fun reconnectIfUp() {
        if (!_state.value.connected) return
        viewModelScope.launch(Dispatchers.IO) {
            try {
                controller.up(store.effectiveConfig() ?: return@launch)
            } catch (error: Exception) {
                _state.update { it.copy(message = friendlyError(error, "Couldn't apply that change.")) }
            }
        }
    }

    fun disconnect() {
        store.wantOn = false
        _state.update { it.copy(phase = Phase.Disconnecting, reconnecting = false) }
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

    // ----- Health: ping, handshake, drops and auto-reconnect -----

    private fun checkHealth() {
        val ping = ping(_state.value.gateway.ifBlank { "10.8.0.1" })
        val age = controller.handshakeAgeMs()
        failedPings = if (ping == null) failedPings + 1 else 0
        _state.update { it.copy(pingMs = ping ?: it.pingMs.takeIf { failedPings < 3 }, handshakeAgeSec = age?.div(1000)) }
        val since = System.currentTimeMillis() - store.connectedAt
        // WireGuard re-handshakes every two minutes while traffic flows (keepalive is 25s).
        val stale = age != null && age > 185_000L
        val silent = failedPings >= 4 && (age == null || age > 150_000L)
        if (since > 30_000L && (stale || silent) && !_state.value.reconnecting) {
            handleDrop("The connection to London went quiet.")
        } else if (_state.value.reconnecting && ping != null && (age ?: 0) < 150_000L) {
            _state.update { it.copy(reconnecting = false) }
            notifyDrop(back = true)
        }
    }

    private fun handleDrop(reason: String) {
        _state.update { it.copy(reconnecting = true, message = null) }
        notifyDrop(back = false, reason = reason)
        viewModelScope.launch(Dispatchers.IO) {
            var attempt = 0
            while (store.wantOn && attempt < 6) {
                delay(listOf(1500L, 3000L, 5000L, 10_000L, 20_000L, 30_000L)[attempt])
                attempt += 1
                try {
                    if (android.net.VpnService.prepare(getApplication()) != null) break
                    controller.up(store.effectiveConfig() ?: break)
                    delay(4000)
                    if (ping(_state.value.gateway.ifBlank { "10.8.0.1" }) != null) {
                        markConnected()
                        notifyDrop(back = true)
                        return@launch
                    }
                } catch (_: Exception) {
                }
            }
            _state.update { it.copy(reconnecting = false) }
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
            val dRx = (rx - lastRx).coerceAtLeast(0)
            val dTx = (tx - lastTx).coerceAtLeast(0)
            down = (dRx / seconds).toLong()
            up = (dTx / seconds).toLong()
            addMonthBytes(dRx + dTx)
            store.addUsage(dRx + dTx)
        }
        lastRx = rx
        lastTx = tx
        lastSample = now
        if (!store.nightOwl && Calendar.getInstance().get(Calendar.HOUR_OF_DAY) in 0..3) {
            store.nightOwl = true
            checkAchievements()
        }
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
            val series = json.optJSONArray("blockedSeries")
            val blockedSeries = (0 until (series?.length() ?: 0)).map { series!!.optInt(it) }
            if (json.optString("timeUnits") == "hours" && blockedSeries.isNotEmpty()) {
                val hoursToday = Calendar.getInstance().get(Calendar.HOUR_OF_DAY) + 1
                store.recordAdsToday(blockedSeries.takeLast(hoursToday).sum().toLong())
            }
            _state.update {
                it.copy(
                    online = json.optInt("online"),
                    blocked = if (json.isNull("blocked")) null else json.optLong("blocked"),
                    queries = if (json.isNull("queries")) null else json.optLong("queries"),
                    blockedSeries = blockedSeries,
                )
            }
            refreshHistory()
        } catch (_: Exception) {
            // Counters are a nice-to-have; the tunnel doesn't depend on them.
        }
    }

    private fun refreshHistory() {
        _state.update {
            it.copy(
                usageDaily = store.daily("usageDaily", 14),
                usageMonthly = store.monthly("usageDaily", 6),
                adsDaily = store.daily("adsDaily", 14),
            )
        }
    }

    // ----- Servers -----

    fun pingServers() {
        _state.update { s -> s.copy(servers = product.servers.map { ServerView(it, checking = true) }) }
        viewModelScope.launch(Dispatchers.IO) {
            val views = product.servers.map { entry -> ServerView(entry, tcpRtt(entry.host, entry.port)) }
            _state.update { it.copy(servers = views) }
        }
    }

    fun selectServer(id: String) {
        if (id == store.serverId) return
        store.serverId = id
        _state.update { it.copy(serverId = id) }
    }

    // ----- Leak check and speed test -----

    fun runLeakCheck() {
        if (_state.value.leakChecking) return
        lastLeak = System.currentTimeMillis()
        _state.update { it.copy(leakChecking = true) }
        viewModelScope.launch(Dispatchers.IO) {
            var ip = ""
            var ipHidden = false
            // Two signals, retried because the first seconds after connecting can fail:
            // 1) the public IPv4 the internet sees equals the London server;
            // 2) our own API sees the request arrive from inside the server (through the tunnel).
            for (attempt in 0 until 4) {
                ip = publicIpAny()
                val inTunnel = try {
                    requestPinned(product.host, product.port, product.certPin, "GET", "/v1/whoami", null, null).optBoolean("inTunnel")
                } catch (_: Exception) {
                    false
                }
                ipHidden = (ip.isNotBlank() && ip == product.host) || inTunnel
                if (ipHidden || !_state.value.connected) break
                delay(3000)
            }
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
                store.speedTests = store.speedTests + 1
                _state.update { it.copy(speedRunning = false, speedDown = result.downMbps, speedUp = result.upMbps, speedPing = result.pingMs) }
                checkAchievements()
            } catch (error: Exception) {
                _state.update { it.copy(speedRunning = false, message = friendlyError(error, "The speed test didn't finish.")) }
            }
        }
    }

    // ----- Settings -----

    fun setAutoConnect(enabled: Boolean) { store.autoConnect = enabled; _state.update { it.copy(autoConnect = enabled) } }
    fun setPublicWifi(enabled: Boolean) { store.publicWifi = enabled; _state.update { it.copy(publicWifi = enabled) } }
    fun setDataAlerts(enabled: Boolean) { store.dataAlerts = enabled; store.alerted = false; _state.update { it.copy(dataAlerts = enabled) } }
    fun setDataAlertGb(gb: Int) { store.dataAlertGb = gb; store.alerted = false; _state.update { it.copy(dataAlertGb = gb) } }
    fun setDropAlerts(enabled: Boolean) { store.dropAlerts = enabled; _state.update { it.copy(dropAlerts = enabled) } }
    fun setAppLock(enabled: Boolean) { store.appLock = enabled; _state.update { it.copy(appLock = enabled) } }
    fun finishTour() { store.tourDone = true; _state.update { it.copy(tourDone = true) } }

    fun setTheme(id: String) {
        store.theme = id
        Ghost.theme = GhostTheme.of(id)
        _state.update { it.copy(theme = id) }
        checkAchievements()
    }

    fun setAdBlock(enabled: Boolean) {
        store.adBlock = enabled
        _state.update { it.copy(adBlock = enabled) }
        reconnectIfUp()
        // With per-device filters on the server, ad blocking is part of them too.
        if (store.familyFilter || store.safeSearch) pushFilters()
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

    // ----- Split tunnelling -----

    fun loadApps() {
        if (_state.value.apps.isNotEmpty() || _state.value.appsLoading) return
        _state.update { it.copy(appsLoading = true) }
        viewModelScope.launch(Dispatchers.IO) {
            val apps = try { launchableApps(getApplication()) } catch (_: Exception) { emptyList() }
            _state.update { it.copy(apps = apps, appsLoading = false) }
        }
    }

    fun setExcluded(packageName: String, excluded: Boolean) {
        val next = if (excluded) store.excludedApps + packageName else store.excludedApps - packageName
        store.excludedApps = next
        _state.update { it.copy(excludedApps = next) }
    }

    /** Apply the app list (one reconnect, not one per tap). */
    fun applySplitTunnel() = reconnectIfUp()

    // ----- This device's profile, and admin -----

    private fun signed(method: String, path: String) = DeviceAuth.headers(store.readConfig(), method, path)

    private fun adminCall(method: String, path: String, body: JSONObject?): JSONObject {
        val s = _state.value
        return if (s.deviceAdmin) {
            requestPinned(product.host, product.port, product.certPin, method, path, body, null, signed(method, path))
        } else {
            requestPinned(product.host, product.port, product.certPin, method, path, body, store.adminToken)
        }
    }

    fun refreshMe() {
        if (!product.ready || store.readConfig() == null) return
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val me = requestPinned(product.host, product.port, product.certPin, "GET", "/v1/me", null, null, signed("GET", "/v1/me"))
                val admin = me.optBoolean("admin")
                _state.update {
                    it.copy(
                        myName = me.optString("displayName"), myAvatar = me.optString("avatar", "ghost"),
                        deviceAdmin = admin, adminUnlocked = admin || store.adminToken.isNotBlank(),
                        myPaused = me.optBoolean("paused"), myBanned = me.optBoolean("banned"),
                    )
                }
                if (admin) refreshPeers()
            } catch (_: Exception) {
                // Older server or offline: the token path still works.
            }
        }
    }

    fun saveProfile(displayName: String, avatar: String) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val body = JSONObject().put("displayName", displayName.trim().take(32)).put("avatar", avatar)
                val me = requestPinned(product.host, product.port, product.certPin, "POST", "/v1/me", body, null, signed("POST", "/v1/me"))
                _state.update { it.copy(myName = me.optString("displayName"), myAvatar = me.optString("avatar", "ghost")) }
            } catch (error: Exception) {
                _state.update { it.copy(message = friendlyError(error, "Couldn't save your profile.")) }
            }
        }
    }

    fun unlockAdmin(token: String) {
        store.adminToken = token.trim()
        _state.update { it.copy(adminUnlocked = it.deviceAdmin || store.adminToken.isNotBlank()) }
        refreshPeers()
    }

    fun lockAdmin() {
        store.adminToken = ""
        _state.update { it.copy(adminUnlocked = it.deviceAdmin, peers = if (it.deviceAdmin) it.peers else emptyList(), adminError = null) }
    }

    fun refreshPeers() {
        val s = _state.value
        if ((!s.deviceAdmin && store.adminToken.isBlank()) || !product.ready) return
        _state.update { it.copy(adminBusy = true, adminError = null) }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val json = adminCall("GET", "/v1/admin/peers", null)
                val rows = json.optJSONArray("peers")
                val peers = (0 until (rows?.length() ?: 0)).map { index -> peerFrom(rows!!.getJSONObject(index)) }
                _state.update { it.copy(adminBusy = false, peers = peers) }
            } catch (error: Exception) {
                _state.update { it.copy(adminBusy = false, adminError = friendlyError(error, "Couldn't load your network.")) }
            }
        }
    }

    fun kick(clientId: String, block: Boolean) {
        _state.update { it.copy(adminBusy = true) }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                adminCall("POST", "/v1/admin/peers/$clientId/${if (block) "block" else "kick"}", JSONObject())
            } catch (error: Exception) {
                _state.update { it.copy(adminError = friendlyError(error, "That didn't work.")) }
            }
            refreshPeers()
        }
    }

    /** Admin: rename, avatar, monthly cap (0 = none) and promote/demote. */
    fun editPeer(clientId: String, displayName: String?, avatar: String?, capGb: Double?, admin: Boolean?) {
        _state.update { it.copy(adminBusy = true) }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val body = JSONObject()
                displayName?.let { body.put("displayName", it.trim().take(32)) }
                avatar?.let { body.put("avatar", it) }
                capGb?.let { body.put("capGb", it) }
                admin?.let { body.put("admin", it) }
                adminCall("POST", "/v1/admin/peers/$clientId/profile", body)
            } catch (error: Exception) {
                _state.update { it.copy(adminError = friendlyError(error, "Couldn't save that.")) }
            }
            refreshPeers()
            refreshMe()
        }
    }

    private fun peerFrom(row: JSONObject): Peer {
        val seen = row.optString("lastHandshake")
        val online = if (row.has("online")) row.optBoolean("online") else try {
            System.currentTimeMillis() - java.time.Instant.parse(seen).toEpochMilli() < 180_000
        } catch (_: Exception) {
            false
        }
        return Peer(
            clientId = row.optString("clientId"),
            name = row.optString("name", "device"),
            bytes = row.optLong("transferRx") + row.optLong("transferTx"),
            online = online,
            blocked = row.optBoolean("blocked"),
            displayName = row.optString("displayName"),
            avatar = row.optString("avatar", "ghost"),
            admin = row.optBoolean("admin"),
            capGb = row.optDouble("capGb", 0.0).let { if (it.isNaN()) 0.0 else it },
            monthBytes = row.optLong("monthBytes"),
            capped = row.optBoolean("capped"),
            you = row.optBoolean("you"),
            address = row.optString("address"),
            paused = row.optBoolean("paused"),
            banned = row.optBoolean("banned"),
        )
    }

    /** Admin: disconnect / resume / ban / unban. Reversible; the device and its config stay. */
    fun peerAction(clientId: String, action: String) {
        _state.update { it.copy(adminBusy = true) }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                adminCall("POST", "/v1/admin/peers/$clientId/$action", JSONObject())
                val title = _state.value.peers.firstOrNull { it.clientId == clientId }?.title ?: "Device"
                val done = when (action) { "disconnect" -> "disconnected"; "resume" -> "can connect again"; "ban" -> "banned"; "unban" -> "unbanned"; else -> "updated" }
                _state.update { it.copy(toast = "$title $done") }
            } catch (error: Exception) {
                _state.update { it.copy(adminError = friendlyError(error, "That didn't work.")) }
            }
            refreshPeers()
        }
    }

    // ----- 1.6: DNS and family filters -----

    fun setDns(mode: String, custom: String) {
        store.dnsMode = mode
        if (mode == "custom") store.customDns = custom.trim()
        _state.update { it.copy(dnsMode = mode, customDns = store.customDns) }
        reconnectIfUp()
    }

    fun setFilters(family: Boolean, safeSearch: Boolean, malware: Boolean) {
        store.familyFilter = family
        store.safeSearch = safeSearch
        store.malwareFilter = malware
        // Filters live on the GhostVPN resolver, so they need GhostDNS.
        if ((family || safeSearch) && store.dnsMode != "ghost") store.dnsMode = "ghost"
        _state.update { it.copy(familyFilter = family, safeSearch = safeSearch, malwareFilter = malware, dnsMode = store.dnsMode) }
        reconnectIfUp()
        pushFilters()
        checkAchievements()
    }

    private fun pushFilters() {
        if (!product.ready || store.readConfig() == null) return
        _state.update { it.copy(filtersBusy = true) }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val body = JSONObject().put("adblock", store.adBlock || store.ghostMode).put("family", store.familyFilter)
                    .put("safeSearch", store.safeSearch).put("malware", store.malwareFilter)
                requestPinned(product.host, product.port, product.certPin, "POST", "/v1/me/filters", body, null, signed("POST", "/v1/me/filters"))
                _state.update { it.copy(filtersBusy = false) }
            } catch (error: Exception) {
                _state.update { it.copy(filtersBusy = false, toast = "Filters saved here; the server will pick them up when it's reachable.") }
            }
        }
    }

    // ----- Speed boost, schedule, overlay -----

    fun setSpeedBoost(enabled: Boolean) {
        store.speedBoost = enabled
        _state.update { it.copy(speedBoost = enabled, mtu = store.mtu()) }
        reconnectIfUp()
        checkAchievements()
    }

    fun setSchedule(on: Boolean, start: Int, end: Int) {
        store.scheduleOn = on
        store.scheduleStart = start
        store.scheduleEnd = end
        _state.update { it.copy(scheduleOn = on, scheduleStart = start, scheduleEnd = end) }
        try { Schedule.apply(getApplication()) } catch (_: Exception) {}
        checkAchievements()
    }

    fun setOverlay(on: Boolean) {
        store.overlay = on
        _state.update { it.copy(overlay = on) }
        try {
            if (on) PingOverlayService.start(getApplication()) else PingOverlayService.stop(getApplication())
        } catch (_: Exception) {
            _state.update { it.copy(overlay = false, toast = "Couldn't open the overlay.") }
            store.overlay = false
        }
        if (on) { store.overlayUsed = true; checkAchievements() }
    }

    // ----- Per-app traffic -----

    fun loadTraffic(range: Int = _state.value.trafficRange) {
        val app = getApplication<Application>()
        val access = Traffic.hasAccess(app)
        _state.update { it.copy(trafficAccess = access, trafficRange = range, trafficLoading = access) }
        if (!access) return
        viewModelScope.launch(Dispatchers.IO) {
            val (start, end) = when (range) { 1 -> Traffic.range(1, 1); 2 -> Traffic.range(6, 7); else -> Traffic.range(0, 1) }
            val rows = try { Traffic.byApp(app, start, end, 8) } catch (_: Exception) { emptyList() }
            _state.update { it.copy(appTraffic = rows, trafficLoading = false) }
        }
    }

    // ----- Live map -----

    /** Where "you" are on the map. Looked up only while the tunnel is off (otherwise it's London). */
    fun refreshGeo() {
        if (_state.value.connected || controller.state() == Tunnel.State.UP) return
        val spot = try { geoLookup() } catch (_: Exception) { null } ?: return
        store.homeLat = spot.lat.toFloat()
        store.homeLon = spot.lon.toFloat()
        store.homeCity = spot.city
        _state.update { it.copy(homeLat = spot.lat, homeLon = spot.lon, homeCity = spot.city) }
    }

    // ----- Achievements -----

    fun noteInvite() {
        store.invitesShared = store.invitesShared + 1
        checkAchievements()
    }

    fun checkAchievements() {
        val daily = store.daily("usageDaily", 60)
        val progress = Progress(
            connects = store.connects,
            totalBytes = daily.sumOf { it.second },
            adsBlocked = _state.value.blocked ?: 0,
            streakDays = Achievements.streak(daily),
            speedTests = store.speedTests,
            invites = store.invitesShared,
            nightOwl = store.nightOwl,
            overlay = store.overlayUsed,
            scheduled = store.scheduleOn,
            family = store.familyFilter,
            themed = store.theme != "violet",
            boosted = store.speedBoost,
        )
        val have = store.achievements
        val fresh = Achievements.unlocked(progress) - have
        if (fresh.isEmpty()) {
            if (_state.value.achievements != have) _state.update { it.copy(achievements = have) }
            return
        }
        val all = have + fresh
        store.achievements = all
        val first = Achievements.all.firstOrNull { it.id in fresh }
        _state.update { it.copy(achievements = all, toast = first?.let { a -> "${a.emoji} Achievement unlocked: ${a.title}" } ?: it.toast) }
    }

    fun toastShown() = _state.update { it.copy(toast = null) }

    // ----- Backup and restore -----

    fun exportBackup(includeKey: Boolean): String = store.exportJson(includeKey)

    fun importBackup(text: String) {
        try {
            val withKey = store.importJson(text)
            Ghost.theme = GhostTheme.of(store.theme)
            val fresh = readInitial()
            _state.update { s ->
                fresh.copy(
                    phase = s.phase, connectedAt = s.connectedAt, rx = s.rx, tx = s.tx, pingMs = s.pingMs, history = s.history,
                    peers = s.peers, deviceAdmin = s.deviceAdmin, myName = s.myName, myAvatar = s.myAvatar,
                    online = s.online, blocked = s.blocked, queries = s.queries, blockedSeries = s.blockedSeries,
                    usageDaily = s.usageDaily, usageMonthly = s.usageMonthly, adsDaily = s.adsDaily, servers = s.servers,
                    adminUnlocked = s.deviceAdmin || store.adminToken.isNotBlank(),
                    toast = if (withKey) "Restored, including this device's key" else "Settings restored",
                )
            }
            try { Schedule.apply(getApplication()) } catch (_: Exception) {}
            reconnectIfUp()
            if (withKey) refreshMe()
        } catch (error: Exception) {
            _state.update { it.copy(toast = error.message ?: "That backup couldn't be read.") }
        }
    }

    // ----- 1.7 Tools -----

    fun checkLink(raw: String) {
        _state.update { it.copy(linkInput = raw, linkBusy = true, linkVerdict = null) }
        viewModelScope.launch(Dispatchers.IO) {
            val verdict = try { LinkCheck.check(getApplication(), raw) } catch (error: Exception) {
                family.ghost.vpn.tools.LinkCheck.inspect(raw)
            }
            _state.update { it.copy(linkBusy = false, linkVerdict = verdict, linkInput = raw) }
        }
    }

    fun scanWifi() {
        val app = getApplication<Application>()
        _state.update { it.copy(wifiBusy = true, wifiAccess = hasLocation(app)) }
        viewModelScope.launch(Dispatchers.IO) {
            try { WifiScan.requestScan(app) } catch (_: Exception) {}
            val current = try { WifiScan.current(app) } catch (_: Exception) { null }
            val nearby = try { WifiScan.nearby(app) } catch (_: Exception) { emptyList() }
            _state.update { it.copy(wifiBusy = false, wifiCurrent = current, wifiNearby = nearby, wifiAccess = hasLocation(app)) }
        }
    }

    private fun hasLocation(app: Application): Boolean =
        androidx.core.content.ContextCompat.checkSelfPermission(app, android.Manifest.permission.ACCESS_FINE_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED

    fun loadPerms(includeSystem: Boolean = _state.value.permsIncludeSystem) {
        _state.update { it.copy(permsBusy = true, permsIncludeSystem = includeSystem) }
        viewModelScope.launch(Dispatchers.IO) {
            val rows = try { PermScan.scan(getApplication(), includeSystem) } catch (_: Exception) { emptyList() }
            _state.update { it.copy(permsBusy = false, riskyApps = rows) }
        }
    }

    fun checkPassword(password: String) {
        _state.update { it.copy(breachBusy = true, breachError = null, passwordVerdict = null) }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val verdict = Breach.passwordCount(password)
                _state.update { it.copy(breachBusy = false, passwordVerdict = verdict) }
            } catch (error: Exception) {
                _state.update { it.copy(breachBusy = false, breachError = error.message ?: "The password check didn't finish.") }
            }
        }
    }

    fun checkEmail(email: String) {
        _state.update { it.copy(breachBusy = true, breachError = null, emailVerdict = null, breachEmail = email.trim()) }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val verdict = Breach.emailBreaches(email)
                _state.update { it.copy(breachBusy = false, emailVerdict = verdict) }
            } catch (error: Exception) {
                _state.update { it.copy(breachBusy = false, breachError = error.message ?: "The email check didn't finish.") }
            }
        }
    }

    fun loadGames() {
        if (_state.value.games.isNotEmpty() || _state.value.gamesBusy) {
            _state.update { it.copy(dndAccess = GameBoost.dndAccess(getApplication())) }
            return
        }
        _state.update { it.copy(gamesBusy = true, dndAccess = GameBoost.dndAccess(getApplication())) }
        viewModelScope.launch(Dispatchers.IO) {
            val games = try { GameBoost.games(getApplication()) } catch (_: Exception) { emptyList() }
            _state.update { it.copy(gamesBusy = false, games = games) }
        }
    }

    fun boostGame(packageName: String) {
        val app = getApplication<Application>()
        val game = _state.value.games.firstOrNull { it.packageName == packageName } ?: family.ghost.vpn.tools.GameApp(packageName, packageName)
        val restoreOverlay = store.overlay
        val restoreGaming = store.gamingMode
        val error = GameBoost.start(app, packageName, wantOverlay = true)
        _state.update {
            it.copy(
                boostOn = error == null,
                boostGame = if (error == null) game else it.boostGame,
                boostRestoreOverlay = restoreOverlay,
                boostRestoreGaming = restoreGaming,
                gamingMode = store.gamingMode,
                overlay = store.overlay,
                toast = error,
                dndAccess = GameBoost.dndAccess(app),
            )
        }
        if (error == null) reconnectIfUp()
    }

    fun stopBoost() {
        val s = _state.value
        GameBoost.stop(getApplication(), s.boostRestoreOverlay, s.boostRestoreGaming)
        _state.update {
            it.copy(boostOn = false, boostGame = null, gamingMode = store.gamingMode, overlay = store.overlay, toast = "Boost off. Settings put back.")
        }
        reconnectIfUp()
    }

    fun refreshDnd() = _state.update { it.copy(dndAccess = GameBoost.dndAccess(getApplication())) }

    // ----- Updates -----

    fun checkUpdate() {
        _state.update { it.copy(update = UpdateState(checking = true)) }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val release = Updater.latest()
                val newer = release != null && Updater.newer(release.version, BuildConfig.VERSION_NAME)
                _state.update { it.copy(update = UpdateState(latest = if (newer) release else null, upToDate = !newer)) }
            } catch (error: Exception) {
                _state.update { it.copy(update = UpdateState(error = friendlyError(error, "Couldn't check for updates."))) }
            }
        }
    }

    fun downloadUpdate() {
        val release = _state.value.update.latest ?: return
        _state.update { it.copy(update = it.update.copy(progress = 0f, error = null)) }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val file = Updater.download(getApplication(), release) { p ->
                    _state.update { it.copy(update = it.update.copy(progress = p)) }
                }
                _state.update { it.copy(update = it.update.copy(progress = 1f), installFile = file.absolutePath) }
            } catch (error: Exception) {
                _state.update { it.copy(update = it.update.copy(progress = null, error = friendlyError(error, "The download failed."))) }
            }
        }
    }

    fun installIntent(): Intent? {
        val path = _state.value.installFile ?: return null
        _state.update { it.copy(installFile = null) }
        return Updater.installIntent(getApplication(), File(path))
    }

    // ----- Deep links (ghostvpn://) and notifications -----

    fun importText(text: String) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val trimmed = text.trim()
                val invite = parseInvite(trimmed)
                    ?: parseWebInvite(trimmed)?.let { code ->
                        if (!product.ready) throw InviteException("This build isn't linked to the London server yet. Update GhostVPN.")
                        InviteLink(product.host, product.port, code, product.certPin)
                    }
                    ?: throw InviteException("That isn't a GhostVPN invite.")
                _state.update { it.copy(enrolling = true, setupError = null, message = null) }
                val (config, name) = redeemInvite(invite, Build.MODEL ?: "android")
                if (!parseWgConfig(config).valid) throw InviteException("The server didn't return a tunnel.")
                store.writeConfig(config, name)
                val summary = parseWgConfig(config)
                _state.update {
                    it.copy(
                        enrolling = false, hasProfile = true, name = name, message = null, setupError = null,
                        endpoint = summary.endpoint, gateway = summary.gateway, fullTunnel = summary.fullTunnel,
                        joinedTick = it.joinedTick + 1,
                    )
                }
                refreshMe()
            } catch (error: Exception) {
                _state.update { it.copy(enrolling = false, message = friendlyError(error, "That invite didn't work.")) }
            }
        }
    }

    /** Invite found on the clipboard at first open. Never replaces a tunnel this device already has. */
    fun importClipboard(text: String) {
        if (store.readConfig() != null || _state.value.hasProfile || _state.value.enrolling) return
        importText(text)
    }

    // ----- One-tap invites (admin devices) -----

    private fun inviteFrom(item: JSONObject) = PendingInvite(
        prefix = item.optString("prefix"),
        label = item.optString("label"),
        expiresAt = if (item.isNull("expiresAt")) null else item.optDouble("expiresAt"),
        uses = item.optInt("uses"),
        maxUses = item.optInt("maxUses", 1),
        expired = item.optBoolean("expired"),
    )

    fun loadInvites() {
        val s = _state.value
        if ((!s.deviceAdmin && store.adminToken.isBlank()) || !product.ready) return
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val rows = adminCall("GET", "/v1/admin/invites", null).optJSONArray("invites")
                val list = (0 until (rows?.length() ?: 0)).map { inviteFrom(rows!!.getJSONObject(it)) }
                    .filter { !it.expired && it.uses < it.maxUses }
                    .sortedByDescending { it.expiresAt ?: Double.MAX_VALUE }
                _state.update { it.copy(invites = list, inviteError = null) }
            } catch (error: Exception) {
                _state.update { it.copy(inviteError = friendlyError(error, "Couldn't load invites.")) }
            }
        }
    }

    /** Makes a one-time invite (single use, 7 days) through the signed admin API. */
    fun createInvite(label: String) {
        if (_state.value.inviteBusy) return
        _state.update { it.copy(inviteBusy = true, inviteError = null) }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val body = JSONObject().put("label", label.ifBlank { "friend" }).put("maxUses", 1).put("expiresInDays", 7)
                val json = adminCall("POST", "/v1/admin/invites", body)
                val deep = json.optString("invite")
                val web = json.optString("url")
                val shown = web.ifBlank { deep }
                val message = json.optString("message").ifBlank { "Join my GhostVPN: $shown" }
                val created = NewInvite(
                    label = json.optString("label", label), url = shown, deepLink = deep, message = message,
                    expiresAt = if (json.isNull("expiresAt")) null else json.optDouble("expiresAt"),
                )
                _state.update { it.copy(inviteBusy = false, newInvite = created) }
                loadInvites()
            } catch (error: Exception) {
                _state.update { it.copy(inviteBusy = false, inviteError = friendlyError(error, "Couldn't make an invite.")) }
            }
        }
    }

    fun clearNewInvite() = _state.update { it.copy(newInvite = null) }

    fun revokeInvite(prefix: String) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                adminCall("DELETE", "/v1/admin/invites/$prefix", null)
                _state.update { it.copy(invites = it.invites.filter { item -> item.prefix != prefix }, inviteError = null) }
                loadInvites()
            } catch (error: Exception) {
                _state.update { it.copy(inviteError = friendlyError(error, "Couldn't revoke that invite.")) }
            }
        }
    }

    private fun channel(id: String, name: String, importance: Int): NotificationManager {
        val manager = getApplication<Application>().getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) manager.createNotificationChannel(NotificationChannel(id, name, importance))
        return manager
    }

    private fun openApp(): PendingIntent {
        val context = getApplication<Application>()
        return PendingIntent.getActivity(
            context, 3, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }

    /** The ongoing "Connected" notification, with its Disconnect button (see VpnStatus). */
    private fun notifyStatus(up: Boolean) = VpnStatus.show(getApplication(), up)

    private fun notifyDrop(back: Boolean, reason: String = "") {
        if (!store.dropAlerts) return
        val manager = channel("drops", "Connection drops", NotificationManager.IMPORTANCE_DEFAULT)
        val notification = NotificationCompat.Builder(getApplication(), "drops")
            .setSmallIcon(R.drawable.ic_stat_ghost)
            .setContentTitle(if (back) "GhostVPN is back" else "GhostVPN dropped")
            .setContentText(if (back) "Reconnected to London. You're hidden again." else "$reason Reconnecting…")
            .setContentIntent(openApp())
            .setAutoCancel(true)
            .setTimeoutAfter(if (back) 15_000L else 0L)
            .build()
        try { manager.notify(9, notification) } catch (_: SecurityException) {}
    }

    private fun notifyAlert() {
        val manager = channel("alerts", "Data alerts", NotificationManager.IMPORTANCE_DEFAULT)
        val notification = NotificationCompat.Builder(getApplication(), "alerts")
            .setSmallIcon(R.drawable.ic_stat_ghost)
            .setContentTitle("Data alert")
            .setContentText("GhostVPN passed ${store.dataAlertGb} GB this month.")
            .setContentIntent(openApp())
            .build()
        try { manager.notify(8, notification) } catch (_: SecurityException) {}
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
            dropAlerts = store.dropAlerts,
            theme = store.theme,
            appLock = store.appLock,
            tourDone = store.tourDone,
            excludedApps = store.excludedApps,
            serverId = store.serverId,
            servers = product.servers.map { ServerView(it) },
            monthBytes = store.monthBytes,
            adminUnlocked = store.adminToken.isNotBlank(),
            homeLat = store.homeLat.takeIf { !it.isNaN() }?.toDouble(),
            homeLon = store.homeLon.takeIf { !it.isNaN() }?.toDouble(),
            homeCity = store.homeCity,
            dnsMode = store.dnsMode,
            customDns = store.customDns,
            familyFilter = store.familyFilter,
            safeSearch = store.safeSearch,
            malwareFilter = store.malwareFilter,
            speedBoost = store.speedBoost,
            mtu = store.mtu(),
            scheduleOn = store.scheduleOn,
            scheduleStart = store.scheduleStart,
            scheduleEnd = store.scheduleEnd,
            overlay = store.overlay,
            achievements = store.achievements,
        )
    }

    /** ICMP ping to the server's tunnel address; falls back to a TCP connect to its DNS port. */
    private fun ping(host: String): Int? {
        if (host.isBlank()) return null
        try {
            val process = ProcessBuilder("/system/bin/ping", "-c", "1", "-W", "1", host).start()
            val finished = process.waitFor(2, TimeUnit.SECONDS)
            if (finished && process.exitValue() == 0) {
                val output = process.inputStream.bufferedReader().readText()
                Regex("time[=<]([0-9.]+)").find(output)?.groupValues?.get(1)?.toFloat()?.toInt()?.let { return it.coerceAtLeast(1) }
            } else if (!finished) {
                process.destroy()
            }
        } catch (_: Exception) {
        }
        return tcpRtt(host, 53)
    }

    private fun tcpRtt(host: String, port: Int): Int? = try {
        Socket().use { socket ->
            val start = System.nanoTime()
            socket.connect(InetSocketAddress(host, port), 2500)
            ((System.nanoTime() - start) / 1_000_000).toInt().coerceAtLeast(1)
        }
    } catch (_: Exception) {
        null
    }
}
