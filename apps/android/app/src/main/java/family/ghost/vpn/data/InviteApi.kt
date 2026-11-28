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

private fun postPinned(host: String, port: Int, pin: String, path: String, payload: JSONObject): JSONObject =
    requestPinned(host, port, pin, "POST", path, payload, null)

internal fun pinnedClient(pin: String, timeoutSeconds: Long = 20): OkHttpClient {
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
    return OkHttpClient.Builder()
        .sslSocketFactory(context.socketFactory, trust)
        .hostnameVerifier { _, _ -> true }
        .callTimeout(timeoutSeconds, TimeUnit.SECONDS)
        .build()
}

/** Pinned JSON call to the GhostVPN API. [token] adds the admin bearer token. */
fun requestPinned(
    host: String,
    port: Int,
    pin: String,
    method: String,
    path: String,
    payload: JSONObject?,
    token: String?,
    headers: Map<String, String> = emptyMap(),
): JSONObject {
    val builder = Request.Builder().url("https://$host:$port$path")
    if (!token.isNullOrBlank()) builder.header("Authorization", "Bearer $token")
    headers.forEach { (key, value) -> builder.header(key, value) }
    when (method) {
        "GET" -> builder.get()
        "DELETE" -> builder.delete()
        else -> builder.post((payload ?: JSONObject()).toString().toRequestBody("application/json".toMediaType()))
    }
    pinnedClient(pin).newCall(builder.build()).execute().use { response ->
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

data class SpeedResult(val downMbps: Double, val upMbps: Double, val pingMs: Int)

/** Real speed test against the GhostVPN API: download, upload and request round trip. */
fun speedTest(host: String, port: Int, pin: String): SpeedResult {
    val client = pinnedClient(pin, 60)
    val base = "https://$host:$port"
    // Warm the pinned TLS connection first so the ping is one round trip, not a handshake.
    client.newCall(Request.Builder().url("$base/v1/health").build()).execute().use { it.body?.bytes() }
    val ping = (1..3).minOf {
        val pingStart = System.nanoTime()
        client.newCall(Request.Builder().url("$base/v1/health").build()).execute().use { it.body?.bytes() }
        ((System.nanoTime() - pingStart) / 1_000_000).toInt()
    }
    val downBytes = 8_000_000
    val downStart = System.nanoTime()
    val got = client.newCall(Request.Builder().url("$base/v1/speedtest?bytes=$downBytes").build()).execute().use { response ->
        if (!response.isSuccessful) throw InviteException("The speed test was refused. Try again in a few minutes.")
        response.body?.bytes()?.size ?: 0
    }
    val downSeconds = (System.nanoTime() - downStart) / 1e9
    val upBytes = ByteArray(3_000_000)
    val upStart = System.nanoTime()
    client.newCall(
        Request.Builder().url("$base/v1/speedtest").post(upBytes.toRequestBody("application/octet-stream".toMediaType())).build(),
    ).execute().use { response ->
        if (!response.isSuccessful) throw InviteException("The speed test was refused. Try again in a few minutes.")
        response.body?.string()
    }
    val upSeconds = (System.nanoTime() - upStart) / 1e9
    return SpeedResult(got * 8 / 1e6 / downSeconds, upBytes.size * 8 / 1e6 / upSeconds, ping)
}

/** Public IPv4 as the internet sees this phone, from two independent services. */
fun publicIpAny(): String {
    for (url in listOf("https://api.ipify.org", "https://ipv4.icanhazip.com")) {
        try {
            val client = OkHttpClient.Builder().callTimeout(8, TimeUnit.SECONDS).build()
            client.newCall(Request.Builder().url(url).build()).execute().use { response ->
                val ip = response.body?.string().orEmpty().trim()
                if (response.isSuccessful && ip.matches(Regex("[0-9.]{7,15}"))) return ip
            }
        } catch (_: Exception) {
        }
    }
    return ""
}

/** Public IP as the internet sees this phone (normal TLS, not pinned). */
fun publicIp(): String {
    val client = OkHttpClient.Builder().callTimeout(10, TimeUnit.SECONDS).build()
    client.newCall(Request.Builder().url("https://api.ipify.org").build()).execute().use { response ->
        return response.body?.string().orEmpty().trim()
    }
}

data class GeoSpot(val lat: Double, val lon: Double, val city: String)

/** Rough location from the public IP (city level), for the live map. Only asked while the VPN is off. */
fun geoLookup(): GeoSpot? {
    val client = OkHttpClient.Builder().callTimeout(8, TimeUnit.SECONDS).build()
    for (url in listOf("https://ipwho.is/", "https://ipapi.co/json/")) {
        try {
            client.newCall(Request.Builder().url(url).header("User-Agent", "GhostVPN").build()).execute().use { response ->
                if (!response.isSuccessful) return@use
                val json = org.json.JSONObject(response.body?.string().orEmpty())
                val lat = json.optDouble("latitude", Double.NaN)
                val lon = json.optDouble("longitude", Double.NaN)
                if (!lat.isNaN() && !lon.isNaN()) return GeoSpot(lat, lon, json.optString("city"))
            }
        } catch (_: Exception) {
        }
    }
    return null
}
