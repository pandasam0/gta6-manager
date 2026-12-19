package app.gtavi.companion.play

import android.content.Context
import app.gtavi.companion.AppState
import app.gtavi.companion.data.Store
import app.gtavi.companion.overlay.OverlayManager
import app.gtavi.companion.remoteplay.Ps5
import app.gtavi.companion.service.CompanionService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * "افتح اللعبة": wake the PS5, start the background Remote Play session (reading + translation overlay),
 * and switch the TV to the PS5's HDMI input. Picking a game on the PS5 home is still done with the controller.
 */
object GameLauncher {
    @Volatile var lastResult: String = ""
        private set

    private val running = java.util.concurrent.atomic.AtomicBoolean(false)

    /** One at a time: repeated presses while a start is under way are ignored. */
    suspend fun open(ctx: Context, onStep: (String) -> Unit = {}): Boolean {
        if (!running.compareAndSet(false, true)) { onStep("جاري فتح اللعبة..."); return false }
        try { return openOnce(ctx, onStep) } finally { running.set(false) }
    }

    private suspend fun openOnce(ctx: Context, onStep: (String) -> Unit): Boolean {
        val app = ctx.applicationContext
        val store = Store(app)
        val reg = store.registration()
        if (reg == null || store.profiles().isEmpty()) {
            lastResult = "كمّل الإعداد من الجوال أول (PSN وتسجيل الـ PS5)"; onStep(lastResult); return false
        }
        // From here the player is heading to the PS5 input: notices about the picture may show over the game.
        AppState.playRequestedAt.value = System.currentTimeMillis()
        val ready = withContext(Dispatchers.IO) { Ps5.wakeAndWait(reg) { onStep(it) } }
        onStep(if (ready) "الـ PS5 جاهز، تشغيل الترجمة..." else "الـ PS5 ما رد بعد، أكمل وبيتصل لحاله لما يصحى")
        runCatching { CompanionService.start(app, explicit = true) }
        val input = TvInputs.pick(app)
        val overlay = OverlayManager.canDraw(app)
        // Android blocks opening the TV input from the background unless the app may draw over other apps,
        // so from the phone (no screen of ours in front) the switch only counts when that permission is on.
        val canSwitch = overlay || ctx is android.app.Activity
        val switched = input != null && canSwitch && TvInputs.switchTo(app, input)
        lastResult = buildString {
            append(if (switched) "تم التحويل إلى ${input!!.label}" else "ما قدرت أحوّل الشاشة، حوّلها للـ PS5 من الريموت")
            if (!overlay) append(". الترجمة ما بتظهر قبل ما تفعّل صلاحية العرض فوق التطبيقات")
        }
        onStep(lastResult)
        return switched
    }
}
