package app.gtavi.companion.translate

import android.content.Context
import app.gtavi.companion.data.Store
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/** Android wiring: Room cache + translation memory + ML Kit engine around [TranslationCore]. */
class Translator private constructor(ctx: Context) {
    private val db = TrDb.open(ctx)
    val mlkit = MlKitTranslator()
    val accurate: AccurateTranslator? = AccurateTranslator.create(ctx)
    val glossary = Glossary(ctx)

    private val core = TranslationCore(
        glossary, Phrasebook(ctx),
        object : TrCache {
            override suspend fun get(key: String) = db.dao().get(key)
            override suspend fun put(key: String, ar: String) = db.dao().put(key, ar, System.currentTimeMillis())
        },
        slang = SlangExplainer(ctx), slangOn = { Store(ctx).explainSlang },
        engine = { text: String ->
            // Model missing: no translation (never cache a hint as if it were one); the hint goes to the status line.
            if (!mlkit.ready && !mlkit.ensureModel()) { app.gtavi.companion.AppState.detail.value = "نموذج الترجمة غير محمّل، يحتاج نت أول مرة"; null }
            else mlkit.translate(text)
        }
    )

    @Volatile private var memoryLoaded = false

    /** Loads earlier translations and the player's corrections into memory (once). */
    suspend fun loadMemory() {
        if (memoryLoaded) return
        memoryLoaded = true
        runCatching { db.dao().dropModelHints() }   // older versions cached the "model not loaded" hint as a translation
        runCatching { db.dao().recent(20_000).asReversed().forEach { core.memory.put(it.en, it.ar, TranslationMemory.Kind.ENGINE, it.ts) } }
        runCatching { db.dao().fixes().forEach { core.memory.put(TextFix.key(it.en), it.ar, TranslationMemory.Kind.USER, it.ts) } }
    }

    suspend fun warmUp(): Boolean { loadMemory(); return mlkit.ensureModel() }

    /** A line translated before (or a misread or the start of one): it can be shown without waiting for a second read. */
    fun knows(raw: String): Boolean {
        val k = TextFix.key(TextFix.fix(raw))
        return k.isNotEmpty() && core.memory.knows(k)
    }
    suspend fun translate(raw: String, onQuick: ((Translated) -> Unit)? = null): Translated? = core.translate(raw, onQuick)
    suspend fun translateLines(raw: String): Translated? = core.translateLines(raw)
    suspend fun cacheSize() = db.dao().count()
    val memorySize get() = core.memory.size

    /** Saves the player's correction (wins from now on) and queues it for the shared list. */
    suspend fun saveCorrection(en: String, ar: String, machineAr: String) {
        val clean = ar.trim().take(400)
        if (clean.isEmpty()) return
        core.correct(en, clean)
        db.dao().putFix(TextFix.fix(en), clean, machineAr, System.currentTimeMillis())
        corrected.tryEmit(TextFix.key(TextFix.fix(en)) to clean)
    }

    suspend fun pendingCorrections(n: Int = 20) = db.dao().pendingFixes(n)
    suspend fun markUploaded(f: FixEntry) = db.dao().markUploaded(f.en, f.ts)

    companion object {
        @Volatile private var instance: Translator? = null
        /** One per process: the service, the correction screen and the phone page share the same memory and database. */
        fun get(ctx: Context): Translator = instance ?: synchronized(this) { instance ?: Translator(ctx.applicationContext).also { instance = it } }

        private val corrected = MutableSharedFlow<Pair<String, String>>(extraBufferCapacity = 8)
        /** (line key, corrected Arabic) right after a correction is saved, so the line on screen can update. */
        val corrections = corrected.asSharedFlow()
    }
}
