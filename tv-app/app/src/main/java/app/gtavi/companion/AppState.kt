package app.gtavi.companion

import android.graphics.Bitmap
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow

data class Reading(
    val regionId: String,
    val text: String,
    val cropMs: Long,
    val ocrMs: Long,
    val atMs: Long = System.currentTimeMillis(),
    val crop: Bitmap? = null
)

data class TranslationEvent(val regionId: String, val en: String, val ar: String, val source: String, val readMs: Long, val translateMs: Long)

/** Process-wide state shared by the service and the UI. */
object AppState {
    val status = MutableStateFlow("غير متصل")
    val detail = MutableStateFlow("")
    val trackerInfo = MutableStateFlow("")
    val learnKey = MutableStateFlow(false)
    val learnPauseKey = MutableStateFlow(false)
    val translationPaused = MutableStateFlow(false)
    val panelToggle = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
    val frames = MutableStateFlow(0L)
    val lastFrameAgeMs = MutableStateFlow(-1L)
    private val _readings = MutableSharedFlow<Reading>(extraBufferCapacity = 64)
    val readings = _readings.asSharedFlow()
    private val _tr = MutableSharedFlow<TranslationEvent>(extraBufferCapacity = 64)
    val translations = _tr.asSharedFlow()
    fun emitTranslation(t: TranslationEvent) { _tr.tryEmit(t) }
    fun emit(r: Reading) { _readings.tryEmit(r) }
}
