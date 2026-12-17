package app.gtavi.companion

import app.gtavi.companion.translate.Glossary
import app.gtavi.companion.translate.Phrasebook
import app.gtavi.companion.translate.TrCache
import app.gtavi.companion.translate.TranslationCore
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TranslationCoreTest {
    private class MemCache : TrCache {
        val m = HashMap<String, String>()
        override suspend fun get(key: String) = m[key]
        override suspend fun put(key: String, ar: String) { m[key] = ar }
    }
    private var calls = 0
    private val seen = ArrayList<String>()
    private val cache = MemCache()
    private fun core(engine: suspend (String) -> String? = { t -> calls++; seen.add(t); "ترجمة:$t" }) = TranslationCore(
        Glossary(listOf("Lucia\tلوسيا")), Phrasebook(listOf("MISSION PASSED\tتمت المهمة")), cache, engine, clock = { 0L })

    @Test fun phrasebookSkipsEngine() = runTest {
        val r = core().translate("MISSION PASSED")!!
        assertEquals("phrasebook", r.source); assertEquals("تمت المهمة", r.ar); assertEquals(0, calls)
    }
    @Test fun engineThenCache() = runTest {
        val c = core()
        val a = c.translate("Get in the car")!!
        val b = c.translate("get in the car!")!!
        assertEquals("mlkit", a.source); assertEquals("cache", b.source); assertEquals(1, calls); assertEquals(a.ar, b.ar)
    }
    @Test fun glossaryProtectedBeforeEngineAndRestored() = runTest {
        val r = core().translate("Lucia is waiting")!!
        assertEquals(false, seen[0].contains("Lucia"))
        assertEquals(true, r.ar.contains("لوسيا"))
    }
    @Test fun ocrFixAppliedBeforeLookup() = runTest {
        assertEquals("phrasebook", core().translate("MISSI0N PASSED")!!.source)
    }
    @Test fun noLettersReturnsNull() = runTest { assertNull(core().translate("12/100 $")); assertEquals(0, calls) }
    @Test fun blankReturnsNull() = runTest { assertNull(core().translate("  ")) }
    @Test fun engineFailureReturnsNullAndDoesNotCache() = runTest {
        val c = core { null }
        assertNull(c.translate("Hello there"))
        assertEquals(0, cache.m.size)
    }
}
