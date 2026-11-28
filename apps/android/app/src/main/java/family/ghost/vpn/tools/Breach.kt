package family.ghost.vpn.tools

import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

data class PasswordVerdict(val count: Int, val source: String = "Have I Been Pwned (k-anonymity)")
data class EmailVerdict(val email: String, val breaches: List<String>, val source: String = "XposedOrNot")

/**
 * Breach checks that don't need a paid key.
 * - Passwords: HIBP Pwned Passwords range API (only a 5-character SHA-1 prefix leaves the device).
 * - Emails: XposedOrNot's free, keyless check. The address is sent to api.xposedornot.com when you tap Check.
 *   HIBP's email API requires a paid key, so it is not used.
 */
object Breach {
    private val client = OkHttpClient.Builder().callTimeout(12, TimeUnit.SECONDS).build()

    fun passwordCount(password: String): PasswordVerdict {
        if (password.isEmpty()) throw IllegalArgumentException("Type a password first.")
        val sha1 = MessageDigest.getInstance("SHA-1").digest(password.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02X".format(it) }
        val prefix = sha1.take(5)
        val suffix = sha1.drop(5)
        val body = client.newCall(
            Request.Builder().url("https://api.pwnedpasswords.com/range/$prefix")
                .header("User-Agent", "GhostVPN/1.7")
                .header("Add-Padding", "true")
                .build(),
        ).execute().use { it.body?.string().orEmpty() }
        var count = 0
        for (line in body.lineSequence()) {
            val parts = line.trim().split(':')
            if (parts.size >= 2 && parts[0].equals(suffix, ignoreCase = true)) {
                count = parts[1].trim().toIntOrNull() ?: 0
                break
            }
        }
        return PasswordVerdict(count)
    }

    fun emailBreaches(email: String): EmailVerdict {
        val clean = email.trim().lowercase()
        if (!clean.contains('@') || clean.substringBefore('@').isBlank() || !clean.substringAfter('@').contains('.')) {
            throw IllegalArgumentException("That doesn't look like an email address.")
        }
        val encoded = java.net.URLEncoder.encode(clean, "UTF-8")
        val response = client.newCall(
            Request.Builder().url("https://api.xposedornot.com/v1/check-email/$encoded")
                .header("User-Agent", "GhostVPN/1.7")
                .build(),
        ).execute()
        val body = response.body?.string().orEmpty()
        if (response.code == 429) throw IllegalStateException("Too many checks just now. Try again in a little while.")
        val json = try { JSONObject(body) } catch (_: Exception) { JSONObject() }
        if (json.has("Error") || json.optString("status").equals("not found", true) || body.contains("Not found", true) && !json.has("breaches")) {
            return EmailVerdict(clean, emptyList())
        }
        val names = mutableListOf<String>()
        val breaches = json.optJSONArray("breaches")
        if (breaches != null) {
            for (i in 0 until breaches.length()) {
                val item = breaches.opt(i)
                when (item) {
                    is String -> names += item
                    is org.json.JSONArray -> for (j in 0 until item.length()) names += item.optString(j)
                    is JSONObject -> names += item.optString("name", item.optString("breach"))
                }
            }
        }
        return EmailVerdict(clean, names.filter { it.isNotBlank() }.distinct())
    }
}
