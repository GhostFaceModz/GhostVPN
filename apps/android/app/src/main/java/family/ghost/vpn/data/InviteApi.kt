package family.ghost.vpn.data

import family.ghost.vpn.util.InviteLink
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

class InviteException(message: String) : Exception(message)

/**
 * The server certificate is private. The invite pin is the check: a mismatch
 * throws, and there is no path that accepts a certificate without that pin.
 */
fun enrollDevice(host: String, port: Int, pin: String, code: String, publicKey: String, deviceName: String): JSONObject {
    val json = postPinned(host, port, pin, "/v1/enroll", JSONObject().put("code", code).put("deviceName", deviceName).put("publicKey", publicKey))
    if (!json.has("serverPublicKey")) throw InviteException(json.optString("message", "Enrolment didn't finish."))
    return json
}

fun redeemInvite(invite: InviteLink, deviceName: String): Pair<String, String> {
    return postPinned(invite.host, invite.port, invite.pin, "/v1/redeem", JSONObject().put("code", invite.code).put("deviceName", deviceName)).let { json ->
        val config = json.optString("config")
        if (!config.contains("[Interface]")) throw InviteException("The server didn't return a tunnel.")
        config to json.optString("serverName", "GhostVPN")
    }
}

private fun postPinned(host: String, port: Int, pin: String, path: String, payload: JSONObject): JSONObject {
    val trust = object : X509TrustManager {
        override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit

        override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
            val leaf = chain?.firstOrNull() ?: throw CertificateException("No certificate")
            val digest = MessageDigest.getInstance("SHA-256").digest(leaf.encoded)
            val hex = digest.joinToString("") { "%02x".format(it) }
            if (!hex.equals(pin, ignoreCase = true)) {
                throw CertificateException("This server's certificate doesn't match the invite.")
            }
        }

        override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
    }
    val context = SSLContext.getInstance("TLS")
    context.init(null, arrayOf<TrustManager>(trust), SecureRandom())
    val client = OkHttpClient.Builder()
        .sslSocketFactory(context.socketFactory, trust)
        .hostnameVerifier { _, _ -> true }
        .callTimeout(20, TimeUnit.SECONDS)
        .build()
    val request = Request.Builder()
        .url("https://$host:$port$path")
        .post(payload.toString().toRequestBody("application/json".toMediaType()))
        .build()
    client.newCall(request).execute().use { response ->
        val raw = response.body?.string().orEmpty()
        val json = try {
            JSONObject(raw)
        } catch (_: Exception) {
            throw InviteException("The server's reply was not one GhostVPN understands.")
        }
        if (!response.isSuccessful) {
            throw InviteException(json.optString("message", "The server refused that request."))
        }
        return json
    }
}
