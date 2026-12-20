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

    @Test fun stillPictureIsReadOnlyNowAndThen() {
        val g = ReadGate(stillReadMs = 1500)
        val reads = (0..20).filter { g.decide(flat(30), it * 110L).let { v -> v == Verdict.READY || v == Verdict.FORCED } }.map { it * 110L }
        assertEquals(listOf(110L, 1650L), reads)   // first still sample, then once more after 1.5 s
    }

    @Test fun tinyChangeOnAStillPictureIsStillReadSoon() {
        // A short line in the tall strip moves the grid's average by less than the "still" line.
        val g = ReadGate(stillReadMs = 1500); var t = 0L
        repeat(3) { g.decide(flat(40), t); t += 110 }
        val sig = flat(40).also { for (i in 0 until 70) it[200 + i] = 56 }   // 70 of 576 cells +16: average change ~1.9
        val reads = (0 until 15).map { g.decide(sig, t).also { t += 110 } }.count { it == Verdict.READY }
        assertTrue(reads >= 1)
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

    @Test fun readsAreNeverCloserThanHalfTheWait() {
        val g = ReadGate(maxWaitMs = 400)
        val reads = ArrayList<Long>(); var t = 0L; var sig = moving(0)
        for (i in 0 until 60) {
            if (i % 2 == 0) sig = moving(i)   // moving, then one still sample, again and again
            val v = g.decide(sig, t)
            if (v == Verdict.READY || v == Verdict.FORCED) reads += t
            t += 110
        }
        assertTrue("reads: $reads", reads.size >= 5)
        reads.zipWithNext().forEach { (a, b) -> assertTrue("$a -> $b", b - a >= 200) }
    }

    @Test fun slowPanWithAnOccasionalStillSampleKeepsReading() {
        val g = ReadGate(maxWaitMs = 400); var v = 100; var reads = 0
        for (i in 0 until 60) {   // 6.6 s: brighter by 4 on two samples out of three
            if (i % 3 != 2) v += 4
            val r = g.decide(flat(v % 256), i * 110L)
            if (r == Verdict.READY || r == Verdict.FORCED) reads++
        }
        assertTrue("reads: $reads", reads >= 8)
    }

    @Test fun smallLineChangeOverStillPictureIsRead() {
        val g = ReadGate(); var t = 0L
        repeat(3) { g.decide(flat(50), t); t += 110 }
        g.decide(flat(54), t); t += 110                       // a change between "still" and "changed"
        assertEquals(Verdict.READY, g.decide(flat(54), t))
    }

    @Test fun cropsAreSizedForOcr() {
        assertEquals(2f, OcrPipeline.cropScale(540, 768, 108), 0.001f)                // 540p strip: enlarged x2 (1080p-sized letters)
        assertEquals(1.5f, OcrPipeline.cropScale(720, 1024, 130), 0.001f)             // 720p strip: enlarged x1.5
        assertEquals(1700f / 1200, OcrPipeline.cropScale(540, 1200, 100), 0.001f)     // enlarging stops at 1700 px wide
        assertEquals(1f, OcrPipeline.cropScale(1080, 1651, 151), 0.001f)              // 1080p subtitle strip: as is, never shrunk
        assertEquals(1f, OcrPipeline.cropScale(1080, 1920, 216), 0.001f)              // wider than 1700: still not shrunk (letters would go unread)
        assertEquals(1f, OcrPipeline.cropScale(720, 640, 216), 0.001f)                // mission box: as is
    }

    @Test fun ocrVariantsOfOneLineCountAsTheSameText() {
        assertTrue(OcrPipeline.sameText("Meet me at the north dock after midnight.", "Meet me at the north dock after midnight"))
        assertTrue(OcrPipeline.sameText("", ""))
        assertTrue(!OcrPipeline.sameText("Meet me at the north dock", "SPEED LIMIT 45"))
    }

    @Test fun smallStreamsAreScaledUpForOcr() {
        assertEquals(2f, OcrPipeline.ocrScale(540), 0.001f)
        assertEquals(1.5f, OcrPipeline.ocrScale(720), 0.001f)
        assertEquals(1f, OcrPipeline.ocrScale(1080), 0.001f)
        assertEquals(2f, OcrPipeline.ocrScale(360), 0.001f)
    }
}
