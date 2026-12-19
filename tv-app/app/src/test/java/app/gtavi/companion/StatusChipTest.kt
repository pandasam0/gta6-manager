package app.gtavi.companion

import app.gtavi.companion.overlay.StatusChip
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StatusChipTest {
    @Test fun notConnectedCarriesTheStage() {
        assertEquals("رفيق ليونيدا ما يشوف صورة اللعبة: الـ PS5 في وضع السكون", StatusChip.notConnected("الـ PS5 في وضع السكون"))
        assertTrue(StatusChip.notConnected("  ").endsWith("ما بدأ الاتصال"))
    }

    @Test fun timingLeavesANormalStartAlone() {
        assertTrue(StatusChip.FIRST_AFTER_MS >= 10_000)
        assertTrue(StatusChip.REPEAT_MS > StatusChip.FIRST_AFTER_MS)
    }

    @Test fun warnsOnlyAfterPlayWasPressedAndForAWhile() {
        val at = 1_000_000L
        assertTrue(!StatusChip.shouldWarn(at + 5_000, 0L))                          // never pressed: never over live TV
        assertTrue(StatusChip.shouldWarn(at + 20_000, at))                          // just pressed
        assertTrue(!StatusChip.shouldWarn(at + StatusChip.PLAY_WINDOW_MS, at))      // window over
        assertTrue(!StatusChip.shouldWarn(at - 1, at))                              // clock went back
    }
}
