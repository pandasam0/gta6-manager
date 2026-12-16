package app.gtavi.companion.service

import android.content.Context
import app.gtavi.companion.AppState
import app.gtavi.companion.TranslationEvent
import app.gtavi.companion.data.Regions
import app.gtavi.companion.overlay.OverlayManager
import app.gtavi.companion.translate.Translator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Glue: OCR readings -> translation -> overlay (and test screen). Phase 3 adds tracker events here. */
class Controller(ctx: Context, private val scope: CoroutineScope) {
    private val translator = Translator(ctx)
    private val overlay = OverlayManager(ctx)
    private var job: Job? = null
    private var warm: Job? = null

    fun start() {
        warm = scope.launch {
            AppState.detail.value = "تحميل نموذج الترجمة..."
            AppState.detail.value = if (translator.warmUp()) "نموذج الترجمة جاهز" else "تعذّر تحميل نموذج الترجمة (يحتاج نت أول مرة)"
        }
        job = scope.launch {
            AppState.readings.collect { r ->
                if (r.regionId == Regions.MONEY) return@collect          // phase 3
                if (r.text.isBlank()) { if (r.regionId == Regions.SUBTITLE) overlay.clearSubtitle(); return@collect }
                val t = translator.translate(r.text) ?: run { if (r.regionId == Regions.SUBTITLE) overlay.clearSubtitle(); null } ?: return@collect
                if (r.regionId == Regions.SUBTITLE) overlay.showSubtitle(t.ar) else overlay.showBanner(t.ar)
                AppState.emitTranslation(TranslationEvent(r.regionId, t.en, t.ar, t.source, r.cropMs + r.ocrMs, t.ms))
            }
        }
    }

    fun stop() { job?.cancel(); warm?.cancel(); overlay.removeAll(); translator.mlkit.close() }
}
