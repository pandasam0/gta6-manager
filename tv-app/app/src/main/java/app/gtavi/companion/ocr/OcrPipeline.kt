package app.gtavi.companion.ocr

import android.content.SharedPreferences
import android.os.SystemClock
import app.gtavi.companion.AppState
import app.gtavi.companion.Reading
import app.gtavi.companion.data.Region
import app.gtavi.companion.data.Regions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Scheduler:
 *  - subtitle region: sampled every [FAST_MS] (~9 Hz), OCR only after change + 2 stable samples
 *  - other regions: sampled every [SLOW_MS] (~1.5 Hz), same gate
 */
class OcrPipeline(private val source: FrameSource, private val prefs: SharedPreferences, private val scope: CoroutineScope) {
    companion object { const val FAST_MS = 110L; const val SLOW_MS = 650L }

    private val ocr = OcrEngine()
    private var job: Job? = null
    private val watchers = HashMap<String, RegionWatcher>()

    fun start() {
        job = scope.launch(Dispatchers.Default) {
            val next = HashMap<String, Long>()
            while (isActive) {
                val regions = Regions.load(prefs)
                val now = SystemClock.elapsedRealtime()
                AppState.frames.value = source.framesSeen
                AppState.lastFrameAgeMs.value = source.msSinceLastFrame()
                for (rg in regions) {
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
        val w = watchers.getOrPut(rg.id) { RegionWatcher() }
        if (w.update(bmp) == RegionWatcher.Verdict.READY) {
            val t1 = SystemClock.elapsedRealtime()
            val raw = ocr.read(bmp)
            val ocrMs = SystemClock.elapsedRealtime() - t1
            AppState.emit(Reading(rg.id, raw.trim(), cropMs, ocrMs, crop = bmp))
        } else bmp.recycle()
    }

    fun stop() { job?.cancel(); ocr.close(); watchers.clear() }
}
