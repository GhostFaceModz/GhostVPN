package family.ghost.vpn.data

import android.content.Context
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class ProfileStore(context: Context) {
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
        val dns = if (adBlock || ghostMode) "10.8.0.1" else "1.1.1.1"
        val mtu = if (gamingMode) "1280" else "1420"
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
