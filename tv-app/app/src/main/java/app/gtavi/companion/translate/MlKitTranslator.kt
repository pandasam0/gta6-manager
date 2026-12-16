package app.gtavi.companion.translate

import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/** On-device English -> Arabic. The Arabic model (~30 MB) downloads once on first run, then works offline. */
class MlKitTranslator {
    private val tr = Translation.getClient(
        TranslatorOptions.Builder().setSourceLanguage(TranslateLanguage.ENGLISH).setTargetLanguage(TranslateLanguage.ARABIC).build()
    )
    @Volatile var ready = false
        private set

    suspend fun ensureModel(): Boolean = suspendCancellableCoroutine { c ->
        tr.downloadModelIfNeeded(DownloadConditions.Builder().build())
            .addOnSuccessListener { ready = true; c.resume(true) }
            .addOnFailureListener { c.resume(false) }
    }

    suspend fun translate(text: String): String? = suspendCancellableCoroutine { c ->
        tr.translate(text).addOnSuccessListener { c.resume(it) }.addOnFailureListener { c.resume(null) }
    }

    fun close() = tr.close()
}
