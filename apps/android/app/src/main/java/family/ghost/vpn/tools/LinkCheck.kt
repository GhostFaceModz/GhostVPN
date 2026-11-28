package family.ghost.vpn.tools

import android.content.Context
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.IDN
import java.net.URI
import java.util.concurrent.TimeUnit

enum class Risk { Safe, Caution, Danger, Unknown }

data class LinkVerdict(
    val url: String,
    val host: String,
    val risk: Risk,
    val title: String,
    val reasons: List<String>,
    val sources: List<String>,
)

/**
 * Checks a link with offline heuristics and the public OpenPhish feed (no API key).
 * Google Safe Browsing and URLhaus lookups need keys, so they are not used.
 */
object LinkCheck {
    private val client = OkHttpClient.Builder().callTimeout(12, TimeUnit.SECONDS).build()
    private val lock = Any()
    private var feedHosts = emptySet<String>()
    private var feedUrls = emptySet<String>()
    private var feedAt = 0L
    private const val FEED = "https://openphish.com/feed.txt"
    private const val MAX_AGE = 6 * 3600_000L

    private val riskyTlds = setOf(
        "zip", "mov", "tk", "ml", "ga", "cf", "gq", "xyz", "top", "click", "country",
        "stream", "download", "loan", "win", "review", "accountants", "date", "racing",
        "bid", "trade", "webcam", "work",
    )
    private val brands = listOf(
        "google", "gmail", "youtube", "facebook", "instagram", "whatsapp", "apple", "icloud",
        "microsoft", "outlook", "office", "paypal", "amazon", "netflix", "steam", "discord",
        "bank", "chase", "wellsfargo", "hsbc", "barclays", "revolut", "ghostflix", "ghostvpn",
        "ghostgames",
    )

    fun inspect(raw: String, listedHost: Boolean = false, listedUrl: Boolean = false): LinkVerdict {
        val reasons = mutableListOf<String>()
        val sources = mutableListOf<String>("Heuristics")
        val trimmed = raw.trim()
        val url = when {
            trimmed.isEmpty() -> ""
            trimmed.startsWith("http://", true) || trimmed.startsWith("https://", true) -> trimmed
            trimmed.startsWith("javascript:", true) || trimmed.startsWith("data:", true) -> trimmed
            else -> "https://$trimmed"
        }
        if (url.isEmpty()) return LinkVerdict(raw, "", Risk.Unknown, "Nothing to check", listOf("Paste a link first."), sources)
        if (url.startsWith("javascript:", true) || url.startsWith("data:", true) || url.startsWith("file:", true)) {
            return LinkVerdict(url, "", Risk.Danger, "Don't open this", listOf("This isn't a web link (javascript, data or file)."), sources)
        }
        val uri = try { URI(url) } catch (_: Exception) { null }
        if (uri == null || uri.host.isNullOrBlank()) {
            return LinkVerdict(url, "", Risk.Caution, "That doesn't look like a link", listOf("The address couldn't be parsed."), sources)
        }
        val host = uri.host.lowercase().trim('.')
        val ascii = try { IDN.toASCII(host) } catch (_: Exception) { host }
        val path = (uri.path ?: "").lowercase()
        val firstSlash = url.indexOf('/', url.indexOf("://").let { if (it >= 0) it + 3 else 8 })
        if (uri.userInfo != null || ('@' in url && (firstSlash < 0 || url.indexOf('@') < firstSlash))) {
            reasons += "The link hides a username before the real site (@)."
        }
        if (host.matches(Regex("""^\d{1,3}(\.\d{1,3}){3}$""")) || host.contains(':')) {
            reasons += "The host is a raw IP address, which phishing kits often use."
        }
        if (ascii.startsWith("xn--") || host.split('.').any { it.startsWith("xn--") }) {
            reasons += "International / punycode letters can mimic a known site."
        }
        if (host.any { it.code > 127 }) reasons += "The domain uses non-Latin letters."
        val tld = ascii.substringAfterLast('.', "")
        if (tld in riskyTlds) reasons += "“.$tld” is often used for throwaway phishing domains."
        if ((uri.port > 0) && uri.port !in listOf(80, 443, 8080, 8443)) reasons += "Unusual port ${uri.port}."
        if (url.length > 180) reasons += "Unusually long address."
        val labels = ascii.split('.')
        if (labels.size >= 5) reasons += "Lots of subdomains, which can hide the real site."
        if (uri.scheme.equals("http", true) && path.contains(Regex("login|signin|account|password|verify|wallet|bank"))) {
            reasons += "A sign-in page served over plain HTTP."
        }
        val registrable = labels.takeLast(2).joinToString(".")
        for (brand in brands) {
            if (registrable == brand || registrable.startsWith("$brand.")) continue
            val compact = labels.dropLast(1).joinToString("")
            if (compact.contains(brand) && !ascii.endsWith(".$brand") && ascii != brand && !ascii.endsWith(".$brand.com") && registrable != "$brand.com") {
                reasons += "The domain looks like “$brand” but isn't that site."
                break
            }
        }
        if (listedUrl || listedHost) {
            sources += "OpenPhish"
            reasons += if (listedUrl) "Listed as a live phishing URL on the public OpenPhish feed." else "This host appears on the public OpenPhish feed."
        }
        val risk = when {
            listedUrl || listedHost -> Risk.Danger
            reasons.any { it.contains("mimic") || it.contains("looks like") || it.contains("javascript") || it.contains("raw IP") } -> Risk.Danger
            reasons.isNotEmpty() -> Risk.Caution
            else -> Risk.Safe
        }
        val title = when (risk) {
            Risk.Danger -> "Don't open this"
            Risk.Caution -> "Be careful"
            Risk.Safe -> "Nothing obvious found"
            Risk.Unknown -> "Couldn't check"
        }
        val body = if (reasons.isEmpty()) listOf("No red flags in the address, and it's not on the public OpenPhish feed we last fetched. That isn't a guarantee — stay cautious with unexpected links.") else reasons
        return LinkVerdict(url, host, risk, title, body, sources)
    }

