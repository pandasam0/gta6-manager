package app.gtavi.companion

import app.gtavi.companion.service.IdleStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IdleStatusTest {
    @Test fun headlineNamesTheMissingSetupStep() {
        assertTrue(IdleStatus.headline(registered = false, hasProfile = false).contains("PSN"))
        assertTrue(IdleStatus.headline(registered = false, hasProfile = true).contains("سجّل الـ PS5"))
        assertTrue(IdleStatus.headline(registered = true, hasProfile = true).contains("«تشغيل»"))
    }

    @Test fun noLastRunMeansNoSecondLine() {
        assertNull(IdleStatus.lastRun(null, 1_000))
        assertNull(IdleStatus.lastRun(IdleStatus.Last("", "", 1, null), 1_000))
    }

    @Test fun lastRunShowsStageDetailAndCrash() {
        val now = 10 * 60_000L
        val line = IdleStatus.lastRun(IdleStatus.Last("جاري الاتصال بجلسة Remote Play (960×540)", "فشل بدء الجلسة", now - 3 * 60_000, "IllegalStateException: boom"), now)!!
        assertTrue(line, line.startsWith("آخر حالة (قبل 3 د): جاري الاتصال"))
        assertTrue(line, line.contains("فشل بدء الجلسة"))
        assertTrue(line, line.contains("توقف بسبب خطأ: IllegalStateException: boom"))
    }

    @Test fun crashOnlyStillShown() {
        val line = IdleStatus.lastRun(IdleStatus.Last("", "", 0, "RuntimeException"), 5_000)!!
        assertEquals("توقف بسبب خطأ: RuntimeException", line)
    }

    @Test fun agoUnits() {
        assertEquals("قبل 0 ث", IdleStatus.ago(-5))
        assertEquals("قبل 59 ث", IdleStatus.ago(59_999))
        assertEquals("قبل 2 س", IdleStatus.ago(2 * 3_600_000L + 5))
        assertEquals("قبل 3 يوم", IdleStatus.ago(3 * 86_400_000L))
    }

    @Test fun crashSummaryUsesRootCauseFirstLineAndCaps() {
        val e = RuntimeException("outer", IllegalArgumentException("bad host\nmore lines"))
        assertEquals("IllegalArgumentException: bad host", IdleStatus.crashSummary(e))
        assertEquals("NullPointerException", IdleStatus.crashSummary(NullPointerException()))
        assertTrue(IdleStatus.crashSummary(IllegalStateException("x".repeat(500))).length <= 160)
    }

    @Test fun crashSummaryStopsOnACauseCycle() {
        val a = RuntimeException("a"); val b = IllegalStateException("b", a); a.initCause(b)
        assertTrue(IdleStatus.crashSummary(a).isNotEmpty())   // returns instead of looping forever
    }
}
