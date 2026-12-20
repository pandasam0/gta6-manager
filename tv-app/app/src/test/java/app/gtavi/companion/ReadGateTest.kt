package app.gtavi.companion

import app.gtavi.companion.ocr.OcrPipeline
import app.gtavi.companion.ocr.ReadGate
import app.gtavi.companion.ocr.ReadGate.Verdict
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReadGateTest {
    private fun flat(v: Int) = IntArray(48 * 12) { v }
    /** A picture that keeps moving: every sample differs a lot from the one before (camera pan, cutscene). */
    private fun moving(i: Int) = IntArray(48 * 12) { (it * 7 + i * 53) % 256 }

    @Test fun stillPictureNeverReadsTwice() {
        val g = ReadGate()
        val v = (0..20).map { g.decide(flat(30), it * 110L) }
        assertEquals(1, v.count { it == Verdict.READY })   // first still sample after the start
        assertTrue(v.none { it == Verdict.FORCED })
    }

    @Test fun newTextOverStillPictureReadsOnceItHolds() {
        val g = ReadGate(); var t = 0L
        repeat(4) { g.decide(flat(30), t); t += 110 }
        assertEquals(Verdict.CHANGING, g.decide(flat(200), t)); t += 110
        assertEquals(Verdict.READY, g.decide(flat(200), t)); t += 110
        assertEquals(Verdict.IDLE, g.decide(flat(200), t))
    }

    @Test fun movingPictureIsStillReadOnASchedule() {
        // The bug seen on the TV: in play the picture never holds still, so nothing was ever read.
        val g = ReadGate(maxWaitMs = 400)
        val v = (0 until 30).map { g.decide(moving(it), it * 110L) }   // 3.3 s of motion
        val forced = v.withIndex().filter { it.value == Verdict.FORCED }.map { it.index * 110L }
        assertTrue("forced reads: $forced", forced.size in 6..8)
        assertTrue(forced.first() in 400L..550L)
        forced.zipWithNext().forEach { (a, b) -> assertTrue(b - a >= 400) }
    }

    @Test fun slowDriftBelowTheChangeLineIsAlsoRead() {
        val g = ReadGate(maxWaitMs = 400)
        g.decide(flat(100), 0)
        var forced = 0
        for (i in 1..20) if (g.decide(flat(if (i % 2 == 0) 100 else 104), i * 110L) == Verdict.FORCED) forced++   // diff 4: between still and changed
        assertTrue(forced >= 3)
    }

    @Test fun afterMotionStopsTheStillPictureIsReadOnce() {
        val g = ReadGate(maxWaitMs = 400); var t = 0L
        repeat(10) { g.decide(moving(it), t); t += 110 }
        val after = (0..5).map { g.decide(flat(77), t).also { t += 110 } }
        assertEquals(1, after.count { it == Verdict.READY })
    }

    @Test fun shortFadeIsNotReadHalfDrawn() {
        val g = ReadGate(maxWaitMs = 400); var t = 0L
        g.decide(flat(0), t); g.decide(flat(0), t + 110); t += 220
        val v = listOf(40, 80, 120).map { g.decide(flat(it), t).also { t += 110 } }   // 330 ms fade
        assertTrue(v.none { it == Verdict.READY || it == Verdict.FORCED })
    }

    @Test fun smallStreamsAreScaledUpForOcr() {
        assertEquals(2f, OcrPipeline.ocrScale(540), 0.001f)
        assertEquals(1.5f, OcrPipeline.ocrScale(720), 0.001f)
        assertEquals(1f, OcrPipeline.ocrScale(1080), 0.001f)
        assertEquals(2f, OcrPipeline.ocrScale(360), 0.001f)
    }
}
