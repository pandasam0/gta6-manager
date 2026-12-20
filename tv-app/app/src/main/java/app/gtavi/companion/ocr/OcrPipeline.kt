package app.gtavi.companion.ocr

import android.content.SharedPreferences
import android.graphics.Bitmap
import android.os.SystemClock
import app.gtavi.companion.AppState
import app.gtavi.companion.Reading
import app.gtavi.companion.data.Region
import app.gtavi.companion.data.Regions
import app.gtavi.companion.data.TranslationPolicy
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Scheduler:
 *  - subtitle region: sampled every [FAST_MS] (~9 Hz), OCR after a change once it holds still,
 *    or every [FAST_FORCE_MS] while the picture keeps moving (normal play: the camera never stops)
 *  - other regions: sampled every [SLOW_MS] (~1.5 Hz), same gate, forced every [SLOW_FORCE_MS]
 *  - small streams are scaled up before OCR so game text is tall enough for the recognizer
 */
class OcrPipeline(private val source: FrameSource, private val prefs: SharedPreferences, private val scope: CoroutineScope) {
    companion object {
        const val FAST_MS = 110L; const val SLOW_MS = 650L
        const val FAST_FORCE_MS = 400L; const val SLOW_FORCE_MS = 1500L

        /** How much to enlarge a crop before OCR: game text at 540p/720p is below what ML Kit reads well (~16 px letters). */
        fun ocrScale(frameHeight: Int): Float = (1080f / frameHeight.coerceAtLeast(1)).coerceIn(1f, 2f)
    }

    private val ocr = OcrEngine()
    private var job: Job? = null
    private val watchers = HashMap<String, RegionWatcher>()
    /** Last text sent per region: a forced read that found the same text again is dropped. */
    private val lastText = HashMap<String, String>()
    /** When the loop last ran (elapsedRealtime), for the stall watchdog. */
    @Volatile var lastLoopAt = 0L
        private set

    fun start() {
        job = scope.launch(Dispatchers.Default) {
            val next = HashMap<String, Long>()
            while (isActive) {
                val regions = Regions.load(prefs)
                val now = SystemClock.elapsedRealtime()
                AppState.frames.value = source.framesSeen
                AppState.lastFrameAgeMs.value = source.msSinceLastFrame()
                lastLoopAt = now
                for (rg in regions) {
                    if (!rg.alwaysRead && !prefs.getBoolean("tr_${rg.id}", TranslationPolicy.defaultOn(rg.id))) continue
                    if (now < (next[rg.id] ?: 0L)) continue
                    next[rg.id] = now + if (rg.fast) FAST_MS else SLOW_MS
                    sample(rg)
                }
                delay(25)
            }
        }
    }

    private suspend fun sample(rg: Region) {
        val t0 = SystemClock.elapsedRealtime()
        val bmp = source.crop(rg.l, rg.t, rg.r, rg.b) ?: return
        val cropMs = SystemClock.elapsedRealtime() - t0
        val w = watchers.getOrPut(rg.id) { RegionWatcher(maxWaitMs = if (rg.fast) FAST_FORCE_MS else SLOW_FORCE_MS) }
        val v = w.update(bmp)
        if (v != RegionWatcher.Verdict.READY && v != RegionWatcher.Verdict.FORCED) { bmp.recycle(); return }
        val t1 = SystemClock.elapsedRealtime()
        val s = ocrScale(source.height)
        val big = if (s > 1f) Bitmap.createScaledBitmap(bmp, (bmp.width * s).toInt(), (bmp.height * s).toInt(), true) else bmp
        val res = try { ocr.readLines(big) } finally { if (big !== bmp) big.recycle() }
        val ocrMs = SystemClock.elapsedRealtime() - t1
        val text = res.text.trim()
        if (v == RegionWatcher.Verdict.FORCED && lastText[rg.id] == text) { bmp.recycle(); return }
        lastText[rg.id] = text
        AppState.emit(Reading(rg.id, text, cropMs, ocrMs, crop = bmp, lines = res.lines))
    }

    fun stop() { job?.cancel(); ocr.close(); watchers.clear(); lastText.clear() }
}
