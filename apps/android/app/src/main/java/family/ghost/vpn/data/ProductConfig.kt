package family.ghost.vpn.data

import android.content.Context
import org.json.JSONObject

data class ProductConfig(
    val host: String,
    val port: Int,
    val groupCode: String,
    val certPin: String,
    val serverName: String,
    val location: String,
    val ready: Boolean,
) {
    companion object {
        fun load(context: Context): ProductConfig {
            val text = context.assets.open("ghostvpn.config.json").bufferedReader().use { it.readText() }
            val json = JSONObject(text)
            val host = json.optString("host")
            val pin = json.optString("certPin")
            val code = json.optString("groupCode")
            val ready = host.isNotBlank() && !host.contains("example.invalid") && !code.contains("PLACEHOLDER") && pin.length == 64
            return ProductConfig(host, json.optInt("port", 8443), code, pin, json.optString("serverName", "London"), json.optString("location", "London"), ready)
        }
    }
}