    fun check(context: Context?, raw: String): LinkVerdict {
        val uri = try {
            val t = raw.trim().let { if (it.startsWith("http", true)) it else "https://$it" }
            URI(t)
        } catch (_: Exception) { null }
        val host = uri?.host?.lowercase()?.trim('.') ?: ""
        val url = uri?.toString() ?: raw.trim()
        val listed = inFeed(context, url, host)
        return inspect(raw, listedHost = listed.second, listedUrl = listed.first)
    }

    private fun inFeed(context: Context?, url: String, host: String): Pair<Boolean, Boolean> {
        if (host.isBlank()) return false to false
        refresh(context)
        val norm = url.trim().lowercase().trimEnd('/')
        synchronized(lock) {
            return (norm in feedUrls || "$norm/" in feedUrls) to (host in feedHosts)
        }
    }

    private fun refresh(context: Context?) {
        val now = System.currentTimeMillis()
        synchronized(lock) { if (now - feedAt < MAX_AGE && feedHosts.isNotEmpty()) return }
        val cache = context?.filesDir?.resolve("openphish-feed.txt")
        try {
            val stale = cache == null || !cache.exists() || now - cache.lastModified() > MAX_AGE
            val text = if (!stale && cache != null) {
                cache.readText()
            } else {
                val body = client.newCall(Request.Builder().url(FEED).header("User-Agent", "GhostVPN/1.7").build()).execute().use { it.body?.string().orEmpty() }
                if (body.lines().count { it.startsWith("http") } > 10) cache?.writeText(body)
                body
            }
            val urls = HashSet<String>()
            val hosts = HashSet<String>()
            for (line in text.lineSequence()) {
                val item = line.trim().lowercase()
                if (!item.startsWith("http")) continue
                urls.add(item.trimEnd('/'))
                try { URI(item).host?.lowercase()?.trim('.')?.let { hosts.add(it) } } catch (_: Exception) {}
            }
            if (urls.isNotEmpty()) synchronized(lock) { feedUrls = urls; feedHosts = hosts; feedAt = now }
        } catch (_: Exception) {
            // Offline or feed down: heuristics still run.
        }
    }
}
