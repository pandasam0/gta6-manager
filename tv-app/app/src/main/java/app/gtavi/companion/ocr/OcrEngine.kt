package app.gtavi.companion.ocr

import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/** On-device ML Kit text recognition (bundled Latin model, works offline). */
class OcrEngine {
    private val rec = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)

    suspend fun read(bmp: Bitmap): String = suspendCancellableCoroutine { c ->
        rec.process(InputImage.fromBitmap(bmp, 0))
            .addOnSuccessListener { c.resume(it.textBlocks.joinToString("\n") { b -> b.lines.joinToString(" ") { l -> l.text } }) }
            .addOnFailureListener { c.resume("") }
    }

    fun close() = rec.close()
}
