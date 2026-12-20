package app.gtavi.companion.ocr

/**
 * Picks the dialogue out of what OCR found in the subtitle strip (boxes are fractions of the strip, 0..1).
 * Game subtitles are centred, sit at the bottom, grow upward one line at a time, and their lines share one size.
 * So: group OCR pieces into rows, take the lowest row that crosses the middle, then add the rows right above it
 * that have the same letter size. Signs, number plates and HUD words are left out. No Android types: unit-tested.
 */
object SubtitleLines {
    data class Picked(val text: String, val lines: List<OcrLine>)

    private class Row(val parts: MutableList<OcrLine>) {
        val l get() = parts.minOf { it.l }; val r get() = parts.maxOf { it.r }
        val t get() = parts.minOf { it.t }; val b get() = parts.maxOf { it.b }
        val h get() = b - t
        val text get() = parts.sortedBy { it.l }.joinToString(" ") { it.text.trim() }.trim()
    }

    private val plate = Regex("^[A-Z0-9-]{4,8}$", RegexOption.IGNORE_CASE)

    /** A lone short code with a digit (car plate, sign number) is not dialogue. */
    private fun isPlate(s: String) = s.trim().let { !it.contains(' ') && plate.matches(it) && it.any { c -> c.isDigit() } }

    /** Same row: overlapping heights and next to each other (a sign further along the same height is its own row). */
    private fun sameRow(a: OcrLine, row: Row): Boolean {
        val top = maxOf(a.t, row.t); val bottom = minOf(a.b, row.b)
        if (bottom - top <= 0.5f * minOf(a.b - a.t, row.h)) return false
        val gap = maxOf(a.l - row.r, row.l - a.r)
        return gap <= 0.06f
    }

    fun pickLines(lines: List<OcrLine>): Picked {
        val usable = lines.filter { it.text.any { c -> c.isLetter() } && !isPlate(it.text) }
        if (usable.isEmpty()) return Picked("", emptyList())
        val rows = ArrayList<Row>()
        for (ln in usable.sortedBy { it.l }) (rows.firstOrNull { sameRow(ln, it) } ?: Row(ArrayList()).also { rows += it }).parts += ln
        // Dialogue is centred: a short row within 0.12 of the middle, or a long row (a line OCR may have split) across it.
        val centred = rows.filter {
            val c = (it.l + it.r) / 2
            kotlin.math.abs(c - 0.5f) <= 0.12f || (it.r - it.l >= 0.4f && it.l < 0.45f && it.r > 0.55f)
        }
        if (centred.isEmpty()) return Picked("", emptyList())
        // Anchor: the lowest of the centred rows that are not much smaller than the biggest (a "Press X" prompt or a
        // small sign under the line does not win). Box heights vary with letters (no ascenders: about 0.6 of a full line).
        // Subtitle lines are about 1-4% of the screen tall, i.e. 0.05-0.30 of the default strip (a big shop sign is not).
        val sized = centred.filter { it.h in 0.05f..0.30f }.ifEmpty { centred }
        val tallest = sized.maxOf { it.h }
        val anchor = sized.filter { it.h >= 0.55f * tallest }.maxByOrNull { it.b } ?: return Picked("", emptyList())
        val kept = arrayListOf(anchor)
        var top = anchor
        while (true) {
            val above = centred.filter { it !in kept && it.b <= top.t + 0.25f * top.h }.maxByOrNull { it.b } ?: break
            val ratio = above.h / anchor.h
            val sameSize = ratio in 0.55f..1.8f
            val close = top.t - above.b <= 1.0f * maxOf(anchor.h, above.h)
            if (!sameSize || !close) break
            kept += above; top = above
        }
        val ordered = kept.sortedBy { it.t }
        return Picked(ordered.joinToString(" ") { it.text }.trim(), ordered.flatMap { it.parts })
    }

    fun pick(lines: List<OcrLine>): String = pickLines(lines).text
}
