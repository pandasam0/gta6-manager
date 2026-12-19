package app.gtavi.companion.service

import android.content.Context
import android.os.SystemClock
import app.gtavi.companion.AppState
import app.gtavi.companion.Reading
import app.gtavi.companion.TranslationEvent
import app.gtavi.companion.data.Region
import app.gtavi.companion.data.Regions
import app.gtavi.companion.data.Store
import app.gtavi.companion.data.TranslationPolicy
import app.gtavi.companion.overlay.OverlayManager
import app.gtavi.companion.overlay.PanelOverlay
import app.gtavi.companion.overlay.Placement
import app.gtavi.companion.overlay.StatusChip
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import app.gtavi.companion.story.SessionStory
import app.gtavi.companion.tracker.EventDetector
import app.gtavi.companion.tracker.TrackerSync
import app.gtavi.companion.translate.CorrectionUploader
import app.gtavi.companion.translate.SubtitleStabilizer
import app.gtavi.companion.translate.TextFix
import app.gtavi.companion.translate.Translator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Glue: OCR readings -> translation -> overlay (and test screen), tracker events, story log, corrections. */
class Controller(private val ctx: Context, private val scope: CoroutineScope) {
    private val translator = Translator.get(ctx)
    private val overlay = OverlayManager(ctx)
    private val store = Store(ctx)
    private val policy = TranslationPolicy({ store.translateRegion(it) }, { AppState.translationPaused.value })
    private val panel = PanelOverlay(ctx)
    private val sync = TrackerSync(ctx, scope)
    private val story = SessionStory.get(ctx)
    private val detector = EventDetector({ sync.categories }) {
        sync.enqueue(it)
        if (it.getString("type") == "mission_passed") panel.show(sync.categories, 8000)
    }
    private val stab = SubtitleStabilizer()
    private val jobs = ArrayList<Job>()
    /** Which subtitle line is current: a late translation of an older line must not overwrite a newer one. */
    @Volatile private var lineSeq = 0L
    @Volatile private var shown: Pair<String, String>? = null   // (line key, Arabic) on screen now
    @Volatile private var shownAt: Placement.Box? = null

    fun start() {
        sync.start()
        jobs += scope.launch { while (true) { kotlinx.coroutines.delay(300); if (stab.tick(SystemClock.elapsedRealtime()) == SubtitleStabilizer.Action.CLEAR) clearSub() } }
        jobs += scope.launch { AppState.panelToggle.collect { panel.toggle(sync.categories) } }
        jobs += scope.launch { AppState.streamRestarts.collect { if (it > 0) clearSub() } }
        // A correction saved from the phone or the "wrong translation" screen shows at once if that line is still up.
        jobs += scope.launch {
            Translator.corrections.collect { (key, ar) ->
                if (shown?.first == key) { overlay.showSubtitle(ar, shownAt); shown = key to ar }
            }
        }
        jobs += scope.launch {
            AppState.detail.value = "تحميل نموذج الترجمة..."
            AppState.detail.value = if (translator.warmUp()) "نموذج الترجمة جاهز" else "تعذّر تحميل نموذج الترجمة (يحتاج نت أول مرة)"
            CorrectionUploader.flush(ctx)
        }
        jobs += scope.launch { AppState.readings.collect { r -> runCatching { onReading(r) } } }
        // Over the game, say whether the picture is being read (the app's own screen is hidden behind the PS5 input).
        // Only after «افتح اللعبة» (the player is on the PS5 input), never over live TV or other apps.
        jobs += scope.launch {
            var warned = false
            combine(AppState.sessionConnected, AppState.playRequestedAt) { on, at -> on to at }.collectLatest { (on, at) ->
                if (on) {
                    // "connected" only answers an earlier warning; a quiet reconnect stays quiet.
                    if (warned) { overlay.showBanner(StatusChip.connected(), 4000); warned = false }
                    return@collectLatest
                }
                kotlinx.coroutines.delay(StatusChip.FIRST_AFTER_MS)
                while (StatusChip.shouldWarn(System.currentTimeMillis(), at)) {
                    overlay.showBanner(StatusChip.notConnected(AppState.status.value), 8000)
                    warned = true
                    kotlinx.coroutines.delay(StatusChip.REPEAT_MS)
                }
            }
        }
    }

    /** Also invalidates a translation still in flight, so a cleared line never comes back late. */
    private fun clearSub() { lineSeq++; shown = null; overlay.clearSubtitle() }

    private suspend fun onReading(r: Reading) {
        detector.onReading(r)
        if (r.regionId == Regions.MONEY) return
        val rg = Regions.load(store.plain).firstOrNull { it.id == r.regionId } ?: return
        if (r.regionId == Regions.SUBTITLE) return subtitle(r, rg)
        if (!policy.shouldTranslate(r.regionId)) return
        if (r.text.isBlank()) { if (Regions.multiLine(r.regionId)) overlay.hideRegion(r.regionId); return }
        if (Regions.multiLine(r.regionId)) {
            val t = translator.translateLines(r.text) ?: return
            overlay.showRegion(rg, t.ar)
            AppState.emitTranslation(TranslationEvent(r.regionId, t.en, t.ar, t.source, r.cropMs + r.ocrMs, t.ms))
        } else {
            val t = translator.translate(r.text) ?: return
            overlay.showBanner(t.ar)
            AppState.emitTranslation(TranslationEvent(r.regionId, t.en, t.ar, t.source, r.cropMs + r.ocrMs, t.ms))
        }
    }

    private suspend fun subtitle(r: Reading, rg: Region) {
        if (!policy.shouldTranslate(r.regionId)) { clearSub(); return }
        when (stab.onText(TextFix.fix(r.text), SystemClock.elapsedRealtime())) {
            SubtitleStabilizer.Action.CLEAR -> { clearSub(); return }
            SubtitleStabilizer.Action.KEEP -> return
            SubtitleStabilizer.Action.SHOW -> {}
        }
        if (r.text.isBlank()) { clearSub(); return }
        val seq = ++lineSeq
        val at = if (store.subtitleOverLine) placeOver(r, rg) else null
        val t = translator.translate(r.text) { quick -> if (seq == lineSeq) overlay.showSubtitle(quick.ar, at, quick = true) }
        if (seq != lineSeq) return
        if (t == null) { clearSub(); return }
        overlay.showSubtitle(t.ar, at)
        shown = TextFix.key(t.en) to t.ar; shownAt = at
        AppState.noteLine(t.en, t.ar)
        story.add(t.en, t.ar, System.currentTimeMillis())
        AppState.emitTranslation(TranslationEvent(r.regionId, t.en, t.ar, t.source, r.cropMs + r.ocrMs, t.ms))
    }

    /** Box around all English lines read in the subtitle strip, in screen pixels. */
    private fun placeOver(r: Reading, rg: Region): Placement.Box? {
        val ls = r.lines.ifEmpty { return null }
        val (w, h) = ctx.getSystemService(android.view.WindowManager::class.java).currentWindowMetrics.bounds.let { it.width() to it.height() }
        return Placement.overLine(ls.minOf { it.l }, ls.minOf { it.t }, ls.maxOf { it.r }, ls.maxOf { it.b }, rg.l, rg.t, rg.r, rg.b, w, h)
    }

    fun stop() { jobs.forEach { it.cancel() }; jobs.clear(); sync.stop(); overlay.removeAll(); panel.remove() }
}
