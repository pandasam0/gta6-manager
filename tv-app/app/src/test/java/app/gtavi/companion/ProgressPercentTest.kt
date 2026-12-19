package app.gtavi.companion

import app.gtavi.companion.tracker.Category
import app.gtavi.companion.tracker.ProgressPercent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProgressPercentTest {
    private val cats = listOf(Category("a", "Gang Operations", null, 39, 19), Category("b", "Bank Jobs", null, 22, 15), Category("c", "Vaults", null, 100, 0))

    @Test fun gameFigureWinsOverCounters() {
        val s = ProgressPercent.pick(77.4, "2026-12-19T10:40:00+00:00", cats)
        assertEquals(77.4, s.percent, 0.0)
        assertTrue(s.fromGame)
        assertEquals("2026-12-19T10:40:00+00:00", s.gameAtIso)
    }

    @Test fun withoutGameFigureItIsTheCounterEstimate() {
        val s = ProgressPercent.pick(null, null, cats)
        assertFalse(s.fromGame)
        assertNull(s.gameAtIso)
        assertEquals(21.1, s.percent, 0.0)   // (19+15+0)/(39+22+100) = 21.1%
    }

    @Test fun zeroGameFigureCountsAsUnknown() {
        assertFalse(ProgressPercent.pick(0.0, "x", cats).fromGame)
    }

    @Test fun capsAndRounds() {
        assertEquals(100.0, ProgressPercent.pick(104.0, null, cats).percent, 0.0)
        assertEquals(74.9, ProgressPercent.pick(74.94, null, cats).percent, 0.0)
    }

    @Test fun countersOverTheirTotalDoNotPushPast100AndEmptyListIsZero() {
        assertEquals(100.0, ProgressPercent.pick(null, null, listOf(Category("a", "A", null, 10, 15))).percent, 0.0)
        assertEquals(0.0, ProgressPercent.pick(null, null, emptyList()).percent, 0.0)
    }
}
