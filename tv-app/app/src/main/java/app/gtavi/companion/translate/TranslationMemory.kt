package app.gtavi.companion.translate

/**
 * Local translation memory: every line the app translated, every ready phrase, and every correction the player made.
 * Keys are [TextFix.key] (lowercase, no punctuation). Lookups are exact first, then approximate, so an OCR misread
 * of a line seen before ("Get in the cxr") reuses the earlier (or corrected) translation instead of a new machine one.
 *
 * Priority: USER (the player's correction) > CURATED (shipped phrase list) > ENGINE (machine translation seen before).
 * A lower kind never overwrites a higher one. Pure Kotlin, no Android, so it is unit tested.
 */
class TranslationMemory(
    private val minScore: Double = 0.86,
    private val maxEntries: Int = 20_000
) {
    enum class Kind { ENGINE, CURATED, USER }
    data class Entry(val key: String, val ar: String, val kind: Kind, val ts: Long)
    data class Match(val entry: Entry, val score: Double)

    private val byKey = HashMap<String, Entry>()
    private val byWord = HashMap<String, MutableSet<String>>()

    @get:Synchronized val size get() = byKey.size

    @Synchronized
    fun put(key: String, ar: String, kind: Kind, ts: Long = 0L) {
        if (key.isBlank() || ar.isBlank()) return
        val old = byKey[key]
        if (old != null && old.kind > kind) return
        if (old == null && byKey.size >= maxEntries) evictOldestEngine()
        byKey[key] = Entry(key, ar, kind, ts)
        if (old == null) for (w in words(key)) byWord.getOrPut(w) { HashSet() }.add(key)
    }

    @Synchronized
    fun remove(key: String) {
        byKey.remove(key) ?: return
        for (w in words(key)) byWord[w]?.let { it.remove(key); if (it.isEmpty()) byWord.remove(w) }
    }

    @Synchronized fun exact(key: String): Entry? = byKey[key]

    /**
     * Best approximate match at or above [threshold], or null. Lines that differ in a negation or a number never match.
     * [minKind] limits the search to entries of that kind or higher (USER: only the player's corrections).
     */
    @Synchronized
    fun fuzzy(key: String, threshold: Double = minScore, minKind: Kind = Kind.ENGINE): Match? {
        byKey[key]?.let { if (it.kind >= minKind) return Match(it, 1.0) }
        val ws = words(key)
        if (ws.isEmpty() || key.length < 6) return null
        // Candidates: entries sharing words with the line, most shared first (keeps the edit-distance work small).
        val shared = HashMap<String, Int>()
        for (w in ws) byWord[w]?.forEach { shared[it] = (shared[it] ?: 0) + 1 }
        var best: Match? = null
        for ((cand, n) in shared.entries.sortedByDescending { it.value }.take(40)) {
            if (n * 2 < ws.size) break
            val lenRatio = minOf(cand.length, key.length).toDouble() / maxOf(cand.length, key.length)
            if (lenRatio < threshold - 0.05) continue
            if (!sameMeaningMarkers(key, cand)) continue
            val s = SubtitleStabilizer.similarity(key, cand)
            if (s < threshold) continue
            val e = byKey[cand] ?: continue
            if (e.kind < minKind) continue
            val b = best
            if (b == null || s > b.score + 1e-9 || (s >= b.score - 1e-9 && e.kind > b.entry.kind)) best = Match(e, s)
        }
        return best
    }

    @Synchronized fun all(): List<Entry> = byKey.values.toList()

    private fun evictOldestEngine() {
        val victim = byKey.values.filter { it.kind == Kind.ENGINE }.minByOrNull { it.ts } ?: return
        remove(victim.key)
    }

    companion object {
        private val negation = Regex("\\b(not|no|never|nothing|nobody|none|cannot|can t|don t|didn t|doesn t|won t|isn t|aren t|wasn t|weren t|ain t|couldn t|shouldn t|wouldn t)\\b")
        private val number = Regex("(?<![a-z])\\d+(?![a-z])")
        private val stop = setOf("the", "a", "an", "to", "of", "and", "i", "you", "it", "is", "in", "on", "we", "me", "my")

        fun words(key: String): Set<String> = key.split(' ').filter { it.length >= 2 && it !in stop }.toSet()

        /** Two lines may share a translation only if they agree on negation and on every number. */
        fun sameMeaningMarkers(a: String, b: String): Boolean =
            negation.findAll(a).count() == negation.findAll(b).count() &&
                number.findAll(a).map { it.value }.toList() == number.findAll(b).map { it.value }.toList()
    }
}
