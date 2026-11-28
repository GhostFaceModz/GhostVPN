package family.ghost.vpn

import family.ghost.vpn.data.DeviceAuth
import family.ghost.vpn.data.requestPinned
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * Opt-in, read-only: proves the device signature (X25519 + HMAC) is accepted by the
 * live API for an enrolled test peer. Set GHOSTVPN_HOST, GHOSTVPN_CERT_PIN and
 * GHOSTVPN_TEST_WG (path to that peer's WireGuard config).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MeLiveTest {
    @Test
    fun signedWhoAmI() {
        val host = System.getenv("GHOSTVPN_HOST").orEmpty()
        val pin = System.getenv("GHOSTVPN_CERT_PIN").orEmpty()
        val wg = System.getenv("GHOSTVPN_TEST_WG").orEmpty()
        assumeTrue(host.isNotBlank() && pin.length == 64 && wg.isNotBlank() && File(wg).canRead())
        val config = File(wg).readText()
        val me = requestPinned(host, 8443, pin, "GET", "/v1/me", null, null, DeviceAuth.headers(config, "GET", "/v1/me"))
        println("me clientId=${me.opt("clientId")} admin=${me.opt("admin")} avatar=${me.opt("avatar")}")
        assertTrue(me.optString("clientId").isNotBlank())
    }
}
