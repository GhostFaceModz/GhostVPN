package family.ghost.vpn

import family.ghost.vpn.data.requestPinned
import family.ghost.vpn.data.speedTest
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Opt-in, read-only checks against the live server: /v1/stats and the speed test. Creates nothing. */
class StatsLiveTest {
    private val host = System.getenv("GHOSTVPN_HOST").orEmpty()
    private val port = System.getenv("GHOSTVPN_PORT")?.toIntOrNull() ?: 8443
    private val pin = System.getenv("GHOSTVPN_CERT_PIN").orEmpty()

    @Test
    fun statsAndSpeed() {
        assumeTrue(host.isNotBlank() && pin.length == 64)
        val stats = requestPinned(host, port, pin, "GET", "/v1/stats", null, null)
        assertTrue(stats.optBoolean("ok"))
        println("stats online=${stats.opt("online")} devices=${stats.opt("devices")} blocked=${stats.opt("blocked")} queries=${stats.opt("queries")}")
        val speed = speedTest(host, port, pin)
        println("speed down=${"%.1f".format(speed.downMbps)} up=${"%.1f".format(speed.upMbps)} ping=${speed.pingMs}")
        assertTrue(speed.downMbps > 0 && speed.upMbps > 0)
    }
}
