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
    val crop: Bitmap? = null,
    /** Each line read, with its box inside the region (for placing Arabic over the English line, and menus line by line). */
    val lines: List<app.gtavi.companion.ocr.OcrLine> = emptyList()
)

data class TranslationEvent(val regionId: String, val en: String, val ar: String, val source: String, val readMs: Long, val translateMs: Long)

/** Process-wide state shared by the service and the UI. */
object AppState {
    val status = MutableStateFlow("الخدمة متوقفة")
    val detail = MutableStateFlow("")
    val trackerInfo = MutableStateFlow("")
    val learnKey = MutableStateFlow(false)
    val learnPauseKey = MutableStateFlow(false)
    val learnReportKey = MutableStateFlow(false)
    val translationPaused = MutableStateFlow(false)
    val panelToggle = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
    /** When «افتح اللعبة» was last pressed (wall clock ms, 0 = never in this process): the player is on the PS5 input. */
    val playRequestedAt = MutableStateFlow(0L)
    /** True while a Remote Play session is connected (the picture is being read). */
    val sessionConnected = MutableStateFlow(false)
    /** When the current session connected (elapsedRealtime, 0 = not connected). */
    @Volatile var connectedAt = 0L
    /** Reads of the subtitle strip this session, how many found dialogue, and Arabic lines shown (for the self-check line). */
    @Volatile var stripReads = 0L
    @Volatile var dialogueReads = 0L
    @Volatile var linesShown = 0L
    @Volatile var lastLineAt = 0L
    @Volatile var modelReady = false
    /** Recent time one OCR read of the subtitle strip takes (ms, smoothed), to see how fast the TV reads. */
    @Volatile var ocrMs = 0L
    /** Why no Arabic is showing, or that all is well (see service.Diagnosis). */
    val diagnosis = MutableStateFlow("")
    fun resetSessionCounters() { stripReads = 0; dialogueReads = 0; linesShown = 0; lastLineAt = 0 }
    val frames = MutableStateFlow(0L)
    /** The picture's path this session, stage by stage (see Diagnosis.noPicture); -1 = no session. */
    @Volatile var samplesIn = -1L
    @Volatile var decoded = -1L
    @Volatile var drawn = -1L
    @Volatile var arrivals = -1L
    @Volatile var pictureError: String? = null
    /** Result of the picture self-check run at app start (ocr.PictureSelfCheck), empty until it ran. */
    @Volatile var selfCheck = ""
    fun resetPicturePath() { samplesIn = -1; decoded = -1; drawn = -1; arrivals = -1; pictureError = null }
    val lastFrameAgeMs = MutableStateFlow(-1L)
    /** Bumped when the picture froze and the session is being restarted (the overlay clears its stale line). */
    val streamRestarts = MutableStateFlow(0)
    /** Last subtitle lines shown (English, Arabic), newest last: the "wrong translation" screen picks from these. */
    val recentLines = MutableStateFlow<List<Pair<String, String>>>(emptyList())
    fun noteLine(en: String, ar: String) { recentLines.value = (recentLines.value.filter { it.first != en } + (en to ar)).takeLast(8) }
    private val _readings = MutableSharedFlow<Reading>(extraBufferCapacity = 64)
    val readings = _readings.asSharedFlow()
    private val _tr = MutableSharedFlow<TranslationEvent>(extraBufferCapacity = 64)
    val translations = _tr.asSharedFlow()
    fun emitTranslation(t: TranslationEvent) { _tr.tryEmit(t) }
    fun emit(r: Reading) { _readings.tryEmit(r) }
}
