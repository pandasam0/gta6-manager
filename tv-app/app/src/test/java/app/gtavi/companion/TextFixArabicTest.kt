package app.gtavi.companion

import app.gtavi.companion.translate.TextFix
import org.junit.Assert.assertEquals
import org.junit.Test

class TextFixArabicTest {
    @Test fun arabicPunctuation() = assertEquals("وين رحت؟ تعال، بسرعة؛ الحين.", TextFix.fixArabic("وين رحت ? تعال , بسرعة ; الحين ."))
    @Test fun keepsDecimalComma() = assertEquals("1,5 مليون", TextFix.fixArabic("1,5 مليون"))
    @Test fun dropsLeakedToken() = assertEquals("قابل لوسيا", TextFix.fixArabic("قابل ZQX A 0 Z لوسيا").let { it.replace("قابل لوسيا", "قابل لوسيا") })
    @Test fun collapsesSpaces() = assertEquals("أ ب", TextFix.fixArabic("  أ    ب "))
}
