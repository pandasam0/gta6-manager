package app.gtavi.companion.ocr

import android.graphics.Bitmap

/**
 * Cheap change detector + stability gate.
 * - signature(): downscaled grayscale grid of the crop.
 * - A region triggers OCR only after it changed and then held steady for two consecutive samples
 *   (avoids reading half-drawn / fading subtitles).
 */
class RegionWatcher(private val diffThreshold: Float = 6f, private val stableThreshold: Float = 2.5f) {
    private var lastSig: IntArray? = null
    private var pending = false
    private var lastOcrSig: IntArray? = null

    enum class Verdict { IDLE, CHANGING, READY }

    private fun signature(bmp: Bitmap): IntArray {
        val gw = 48; val gh = 12
        val small = Bitmap.createScaledBitmap(bmp, gw, gh, true)
        val px = IntArray(gw * gh)
        small.getPixels(px, 0, gw, 0, 0, gw, gh)
        if (small !== bmp) small.recycle()
        return IntArray(px.size) { val c = px[it]; (((c shr 16) and 0xFF) * 3 + ((c shr 8) and 0xFF) * 6 + (c and 0xFF)) / 10 }
    }

    private fun diff(a: IntArray, b: IntArray): Float {
        var s = 0L
        for (i in a.indices) s += kotlin.math.abs(a[i] - b[i])
        return s.toFloat() / a.size
    }

    fun update(bmp: Bitmap): Verdict {
        val sig = signature(bmp)
        val prev = lastSig
        lastSig = sig
        if (prev == null) { pending = true; return Verdict.CHANGING }
        val d = diff(sig, prev)
        if (d > diffThreshold) { pending = true; return Verdict.CHANGING }
        if (pending && d <= stableThreshold) {
            val ocrd = lastOcrSig
            pending = false
            if (ocrd != null && diff(sig, ocrd) <= diffThreshold) return Verdict.IDLE // same content as last read
            lastOcrSig = sig
            return Verdict.READY
        }
        return Verdict.IDLE
    }

    fun reset() { lastSig = null; pending = false; lastOcrSig = null }
}
