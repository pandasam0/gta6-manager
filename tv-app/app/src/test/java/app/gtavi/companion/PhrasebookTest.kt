package app.gtavi.companion

import app.gtavi.companion.translate.Phrasebook
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PhrasebookTest {
    private val p = Phrasebook(listOf("MISSION PASSED\tتمت المهمة", "Wanted level\tمستوى الطلب"))
    @Test fun exact() = assertEquals("تمت المهمة", p.lookup("MISSION PASSED"))
    @Test fun ignoresCasePunctuationSpaces() = assertEquals("تمت المهمة", p.lookup("  mission   passed! "))
    @Test fun unknownIsNull() = assertNull(p.lookup("Something else"))
    @Test fun partialIsNotAMatch() = assertNull(p.lookup("MISSION PASSED now"))
}
