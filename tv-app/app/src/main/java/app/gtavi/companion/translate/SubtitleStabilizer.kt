package app.gtavi.companion.translate

/**
 * Keeps the on-screen subtitle calm:
 *  - near-identical OCR variants of the same line do not re-translate or flicker
 *  - menu-like text is never shown as a subtitle
 *  - a line stays at least [minShowMs] and is cleared only after the region has been empty for [clearAfterMs]
 */
class SubtitleStabilizer(private val clearAfterMs: Long = 1200, private val minShowMs: Long = 1500) {
    enum class Action { SHOW, KEEP, CLEAR }

    private var lastKey = ""
    private var shownAt = 0L
    private var blankSince: Long? = null
    private var visible = false

    fun onText(text: String, now: Long): Action {
        val key = TextFix.key(text)
        if (key.isEmpty() || looksLikeMenu(text) || !TextFix.hasLetters(text)) {
            if (blankSince == null) blankSince = now
            return tick(now)
        }
        blankSince = null
        if (visible && similarity(key, lastKey) >= 0.9) return Action.KEEP
        lastKey = key; shownAt = now; visible = true
        return Action.SHOW
    }

    /** Forget the line on screen (the overlay was cleared, e.g. after a reconnect), so the same line can show again. */
    fun reset() { lastKey = ""; shownAt = 0L; blankSince = null; visible = false }

    fun tick(now: Long): Action {
        val b = blankSince ?: return Action.KEEP
        if (visible && now - b >= clearAfterMs && now - shownAt >= minShowMs) { visible = false; lastKey = ""; blankSince = null; return Action.CLEAR }
        return Action.KEEP
    }

    companion object {
        private val ui = Regex("\\b(settings|options|back|select|resume|pause|map|quit|exit|inventory|brief|stats|online|display|audio|controls|save|load|accept|cancel|confirm)\\b", RegexOption.IGNORE_CASE)

        fun looksLikeMenu(text: String): Boolean {
            val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
            if (lines.size >= 4 && lines.map { it.length }.average() < 16) return true
            return lines.count { ui.containsMatchIn(it) && it.split(' ').size <= 3 } >= 2
        }

        fun similarity(a: String, b: String): Double {
            if (a == b) return 1.0
            val m = maxOf(a.length, b.length); if (m == 0) return 1.0
            val d = IntArray(b.length + 1) { it }
            for (i in 1..a.length) { var prev = d[0]; d[0] = i
                for (j in 1..b.length) { val t = d[j]; d[j] = minOf(d[j] + 1, d[j - 1] + 1, prev + if (a[i - 1] == b[j - 1]) 0 else 1); prev = t } }
            return 1.0 - d[b.length].toDouble() / m
        }
    }
}
