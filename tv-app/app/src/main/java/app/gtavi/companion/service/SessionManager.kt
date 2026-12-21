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
import kotlinx.coroutines.async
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
    private companion object { const val SC_RUNNING = "selfcheck_running" }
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

    /** Steps down one size at a time when a size keeps giving no picture, and keeps the lower size (see Resolution.Picker). */
    private val sizes = store.resolutionCap?.let { Resolution.Picker(cap = it, choiceSeen = store.resolutionPreset) } ?: Resolution.Picker()
    /** Set by runSession from the PS5's answer: it turned the session away (e.g. Remote Play busy), before any picture. */
    private var refusedCode = 0
    /** Set by runSession: the session connected but no picture came before the watchdog gave up on it. */
    private var noPicture = false

    private suspend fun loop() {
        if (AppState.selfCheck.isEmpty() && store.plain.getBoolean(SC_RUNNING, false)) {
            // The last check never finished (the app died during it, e.g. in the TV's decoder): don't risk it again.
            AppState.selfCheck = "فحص الصورة تخطّى: المرة الماضية ما خلص"
            store.plain.edit().putBoolean(SC_RUNNING, false).commit()
        }
        if (AppState.selfCheck.isEmpty() && app.gtavi.companion.debug.TestHooks.replayDir == null) {
            store.plain.edit().putBoolean(SC_RUNNING, true).commit()
            // Before the first session (the decoder is free): proves the TV can decode and read a picture, no PS5 needed.
            say("فحص قراءة الصورة في التلفزيون...")
            // Its own job, waited for at most 25 s: a stuck decoder or text recognition must never keep the TV from the PS5.
            val check = scope.async(Dispatchers.IO) { app.gtavi.companion.ocr.PictureSelfCheck.run(ctx) }
            val r = withTimeoutOrNull(25_000) { check.await() }
            if (r != null || !check.isActive) {
                AppState.selfCheck = r?.line ?: ""
            } else AppState.selfCheck = "فحص الصورة ✗: ما خلص خلال 25 ث"
            store.plain.edit().putBoolean(SC_RUNNING, false).commit()
            Log.i("Session", "self-check: ${AppState.selfCheck}")
        }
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
            val choice = store.resolutionPreset
            val preset = sizes.next(choice)
            noPicture = false; refusedCode = 0
            val ok = runSession(reg, profile.accountId(), preset)
            sizes.report(preset, connected = ok && refusedCode == 0, noPicture = noPicture)?.let { lower ->
                // Kept only if the player did not pick another size meanwhile (their new pick wins).
                if (store.resolutionPreset == choice) store.resolutionCap = lower
                note("ما وصلت صورة بدقة ${Resolution.label(preset)} مرتين، صار يستخدم ${Resolution.label(lower)}")
            }
            backoff = Backoff.next(backoff, ok, refusedCode)
            say((QuitReason.text(refusedCode)?.let { "$it، " } ?: "انقطع الاتصال، ") + "إعادة المحاولة بعد ${backoff / 1000} ث")
            delay(backoff)
        }
    }

    /** Copies where the picture got to (PS5 → decoder → GPU → reader) for the self-check line and the tracker. */
    private fun notePicturePath(ptr: Long, source: FrameSource) {
        val st = runCatching { Native.sessionStats(ptr) }.getOrNull()
        if (st != null && st.size >= 3) { AppState.samplesIn = st[0]; AppState.decoded = st[2] }
        val codecError = st?.getOrNull(3)?.takeIf { it != 0L }?.let { "خطأ فك الفيديو $it" }
        AppState.drawn = source.drawn
        AppState.arrivals = source.arrivals
        AppState.pictureError = source.setupError ?: codecError ?: source.readError ?: source.drawError
    }

    private fun pathLine(): String =
        "PS5 ${AppState.samplesIn}، فك ${AppState.decoded}، رسم ${AppState.drawn}، وصل ${AppState.arrivals}" +
            (AppState.pictureError?.let { "، $it" } ?: "")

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
        AppState.resetPicturePath()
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
                    notePicturePath(ptr, source)
                    if (!store.restartFrozenStream) continue
                    val now = SystemClock.elapsedRealtime()
                    val loopAt = pipeline.lastLoopAt
                    val v = watchdog.check(now - startedAt, source.framesSeen, source.msSinceLastFrame(), if (loopAt == 0L) null else now - loopAt)
                    if (v == StallWatchdog.Verdict.OK) continue
                    // The picture froze (or OCR stopped) without the PS5 ending the session: reconnect so translation carries on.
                    Log.i("Session", "watchdog: $v")
                    note(when (v) {
                        StallWatchdog.Verdict.NO_FIRST_FRAME -> "ما وصلت صورة من الـ PS5، إعادة الاتصال (${pathLine()})"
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
            // Only a session the watchdog ended for lack of a first picture counts: one the PS5 or the player ended early
            // says nothing about the size.
            // ...and only when the decoder itself gave nothing for what the PS5 sent: a smaller size can help there,
            // not when the picture stopped later on the TV's side (drawing or reading).
            notePicturePath(ptr, source)
            noPicture = connected && source.framesSeen == 0L && stallVerdict == StallWatchdog.Verdict.NO_FIRST_FRAME &&
                AppState.samplesIn > 1 && AppState.decoded == 0L   // > 1: the stream header alone counts as one sample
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
