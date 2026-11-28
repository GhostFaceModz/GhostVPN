package family.ghost.vpn.data

import android.content.Context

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
