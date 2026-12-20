package app.gtavi.companion.ocr

import android.graphics.Bitmap
import android.os.SystemClock

/**
 * Change detector in front of OCR: a 48x12 grayscale grid of the region ([FrameSource.signature], or [update] with a
 * bitmap in tests), judged by [ReadGate].
 */
class RegionWatcher(diffThreshold: Float = 6f, stableThreshold: Float = 2.5f, maxWaitMs: Long = 400, stillReadMs: Long = 1500) {
    private val gate = ReadGate(diffThreshold, stableThreshold, maxWaitMs, stillReadMs)

    enum class Verdict { IDLE, CHANGING, READY, FORCED }

    private fun signature(bmp: Bitmap): IntArray {
        val gw = FrameSource.SIG_W; val gh = FrameSource.SIG_H
        val small = Bitmap.createScaledBitmap(bmp, gw, gh, true)
        val px = IntArray(gw * gh)
        small.getPixels(px, 0, gw, 0, 0, gw, gh)
        if (small !== bmp) small.recycle()
        return IntArray(px.size) { val c = px[it]; (((c shr 16) and 0xFF) * 3 + ((c shr 8) and 0xFF) * 6 + (c and 0xFF)) / 10 }
    }

    fun update(bmp: Bitmap, now: Long = SystemClock.elapsedRealtime()): Verdict = update(signature(bmp), now)

    fun update(sig: IntArray, now: Long = SystemClock.elapsedRealtime()): Verdict = when (gate.decide(sig, now)) {
        ReadGate.Verdict.IDLE -> Verdict.IDLE
        ReadGate.Verdict.CHANGING -> Verdict.CHANGING
        ReadGate.Verdict.READY -> Verdict.READY
        ReadGate.Verdict.FORCED -> Verdict.FORCED
    }

    fun reset() = gate.reset()
}
