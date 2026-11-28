package family.ghost.vpn.data

import android.content.Context
import org.json.JSONObject

/** One GhostVPN location. Only London exists today; the list is ready for more. */
data class ServerEntry(
    val id: String,
    val name: String,
    val location: String,
    val host: String,
    val port: Int,
    val countryCode: String,
)

data class ProductConfig(
    val host: String,
    val port: Int,
    val groupCode: String,
    val certPin: String,
    val serverName: String,
    val location: String,
    val ready: Boolean,
    val servers: List<ServerEntry> = emptyList(),
) {
    companion object {
        fun load(context: Context): ProductConfig {
            val text = context.assets.open("ghostvpn.config.json").bufferedReader().use { it.readText() }
            val json = JSONObject(text)
            val host = json.optString("host")
            val pin = json.optString("certPin")
            val code = json.optString("groupCode")
            val port = json.optInt("port", 8443)
            val ready = host.isNotBlank() && !host.contains("example.invalid") && !code.contains("PLACEHOLDER") && pin.length == 64
            val serverName = json.optString("serverName", "London")
            val location = json.optString("location", "London, United Kingdom")
            val servers = mutableListOf<ServerEntry>()
            val list = json.optJSONArray("servers")
            for (i in 0 until (list?.length() ?: 0)) {
                val item = list!!.getJSONObject(i)
                servers += ServerEntry(
                    item.optString("id", "s$i"), item.optString("name"), item.optString("location"),
                    item.optString("host", host), item.optInt("port", port), item.optString("countryCode", "GB"),
                )
            }
            if (servers.isEmpty()) servers += ServerEntry("london", serverName, location, host, port, json.optString("countryCode", "GB"))
            return ProductConfig(host, port, code, pin, serverName, location, ready, servers)
        }
    }
}
