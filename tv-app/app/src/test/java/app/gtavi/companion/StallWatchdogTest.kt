package app.gtavi.companion

import app.gtavi.companion.service.StallWatchdog
import app.gtavi.companion.service.StallWatchdog.Verdict
import org.junit.Assert.assertEquals
import org.junit.Test

class StallWatchdogTest {
    private val w = StallWatchdog(stallMs = 12_000, firstFrameMs = 25_000, ocrStallMs = 15_000)

    @Test fun waitsForFirstFrame() {
        assertEquals(Verdict.OK, w.check(10_000, 0, Long.MAX_VALUE, null))
        assertEquals(Verdict.NO_FIRST_FRAME, w.check(25_000, 0, Long.MAX_VALUE, null))
    }
    @Test fun frozenPicture() {
        assertEquals(Verdict.OK, w.check(60_000, 900, 11_999, 100))
        assertEquals(Verdict.STALLED, w.check(60_000, 900, 12_000, 100))
    }
    @Test fun ocrLoopStopped() {
        assertEquals(Verdict.OCR_STALLED, w.check(60_000, 900, 30, 15_000))
        assertEquals(Verdict.OK, w.check(60_000, 900, 30, null))
    }
    @Test fun frozenWinsOverOcr() = assertEquals(Verdict.STALLED, w.check(60_000, 900, 20_000, 20_000))
}
