package app.gtavi.companion

import app.gtavi.companion.data.Regions
import app.gtavi.companion.data.TranslationPolicy
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TranslationPolicyTest {
    private val defaults = TranslationPolicy({ TranslationPolicy.defaultOn(it) }, { false })
    @Test fun defaultOnlySubtitles() {
        assertTrue(defaults.shouldTranslate(Regions.SUBTITLE))
        assertFalse(defaults.shouldTranslate(Regions.MISSION))
        assertFalse(defaults.shouldTranslate(Regions.ALERTS))
        assertFalse(defaults.shouldTranslate(Regions.MONEY))
    }
    @Test fun pauseBlocksEverything() {
        val p = TranslationPolicy({ true }, { true })
        for (r in listOf(Regions.SUBTITLE, Regions.MISSION, Regions.ALERTS)) assertFalse(p.shouldTranslate(r))
    }
    @Test fun userCanEnableOtherRegions() {
        val p = TranslationPolicy({ it == Regions.ALERTS }, { false })
        assertTrue(p.shouldTranslate(Regions.ALERTS)); assertFalse(p.shouldTranslate(Regions.SUBTITLE))
    }
    @Test fun moneyNeverTranslatable() = assertFalse(TranslationPolicy.translatable(Regions.MONEY))
    @Test fun regionDefaultsHaveUniqueIds() {
        val ids = Regions.defaults().map { it.id }; assertTrue(ids.toSet().size == ids.size)
    }
    @Test fun regionBoxesAreValid() = Regions.defaults().forEach {
        assertTrue(it.id, it.l in 0f..1f && it.t in 0f..1f && it.r in 0f..1f && it.b in 0f..1f && it.r > it.l && it.b > it.t)
    }
}
