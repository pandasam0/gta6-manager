package app.gtavi.companion.translate

import android.os.SystemClock

interface TrCache {
    suspend fun get(key: String): String?
    suspend fun put(key: String, ar: String)
}

/**
 * Pure pipeline (no Android services) so it can be unit tested. Order:
 *  fix -> the player's own correction -> phrasebook -> cache -> translation memory (approximate match)
 *  -> [quick guess shown at once: the start of a line seen before, or a loosely similar one] -> glossary -> engine -> restore + Arabic tidy -> cache + memory.
 */
class TranslationCore(
    private val glossary: Glossary,
    private val phrases: Phrasebook,
    private val cache: TrCache,
    private val engine: suspend (String) -> String?,
    private val slang: SlangExplainer? = null,
    private val slangOn: () -> Boolean = { false },
    private val clock: () -> Long = { SystemClock.elapsedRealtime() },
    val memory: TranslationMemory = TranslationMemory(),
    private val quickScore: Double = 0.72
) {
    init { for ((k, ar) in phrases.entries) memory.put(k, ar, TranslationMemory.Kind.CURATED) }

    /**
     * @param onQuick called at most once, before the engine runs, with a close earlier translation (source "quick")
     *   so the screen shows something at once; the returned result then replaces it in the same place.
     */
    suspend fun translate(raw: String, onQuick: ((Translated) -> Unit)? = null): Translated? {
        val t0 = clock()
        val en = TextFix.fix(raw)
        if (en.isBlank() || !TextFix.hasLetters(en)) return null
        fun done(ar: String, src: String) = Translated(en, ar, src, clock() - t0)
        val base = TextFix.key(en)
        // The player's correction wins, also for a near misread of the corrected line.
        memory.fuzzy(base, minKind = TranslationMemory.Kind.USER)?.let { return done(it.entry.ar, "fix") }
        phrases.lookup(en)?.let { return done(it, "phrasebook") }
        val explain = slangOn() && slang != null
        val key = (if (explain) "s:" else "") + base
        cache.get(key)?.let { return done(it, "cache") }
        val near = memory.fuzzy(base)
        if (near != null && (!explain || near.entry.kind != TranslationMemory.Kind.ENGINE)) return done(near.entry.ar, "memory")
        // Shown at once and replaced by the real translation a moment later: the start of a line seen before (its whole
        // translation; the read may be a line cut short), or else a loosely similar earlier line.
        if (onQuick != null) (memory.prefix(base)?.ar ?: memory.fuzzy(base, quickScore, strict = false)?.entry?.ar)?.let { onQuick(done(it, "quick")) }
        val sl = if (explain) slang!!.normalize(en) else null
        val p = glossary.protect(sl?.plain ?: en)
        val out = engine(p.text) ?: return null
        var ar = TextFix.fixArabic(glossary.restore(out, p.map))
        if (ar.isBlank()) return null
        if (sl != null && sl.notes.isNotEmpty()) ar += "\n(عامية: " + sl.notes.joinToString("، ") { "${it.first} = ${it.second}" } + ")"
        cache.put(key, ar)
        if (!explain) memory.put(base, ar, TranslationMemory.Kind.ENGINE, System.currentTimeMillis())
        return done(ar, "mlkit")
    }

    /** Menus and phone screens: one translation per line, line breaks kept. Null when nothing on it can be translated. */
    suspend fun translateLines(raw: String, maxLines: Int = 12): Translated? {
        val t0 = clock()
        val lines = raw.lines().map { it.trim() }.filter { it.isNotEmpty() && TextFix.hasLetters(it) }.take(maxLines)
        if (lines.isEmpty()) return null
        val out = ArrayList<String>()
        val src = HashSet<String>()
        for (l in lines) { val t = translate(l) ?: continue; out.add(t.ar); src.add(t.source) }
        if (out.isEmpty()) return null
        return Translated(lines.joinToString("\n") { TextFix.fix(it) }, out.joinToString("\n"), src.singleOrNull() ?: "mixed", clock() - t0)
    }

    /** The player's correction: wins over everything from now on, for this line and its near misreads. */
    suspend fun correct(en: String, ar: String) {
        val base = TextFix.key(TextFix.fix(en))
        if (base.isEmpty() || ar.isBlank()) return
        memory.put(base, ar.trim(), TranslationMemory.Kind.USER, System.currentTimeMillis())
        cache.put(base, ar.trim())
    }
}
