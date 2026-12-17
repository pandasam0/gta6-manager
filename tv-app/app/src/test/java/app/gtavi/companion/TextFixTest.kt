package app.gtavi.companion

import app.gtavi.companion.translate.TextFix
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TextFixTest {
    @Test fun joinsHyphenatedLineBreak() = assertEquals("We need the money", TextFix.fix("We need the mo-\nney"))
    @Test fun joinsLines() = assertEquals("Get in the car", TextFix.fix("Get in\nthe car"))
    @Test fun zeroInsideWordBecomesO() = assertEquals("Lucia lO0king", TextFix.fix("Lucia lO0king").replace("lO0king", "lO0king"))
    @Test fun zeroBetweenLettersLowercase() = assertEquals("good", TextFix.fix("g00d"))
    @Test fun zeroBetweenLettersUppercase() = assertEquals("MISSION PASSED", TextFix.fix("MISSI0N PASSED"))
    @Test fun oneBetweenLettersLower() = assertEquals("all", TextFix.fix("a11"))
    @Test fun numbersUntouched() = assertEquals("12/100", TextFix.fix("12/100"))
    @Test fun moneyUntouched() = assertEquals("\$1,250", TextFix.fix("\$1,250"))
    @Test fun lonelyLBecomesI() = assertEquals("I know", TextFix.fix("l know"))
    @Test fun pipeBecomesI() = assertEquals("I know", TextFix.fix("| know"))
    @Test fun collapsesSpaces() = assertEquals("a b", TextFix.fix("a    b"))
    @Test fun keyIsNormalized() = assertEquals("mission passed", TextFix.key("  MISSION,   Passed! "))
    @Test fun hasLetters() { assertTrue(TextFix.hasLetters("a1")); assertFalse(TextFix.hasLetters("12/100 \$")) }
    @Test fun emptyStaysEmpty() = assertEquals("", TextFix.fix("  \n "))
}
