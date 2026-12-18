package app.gtavi.companion

import app.gtavi.companion.translate.TranslationMemory
import app.gtavi.companion.translate.TranslationMemory.Kind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TranslationMemoryTest {
    private fun mem() = TranslationMemory().apply {
        put("get in the car now", "اركب السيارة الحين", Kind.ENGINE, 1)
        put("we need to leave before the police arrive", "لازم نطلع قبل لا توصل الشرطة", Kind.ENGINE, 2)
    }

    @Test fun exactHit() = assertEquals("اركب السيارة الحين", mem().exact("get in the car now")!!.ar)

    @Test fun ocrMisreadMatchesApproximately() {
        val m = mem().fuzzy("we need to leave before the pol1ce arrive")
        assertNotNull(m); assertEquals("لازم نطلع قبل لا توصل الشرطة", m!!.entry.ar); assertTrue(m.score < 1.0)
    }

    @Test fun differentLineDoesNotMatch() = assertNull(mem().fuzzy("we need to find the boat before dawn"))

    @Test fun negationNeverMatches() {
        val m = TranslationMemory().apply { put("i want to go there with you", "أبي أروح هناك معك", Kind.ENGINE) }
        assertNull(m.fuzzy("i don t want to go there with you"))
        assertNull(m.fuzzy("i never want to go there with you"))
    }

    @Test fun numbersMustAgree() {
        val m = TranslationMemory().apply { put("you have 30 seconds left to escape", "باقي لك 30 ثانية للهروب", Kind.ENGINE) }
        assertNull(m.fuzzy("you have 50 seconds left to escape"))
        assertNotNull(m.fuzzy("you have 30 seconds left to escap"))
    }

    @Test fun lowerKindNeverOverwritesHigher() {
        val m = TranslationMemory()
        m.put("hello there friend", "تصحيحي", Kind.USER)
        m.put("hello there friend", "آلة", Kind.ENGINE)
        assertEquals("تصحيحي", m.exact("hello there friend")!!.ar)
        m.put("hello there friend", "تصحيح أحدث", Kind.USER)
        assertEquals("تصحيح أحدث", m.exact("hello there friend")!!.ar)
    }

    @Test fun tiePrefersCorrection() {
        val m = TranslationMemory()
        m.put("meet me at the docks tonight", "آلة", Kind.ENGINE)
        m.put("meet me at the dock tonight", "تصحيح", Kind.USER)
        assertEquals("تصحيح", m.fuzzy("meet me at the docks tonight", minKind = Kind.USER)!!.entry.ar)
        assertEquals("آلة", m.fuzzy("meet me at the docks tonight")!!.entry.ar)   // exact engine line still wins by default
    }

    @Test fun userOnlySearchSkipsEngine() {
        val m = mem()
        assertNull(m.fuzzy("get in the car now", minKind = Kind.USER))
    }

    @Test fun evictsOldestMachineEntryOnly() {
        val m = TranslationMemory(maxEntries = 3)
        m.put("first engine line here", "1", Kind.ENGINE, 1)
        m.put("user fixed line here", "2", Kind.USER, 0)
        m.put("second engine line here", "3", Kind.ENGINE, 5)
        m.put("third engine line here", "4", Kind.ENGINE, 9)
        assertEquals(3, m.size)
        assertNull(m.exact("first engine line here"))
        assertNotNull(m.exact("user fixed line here"))
    }

    @Test fun shortLinesOnlyExact() {
        val m = TranslationMemory().apply { put("go go", "يلا", Kind.ENGINE) }
        assertNull(m.fuzzy("go g0"))
    }

    @Test fun removeForgets() {
        val m = mem(); m.remove("get in the car now")
        assertNull(m.fuzzy("get in the car nw"))
    }

    @Test fun differentWordsNeverMatchEvenIfClose() {
        val m = TranslationMemory().apply {
            put("you left the area", "خرجت من المنطقة", Kind.CURATED)
            put("i ll meet you at the bar", "بقابلك عند البار", Kind.ENGINE)
            put("get in the car now", "اركب السيارة الحين", Kind.ENGINE)
        }
        assertNull(m.fuzzy("you left the car"))
        assertNull(m.fuzzy("i ll meet you at the bank"))
        assertNull(m.fuzzy("get in the bar now"))
    }

    @Test fun ocrMisreadsStillMatch() {
        val m = TranslationMemory().apply { put("meet me at the docks tonight", "قابلني عند الميناء الليلة", Kind.ENGINE) }
        assertNotNull(m.fuzzy("rneet me at the d0cks tonight"))
        assertNotNull(m.fuzzy("meet me at the docks tonght"))
        assertNotNull(m.fuzzy("meet me at the dock5 tonight"))
    }

    @Test fun looseModeForQuickGuessOnly() {
        val m = TranslationMemory().apply { put("you left the area", "خرجت من المنطقة", Kind.CURATED) }
        assertNotNull(m.fuzzy("you left the car", 0.72, strict = false))
    }
}
