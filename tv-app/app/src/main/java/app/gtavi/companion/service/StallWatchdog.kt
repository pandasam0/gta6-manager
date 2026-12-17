package app.gtavi.companion.service

/**
 * Notices a stream that froze without ending: the PS5 session never sent "quit", but no new frame arrived for [stallMs]
 * (or the first frame never came). The session manager then reconnects on its own, so the subtitles carry on.
 * Also notices an OCR loop that stopped sampling while frames still arrive. Pure logic, unit tested.
 */
class StallWatchdog(private val stallMs: Long = 12_000, private val firstFrameMs: Long = 25_000, private val ocrStallMs: Long = 15_000) {
    enum class Verdict { OK, NO_FIRST_FRAME, STALLED, OCR_STALLED }

    /**
     * @param sinceStartMs time since the session started
     * @param framesSeen frames received so far in this session
     * @param lastFrameAgeMs time since the newest frame (any value when [framesSeen] is 0)
     * @param lastSampleAgeMs time since the OCR loop last ran (null when not started)
     */
    fun check(sinceStartMs: Long, framesSeen: Long, lastFrameAgeMs: Long, lastSampleAgeMs: Long?): Verdict = when {
        framesSeen == 0L -> if (sinceStartMs >= firstFrameMs) Verdict.NO_FIRST_FRAME else Verdict.OK
        lastFrameAgeMs >= stallMs -> Verdict.STALLED
        lastSampleAgeMs != null && lastSampleAgeMs >= ocrStallMs && lastFrameAgeMs < stallMs -> Verdict.OCR_STALLED
        else -> Verdict.OK
    }
}
