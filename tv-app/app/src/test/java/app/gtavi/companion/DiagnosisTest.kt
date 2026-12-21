package app.gtavi.companion

import app.gtavi.companion.service.Backoff
import app.gtavi.companion.service.Diagnosis
import app.gtavi.companion.service.Resolution
import app.gtavi.companion.service.QuitReason
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DiagnosisTest {
    private val ok = Diagnosis.Input(overlayAllowed = true, connected = true, connectedForMs = 600_000, frames = 9000, lastFrameAgeMs = 30,
        modelReady = true, subtitleTranslationOn = true, paused = false, stripReads = 900, dialogueReads = 40, linesShown = 12, msSinceLastLine = 5_000)

    @Test fun allWell() = assertEquals("يترجم: 12 جملة، آخرها قبل 5 ث", Diagnosis.of(ok))
    @Test fun overlayPermissionFirst() = assertTrue(Diagnosis.of(ok.copy(overlayAllowed = false, connected = false)).contains("صلاحية العرض"))
    @Test fun silentWhileNotConnected() = assertEquals("", Diagnosis.of(ok.copy(connected = false)))
    @Test fun noPicture() = assertTrue(Diagnosis.of(ok.copy(frames = 0)).contains("ما وصلت صورة"))
    @Test fun frozenPicture() = assertTrue(Diagnosis.of(ok.copy(lastFrameAgeMs = 9_000)).contains("واقفة"))
    @Test fun modelMissing() = assertTrue(Diagnosis.of(ok.copy(modelReady = false)).contains("نموذج الترجمة"))
    @Test fun dialogueTranslationOff() = assertTrue(Diagnosis.of(ok.copy(subtitleTranslationOn = false)).contains("مطفية"))
    @Test fun pausedByRemote() = assertTrue(Diagnosis.of(ok.copy(paused = true)).contains("موقفة"))
    @Test fun readingNeverStarted() = assertTrue(Diagnosis.of(ok.copy(stripReads = 0, dialogueReads = 0, linesShown = 0)).contains("ما بدأت"))
    @Test fun dialogueReadButNothingTranslated() =
        assertTrue(Diagnosis.of(ok.copy(dialogueReads = 9, linesShown = 0, msSinceLastLine = null)).contains("الترجمة العربية ما طلعت"))
    @Test fun gameSubtitlesProbablyOff() = assertTrue(Diagnosis.of(ok.copy(dialogueReads = 0, linesShown = 0)).contains("Subtitles"))
    @Test fun earlyNoDialogueIsJustWaiting() =
        assertTrue(Diagnosis.of(ok.copy(connectedForMs = 60_000, dialogueReads = 0, linesShown = 0, msSinceLastLine = null)).contains("بانتظار"))

    @Test fun resolutionSizesAndRates() {
        assertEquals(Resolution.Size(1920, 1080, 15000), Resolution.of(4))
        assertEquals(Resolution.Size(1280, 720, 10000), Resolution.of(3))
        assertEquals(Resolution.Size(960, 540, 6000), Resolution.of(2))
    }
    @Test fun fallsBackOneSizeAtATime() {
        assertNull(Resolution.fallback(4, 1)); assertEquals(3, Resolution.fallback(4, 2))
        assertEquals(2, Resolution.fallback(3, 2)); assertNull(Resolution.fallback(2, 5))
    }
    @Test fun pickerStepsDownAfterTwoSessionsWithNoPicture() {
        val p = Resolution.Picker()
        assertEquals(4, p.next(4)); assertNull(p.report(4, connected = true, noPicture = true))
        assertEquals(4, p.next(4)); assertEquals(3, p.report(4, connected = true, noPicture = true))
        assertEquals(3, p.next(4)); assertNull(p.report(3, connected = true, noPicture = true)); assertEquals(2, p.report(3, connected = true, noPicture = true))
        assertEquals(2, p.next(4)); assertEquals(2, p.capped())
        assertEquals(2, p.next(2)); assertEquals(4, p.next(4))   // picking a size in Settings starts over
        assertNull(p.capped())
    }
    @Test fun aBusyRefusalBetweenTwoNoPictureSessionsStillStepsDown() {
        // What the TV did on Dec 21: 1080p connected with no picture, then the PS5 answered «Remote Play in use».
        val p = Resolution.Picker()
        p.next(4); assertNull(p.report(4, connected = true, noPicture = true))
        p.next(4); assertNull(p.report(4, connected = false, noPicture = false))
        p.next(4); assertNull(p.report(4, connected = false, noPicture = false))
        p.next(4); assertEquals(3, p.report(4, connected = true, noPicture = true))
        assertEquals(3, p.next(4))
    }
    @Test fun pickerIgnoresSessionsThatHadAPicture() {
        val p = Resolution.Picker()
        p.next(4); p.report(4, true, true); p.next(4); p.report(4, true, false); p.next(4); assertNull(p.report(4, true, true))
        assertEquals(4, p.next(4))
    }
    @Test fun aSavedCapStaysForTheSameChoiceOnly() {
        assertEquals(3, Resolution.Picker(cap = 3, choiceSeen = 4).next(4))
        assertEquals(2, Resolution.Picker(cap = 3, choiceSeen = 4).next(2))
    }
    @Test fun quitReasonsInPlainWords() {
        assertEquals("الـ PS5 مشغول بجلسة Remote Play ثانية", QuitReason.text(QuitReason.RP_IN_USE))
        assertNull(QuitReason.text(QuitReason.STOPPED)); assertNull(QuitReason.text(0)); assertNull(QuitReason.text(99))
    }
    // Where the picture stops, as the TV reports it (Dec 21: connected, PS5 sending, nothing readable).
    @Test fun noPictureNamesTheStage() {
        val none = ok.copy(frames = 0)
        assertTrue(Diagnosis.of(none.copy(samplesIn = 0)).contains("ما أرسل"))
        assertTrue(Diagnosis.of(none.copy(samplesIn = 400, decoded = 0)).contains("فك الفيديو"))
        assertTrue(Diagnosis.of(none.copy(samplesIn = 400, decoded = 390, drawn = 0, pictureError = "eglSwapBuffers 0x300d")).let { it.contains("رسم") && it.contains("0x300d") })
        assertTrue(Diagnosis.of(none.copy(samplesIn = 400, decoded = 390, drawn = 390, arrivals = 390, pictureError = "UnsupportedOperationException: format")).contains("ما تنفتح"))
        assertTrue(Diagnosis.of(none).contains("ما وصلت صورة"))   // stages unknown (older line)
    }
    @Test fun busyAndAfterSessionWaitTenSecondsAndNeverDouble() {
        assertEquals(10_000L, Backoff.next(3_000, connected = true, refusedCode = 0))
        assertEquals(10_000L, Backoff.next(10_000, connected = false, refusedCode = QuitReason.RP_IN_USE))
        assertEquals(10_000L, Backoff.next(40_000, connected = false, refusedCode = QuitReason.RP_IN_USE))
        assertEquals(6_000L, Backoff.next(3_000, connected = false, refusedCode = 0))
        assertEquals(60_000L, Backoff.next(50_000, connected = false, refusedCode = 0))
    }
    @Test fun settingsButtonCycles() { assertEquals(3, Resolution.next(4)); assertEquals(2, Resolution.next(3)); assertEquals(4, Resolution.next(2)) }
}
