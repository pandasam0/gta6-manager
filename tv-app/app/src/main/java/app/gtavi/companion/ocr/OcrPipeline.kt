package app.gtavi.companion.ocr

import android.content.SharedPreferences
import android.graphics.Bitmap
import android.os.SystemClock
import app.gtavi.companion.AppState
import app.gtavi.companion.Reading
import app.gtavi.companion.data.Region
import app.gtavi.companion.data.Regions
import app.gtavi.companion.data.TranslationPolicy
import app.gtavi.companion.translate.SubtitleStabilizer
import app.gtavi.companion.translate.TextFix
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
 *  - a forced read counts only when the next forced read agrees (a passing sign or a half-drawn line is not a subtitle)
 *  - the exact text already sent for a region is not sent again (money excepted: its detector needs to see a value twice)
 *  - short crops are scaled up before OCR so game text is tall enough for the recognizer
 */
class OcrPipeline(private val source: FrameSource, private val prefs: SharedPreferences, private val scope: CoroutineScope) {
    companion object {
        const val FAST_MS = 110L; const val SLOW_MS = 650L
        const val FAST_FORCE_MS = 400L; const val SLOW_FORCE_MS = 3000L
        /** Crops taller than this already have big enough letters (and would cost a lot more to enlarge). */
        const val UPSCALE_MAX_H = 160
        const val UPSCALE_MAX_W = 1700

        /** How much to enlarge a crop before OCR: game text at 540p/720p is below what ML Kit reads well (~16 px letters). */
        fun ocrScale(frameHeight: Int): Float = (1080f / frameHeight.coerceAtLeast(1)).coerceIn(1f, 2f)

        /** Scale for one crop: only short strips (subtitles, money), and never wider than [UPSCALE_MAX_W]. */
        fun cropScale(frameHeight: Int, cropW: Int, cropH: Int): Float {
            if (cropH > UPSCALE_MAX_H || cropW <= 0) return 1f
            return ocrScale(frameHeight).coerceAtMost(UPSCALE_MAX_W.toFloat() / cropW).coerceAtLeast(1f)
        }

        /** Two readings of the same words (OCR often differs by a letter between frames). */
        fun sameText(a: String, b: String): Boolean {
            val ka = TextFix.key(a); val kb = TextFix.key(b)
            return ka == kb || SubtitleStabilizer.similarity(ka, kb) >= 0.9
        }
    }

    private val ocr = OcrEngine()
    private var job: Job? = null
    private val watchers = HashMap<String, RegionWatcher>()
    /** Last text sent per region, and the last forced read waiting for a second one that agrees. */
    private val lastText = HashMap<String, String>()
    private val candidate = HashMap<String, String>()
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
        val s = cropScale(source.height, bmp.width, bmp.height)
        val big = if (s > 1f) Bitmap.createScaledBitmap(bmp, (bmp.width * s).toInt(), (bmp.height * s).toInt(), true) else bmp
        val res = ocr.readLines(big)   // if cancelled mid-read, leave `big` to the GC: ML Kit may still hold it
        if (big !== bmp) big.recycle()
        val ocrMs = SystemClock.elapsedRealtime() - t1
        val text = res.text.trim()
        if (rg.id == Regions.SUBTITLE) AppState.stripReads++
        val money = rg.id == Regions.MONEY
        if (v == RegionWatcher.Verdict.FORCED && !money) {
            val prev = candidate.put(rg.id, text)
            if (prev == null || !sameText(prev, text)) { bmp.recycle(); return }   // wait for a second read that agrees
        } else candidate.remove(rg.id)
        // Exact match only: "12/100" -> "13/100" in a long line is new progress, not the same text.
        if (!money && lastText[rg.id] == text) { bmp.recycle(); return }
        lastText[rg.id] = text
        AppState.emit(Reading(rg.id, text, cropMs, ocrMs, crop = bmp, lines = res.lines))
    }

    fun stop() { job?.cancel(); ocr.close() }
}
