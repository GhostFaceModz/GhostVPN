package family.ghost.vpn.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LinkCheckTest {
    @Test fun safeHttps() {
        val v = LinkCheck.inspect("https://ghostflix.uk/watch")
        assertEquals(Risk.Safe, v.risk)
        assertEquals("ghostflix.uk", v.host)
    }

    @Test fun rawIpIsDanger() {
        val v = LinkCheck.inspect("http://185.22.4.10/login")
        assertEquals(Risk.Danger, v.risk)
        assertTrue(v.reasons.any { it.contains("IP") })
    }

    @Test fun punycodeAndLookalike() {
        val v = LinkCheck.inspect("https://paypal.secure-account.top/login")
        assertTrue(v.risk == Risk.Caution || v.risk == Risk.Danger)
        assertTrue(v.reasons.any { it.contains("paypal", ignoreCase = true) || it.contains(".top") })
    }

    @Test fun userinfoTrick() {
        val v = LinkCheck.inspect("https://ghostvpn.uk@evil.example/login")
        assertTrue(v.reasons.any { it.contains("@") })
    }

    @Test fun javascriptBlocked() {
        val v = LinkCheck.inspect("javascript:alert(1)")
        assertEquals(Risk.Danger, v.risk)
    }

    @Test fun openPhishHit() {
        val v = LinkCheck.inspect("https://phish.example/login", listedUrl = true)
        assertEquals(Risk.Danger, v.risk)
        assertTrue(v.reasons.any { it.contains("OpenPhish") })
    }
}
