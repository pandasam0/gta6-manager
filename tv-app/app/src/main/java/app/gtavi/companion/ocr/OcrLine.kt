package app.gtavi.companion.ocr

/** One line of text and its box, as fractions (0..1) of the crop it was read from. */
data class OcrLine(val text: String, val l: Float, val t: Float, val r: Float, val b: Float)
