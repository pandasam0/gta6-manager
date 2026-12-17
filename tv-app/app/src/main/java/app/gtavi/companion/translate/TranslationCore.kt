package app.gtavi.companion.translate

import android.os.SystemClock

interface TrCache {
    suspend fun get(key: String): String?
    suspend fun put(key: String, ar: String)
}

/** Pure pipeline (no Android services) so it can be unit tested. Order: fix -> phrasebook -> cache -> glossary -> engine -> restore -> cache. */
class TranslationCore(
    private val glossary: Glossary,
    private val phrases: Phrasebook,
    private val cache: TrCache,
    private val engine: suspend (String) -> String?,
    private val slang: SlangExplainer? = null,
    private val slangOn: () -> Boolean = { false },
    private val clock: () -> Long = { SystemClock.elapsedRealtime() }
) {
    suspend fun translate(raw: String): Translated? {
        val t0 = clock()
        val en = TextFix.fix(raw)
        if (en.isBlank() || !TextFix.hasLetters(en)) return null
        fun done(ar: String, src: String) = Translated(en, ar, src, clock() - t0)
        phrases.lookup(en)?.let { return done(it, "phrasebook") }
        val explain = slangOn() && slang != null
        val key = (if (explain) "s:" else "") + TextFix.key(en)
        cache.get(key)?.let { return done(it, "cache") }
        val sl = if (explain) slang!!.normalize(en) else null
        val p = glossary.protect(sl?.plain ?: en)
        val out = engine(p.text) ?: return null
        var ar = glossary.restore(out, p.map)
        if (sl != null && sl.notes.isNotEmpty()) ar += "\n(عامية: " + sl.notes.joinToString("، ") { "${it.first} = ${it.second}" } + ")"
        cache.put(key, ar)
        return done(ar, "mlkit")
    }
}
