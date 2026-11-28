package family.ghost.vpn.util

data class InviteLink(
    val host: String,
    val port: Int,
    val code: String,
    val pin: String,
)

data class WgSummary(
    val address: String,
    val gateway: String,
    val endpoint: String,
    val endpointHost: String,
    val endpointPort: Int,
    val dns: String,
    val fullTunnel: Boolean,
    val valid: Boolean,
)

private val codePattern = Regex("^[A-Z0-9]{4}-[A-Z0-9]{4}-[A-Z0-9]{4}$")

private val webInvite = Regex("https://[A-Za-z0-9.-]+(?::\\d+)?/i/([A-Za-z0-9]{4}-[A-Za-z0-9]{4}-[A-Za-z0-9]{4})", RegexOption.IGNORE_CASE)

/** The one-tap https invite (https://host/i/CODE). Returns the code, or null when [text] isn't one. */
fun parseWebInvite(text: String): String? =
    webInvite.find(text)?.groupValues?.get(1)?.uppercase()?.takeIf { codePattern.matches(it) }

/** True when [text] holds either kind of invite link. */
fun looksLikeInvite(text: String): Boolean = parseInvite(text) != null || parseWebInvite(text) != null

fun parseInvite(text: String): InviteLink? {
    val match = Regex("ghostvpn://import\\?[^\\s]+", RegexOption.IGNORE_CASE).find(text) ?: return null
    val query = match.value.substringAfter("?", "")
    val params = query.split("&").mapNotNull { part ->
        val bits = part.split("=", limit = 2)
        if (bits.size == 2) bits[0] to java.net.URLDecoder.decode(bits[1], "UTF-8") else null
    }.toMap()
    val host = params["host"]?.trim().orEmpty()
    val port = params["port"]?.toIntOrNull() ?: 8443
    val code = params["code"]?.trim()?.uppercase().orEmpty()
    val pin = params["pin"]?.trim()?.lowercase().orEmpty()
    if (host.isEmpty() || host.length > 253) return null
    if (port !in 1..65535) return null
    if (!codePattern.matches(code)) return null
    if (!Regex("^[a-f0-9]{64}$").matches(pin)) return null
    return InviteLink(host, port, code, pin)
}

fun gatewayFrom(cidr: String): String {
    val pieces = cidr.split("/")
    if (pieces.size != 2) return ""
    val parts = pieces[0].split(".").map { it.toIntOrNull() }
    val mask = pieces[1].toIntOrNull() ?: return ""
    if (parts.size != 4 || parts.any { it == null || it !in 0..255 } || mask !in 0..32) return ""
    val octets = parts.filterNotNull()
    var ip = 0L
    octets.forEach { ip = (ip shl 8) + it }
    // A peer address is a /32 (wg-easy gives 10.8.0.4/32). The server sits on .1 of
    // the tunnel's /24, so treat anything narrower than /24 as that /24.
    val net = if (mask > 24) 24 else mask
    val maskBits = if (net == 0) 0L else (0xffffffffL shl (32 - net)) and 0xffffffffL
    val gateway = (ip and maskBits) + 1
    return (0..3).map { octet -> ((gateway shr ((3 - octet) * 8)) and 255).toInt() }.joinToString(".")
}

fun parseWgConfig(text: String): WgSummary {
    val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }
    fun field(key: String): String {
        val line = lines.firstOrNull { it.lowercase().startsWith(key.lowercase()) } ?: return ""
        val eq = line.indexOf("=")
        return if (eq == -1) "" else line.substring(eq + 1).trim()
    }
    val address = field("Address").substringBefore(",").trim()
    val endpoint = field("Endpoint")
    val dns = field("DNS").substringBefore(",").trim()
    val allowed = field("AllowedIPs").replace(" ", "")
    val host = endpoint.replace(Regex(":\\d+$"), "").removePrefix("[").removeSuffix("]")
    val port = Regex(":(\\d+)$").find(endpoint)?.groupValues?.get(1)?.toIntOrNull() ?: 51820
    return WgSummary(
        address = address,
        gateway = gatewayFrom(address),
        endpoint = endpoint,
        endpointHost = host,
        endpointPort = port,
        dns = dns,
        fullTunnel = Regex("(^|,)0\\.0\\.0\\.0/0(,|$)").containsMatchIn(allowed),
        valid = lines.contains("[Interface]") && lines.contains("[Peer]") && field("PrivateKey").isNotEmpty() && endpoint.isNotEmpty(),
    )
}

fun formatBytes(value: Long?): String {
    if (value == null || value < 0) return "—"
    val units = listOf("B", "KB", "MB", "GB", "TB")
    var amount = value.toDouble()
    var index = 0
    while (amount >= 1024 && index < units.lastIndex) {
        amount /= 1024
        index += 1
    }
    val digits = if (amount >= 100 || index == 0) 0 else 1
    return "%.${digits}f %s".format(amount, units[index])
}
