package app.gtavi.companion

import app.gtavi.companion.data.Regions
import app.gtavi.companion.tracker.Category
import app.gtavi.companion.tracker.EventDetector
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class EventDetectorTest {
    private val cats = listOf(
        Category("cat.waink", "WAiNK Locations Scanned", null, 100, 0),
        Category("cat.flamingos", "Cocaine Flamingos Destroyed", null, 100, 0),
        Category("cat.stunts", "Stunts Completed", null, 300, 0),
        Category("cat.bank_jobs", "Bank Jobs Fully Completed", null, 22, 0)
    )
    private val out = ArrayList<JSONObject>()
    private lateinit var d: EventDetector
    @Before fun setUp() { out.clear(); d = EventDetector({ cats }) { out.add(it) } }
    private fun r(region: String, text: String) = Reading(region, text, 1, 1)

    @Test fun missionPassedWithName() {
        d.onReading(r(Regions.MISSION, "MISSION PASSED\nThe Big Score"))
        assertEquals(1, out.size); assertEquals("mission_passed", out[0].getString("type")); assertEquals("The Big Score", out[0].getString("name"))
    }
    @Test fun missionPassedToleratesOcrNoise() {
        d.onReading(r(Regions.MISSION, "MISSI0N PASSEO\nFirst Date"))
        assertEquals(1, out.size)
    }
    @Test fun missionNeverFiresOnUnrelatedText() {
        d.onReading(r(Regions.MISSION, "Press X to continue\nMission briefing")); assertEquals(0, out.size)
    }
    @Test fun missionDebounced() {
        d.onReading(r(Regions.MISSION, "MISSION PASSED\nA")); d.onReading(r(Regions.MISSION, "MISSION PASSED\nA")); assertEquals(1, out.size)
    }
    @Test fun counterMatchedByName() {
        d.onReading(r(Regions.ALERTS, "Cocaine Flamingos Destroyed 12/100"))
        assertEquals(1, out.size)
        assertEquals("cat.flamingos", out[0].getString("category_id")); assertEquals(12, out[0].getInt("current")); assertEquals(100, out[0].getInt("total"))
    }
    @Test fun counterLabelOnPreviousLine() {
        d.onReading(r(Regions.ALERTS, "WAiNK Locations Scanned\n7/100")); assertEquals("cat.waink", out[0].getString("category_id"))
    }
    @Test fun counterWithWrongTotalIgnored() {
        d.onReading(r(Regions.ALERTS, "Stunts Completed 5/100")); assertEquals(0, out.size)
    }
    @Test fun counterCurrentAboveTotalIgnored() {
        d.onReading(r(Regions.ALERTS, "Stunts Completed 400/300")); assertEquals(0, out.size)
    }
    @Test fun counterUnknownLabelIgnored() {
        d.onReading(r(Regions.ALERTS, "Something Else 5/100")); assertEquals(0, out.size)
    }
    @Test fun counterSameValueNotResent() {
        d.onReading(r(Regions.ALERTS, "Stunts Completed 5/300")); d.onReading(r(Regions.ALERTS, "Stunts Completed 5/300")); d.onReading(r(Regions.ALERTS, "Stunts Completed 6/300"))
        assertEquals(2, out.size)
    }
    @Test fun counterWithoutCategoriesLoadedIgnored() {
        val e = EventDetector({ emptyList() }) { out.add(it) }; e.onReading(r(Regions.ALERTS, "Stunts Completed 5/300")); assertEquals(0, out.size)
    }
    @Test fun moneyNeedsTwoEqualReads() {
        d.onReading(r(Regions.MONEY, "\$1,250")); assertEquals(0, out.size)
        d.onReading(r(Regions.MONEY, "\$1,250")); assertEquals(1, out.size); assertEquals(1250L, out[0].getLong("amount"))
        d.onReading(r(Regions.MONEY, "\$1,250")); assertEquals(1, out.size)
    }
    @Test fun moneyFlickerIgnored() {
        d.onReading(r(Regions.MONEY, "\$1,250")); d.onReading(r(Regions.MONEY, "\$9,999")); d.onReading(r(Regions.MONEY, "\$1,250")); assertEquals(0, out.size)
    }
    @Test fun everyEventHasUniqueIdAndType() {
        d.onReading(r(Regions.ALERTS, "Stunts Completed 5/300")); d.onReading(r(Regions.ALERTS, "Stunts Completed 6/300"))
        assertEquals(2, out.map { it.getString("id") }.toSet().size); assertTrue(out.all { it.getString("type") == "counter" })
    }
    @Test fun subtitleRegionProducesNoEvents() { d.onReading(r(Regions.SUBTITLE, "MISSION PASSED 5/100")); assertEquals(0, out.size) }
}
