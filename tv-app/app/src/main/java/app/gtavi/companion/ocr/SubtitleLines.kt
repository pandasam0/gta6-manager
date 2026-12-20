package app.gtavi.companion.ocr

/**
 * Picks the dialogue out of what OCR found in the subtitle strip.
 * Game subtitles are centred and their lines share one letter size, so a sign, number plate or HUD word
 * at the side of the strip (common now that the strip is read while the picture moves) is left out.
 * Boxes are fractions of the strip (0..1). No Android types: unit-tested.
 */
object SubtitleLines {
    /** How far a line's centre may sit from the middle of the strip. */
    const val MAX_OFF_CENTRE = 0.2f

    fun pick(lines: List<OcrLine>): String {
        if (lines.isEmpty()) return ""
        val centred = lines.filter { kotlin.math.abs((it.l + it.r) / 2 - 0.5f) <= MAX_OFF_CENTRE && it.text.count { c -> c.isLetter() } >= 2 }
        if (centred.isEmpty()) return ""
        // Dialogue lines all have about the same height; drop much smaller text (signs far away, HUD hints).
        val tallest = centred.maxOf { it.b - it.t }
        return centred.filter { (it.b - it.t) >= tallest * 0.6f }.sortedBy { it.t }.joinToString(" ") { it.text.trim() }.trim()
    }
}
