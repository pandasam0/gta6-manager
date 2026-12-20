package app.gtavi.companion.ocr

import android.graphics.Bitmap
import android.os.SystemClock

/**
 * Cheap change detector in front of OCR: a downscaled grayscale grid of the crop, judged by [ReadGate]
 * (read after a change once it holds still, or every [maxWaitMs] while the picture keeps moving).
 */
class RegionWatcher(diffThreshold: Float = 6f, stableThreshold: Float = 2.5f, maxWaitMs: Long = 400) {
    private val gate = ReadGate(diffThreshold, stableThreshold, maxWaitMs)

    enum class Verdict { IDLE, CHANGING, READY, FORCED }

    private fun signature(bmp: Bitmap): IntArray {
        val gw = 48; val gh = 12
        val small = Bitmap.createScaledBitmap(bmp, gw, gh, true)
        val px = IntArray(gw * gh)
        small.getPixels(px, 0, gw, 0, 0, gw, gh)
        if (small !== bmp) small.recycle()
        return IntArray(px.size) { val c = px[it]; (((c shr 16) and 0xFF) * 3 + ((c shr 8) and 0xFF) * 6 + (c and 0xFF)) / 10 }
    }

    fun update(bmp: Bitmap, now: Long = SystemClock.elapsedRealtime()): Verdict = when (gate.decide(signature(bmp), now)) {
        ReadGate.Verdict.IDLE -> Verdict.IDLE
        ReadGate.Verdict.CHANGING -> Verdict.CHANGING
        ReadGate.Verdict.READY -> Verdict.READY
        ReadGate.Verdict.FORCED -> Verdict.FORCED
    }

    fun reset() = gate.reset()
}
