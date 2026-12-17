package app.gtavi.companion.service

import android.content.Context
import app.gtavi.companion.AppState
import app.gtavi.companion.TranslationEvent
import app.gtavi.companion.data.Regions
import app.gtavi.companion.data.Store
import app.gtavi.companion.data.TranslationPolicy
import app.gtavi.companion.overlay.OverlayManager
import app.gtavi.companion.overlay.PanelOverlay
import app.gtavi.companion.tracker.EventDetector
import app.gtavi.companion.tracker.TrackerSync
import app.gtavi.companion.translate.Translator
import app.gtavi.companion.translate.SubtitleStabilizer
import app.gtavi.companion.translate.TextFix
import android.os.SystemClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Glue: OCR readings -> translation -> overlay (and test screen). Phase 3 adds tracker events here. */
class Controller(ctx: Context, private val scope: CoroutineScope) {
    private val translator = Translator(ctx)
    private val overlay = OverlayManager(ctx)
    private val store = Store(ctx)
    private val policy = TranslationPolicy({ store.translateRegion(it) }, { AppState.translationPaused.value })
    private val panel = PanelOverlay(ctx)
    private val sync = TrackerSync(ctx, scope)
    private val detector = EventDetector({ sync.categories }) { sync.enqueue(it); if (it.getString("type") == "mission_passed") panel.plan = sync.plan; panel.show(sync.categories, 8000) }
    private val stab = SubtitleStabilizer()
    private var tickJob: Job? = null
    private var job: Job? = null
    private var keyJob: Job? = null
    private var warm: Job? = null

    fun start() {
        sync.start()
        tickJob = scope.launch { while (true) { kotlinx.coroutines.delay(300); if (stab.tick(SystemClock.elapsedRealtime()) == SubtitleStabilizer.Action.CLEAR) overlay.clearSubtitle() } }
        keyJob = scope.launch { AppState.panelToggle.collect { panel.plan = sync.plan; panel.toggle(sync.categories) } }
        warm = scope.launch {
            AppState.detail.value = "تحميل نموذج الترجمة..."
            AppState.detail.value = if (translator.warmUp()) "نموذج الترجمة جاهز" else "تعذّر تحميل نموذج الترجمة (يحتاج نت أول مرة)"
        }
        job = scope.launch {
            AppState.readings.collect { r ->
                detector.onReading(r)
                if (r.regionId == Regions.MONEY) return@collect
                if (r.regionId == Regions.SUBTITLE && policy.shouldTranslate(r.regionId)) {
                    when (stab.onText(TextFix.fix(r.text), SystemClock.elapsedRealtime())) {
                        SubtitleStabilizer.Action.CLEAR -> { overlay.clearSubtitle(); return@collect }
                        SubtitleStabilizer.Action.KEEP -> return@collect
                        SubtitleStabilizer.Action.SHOW -> {}
                    }
                }
                if (!policy.shouldTranslate(r.regionId)) { if (r.regionId == Regions.SUBTITLE) overlay.clearSubtitle(); return@collect }
                if (r.text.isBlank()) { if (r.regionId == Regions.SUBTITLE) overlay.clearSubtitle(); return@collect }
                val t = translator.translate(r.text) ?: run { if (r.regionId == Regions.SUBTITLE) overlay.clearSubtitle(); null } ?: return@collect
                if (r.regionId == Regions.SUBTITLE) overlay.showSubtitle(t.ar) else overlay.showBanner(t.ar)
                AppState.emitTranslation(TranslationEvent(r.regionId, t.en, t.ar, t.source, r.cropMs + r.ocrMs, t.ms))
            }
        }
    }

    fun stop() { job?.cancel(); tickJob?.cancel(); keyJob?.cancel(); warm?.cancel(); sync.stop(); overlay.removeAll(); panel.remove(); translator.mlkit.close() }
}
