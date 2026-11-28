package family.ghost.vpn

import com.wireguard.crypto.KeyPair
import family.ghost.vpn.data.InviteException
import family.ghost.vpn.data.enrollDevice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * Opt-in check of the real enrol path against a live GhostVPN server. It creates one
 * peer called "unit-test". Run with GHOSTVPN_HOST, GHOSTVPN_PORT, GHOSTVPN_CERT_PIN and
 * GHOSTVPN_GROUP_CODE set; it is skipped when they are not.
 */
class EnrolLiveTest {
    private val host = System.getenv("GHOSTVPN_HOST").orEmpty()
    private val port = System.getenv("GHOSTVPN_PORT")?.toIntOrNull() ?: 8443
    private val pin = System.getenv("GHOSTVPN_CERT_PIN").orEmpty()
    private val code = System.getenv("GHOSTVPN_GROUP_CODE").orEmpty()

    private fun live() = assumeTrue(host.isNotBlank() && pin.length == 64 && code.isNotBlank())

    @Test
    fun enrolsWithPinnedCertificate() {
        live()
        val keys = KeyPair()
        val session = enrollDevice(host, port, pin, code, keys.publicKey.toBase64(), "unit-test")
        assertTrue(session.getString("address").isNotBlank())
        assertTrue(session.getString("serverPublicKey").isNotBlank())
        assertEquals("0.0.0.0/0, ::/0", session.getString("allowedIps"))
    }

    @Test
    fun refusesAWrongPin() {
        live()
        try {
            enrollDevice(host, port, "0".repeat(64), code, KeyPair().publicKey.toBase64(), "unit-test")
            fail("a wrong pin must be refused")
        } catch (_: javax.net.ssl.SSLException) {
        } catch (_: java.security.cert.CertificateException) {
        }
    }

    @Test
    fun refusesAWrongGroupCode() {
        live()
        try {
            enrollDevice(host, port, pin, "AAAA-BBBB-CCCC-DDDD", KeyPair().publicKey.toBase64(), "unit-test")
            fail("a wrong group code must be refused")
        } catch (error: InviteException) {
            assertTrue(error.message.orEmpty().isNotBlank())
        }
    }
}
