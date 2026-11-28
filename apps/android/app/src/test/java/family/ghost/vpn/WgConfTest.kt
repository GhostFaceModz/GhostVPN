package family.ghost.vpn

import family.ghost.vpn.util.formatBytes
import family.ghost.vpn.util.gatewayFrom
import family.ghost.vpn.util.looksLikeInvite
import family.ghost.vpn.util.parseInvite
import family.ghost.vpn.util.parseWebInvite
import family.ghost.vpn.util.parseWgConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WgConfTest {
    @Test
    fun inviteAndConfig() {
        val pin = "ab".repeat(32)
        val invite = parseInvite("ghostvpn://import?host=203.0.113.10&port=8443&code=ABCD-EFGH-JKLM&pin=$pin")
        assertNotNull(invite)
        assertEquals("203.0.113.10", invite?.host)
        assertEquals(8443, invite?.port)
        assertNull(parseInvite("hello"))

        val summary = parseWgConfig(
            """
            [Interface]
            PrivateKey = AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAEE=
            Address = 10.8.0.2/24
            DNS = 10.8.0.1

            [Peer]
            PublicKey = AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAEI=
            AllowedIPs = 0.0.0.0/0, ::/0
            Endpoint = 203.0.113.10:51820
            """.trimIndent(),
        )
        assertTrue(summary.valid)
        assertEquals("10.8.0.1", summary.gateway)
        assertEquals("10.8.0.1", gatewayFrom("10.8.0.2/24"))
        // wg-easy hands out /32 peer addresses; the server is still .1 (1.4 pinged .5 here).
        assertEquals("10.8.0.1", gatewayFrom("10.8.0.4/32"))
        assertTrue(summary.fullTunnel)
        assertEquals("1.5 KB", formatBytes(1536))
        assertEquals("—", formatBytes(null))
    }

    @Test
    fun webInvite() {
        assertEquals("K7QX-2M9D-HT4P", parseWebInvite("Join me: https://vpn.example.test/i/k7qx-2m9d-ht4p thanks"))
        assertEquals("K7QX-2M9D-HT4P", parseWebInvite("https://vpn.example.test:443/i/K7QX-2M9D-HT4P"))
        assertNull(parseWebInvite("http://vpn.example.test/i/K7QX-2M9D-HT4P"))
        assertNull(parseWebInvite("https://vpn.example.test/i/short"))
        assertTrue(looksLikeInvite("https://vpn.example.test/i/K7QX-2M9D-HT4P"))
        assertTrue(!looksLikeInvite("just some copied text"))
    }
}
