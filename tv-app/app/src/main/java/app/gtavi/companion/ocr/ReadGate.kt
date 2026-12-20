package app.gtavi.companion.ocr

/**
 * Decides when a screen region is worth an OCR read, from a small grayscale signature of it (no Android types: unit-tested).
 *
 * Two ways to read:
 *  - READY: the region changed, then held still for one more sample (a fresh subtitle over a still picture).
 *  - FORCED: the picture keeps moving (normal play and cutscenes: the camera never stops), so "wait until still"
 *    would never read. Then read anyway, at most once every [maxWaitMs]. The caller only uses a forced read
 *    once the next forced read agrees with it, and drops text it already sent.
 * Reads of either kind are at least [maxWaitMs]/2 apart. While the picture is still, it is read again every
 * [stillReadMs] anyway: a short new line in a tall strip can change the grid too little to notice
 * (the caller drops text it already sent, so this costs one OCR pass and nothing else).
 */
class ReadGate(
    private val diffThreshold: Float = 6f,
    private val stableThreshold: Float = 2.5f,
    private val maxWaitMs: Long = 400,
    private val stillReadMs: Long = 1500,
) {
    enum class Verdict { IDLE, CHANGING, READY, FORCED }

    private var lastSig: IntArray? = null
    private var pending = false
    private var lastOcrSig: IntArray? = null
    private var movingSince: Long? = null
    private var stillCount = 0
    private var lastReadAt = Long.MIN_VALUE

    private fun diff(a: IntArray, b: IntArray): Float {
        if (a.size != b.size) return Float.MAX_VALUE
        var s = 0L
        for (i in a.indices) s += kotlin.math.abs(a[i] - b[i])
        return s.toFloat() / a.size.coerceAtLeast(1)
    }

    private fun sinceRead(now: Long) = if (lastReadAt == Long.MIN_VALUE) Long.MAX_VALUE else now - lastReadAt

    fun decide(sig: IntArray, now: Long): Verdict {
        val prev = lastSig
        lastSig = sig
        if (prev == null) { pending = true; movingSince = now; return Verdict.CHANGING }
        val d = diff(sig, prev)
        if (d > stableThreshold) {
            pending = true; stillCount = 0
            val since = movingSince ?: now.also { movingSince = it }
            if (now - since >= maxWaitMs && sinceRead(now) >= maxWaitMs) {
                lastReadAt = now; lastOcrSig = sig   // stays pending: a read once the picture stops is still wanted
                return Verdict.FORCED
            }
            return if (d > diffThreshold) Verdict.CHANGING else Verdict.IDLE
        }
        // One still sample in a slow pan is not the end of the motion.
        if (++stillCount >= 2) movingSince = null
        if (!pending) {
            if (sinceRead(now) >= stillReadMs) { lastOcrSig = sig; lastReadAt = now; return Verdict.READY }
            return Verdict.IDLE
        }
        if (sinceRead(now) < maxWaitMs / 2) return Verdict.IDLE   // stays pending: read a little later
        pending = false
        val ocrd = lastOcrSig
        if (ocrd != null && diff(sig, ocrd) <= stableThreshold) return Verdict.IDLE // same content as last read
        lastOcrSig = sig; lastReadAt = now
        return Verdict.READY
    }

    fun reset() { lastSig = null; pending = false; lastOcrSig = null; movingSince = null; stillCount = 0; lastReadAt = Long.MIN_VALUE }
}
