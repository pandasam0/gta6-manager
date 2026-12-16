package app.gtavi.companion.translate

import android.content.Context
import android.os.SystemClock

data class Translated(val en: String, val ar: String, val source: String, val ms: Long)

/**
 * Order: OCR fix -> phrasebook -> cache -> glossary protect -> ML Kit -> restore -> cache.
 * [accurate] is the optional slower model path (see AccurateTranslator); disabled unless its model file exists and measured < 1 s.
 */
class Translator(ctx: Context) {
    private val glossary = Glossary(ctx)
    private val phrases = Phrasebook(ctx)
    private val db = TrDb.open(ctx)
    val mlkit = MlKitTranslator()
    val accurate: AccurateTranslator? = AccurateTranslator.create(ctx)

    suspend fun warmUp(): Boolean = mlkit.ensureModel()

    suspend fun translate(raw: String): Translated? {
        val t0 = SystemClock.elapsedRealtime()
        val en = TextFix.fix(raw)
        if (en.isBlank() || !TextFix.hasLetters(en)) return null
        fun done(ar: String, src: String) = Translated(en, ar, src, SystemClock.elapsedRealtime() - t0)
        phrases.lookup(en)?.let { return done(it, "phrasebook") }
        val key = TextFix.key(en)
        db.dao().get(key)?.let { return done(it, "cache") }
        if (!mlkit.ready && !mlkit.ensureModel()) return done("(نموذج الترجمة غير محمّل، يحتاج نت أول مرة)", "none")
        val p = glossary.protect(en)
        val out = mlkit.translate(p.text) ?: return null
        val ar = glossary.restore(out, p.map)
        db.dao().put(key, ar, System.currentTimeMillis())
        return done(ar, "mlkit")
    }

    suspend fun cacheSize() = db.dao().count()
}
