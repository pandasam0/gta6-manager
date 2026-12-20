package app.gtavi.companion

import app.gtavi.companion.translate.Glossary
import app.gtavi.companion.translate.Phrasebook
import app.gtavi.companion.translate.TrCache
import app.gtavi.companion.translate.Translated
import app.gtavi.companion.translate.TranslationCore
import app.gtavi.companion.translate.TranslationMemory
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TranslationCoreMemoryTest {
    private class MemCache : TrCache {
        val m = HashMap<String, String>()
        override suspend fun get(key: String) = m[key]
        override suspend fun put(key: String, ar: String) { m[key] = ar }
    }
    private var calls = 0
    private fun core(mem: TranslationMemory = TranslationMemory(), engine: suspend (String) -> String? = { calls++; "ترجمة آلية , تمام ?" }) =
        TranslationCore(Glossary(listOf("Lucia\tلوسيا\tp")), Phrasebook(listOf("MISSION PASSED\tتمت المهمة")), MemCache(), engine, clock = { 0L }, memory = mem)

    @Test fun misreadOfEarlierLineReusesItWithoutEngine() = runTest {
        val c = core()
        c.translate("We need to leave before the police arrive")
        val r = c.translate("We need to leave before the pol1ce arrive")!!
        assertEquals("memory", r.source); assertEquals(1, calls)
    }

    @Test fun correctionWinsForLineAndNearMisread() = runTest {
        val c = core()
        c.translate("Meet me at the docks tonight")
        c.correct("Meet me at the docks tonight", "قابلني عند الميناء الليلة")
        val a = c.translate("Meet me at the docks tonight")!!
        val b = c.translate("Meet me at the d0cks tonight")!!
        assertEquals("fix", a.source); assertEquals("قابلني عند الميناء الليلة", a.ar)
        assertEquals("fix", b.source); assertEquals("قابلني عند الميناء الليلة", b.ar)
    }

    @Test fun correctionBeatsPhrasebook() = runTest {
        val c = core(); c.correct("MISSION PASSED", "المهمة نجحت")
        assertEquals("المهمة نجحت", c.translate("MISSION PASSED")!!.ar)
    }

    @Test fun quickGuessShownThenEngineResult() = runTest {
        val mem = TranslationMemory()
        mem.put("i will wait for you by the old pier tonight", "بنتظرك عند الرصيف القديم", TranslationMemory.Kind.ENGINE)
        val quick = ArrayList<Translated>()
        val r = core(mem).translate("I will wait for you by the pier") { quick.add(it) }!!
        assertEquals(1, quick.size); assertEquals("quick", quick[0].source); assertEquals("بنتظرك عند الرصيف القديم", quick[0].ar)
        assertEquals("mlkit", r.source); assertEquals(1, calls)
    }

    @Test fun noQuickGuessWithoutCloseLine() = runTest {
        val quick = ArrayList<Translated>()
        core().translate("Completely new sentence here") { quick.add(it) }
        assertTrue(quick.isEmpty())
    }

    @Test fun engineOutputTidiedArabic() = runTest {
        val r = core().translate("Is it fine, Lucia")!!
        assertEquals("ترجمة آلية، تمام؟", r.ar)
    }

    @Test fun phrasebookLinesSeededIntoMemory() = runTest {
        val c = core()
        assertEquals("تمت المهمة", c.memory.exact("mission passed")!!.ar)
    }

    @Test fun translateLinesKeepsLineBreaks() = runTest {
        val c = core(engine = { t -> calls++; "ع:$t" })
        val r = c.translateLines("Settings\n\nMap\n123")!!
        assertEquals(2, r.ar.lines().size); assertEquals(2, calls)
    }

    @Test fun translateLinesNullWhenNothing() = runTest { assertNull(core().translateLines("12\n$$")) }

    @Test fun blankEngineOutputIsNull() = runTest {
        assertNull(core(engine = { "ZQXA0Z" }).translate("Just a token line"))
    }

    @Test fun startOfALineSeenBeforeShowsItsWholeTranslationAtOnce() = runTest {
        var n = 0
        val c = core(engine = { n++; if (n == 1) "علينا نطلع قبل لا توصل الشرطة" else "لازم نطلع قبل" })
        c.translate("We need to leave before the police show up")
        var quick: String? = null
        val r = c.translate("We need to leave before") { quick = it.ar }!!
        assertEquals("علينا نطلع قبل لا توصل الشرطة", quick)   // shown at once
        assertEquals("لازم نطلع قبل", r.ar)                     // then the read line's own translation (it may be a whole line)
    }

    @Test fun startWithoutTheLaterNegationIsNotMatched() {
        val m = TranslationMemory(); m.put("we can trust him no more", "x", TranslationMemory.Kind.ENGINE)
        assertNull(m.prefix("we can trust him"))
    }

    @Test fun shortStartIsNotEnough() {
        val m = TranslationMemory(); m.put("we need to leave before the police show up", "x", TranslationMemory.Kind.ENGINE)
        assertNull(m.prefix("we need"))                          // under 3 words
        assertNull(m.prefix("we need to"))                       // under half the line
        assertEquals("x", m.prefix("we need to leave before")?.ar)
    }

    @Test fun startSharedByTwoLinesIsNotGuessed() {
        val m = TranslationMemory()
        m.put("where did you hide the money", "a", TranslationMemory.Kind.ENGINE)
        m.put("where did you hide the car", "b", TranslationMemory.Kind.ENGINE)
        assertNull(m.prefix("where did you hide the"))
    }

    @Test fun knowsLinesSeenBefore() {
        val m = TranslationMemory(); m.put("keep the car running", "x", TranslationMemory.Kind.ENGINE)
        assertTrue(m.knows("keep the car running")); assertTrue(m.knows("keep the car runnlng")); assertTrue(!m.knows("nothing like it at all"))
    }

}
