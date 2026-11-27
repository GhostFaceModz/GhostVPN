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

    fun readConfig(): String? = if (configFile.exists()) configFile.readText() else null

    fun writeConfig(text: String, serverName: String) {
        configFile.writeText(text)
        name = serverName
    }
}
