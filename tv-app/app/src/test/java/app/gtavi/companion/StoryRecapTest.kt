package app.gtavi.companion

import app.gtavi.companion.story.Kv
import app.gtavi.companion.story.StoryLog
import app.gtavi.companion.story.StoryRecap
import app.gtavi.companion.translate.Glossary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StoryRecapTest {
    private val g = Glossary(listOf("Lucia\tلوسيا\tp", "Jason\tجيسون\tp", "Vice City\tفايس سيتي\tl", "Port Gellhorn\tبورت غيلهورن\tl"))
    private class MapKv : Kv { val m = HashMap<String, String>(); override fun get(k: String) = m[k]; override fun put(k: String, v: String?) { if (v == null) m.remove(k) else m[k] = v } }
    private val min = 60_000L

    @Test fun speakerLabel() {
        assertEquals("Lucia", StoryRecap.speaker("LUCIA: Let's go"))
        assertEquals("Jason Duval", StoryRecap.speaker("jason duval: hey"))
        assertEquals(null, StoryRecap.speaker("No label here"))
    }

    @Test fun recapNamesPeoplePlacesAndLastLine() {
        val lines = listOf(
            StoryRecap.Line("LUCIA: We go to Vice City", "لوسيا: نروح فايس سيتي", 0),
            StoryRecap.Line("JASON: Fine", "جيسون: طيب", 5 * min),
            StoryRecap.Line("LUCIA: Port Gellhorn after", "لوسيا: بعدين بورت غيلهورن", 12 * min))
        val r = StoryRecap.build(lines, g, listOf("خلصت مهمة: الأولى"))
        assertEquals("آخر جلسة: 12 دقيقة، 3 جملة حوار", r[0])
        assertEquals("الشخصيات: لوسيا، جيسون", r[1])
        assertTrue(r[2].startsWith("الأماكن: ") && r[2].contains("فايس سيتي") && r[2].contains("بورت غيلهورن"))
        assertEquals("اللي صار: خلصت مهمة: الأولى", r[3])
        assertEquals("آخر كلام: «لوسيا: بعدين بورت غيلهورن»", r[4])
    }

    @Test fun emptyRecap() = assertTrue(StoryRecap.build(emptyList(), g).isEmpty())

    @Test fun gapStartsNewSessionAndKeepsLastRecap() {
        val log = StoryLog(MapKv(), g, gapMs = 10 * min)
        log.add("LUCIA: one", "١", 0); log.add("LUCIA: two", "٢", 2 * min)
        log.event("خلصت مهمة: س", 3 * min)
        assertTrue(log.currentRecap(4 * min)[0].startsWith("هذي الجلسة:"))
        // quiet for longer than the gap: the session counts as finished
        assertTrue(log.currentRecap(30 * min).isEmpty())
        assertTrue(log.lastRecap(30 * min).any { it.contains("خلصت مهمة: س") })
        log.add("JASON: new day", "يوم جديد", 60 * min)
        val prev = log.lastRecap(61 * min)
        assertEquals("آخر جلسة: 2 دقيقة، 2 جملة حوار", prev[0])
        assertTrue(log.currentRecap(61 * min).none { it.contains("خلصت مهمة") })   // events moved with the old session
    }

    @Test fun repeatedLineNotDuplicated() {
        val log = StoryLog(MapKv(), g)
        log.add("LUCIA: same", "نفس", 0); log.add("LUCIA: same", "نفس", 1000)
        assertTrue(log.currentRecap(2000)[0].contains("1 جملة"))
    }

    @Test fun capsLines() {
        val log = StoryLog(MapKv(), g, maxLines = 5)
        for (i in 0 until 20) log.add("line $i", "س $i", i * 1000L)
        assertTrue(log.currentRecap(21_000)[0].contains("5 جملة"))
    }
}
