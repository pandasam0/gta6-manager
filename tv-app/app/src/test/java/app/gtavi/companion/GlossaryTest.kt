package app.gtavi.companion

import app.gtavi.companion.translate.Glossary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GlossaryTest {
    private val g = Glossary(listOf("Lucia\tلوسيا", "Vice City\tفايس سيتي", "Vice\tفايس", "Jason Duval\tجيسون ديفال", "Jason\tجيسون", "bad line without tab"))

    @Test fun protectsAndRestoresRoundTrip() {
        val p = g.protect("Lucia drives to Vice City")
        assertFalse(p.text.contains("Lucia")); assertFalse(p.text.contains("Vice"))
        assertEquals("لوسيا drives to فايس سيتي", g.restore(p.text, p.map))
    }
    @Test fun longestMatchWins() {
        val p = g.protect("Vice City")
        assertEquals(1, p.map.size)
        assertEquals("فايس سيتي", g.restore(p.text, p.map))
    }
    @Test fun fullNameBeatsFirstName() = assertEquals("جيسون ديفال is here", g.protect("Jason Duval is here").let { g.restore(it.text, it.map).replace("is here", "is here") })
    @Test fun caseInsensitive() { val p = g.protect("lucia"); assertEquals(1, p.map.size) }
    @Test fun wordBoundaryOnly() { assertTrue(g.protect("Luciana").map.isEmpty()) }
    @Test fun tokenSurvivesTranslatorCasing() {
        val p = g.protect("Lucia and Jason")
        val mangled = p.text.lowercase()          // a translator may change case
        val out = g.restore(mangled, p.map)
        assertTrue(out.contains("لوسيا")); assertTrue(out.contains("جيسون"))
    }
    @Test fun noEntriesNoChange() { val p = g.protect("Hello world"); assertEquals("Hello world", p.text); assertTrue(p.map.isEmpty()) }
    @Test fun manyEntriesGetDistinctTokens() {
        val p = g.protect("Lucia Jason Vice City Lucia")
        assertEquals(4, p.map.size)
        assertEquals("لوسيا جيسون فايس سيتي لوسيا", g.restore(p.text, p.map))
    }
}
