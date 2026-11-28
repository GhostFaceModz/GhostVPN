package family.ghost.vpn.tools

import android.annotation.SuppressLint
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.ScanResult
import android.net.wifi.WifiInfo as PlatformWifi
import android.net.wifi.WifiManager
import android.os.Build

data class WifiNetwork(
    val ssid: String,
    val security: String,
    val risk: String,
    val current: Boolean,
    val rssi: Int,
    val frequencyMhz: Int,
)

object WifiScan {
    fun current(context: Context): WifiNetwork? {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return null
        val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        val network = cm.activeNetwork ?: return null
        val caps = cm.getNetworkCapabilities(network) ?: return null
        if (!caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
            return WifiNetwork(
                ssid = "Not on Wi-Fi",
                security = transport(caps),
                risk = if (caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) "Using mobile data." else "No Wi-Fi connection right now.",
                current = true, rssi = 0, frequencyMhz = 0,
            )
        }
        val info = currentInfo(cm, wifi) ?: return null
        val ssid = cleanSsid(info.ssid)
        val security = currentSecurity(wifi, caps, info)
        return WifiNetwork(ssid, security, riskFor(security, ssid), true, info.rssi, info.frequency)
    }

    @SuppressLint("MissingPermission")
    fun nearby(context: Context): List<WifiNetwork> {
        val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        val currentSsid = current(context)?.ssid
        val results = try { wifi.scanResults.orEmpty() } catch (_: SecurityException) { emptyList() }
        return results.map { row ->
            val ssid = cleanSsid(row.SSID)
            val security = securityOf(row)
            WifiNetwork(ssid.ifBlank { "(hidden network)" }, security, riskFor(security, ssid), ssid == currentSsid && ssid.isNotBlank(), row.level, row.frequency)
        }.filter { it.ssid.isNotBlank() }
            .groupBy { it.ssid }
            .map { (_, rows) -> rows.maxBy { it.rssi } }
            .sortedWith(compareByDescending<WifiNetwork> { it.current }.thenByDescending { it.rssi })
            .take(24)
    }

    /** Best-effort scan kick-off. Location (and nearby Wi-Fi on Android 13+) must already be granted. */
    @SuppressLint("MissingPermission")
    fun requestScan(context: Context): Boolean = try {
        (context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager).startScan()
    } catch (_: Exception) { false }

    private fun transport(caps: NetworkCapabilities): String = when {
        caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Mobile data"
        caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
        caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> "VPN"
        else -> "Other"
    }

    private fun currentInfo(cm: ConnectivityManager, wifi: WifiManager): PlatformWifi? {
        if (Build.VERSION.SDK_INT >= 31) {
            val handle = cm.activeNetwork ?: return wifi.connectionInfo
            val info = cm.getNetworkCapabilities(handle)?.transportInfo
            if (info is PlatformWifi) return info
        }
        @Suppress("DEPRECATION")
        return wifi.connectionInfo
    }

    private fun currentSecurity(wifi: WifiManager, caps: NetworkCapabilities, info: PlatformWifi): String {
        if (Build.VERSION.SDK_INT >= 29 && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)) {
            // fall through to scan match
        }
        val ssid = cleanSsid(info.ssid)
        val match = try { wifi.scanResults?.firstOrNull { cleanSsid(it.SSID) == ssid && ssid.isNotBlank() } } catch (_: Exception) { null }
        if (match != null) return securityOf(match)
        return if (info.hiddenSSID) "Hidden" else "Wi-Fi"
    }

    private fun securityOf(row: ScanResult): String {
        val caps = (row.capabilities ?: "").uppercase()
        return when {
            caps.contains("WPA3") || caps.contains("SAE") -> "WPA3"
            caps.contains("WPA2") && caps.contains("EAP") -> "WPA2-Enterprise"
            caps.contains("WPA2") || caps.contains("RSN") -> "WPA2"
            caps.contains("WPA") -> "WPA"
            caps.contains("WEP") -> "WEP"
            caps.contains("OWE") -> "Enhanced open (OWE)"
            caps.contains("ESS") && !caps.contains("WPA") && !caps.contains("WEP") -> "Open"
            caps.isBlank() -> "Open"
            else -> caps.split("][").firstOrNull()?.trim('[', ']') ?: "Unknown"
        }
    }

    fun riskFor(security: String, ssid: String): String = when {
        security == "Open" -> "Open network — anyone nearby can read your traffic if you're not on the VPN."
        security == "WEP" || security == "WPA" -> "Outdated security ($security). Treat this network as unsafe."
        security.startsWith("Enhanced open") -> "Encrypted, but anyone can join. The VPN is still a good idea."
        ssid.contains("free", true) && security == "Open" -> "A 'free Wi-Fi' open network is a common trap."
        security.startsWith("WPA3") -> "Modern protection."
        security.startsWith("WPA2") -> "Fine for everyday use. Keep GhostVPN on in public places."
        else -> "Couldn't fully read the security type."
    }

    private fun cleanSsid(raw: String?): String = raw.orEmpty().trim().trim('"').let { if (it == "<unknown ssid>") "" else it }
}
