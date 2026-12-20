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

    @Test fun longLineSplitInTwoByOcr() = assertEquals("You said you would be here an hour ago, so where were you?",
        SubtitleLines.pick(listOf(line("so where were you?", 0.52f, 0.95f, 0.6f), line("You said you would be here an hour ago,", 0.08f, 0.50f, 0.6f))))

    @Test fun bigCentredSignAboveDoesNotWin() =
        assertEquals("We need to leave.", SubtitleLines.pick(listOf(line("HOTEL", 0.42f, 0.58f, 0.0f, 0.35f), line("We need to leave.", 0.35f, 0.65f, 0.7f, 0.18f))))

    @Test fun numberPlateLeftOut() =
        assertEquals("We need to leave.", SubtitleLines.pick(listOf(line("4GTA123", 0.45f, 0.55f, 0.45f, 0.18f), line("We need to leave.", 0.35f, 0.65f, 0.7f, 0.18f))))

    @Test fun signOnTheSameHeightAsTheLineStaysOut() = assertEquals("The boat is waiting at the harbor, so bring the keys and come alone.",
        SubtitleLines.pick(listOf(line("EXIT 12", 0.02f, 0.2f, 0.2f, 0.3f), line("The boat is waiting at the harbor,", 0.31f, 0.69f, 0.37f, 0.16f),
            line("so bring the keys and come alone.", 0.30f, 0.70f, 0.53f, 0.16f))))

    @Test fun oneLetterLineKept() = assertEquals("I...", SubtitleLines.pick(listOf(line("I...", 0.47f, 0.53f, 0.7f))))

    @Test fun keptLinesAreReturnedForPlacement() =
        assertEquals(1, SubtitleLines.pickLines(listOf(line("EXIT 12", 0.02f, 0.2f, 0.7f), line("Keep driving.", 0.4f, 0.6f, 0.7f))).lines.size)
}
