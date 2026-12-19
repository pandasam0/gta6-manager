package app.gtavi.companion.tracker

/**
 * The one percentage the phone page shows.
 * The game's own "100% Completion" figure (kept in the tracker as cat.total) comes first; the ratio of the
 * counters the TV can see is only an estimate (it leaves out story, missions and everything not counted).
 */
object ProgressPercent {
    data class Shown(val percent: Double, val fromGame: Boolean, val gameAtIso: String?)

    fun pick(gameTotal: Double?, gameAtIso: String?, cats: List<Category>): Shown {
        if (gameTotal != null && gameTotal > 0) return Shown(r1(gameTotal.coerceAtMost(100.0)), true, gameAtIso)
        val req = cats.sumOf { it.required.coerceAtLeast(0).toLong() }.coerceAtLeast(1)
        val cur = cats.sumOf { it.current.coerceIn(0, it.required.coerceAtLeast(0)).toLong() }
        return Shown((cur * 1000L / req) / 10.0, false, null)
    }

    private fun r1(x: Double) = Math.round(x * 10) / 10.0
}
