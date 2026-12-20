package app.gtavi.companion

import app.gtavi.companion.ocr.OcrLine
import app.gtavi.companion.ocr.SubtitleLines
import org.junit.Assert.assertEquals
import org.junit.Test

class SubtitleLinesTest {
    private fun line(text: String, l: Float, r: Float, t: Float, h: Float = 0.2f) = OcrLine(text, l, t, r, t + h)

    @Test fun keepsCentredDialogue() =
        assertEquals("Meet me at the north dock.", SubtitleLines.pick(listOf(line("Meet me at the north dock.", 0.3f, 0.7f, 0.6f))))

    @Test fun twoLinesInReadingOrder() = assertEquals("We should go now, before they see us",
        SubtitleLines.pick(listOf(line("before they see us", 0.35f, 0.65f, 0.75f), line("We should go now,", 0.36f, 0.64f, 0.5f))))

    @Test fun dropsASignAtTheSide() =
        assertEquals("Keep driving.", SubtitleLines.pick(listOf(line("SPEED LIMIT 45", 0.02f, 0.2f, 0.3f), line("Keep driving.", 0.4f, 0.6f, 0.7f))))

    @Test fun dropsMuchSmallerTextInTheMiddle() =
        assertEquals("Keep driving.", SubtitleLines.pick(listOf(line("Keep driving.", 0.4f, 0.6f, 0.7f, 0.2f), line("open 24 hours", 0.45f, 0.55f, 0.2f, 0.08f))))

    @Test fun nothingCentredMeansNoDialogue() =
        assertEquals("", SubtitleLines.pick(listOf(line("LOCALS", 0.85f, 0.98f, 0.8f))))

    @Test fun empty() = assertEquals("", SubtitleLines.pick(emptyList()))
}
