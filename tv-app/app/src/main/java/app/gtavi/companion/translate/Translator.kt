package app.gtavi.companion.translate

import android.content.Context
import app.gtavi.companion.data.Store

data class Translated(val en: String, val ar: String, val source: String, val ms: Long)

/** Android wiring: Room cache + ML Kit engine around [TranslationCore]. */
class Translator(ctx: Context) {
    private val db = TrDb.open(ctx)
    val mlkit = MlKitTranslator()
    val accurate: AccurateTranslator? = AccurateTranslator.create(ctx)

    private val core = TranslationCore(
        Glossary(ctx), Phrasebook(ctx),
        object : TrCache {
            override suspend fun get(key: String) = db.dao().get(key)
            override suspend fun put(key: String, ar: String) = db.dao().put(key, ar, System.currentTimeMillis())
        },
        slang = SlangExplainer(ctx), slangOn = { Store(ctx).explainSlang },
        engine = { text: String ->
            if (!mlkit.ready && !mlkit.ensureModel()) "(نموذج الترجمة غير محمّل، يحتاج نت أول مرة)" else mlkit.translate(text)
        }
    )

    suspend fun warmUp(): Boolean = mlkit.ensureModel()
    suspend fun translate(raw: String): Translated? = core.translate(raw)
    suspend fun cacheSize() = db.dao().count()
}
