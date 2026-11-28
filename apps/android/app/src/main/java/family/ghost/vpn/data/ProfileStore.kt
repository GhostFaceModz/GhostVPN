package family.ghost.vpn.data

import android.content.Context
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class ProfileStore(context: Context) {
    private val app = context.applicationContext
    private val prefs = context.applicationContext.getSharedPreferences("ghostvpn", Context.MODE_PRIVATE)
    private val configFile = context.applicationContext.filesDir.resolve("ghostvpn.conf")

    var name: String
        get() = prefs.getString("name", "GhostVPN") ?: "GhostVPN"
        set(value) {
            prefs.edit().putString("name", value).apply()
        }

    var killSwitch: Boolean
        get() = prefs.getBoolean("kill", false)
        set(value) {
            prefs.edit().putBoolean("kill", value).apply()
        }

    var startOnBoot: Boolean
        get() = prefs.getBoolean("boot", false)
        set(value) {
            prefs.edit().putBoolean("boot", value).apply()
        }

    var adBlock: Boolean
        get() = prefs.getBoolean("ads", true)
        set(value) {
            prefs.edit().putBoolean("ads", value).apply()
        }

    var gamingMode: Boolean
        get() = prefs.getBoolean("game", false)
        set(value) {
            prefs.edit().putBoolean("game", value).apply()
        }

    var ghostMode: Boolean
        get() = prefs.getBoolean("ghost", false)
        set(value) {
            prefs.edit().putBoolean("ghost", value).apply()
        }

    var autoConnect: Boolean
        get() = prefs.getBoolean("auto", true)
        set(value) {
            prefs.edit().putBoolean("auto", value).apply()
        }

    var publicWifi: Boolean
        get() = prefs.getBoolean("wifi", true)
        set(value) {
            prefs.edit().putBoolean("wifi", value).apply()
        }

    var dataAlerts: Boolean
        get() = prefs.getBoolean("alerts", true)
        set(value) {
            prefs.edit().putBoolean("alerts", value).apply()
        }

    var dataAlertGb: Int
        get() = prefs.getInt("alertGb", 10)
        set(value) {
            prefs.edit().putInt("alertGb", value).apply()
        }

    var monthKey: String
        get() = prefs.getString("monthKey", "") ?: ""
        set(value) {
            prefs.edit().putString("monthKey", value).apply()
        }

    var monthBytes: Long
        get() = prefs.getLong("monthBytes", 0L)
        set(value) {
            prefs.edit().putLong("monthBytes", value).apply()
        }

    var alerted: Boolean
        get() = prefs.getBoolean("alerted", false)
        set(value) {
            prefs.edit().putBoolean("alerted", value).apply()
        }

    var adminToken: String
        get() = prefs.getString("adminToken", "") ?: ""
        set(value) {
            prefs.edit().putString("adminToken", value).apply()
        }

    var connectedAt: Long
        get() = prefs.getLong("connectedAt", 0L)
        set(value) {
            prefs.edit().putLong("connectedAt", value).apply()
        }


    /** The user wants the tunnel up (so a drop is reconnected, but a user disconnect is not). */
    var wantOn: Boolean
        get() = prefs.getBoolean("wantOn", false)
        set(value) {
            prefs.edit().putBoolean("wantOn", value).apply()
        }

    var theme: String
        get() = prefs.getString("theme", "violet") ?: "violet"
        set(value) {
            prefs.edit().putString("theme", value).apply()
        }

    var appLock: Boolean
        get() = prefs.getBoolean("lock", false)
        set(value) {
            prefs.edit().putBoolean("lock", value).apply()
        }

    var dropAlerts: Boolean
        get() = prefs.getBoolean("dropAlerts", true)
        set(value) {
            prefs.edit().putBoolean("dropAlerts", value).apply()
        }

    var tourDone: Boolean
        get() = prefs.getBoolean("tourDone", false)
        set(value) {
            prefs.edit().putBoolean("tourDone", value).apply()
        }

    var serverId: String
        get() = prefs.getString("server", "london") ?: "london"
        set(value) {
            prefs.edit().putString("server", value).apply()
        }

    var excludedApps: Set<String>
        get() = prefs.getStringSet("excluded", emptySet())?.toSet() ?: emptySet()
        set(value) {
            prefs.edit().putStringSet("excluded", value.toSet()).apply()
        }


    // ----- 1.6: DNS, filters, speed boost, schedule, overlay, map, achievements -----

    private fun str(key: String, def: String) = prefs.getString(key, def) ?: def
    private fun putStr(key: String, value: String) = prefs.edit().putString(key, value).apply()
    private fun bool(key: String, def: Boolean) = prefs.getBoolean(key, def)
    private fun putBool(key: String, value: Boolean) = prefs.edit().putBoolean(key, value).apply()
    private fun int(key: String, def: Int) = prefs.getInt(key, def)
    private fun putInt(key: String, value: Int) = prefs.edit().putInt(key, value).apply()

    /** ghost (10.8.0.1, ad blocking and family filters), cloudflare, quad9, google or custom. */
    var dnsMode: String get() = str("dnsMode", "ghost"); set(v) = putStr("dnsMode", v)
    var customDns: String get() = str("customDns", ""); set(v) = putStr("customDns", v)
    var familyFilter: Boolean get() = bool("family", false); set(v) = putBool("family", v)
    var safeSearch: Boolean get() = bool("safeSearch", false); set(v) = putBool("safeSearch", v)
    var malwareFilter: Boolean get() = bool("malware", true); set(v) = putBool("malware", v)
    var speedBoost: Boolean get() = bool("boost", false); set(v) = putBool("boost", v)
    var scheduleOn: Boolean get() = bool("schedule", false); set(v) = putBool("schedule", v)
    /** Minutes after midnight. */
    var scheduleStart: Int get() = int("schedStart", 22 * 60); set(v) = putInt("schedStart", v)
    var scheduleEnd: Int get() = int("schedEnd", 7 * 60); set(v) = putInt("schedEnd", v)
    var overlay: Boolean get() = bool("overlay", false); set(v) = putBool("overlay", v)
    var homeLat: Float get() = prefs.getFloat("homeLat", Float.NaN); set(v) = prefs.edit().putFloat("homeLat", v).apply()
    var homeLon: Float get() = prefs.getFloat("homeLon", Float.NaN); set(v) = prefs.edit().putFloat("homeLon", v).apply()
    var homeCity: String get() = str("homeCity", ""); set(v) = putStr("homeCity", v)
    var connects: Int get() = int("connects", 0); set(v) = putInt("connects", v)
    var speedTests: Int get() = int("speedTests", 0); set(v) = putInt("speedTests", v)
    var invitesShared: Int get() = int("invites", 0); set(v) = putInt("invites", v)
    var nightOwl: Boolean get() = bool("nightOwl", false); set(v) = putBool("nightOwl", v)
    var overlayUsed: Boolean get() = bool("overlayUsed", false); set(v) = putBool("overlayUsed", v)
    var achievements: Set<String>
        get() = prefs.getStringSet("achievements", emptySet())?.toSet() ?: emptySet()
        set(value) { prefs.edit().putStringSet("achievements", value.toSet()).apply() }

    fun usesGhostDns(): Boolean = dnsMode == "ghost" && (adBlock || ghostMode || familyFilter || safeSearch)

    fun dnsServer(): String = when (dnsMode) {
        "cloudflare" -> "1.1.1.1, 1.0.0.1"
        "quad9" -> "9.9.9.9, 149.112.112.112"
        "google" -> "8.8.8.8, 8.8.4.4"
        "custom" -> customDns.split(',', ' ').map { it.trim() }.filter { isIp(it) }.joinToString(", ").ifBlank { "10.8.0.1" }
        else -> if (usesGhostDns()) "10.8.0.1" else "1.1.1.1"
    }

    /**
     * Packet size for the tunnel. Gaming mode: 1280 (never fragments). Speed boost: the largest
     * size that fits the current network (Wi-Fi/Ethernet 1440 over IPv4, mobile 1380). Default 1420.
     */
    fun mtu(): Int {
        if (gamingMode) return 1280
        if (!speedBoost) return 1420
        return when (networkKind()) {
            "wifi" -> 1440
            "mobile" -> 1380
            else -> 1420
        }
    }

    fun networkKind(): String = try {
        val cm = app.getSystemService(android.net.ConnectivityManager::class.java)
        val nets = cm.allNetworks.mapNotNull { cm.getNetworkCapabilities(it) }.filter { !it.hasTransport(android.net.NetworkCapabilities.TRANSPORT_VPN) }
        when {
            nets.any { it.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) || it.hasTransport(android.net.NetworkCapabilities.TRANSPORT_ETHERNET) } -> "wifi"
            nets.any { it.hasTransport(android.net.NetworkCapabilities.TRANSPORT_CELLULAR) } -> "mobile"
            else -> "other"
        }
    } catch (_: Exception) {
        "other"
    }

    /** Settings (and, if asked, this device's tunnel key) as JSON for backup. */
    fun exportJson(includeKey: Boolean): String {
        val out = JSONObject().put("app", "GhostVPN").put("format", 1).put("exportedAt", System.currentTimeMillis())
        val settings = JSONObject()
        prefs.all.forEach { (key, value) ->
            if (key in NOT_BACKED_UP) return@forEach
            when (value) {
                is Set<*> -> settings.put(key, org.json.JSONArray(value.toList()))
                null -> Unit
                else -> settings.put(key, JSONObject().put("t", value::class.java.simpleName).put("v", value))
            }
        }
        out.put("settings", settings)
        if (includeKey) readConfig()?.let { out.put("tunnel", it).put("serverName", name) }
        return out.toString(2)
    }

    /** Restores a backup. Returns true if it also carried a tunnel key. */
    fun importJson(text: String): Boolean {
        val json = JSONObject(text)
        if (json.optString("app") != "GhostVPN") throw IllegalArgumentException("That isn't a GhostVPN backup.")
        val settings = json.optJSONObject("settings") ?: JSONObject()
        val edit = prefs.edit()
        settings.keys().forEach { key ->
            if (key in NOT_BACKED_UP) return@forEach
            val item = settings.get(key)
            if (item is org.json.JSONArray) {
                edit.putStringSet(key, (0 until item.length()).map { item.getString(it) }.toSet())
            } else if (item is JSONObject) {
                when (item.optString("t")) {
                    "Boolean" -> edit.putBoolean(key, item.getBoolean("v"))
                    "Integer" -> edit.putInt(key, item.getInt("v"))
                    "Long" -> edit.putLong(key, item.getLong("v"))
                    "Float" -> edit.putFloat(key, item.getDouble("v").toFloat())
                    "String" -> edit.putString(key, item.getString("v"))
                }
            }
        }
        edit.apply()
        val tunnel = json.optString("tunnel")
        if (tunnel.contains("[Interface]") && tunnel.contains("PrivateKey")) {
            writeConfig(tunnel, json.optString("serverName", name))
            return true
        }
        return false
    }

    companion object {
        private val NOT_BACKED_UP = setOf("adminToken", "connectedAt", "wantOn", "name")
        fun isIp(value: String) = value.matches(Regex("^(25[0-5]|2[0-4]\\d|1?\\d?\\d)(\\.(25[0-5]|2[0-4]\\d|1?\\d?\\d)){3}$"))
    }

    // ----- Usage history: bytes per day, and the server's ads blocked per day -----

    private fun dayKey(time: Long = System.currentTimeMillis()) = SimpleDateFormat("yyyy-MM-dd", Locale.UK).format(Date(time))

    private fun readMap(key: String): JSONObject = try {
        JSONObject(prefs.getString(key, "{}") ?: "{}")
    } catch (_: Exception) {
        JSONObject()
    }

    private fun writeMap(key: String, map: JSONObject) {
        // Keep about 400 days.
        val keys = map.keys().asSequence().toList().sorted()
        keys.dropLast(400).forEach { map.remove(it) }
        prefs.edit().putString(key, map.toString()).apply()
    }

    fun addUsage(bytes: Long) {
        if (bytes <= 0) return
        val map = readMap("usageDaily")
        val day = dayKey()
        map.put(day, map.optLong(day) + bytes)
        writeMap("usageDaily", map)
    }

    fun recordAdsToday(blockedToday: Long) {
        val map = readMap("adsDaily")
        val day = dayKey()
        if (blockedToday > map.optLong(day)) {
            map.put(day, blockedToday)
            writeMap("adsDaily", map)
        }
    }

    /** Last [days] days, oldest first, as (yyyy-MM-dd, value). Missing days are 0. */
    fun daily(key: String, days: Int): List<Pair<String, Long>> {
        val map = readMap(key)
        val now = System.currentTimeMillis()
        return (days - 1 downTo 0).map { back ->
            val day = dayKey(now - back * 86_400_000L)
            day to map.optLong(day)
        }
    }

    /** Last [months] months, oldest first, as (yyyy-MM, total). */
    fun monthly(key: String, months: Int): List<Pair<String, Long>> {
        val map = readMap(key)
        val totals = mutableMapOf<String, Long>()
        map.keys().forEach { day -> totals[day.take(7)] = (totals[day.take(7)] ?: 0L) + map.optLong(day) }
        val calendar = java.util.Calendar.getInstance()
        val format = SimpleDateFormat("yyyy-MM", Locale.UK)
        val keys = (0 until months).map {
            val key = format.format(calendar.time)
            calendar.add(java.util.Calendar.MONTH, -1)
            key
        }.reversed()
        return keys.map { it to (totals[it] ?: 0L) }
    }

    /**
     * The saved tunnel with this phone's settings applied: DNS (ad blocking), MTU
     * (gaming mode) and the apps that skip the tunnel (split tunnelling).
     */
    fun effectiveConfig(): String? {
        val config = readConfig() ?: return null
        val dns = dnsServer()
        val mtu = mtu().toString()
        val excluded = excludedApps.filter { it.isNotBlank() && it.matches(Regex("[A-Za-z0-9._]+")) }
        val out = StringBuilder()
        var inInterface = false
        var wroteExcluded = false
        for (line in config.lines()) {
            val trimmed = line.trim()
            if (trimmed.startsWith("[")) {
                if (inInterface && !wroteExcluded && excluded.isNotEmpty()) {
                    out.append("ExcludedApplications = ").append(excluded.joinToString(", ")).append('\n')
                    wroteExcluded = true
                }
                inInterface = trimmed.equals("[Interface]", ignoreCase = true)
            }
            when {
                trimmed.startsWith("DNS", ignoreCase = true) && trimmed.contains("=") -> out.append("DNS = ").append(dns).append('\n')
                trimmed.startsWith("MTU", ignoreCase = true) && trimmed.contains("=") -> out.append("MTU = ").append(mtu).append('\n')
                trimmed.startsWith("ExcludedApplications", ignoreCase = true) -> Unit
                trimmed.startsWith("IncludedApplications", ignoreCase = true) -> Unit
                else -> out.append(line).append('\n')
            }
        }
        return out.toString()
    }

    fun trustedNetworks(): Set<String> = prefs.getStringSet("trusted", emptySet()) ?: emptySet()

    fun trust(name: String) {
        prefs.edit().putStringSet("trusted", trustedNetworks() + name).apply()
    }

    fun readConfig(): String? = if (configFile.exists()) configFile.readText() else null

    fun writeConfig(text: String, serverName: String) {
        configFile.writeText(text)
        name = serverName
    }
}
