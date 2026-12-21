package app.gtavi.companion.service

import android.content.Context
import android.os.SystemClock
import android.util.Log
import app.gtavi.companion.AppState
import app.gtavi.companion.data.Store
import app.gtavi.companion.translate.Translator
import app.gtavi.companion.ocr.FrameSource
import app.gtavi.companion.ocr.OcrPipeline
import app.gtavi.companion.remoteplay.Discovery
import app.gtavi.companion.remoteplay.Native
import app.gtavi.companion.remoteplay.SessionCallback
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Keeps one Remote Play session alive in the background:
 * wait until the console is ready (not standby), connect at low resolution, run OCR on frames, reconnect on drop.
 */
class SessionManager(private val ctx: Context, private val scope: CoroutineScope) {
    private val store = Store(ctx)
    private var job: Job? = null

    fun start() {
        if (job?.isActive == true) return
        job = scope.launch(Dispatchers.IO) { loop() }
    }

    fun stop() { job?.cancel(); job = null; AppState.sessionConnected.value = false }

    /** Shows the stage on screen and keeps it, so the TV can still say where it stopped after a restart or crash. */
    private var saved: Pair<String, String>? = null
    private var savedAt = 0L

    private fun say(status: String) {
        AppState.status.value = status
        persist(status, AppState.detail.value)
    }

    private fun note(detail: String) {
        AppState.detail.value = detail
        persist(AppState.status.value, detail)
    }

    /**
     * Written when the stage changes, and at most once a minute while it stays the same
     * (the waiting loops repeat the same line every few seconds; the time shown must still be recent).
     */
    private fun persist(status: String, detail: String) {
        val now = status to detail
        val t = SystemClock.elapsedRealtime()
        if (now == saved && t - savedAt < 60_000) return
        saved = now; savedAt = t
        store.saveLastRun(status, detail)
    }

    /** Steps 1080p down to 720p for this run when it keeps giving no picture (see Resolution.Picker). */
    private val sizes = store.resolutionCap?.let { Resolution.Picker(cap = it, choiceSeen = store.resolutionPreset) } ?: Resolution.Picker()
    /** Set by runSession from the PS5's answer: it turned the session away (e.g. Remote Play busy), before any picture. */
    private var refusedCode = 0
    /** Set by runSession: the session connected but never produced a single picture (decoder refused the size). */
    private var noPicture = false

    private suspend fun loop() {
        var backoff = 3_000L
        while (scope.isActive) {
            val reg = store.registration()
            val profile = store.profiles().firstOrNull { it.label == reg?.profileLabel } ?: store.profiles().firstOrNull()
            if (reg == null || profile == null) {
                say("غير مسجّل: سجّل الدخول وسجّل الـ PS5")
                delay(5_000); continue
            }
            say("البحث عن الـ PS5 (${reg.host})")
            val c = Discovery.scan(1200, reg.host).firstOrNull()
            if (c == null) {
                // Not at the saved address: the router may have given the PS5 a new one. Look for it on the whole network.
                if (app.gtavi.companion.remoteplay.Ps5Locator.relocate(store, reg) != null) { say("لقيت الـ PS5 على عنوان جديد"); continue }
            }
            if (c == null || !c.ready) {
                say(if (c?.standby == true) "الـ PS5 في وضع السكون" else "الـ PS5 غير ظاهر على الشبكة")
                delay(6_000); continue
            }
            val preset = sizes.next(store.resolutionPreset)
            noPicture = false; refusedCode = 0
            val ok = runSession(reg, profile.accountId(), preset)
            sizes.report(preset, connected = ok && refusedCode == 0, noPicture = noPicture)?.let { lower ->
                store.resolutionCap = lower
                note("ما وصلت صورة بدقة ${Resolution.label(preset)} مرتين، صار يستخدم ${Resolution.label(lower)}")
            }
            backoff = if (ok) 3_000L else (backoff * 2).coerceAtMost(60_000L)
            // The PS5 keeps the last session for a few seconds after it ends; asking again at once is refused as "busy".
            if (refusedCode == QuitReason.RP_IN_USE) backoff = maxOf(backoff, 10_000L)
            say((QuitReason.text(refusedCode)?.let { "$it، " } ?: "انقطع الاتصال، ") + "إعادة المحاولة بعد ${backoff / 1000} ث")
            delay(backoff)
        }
    }

