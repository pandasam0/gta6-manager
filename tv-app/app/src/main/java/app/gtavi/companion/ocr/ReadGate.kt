package app.gtavi.companion.ocr

/**
 * Decides when a screen region is worth an OCR read, from a small grayscale signature of it (no Android types: unit-tested).
 *
 * Two ways to read:
 *  - READY: the region changed, then held still for one more sample (a fresh subtitle over a still picture).
 *  - FORCED: the picture keeps moving (normal play and cutscenes: the camera never stops), so "wait until still"
 *    would never read. Then read anyway, at most once every [maxWaitMs]. The caller drops a forced read
 *    whose text is the same as its last one.
 */
class ReadGate(
    private val diffThreshold: Float = 6f,
    private val stableThreshold: Float = 2.5f,
    private val maxWaitMs: Long = 400,
) {
    enum class Verdict { IDLE, CHANGING, READY, FORCED }

    private var lastSig: IntArray? = null
    private var pending = false
    private var lastOcrSig: IntArray? = null
    private var movingSince: Long? = null
    private var lastReadAt = Long.MIN_VALUE

    private fun diff(a: IntArray, b: IntArray): Float {
        if (a.size != b.size) return Float.MAX_VALUE
        var s = 0L
        for (i in a.indices) s += kotlin.math.abs(a[i] - b[i])
        return s.toFloat() / a.size.coerceAtLeast(1)
    }

    fun decide(sig: IntArray, now: Long): Verdict {
        val prev = lastSig
        lastSig = sig
        if (prev == null) { pending = true; movingSince = now; return Verdict.CHANGING }
        val d = diff(sig, prev)
        if (d > diffThreshold) pending = true
        if (d > stableThreshold) {
            val since = movingSince ?: now.also { movingSince = it }
            if (now - maxOf(since, lastReadAt) >= maxWaitMs) {
                lastReadAt = now; lastOcrSig = sig   // stays pending: a read once the picture stops is still wanted
                return Verdict.FORCED
            }
            return if (d > diffThreshold) Verdict.CHANGING else Verdict.IDLE
        }
        movingSince = null
        if (!pending) return Verdict.IDLE
        pending = false
        val ocrd = lastOcrSig
        if (ocrd != null && diff(sig, ocrd) <= diffThreshold) return Verdict.IDLE // same content as last read
        lastOcrSig = sig; lastReadAt = now
        return Verdict.READY
    }

    fun reset() { lastSig = null; pending = false; lastOcrSig = null; movingSince = null; lastReadAt = Long.MIN_VALUE }
}
