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
}
