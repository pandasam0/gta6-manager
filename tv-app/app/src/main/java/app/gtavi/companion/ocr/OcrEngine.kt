package app.gtavi.companion.ocr

import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/** One line of text and its box, as fractions (0..1) of the crop it was read from. */
data class OcrLine(val text: String, val l: Float, val t: Float, val r: Float, val b: Float)

class OcrResult(val text: String, val lines: List<OcrLine>)

/** On-device ML Kit text recognition (bundled Latin model, works offline). */
class OcrEngine {
    private val rec = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)

    suspend fun read(bmp: Bitmap): String = readLines(bmp).text

    /** Text (blocks on separate lines, a block's lines joined) plus each line's box. */
    suspend fun readLines(bmp: Bitmap): OcrResult = suspendCancellableCoroutine { c ->
        val w = bmp.width.toFloat().coerceAtLeast(1f); val h = bmp.height.toFloat().coerceAtLeast(1f)
        rec.process(InputImage.fromBitmap(bmp, 0))
            .addOnSuccessListener { r ->
                val lines = r.textBlocks.flatMap { b -> b.lines }.mapNotNull { l ->
                    val bb = l.boundingBox ?: return@mapNotNull null
                    OcrLine(l.text, bb.left / w, bb.top / h, bb.right / w, bb.bottom / h)
                }
                c.resume(OcrResult(r.textBlocks.joinToString("\n") { b -> b.lines.joinToString(" ") { l -> l.text } }, lines))
            }
            .addOnFailureListener { c.resume(OcrResult("", emptyList())) }
    }

    fun close() = rec.close()
}
