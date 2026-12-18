package app.gtavi.companion

import app.gtavi.companion.overlay.Placement
import app.gtavi.companion.overlay.SubtitleStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SubtitleStyleTest {
    @Test fun defaultsMatchOldLook() {
        val s = SubtitleStyle()
        assertEquals(26f, s.sizeSp); assertEquals(0.7f, s.bgAlpha); assertEquals(0.7f, s.widthFrac); assertEquals(90, s.bottomPx)
        assertFalse(s.needsOutline)
    }
    @Test fun nextCyclesThroughAllChoices() {
        var s = SubtitleStyle()
        val seen = HashSet<Float>()
        repeat(SubtitleStyle.SIZES.size) { s = s.next("size"); seen.add(s.sizeSp) }
        assertEquals(SubtitleStyle.SIZES.size, seen.size); assertEquals(SubtitleStyle().sizeSp, s.sizeSp)
        for (f in SubtitleStyle.FIELDS) assertTrue(SubtitleStyle().next(f) != SubtitleStyle())
    }
    @Test fun outOfRangeFallsBack() {
        val s = SubtitleStyle(size = 99, color = -1, background = 42, font = 7, width = 9, height = 9)
        assertEquals(26f, s.sizeSp); assertEquals(0.7f, s.bgAlpha); assertEquals(90, s.bottomPx)
        assertTrue(s.label("size").contains("متوسط"))
    }
    @Test fun noBackgroundNeedsOutline() = assertTrue(SubtitleStyle(background = 0).needsOutline)

    @Test fun overLineCoversEnglishBox() {
        // English text in the middle half of a bottom region (y 0.84..0.95 of a 1920x1080 screen)
        val b = Placement.overLine(0.25f, 0.2f, 0.75f, 0.8f, 0.08f, 0.84f, 0.92f, 0.95f, 1920, 1080, padPx = 10)!!
        val l = 0.08f + 0.25f * 0.84f; val r = 0.08f + 0.75f * 0.84f
        assertTrue(b.x <= (l * 1920).toInt() - 9); assertTrue(b.x + b.w >= (r * 1920).toInt() + 9)
        val t = 0.84f + 0.2f * 0.11f
        assertTrue(b.y <= (t * 1080).toInt()); assertTrue(b.y + b.h <= 1080)
    }
    @Test fun overLineMinimumWidthAndOnScreen() {
        val b = Placement.overLine(0.95f, 0.1f, 1f, 0.9f, 0f, 0.8f, 1f, 1f, 1000, 500)!!
        assertEquals(350, b.w); assertTrue(b.x >= 0 && b.x + b.w <= 1000)
    }
    @Test fun overLineRejectsEmptyBox() = assertNull(Placement.overLine(0.5f, 0.5f, 0.5f, 0.6f, 0f, 0f, 1f, 1f, 100, 100))
}
