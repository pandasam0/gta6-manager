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

/** Process-wide state shared by the service and the UI. */
object AppState {
    val status = MutableStateFlow("غير متصل")
    val detail = MutableStateFlow("")
    val frames = MutableStateFlow(0L)
    val lastFrameAgeMs = MutableStateFlow(-1L)
    private val _readings = MutableSharedFlow<Reading>(extraBufferCapacity = 64)
    val readings = _readings.asSharedFlow()
    fun emit(r: Reading) { _readings.tryEmit(r) }
}