    /** @return true if the session was connected at some point. */
    private suspend fun runSession(reg: app.gtavi.companion.data.Registration, accountId: ByteArray, preset: Int): Boolean {
        val (w, h, kbps) = Resolution.of(preset)
        val source = FrameSource(w, h)
        val translator = Translator.get(ctx)
        val pipeline = OcrPipeline(source, store.plain, scope) { translator.knows(it) }
        val events = Channel<String>(Channel.UNLIMITED)
        var connected = false
        var stalled = false
        var stallVerdict: StallWatchdog.Verdict? = null
        val cb = object : SessionCallback {
            override fun onConnected() { events.trySend("connected") }
            override fun onQuit(reason: Int, reasonStr: String?) { events.trySend("quit:$reason:${reasonStr ?: ""}") }
        }
        app.gtavi.companion.debug.TestHooks.replayDir?.let { dir ->
            // Automated test: recorded frames stand in for the PS5 stream (the real handshake can't run against a mock console).
            say("متصل بالـ PS5 ($w×$h) [تجربة]")
            AppState.resetSessionCounters(); AppState.connectedAt = SystemClock.elapsedRealtime()
            AppState.sessionConnected.value = true
            pipeline.start()
            try { app.gtavi.companion.ocr.ReplayFeeder(source, java.io.File(dir)).run { AppState.detail.value = "إطار: $it" } }
            finally { AppState.sessionConnected.value = false; AppState.connectedAt = 0; pipeline.stop(); source.close(); AppState.lastFrameAgeMs.value = -1 }
            return true
        }
        say("جاري الاتصال بجلسة Remote Play ($w×$h)")
        val ptr = Native.sessionStart(reg.host, reg.ps5, reg.registKey, reg.morning, accountId, w, h, 30, kbps, false, source.surface, cb)
        if (ptr == 0L) {
            source.close()
            note("فشل بدء الجلسة")
            return false
        }
        try {
            pipeline.start()
            val startedAt = SystemClock.elapsedRealtime()
            val watchdog = StallWatchdog()
            while (scope.isActive) {
                val ev = withTimeoutOrNull(1000) { events.receive() }
                if (ev == null) {
                    if (!store.restartFrozenStream) continue
                    val now = SystemClock.elapsedRealtime()
                    val loopAt = pipeline.lastLoopAt
                    val v = watchdog.check(now - startedAt, source.framesSeen, source.msSinceLastFrame(), if (loopAt == 0L) null else now - loopAt)
                    if (v == StallWatchdog.Verdict.OK) continue
                    // The picture froze (or OCR stopped) without the PS5 ending the session: reconnect so translation carries on.
                    Log.i("Session", "watchdog: $v")
                    note(when (v) {
                        StallWatchdog.Verdict.NO_FIRST_FRAME -> "ما وصلت صورة من الـ PS5، إعادة الاتصال"
                        StallWatchdog.Verdict.OCR_STALLED -> "القراءة توقفت، إعادة التشغيل"
                        else -> "الصورة تجمّدت، إعادة الاتصال تلقائيًا"
                    })
                    AppState.streamRestarts.value = AppState.streamRestarts.value + 1
                    stalled = true; stallVerdict = v
                    break
                }
                if (ev == "connected") {
                    connected = true
                    AppState.resetSessionCounters(); AppState.connectedAt = SystemClock.elapsedRealtime()
                    AppState.sessionConnected.value = true; say("متصل بالـ PS5 ($w×$h)")
                }
                if (ev.startsWith("quit:")) {
                    val code = ev.removePrefix("quit:").substringBefore(':').toIntOrNull() ?: 0
                    if (!connected) refusedCode = code
                    note(QuitReason.text(code) ?: "انتهت الجلسة: ${ev.removePrefix("quit:")}")
                    Log.i("Session", ev)
                    break
                }
            }
        } finally {
            noPicture = connected && source.framesSeen == 0L
            AppState.sessionConnected.value = false
            AppState.connectedAt = 0
            pipeline.stop()
            Native.sessionStop(ptr)   // must not run on the native callback thread (it joins it)
            source.close()
            AppState.lastFrameAgeMs.value = -1
        }
        // A frozen stream that was connected counts as connected: reconnect quickly instead of backing off.
        // (A PS5 that never sent a picture still backs off.)
        return connected || (stalled && stallVerdict != StallWatchdog.Verdict.NO_FIRST_FRAME)
    }
}
