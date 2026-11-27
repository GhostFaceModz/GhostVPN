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
