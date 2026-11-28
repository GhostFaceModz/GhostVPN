package family.ghost.vpn.data

import android.util.Base64
import com.wireguard.crypto.Curve25519
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Proves to the GhostVPN API which enrolled device is calling, using the keys the
 * tunnel already has: X25519(device private key, server public key) gives a secret
 * only this phone and the server can compute. Each request carries an HMAC over
 * method, path and time made with it. Nothing new to store or type.
 */
object DeviceAuth {
    fun headers(config: String?, method: String, path: String): Map<String, String> {
        if (config.isNullOrBlank()) return emptyMap()
        val privateB64 = field(config, "PrivateKey") ?: return emptyMap()
        val serverB64 = field(config, "PublicKey") ?: return emptyMap()
        return try {
            val priv = Base64.decode(privateB64, Base64.DEFAULT)
            val server = Base64.decode(serverB64, Base64.DEFAULT)
            val pub = ByteArray(32)
            Curve25519.eval(pub, 0, priv, null)
            val shared = ByteArray(32)
            Curve25519.eval(shared, 0, priv, server)
            val stamp = (System.currentTimeMillis() / 1000).toString()
            val mac = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(shared, "HmacSHA256")) }
            val sig = mac.doFinal("${method.uppercase()}\n${path.substringBefore('?')}\n$stamp".toByteArray()).joinToString("") { "%02x".format(it) }
            mapOf(
                "X-Ghost-Key" to Base64.encodeToString(pub, Base64.NO_WRAP),
                "X-Ghost-Time" to stamp,
                "X-Ghost-Sig" to sig,
            )
        } catch (_: Exception) {
            emptyMap()
        }
    }

    private fun field(config: String, key: String): String? =
        config.lines().map { it.trim() }.firstOrNull { it.startsWith(key, ignoreCase = true) && it.contains("=") }
            ?.substringAfter("=")?.trim()?.takeIf { it.isNotEmpty() }
}
