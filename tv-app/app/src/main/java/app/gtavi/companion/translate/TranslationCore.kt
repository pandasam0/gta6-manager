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
    private val clock: () -> Long = { SystemClock.elapsedRealtime() }
) {
    suspend fun translate(raw: String): Translated? {
        val t0 = clock()
        val en = TextFix.fix(raw)
        if (en.isBlank() || !TextFix.hasLetters(en)) return null
        fun done(ar: String, src: String) = Translated(en, ar, src, clock() - t0)
        phrases.lookup(en)?.let { return done(it, "phrasebook") }
        val key = TextFix.key(en)
        cache.get(key)?.let { return done(it, "cache") }
        val p = glossary.protect(en)
        val out = engine(p.text) ?: return null
        val ar = glossary.restore(out, p.map)
        cache.put(key, ar)
        return done(ar, "mlkit")
    }
}
