package app.gtavi.companion.ocr

import android.content.SharedPreferences
import android.graphics.Bitmap
import android.os.SystemClock
import android.util.Log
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
 *  - only the dialogue lines of the subtitle strip are used (SubtitleLines: no signs, plates or HUD words)
 *  - a forced read counts only when the next one agrees (a half-drawn line or passing street text is not game text);
 *    money excepted, and not on a slow TV: where one OCR read takes over [SLOW_OCR_MS] the next read already sees
 *    another line, so waiting for a match would show nothing; nor for a subtitle line translated before
 *  - the subtitle strip runs in its own loop, so a slow read of a big region never delays it
 *  - a region is looked at only when a new frame has come in; the change check reads a small grid straight from the
 *    frame, and the full crop is copied only for an OCR read
 *  - the exact text already sent for a region is not sent again (money excepted: its detector needs to see a value twice)
 *  - short crops are scaled up before OCR so game text is tall enough for the recognizer
 */
class OcrPipeline(
    private val source: FrameSource,
    private val prefs: SharedPreferences,
    private val scope: CoroutineScope,
    /** A subtitle line translated before: shown at once, without waiting for a second read that agrees. */
    private val knownLine: (String) -> Boolean = { false },
) {
    companion object {
        const val FAST_MS = 110L; const val SLOW_MS = 650L
        const val FAST_FORCE_MS = 400L; const val SLOW_FORCE_MS = 2000L
        /** While the picture is still, read again this often anyway (a short new line can change too little to notice). */
        const val FAST_STILL_MS = 1500L; const val SLOW_STILL_MS = 4000L
        /** Above this (smoothed OCR time of the region), forced reads are used without waiting for a second one. */
        const val SLOW_OCR_MS = 1100L
        /** Crops taller than this already have big enough letters: they are not enlarged. */
        const val UPSCALE_MAX_H = 160
        /** Enlarging stops at this width (the default 1080p subtitle strip is 1536 px), so a crop never grows past 1080p size. */
        const val OCR_MAX_W = 1700

        /** How much to enlarge a crop before OCR: game text at 540p/720p is below what ML Kit reads well (~16 px letters). */
        fun ocrScale(frameHeight: Int): Float = (1080f / frameHeight.coerceAtLeast(1)).coerceIn(1f, 2f)

        /** Scale for one crop: short strips enlarged up to [ocrScale] (but not past [OCR_MAX_W]); never shrunk, since smaller letters go unread. */
        fun cropScale(frameHeight: Int, cropW: Int, cropH: Int): Float {
            if (cropW <= 0) return 1f
            val up = if (cropH <= UPSCALE_MAX_H) ocrScale(frameHeight) else 1f
            return minOf(up, OCR_MAX_W.toFloat() / cropW).coerceAtLeast(1f)
        }

        /** Two readings of the same words (OCR often differs by a letter between frames). */
        fun sameText(a: String, b: String): Boolean {
            val ka = TextFix.key(a); val kb = TextFix.key(b)
            return ka == kb || SubtitleStabilizer.similarity(ka, kb) >= 0.9
        }
    }

    private val ocr = OcrEngine()
    private var job: Job? = null
    private val watchers = java.util.concurrent.ConcurrentHashMap<String, RegionWatcher>()
    /** Last text sent per region, and the last forced read waiting for a second one that agrees. */
    private val lastText = java.util.concurrent.ConcurrentHashMap<String, String>()
    private val candidate = java.util.concurrent.ConcurrentHashMap<String, String>()
    private val seenFrame = java.util.concurrent.ConcurrentHashMap<String, Long>()
    /** Smoothed OCR time per region (ms): tells a slow TV from a fast one. */
    private val ocrTime = java.util.concurrent.ConcurrentHashMap<String, Long>()
    private var wasPaused = false
    /** When the loop last ran (elapsedRealtime), for the stall watchdog. */
    @Volatile var lastLoopAt = 0L
        private set

    fun start() {
        job = scope.launch(Dispatchers.Default) {
            launch { run(fast = true) }
            launch { run(fast = false) }
        }
    }

    /** One loop for the subtitle strip (fast), one for the other regions, so a slow OCR never holds up the dialogue. */
    private suspend fun run(fast: Boolean) {
        val next = HashMap<String, Long>()
        while (kotlin.coroutines.coroutineContext.isActive) {
            val regions = Regions.load(prefs).filter { it.fast == fast }
            val now = SystemClock.elapsedRealtime()
            if (fast) {
                AppState.frames.value = source.framesSeen
                AppState.lastFrameAgeMs.value = source.msSinceLastFrame()
                lastLoopAt = now
                // After a pause the line still on screen must come back: forget what was sent.
                val paused = AppState.translationPaused.value
                if (paused != wasPaused) { wasPaused = paused; lastText.remove(Regions.SUBTITLE); candidate.remove(Regions.SUBTITLE) }
            }
            for (rg in regions) {
                if (!rg.alwaysRead && !prefs.getBoolean("tr_${rg.id}", TranslationPolicy.defaultOn(rg.id))) continue
                if (now < (next[rg.id] ?: 0L)) continue
                next[rg.id] = now + if (rg.fast) FAST_MS else SLOW_MS
                sample(rg)
            }
            delay(25)
        }
    }

    private suspend fun sample(rg: Region) {
        val seq = source.frameSeq
        if (seq == 0L || seenFrame[rg.id] == seq) return   // nothing new since this region was last looked at
        seenFrame[rg.id] = seq
        val sig = source.signature(rg.l, rg.t, rg.r, rg.b) ?: return
        val w = watchers.getOrPut(rg.id) {
            if (rg.fast) RegionWatcher(maxWaitMs = FAST_FORCE_MS, stillReadMs = FAST_STILL_MS) else RegionWatcher(maxWaitMs = SLOW_FORCE_MS, stillReadMs = SLOW_STILL_MS)
        }
        val v = w.update(sig)
        if (v != RegionWatcher.Verdict.READY && v != RegionWatcher.Verdict.FORCED) return
        val t0 = SystemClock.elapsedRealtime()
        val bmp = source.crop(rg.l, rg.t, rg.r, rg.b) ?: return
        val cropMs = SystemClock.elapsedRealtime() - t0
        val t1 = SystemClock.elapsedRealtime()
        val s = cropScale(source.height, bmp.width, bmp.height)
        val big = if (kotlin.math.abs(s - 1f) > 0.02f) Bitmap.createScaledBitmap(bmp, (bmp.width * s).toInt(), (bmp.height * s).toInt(), true) else bmp
        val res = ocr.readLines(big)   // if cancelled mid-read, leave `big` to the GC: ML Kit may still hold it
        if (big !== bmp) big.recycle()
        val ocrMs = SystemClock.elapsedRealtime() - t1
        val subtitle = rg.id == Regions.SUBTITLE
        val picked = if (subtitle) SubtitleLines.pickLines(res.lines) else null
        val text = picked?.text ?: res.text.trim()
        if (subtitle) {
            AppState.stripReads++
            if (Log.isLoggable("Ocr", Log.DEBUG)) Log.d("Ocr", "strip $v ${ocrMs}ms picked='${text.take(80)}' raw='${res.text.replace('\n', '|').take(120)}'")
        }
        val avg = ocrTime[rg.id]?.let { (it * 3 + ocrMs) / 4 } ?: ocrMs
        ocrTime[rg.id] = avg
        if (subtitle) AppState.ocrMs = avg
        if (v == RegionWatcher.Verdict.FORCED && rg.id != Regions.MONEY && avg <= SLOW_OCR_MS) {
            val prev = candidate.put(rg.id, text)
            val agrees = prev != null && sameText(prev, text)
            if (!agrees && !(subtitle && text.isNotBlank() && runCatching { knownLine(text) }.getOrDefault(false))) {
                bmp.recycle(); return   // wait for a second read that agrees
            }
        } else candidate.remove(rg.id)
        // Exact match only: "12/100" -> "13/100" in a long line is new progress, not the same text.
        // Money is always sent: its detector needs to see a value twice in a row.
        if (rg.id != Regions.MONEY && lastText[rg.id] == text) { bmp.recycle(); return }
        lastText[rg.id] = text
        AppState.emit(Reading(rg.id, text, cropMs, ocrMs, crop = bmp, lines = picked?.lines ?: res.lines))
    }

    fun stop() { job?.cancel(); ocr.close() }
}
