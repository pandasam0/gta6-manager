package app.gtavi.companion

import app.gtavi.companion.translate.Glossary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GlossaryTypesTest {
    private val g = Glossary(listOf("# comment\tignored", "Lucia\tلوسيا\tp", "Lucia Caminos\tلوسيا كامينوس\tp", "Vice City\tفايس سيتي\tl", "FIB\tFIB"))

    @Test fun commentsSkippedAndTypesRead() {
        assertEquals(4, g.terms.size)
        assertEquals(Glossary.Type.PLACE, g.terms.first { it.en == "Vice City" }.type)
        assertEquals(Glossary.Type.OTHER, g.terms.first { it.en == "FIB" }.type)
    }
    @Test fun mentionsLongestNameOnce() {
        val m = g.mentions("Lucia Caminos drove to Vice City")
        assertEquals(listOf("لوسيا كامينوس", "فايس سيتي"), m.map { it.ar })
    }
    @Test fun arabicFor() { assertEquals("لوسيا", g.arabicFor("lucia")); assertNull(g.arabicFor("Nobody")) }
    @Test fun restoreToleratesSpacesInToken() {
        val p = g.protect("Lucia")
        val tok = p.map.keys.first()
        assertEquals("مرحبا لوسيا", g.restore("مرحبا " + tok.toCharArray().joinToString(" "), p.map))
    }
    @Test fun shippedGlossaryParses() {
        val lines = java.io.File("src/main/assets/glossary.tsv").readLines()
        val shipped = Glossary(lines)
        assertEquals(lines.count { it.isNotBlank() && !it.startsWith("#") }, shipped.terms.size)
        assertEquals("لوسيا كامينوس", shipped.mentions("Lucia Caminos is here").single().ar)
    }
}
