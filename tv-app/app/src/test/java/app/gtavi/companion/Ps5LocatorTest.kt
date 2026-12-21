package app.gtavi.companion

import app.gtavi.companion.remoteplay.Console
import app.gtavi.companion.remoteplay.Ps5Locator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class Ps5LocatorTest {
    private fun c(host: String, name: String, ps5: Boolean = true) = Console(host, ready = true, standby = false, name = name, ps5 = ps5)

    @Test fun findsTheRegisteredPs5ByNameAtItsNewAddress() {
        val found = listOf(c("192.168.1.20", "PS4-Living", ps5 = false), c("192.168.1.31", "PS5-123"), c("192.168.1.40", "PS5-Guest"))
        assertEquals("192.168.1.31", Ps5Locator.pick(found, "PS5-123")?.host)
        assertEquals("192.168.1.31", Ps5Locator.pick(found, " ps5-123 ")?.host)   // case and spaces don't matter
    }

    @Test fun aNamedRegistrationNeverTakesAnotherConsole() {
        assertNull(Ps5Locator.pick(listOf(c("192.168.1.40", "PS5-Guest")), "PS5-123"))
        assertNull(Ps5Locator.pick(listOf(c("192.168.1.20", "PS5-123", ps5 = false)), "PS5-123"))   // a PS4 with that name is not it
    }

    @Test fun withoutASavedNameOnlyALonePs5IsTaken() {
        assertEquals("192.168.1.31", Ps5Locator.pick(listOf(c("192.168.1.31", "PS5-123"), c("192.168.1.20", "PS4", ps5 = false)), "")?.host)
        assertNull(Ps5Locator.pick(listOf(c("192.168.1.31", "A"), c("192.168.1.32", "B")), ""))   // two PS5s: could be a guest's
        assertNull(Ps5Locator.pick(emptyList(), ""))
    }

    @Test fun aLongNameCutAtRegistrationStillMatches() {
        val full = "بلايستيشن خليل في الصالة"          // longer than registration keeps
        val cut = full.take(14) + "\uFFFD"            // cut mid-letter
        assertEquals("192.168.1.31", Ps5Locator.pick(listOf(c("192.168.1.31", full)), cut)?.host)
        assertNull(Ps5Locator.pick(listOf(c("192.168.1.31", "PS5-1234")), "PS5"))  // a short saved name must match whole
    }
}
