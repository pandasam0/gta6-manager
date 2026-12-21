package app.gtavi.companion.service

/** How long to wait before the next Remote Play try. Pure logic, unit tested. */
object Backoff {
    const val FIRST = 3_000L
    const val MAX = 60_000L
    /**
     * The PS5 holds a session for some seconds after it ends: asking again sooner is turned away as "busy" (code 4),
     * and each busy answer used to double the wait. After a session that connected, and after a busy answer,
     * the next try comes after [AFTER_SESSION], never more.
     */
    const val AFTER_SESSION = 10_000L

    fun next(previous: Long, connected: Boolean, refusedCode: Int): Long = when {
        refusedCode == QuitReason.RP_IN_USE -> AFTER_SESSION
        connected -> AFTER_SESSION
        else -> (previous * 2).coerceIn(FIRST, MAX)
    }
}
