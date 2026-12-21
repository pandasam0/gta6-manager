package app.gtavi.companion.setup

import app.gtavi.companion.story.SessionStory
import app.gtavi.companion.translate.CorrectionUploader
import app.gtavi.companion.translate.Translator
import app.gtavi.companion.data.Regions
import android.content.Context
import android.content.Intent
import android.util.Log
import app.gtavi.companion.AppState
import app.gtavi.companion.data.PsnProfile
import app.gtavi.companion.data.Store
import app.gtavi.companion.overlay.OverlayManager
import app.gtavi.companion.play.GameLauncher
import app.gtavi.companion.play.TvInputs
import app.gtavi.companion.remoteplay.Discovery
import app.gtavi.companion.remoteplay.Ps5
import app.gtavi.companion.remoteplay.PsnAccount
import app.gtavi.companion.tracker.ProgressPercent
import app.gtavi.companion.update.Updater
import app.gtavi.companion.ui.MainActivity
import app.gtavi.companion.tracker.TrackerClient
import app.gtavi.companion.tracker.TrackerLinker
import app.gtavi.companion.ui.Perms
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import app.gtavi.companion.completion.CompletionWatcher
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.Executors

/**
 * Phone setup page, served by the TV itself on the home network (no cloud in between).
 * The address carries a random key (shown only as a QR / text on the TV), so only someone who can see the TV screen gets in.
 * The PSN password is typed only on Sony's own page on the phone; the phone sends back just the one-time redirect code.
 */
object SetupServer {
    private const val TAG = "SetupServer"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    // Bounded: a slow or flooding client on the LAN can't queue work without limit (extra connections are dropped).
    private val pool = java.util.concurrent.ThreadPoolExecutor(6, 6, 30, java.util.concurrent.TimeUnit.SECONDS,
        java.util.concurrent.ArrayBlockingQueue(24), java.util.concurrent.ThreadPoolExecutor.AbortPolicy())
    /** Changes (PSN, PS5, HDMI input, permission) are accepted only while the TV's setup screen is open, and 15 minutes after. */
    @Volatile private var writableUntil = 0L
    fun openWriteWindow() { writableUntil = System.currentTimeMillis() + 15 * 60_000L }
    private val boot = java.util.UUID.randomUUID().toString().take(8)
    @Volatile private var server: ServerSocket? = null
    @Volatile var port: Int = 0
        private set
    private lateinit var app: Context
    private val subs = ArrayDeque<JSONObject>()
    @Volatile private var progressCache: Pair<Long, JSONObject>? = null
    private var subSeq = 0
    @Volatile private var subsJob: kotlinx.coroutines.Job? = null

    @Synchronized
    fun ensureStarted(ctx: Context) {
        app = ctx.applicationContext
        if (subsJob == null) subsJob = scope.launch {
            // Latest translated lines, for the phone's live-subtitle view (works even where the TV hides overlays on the HDMI input).
            AppState.translations.collect { t ->
                synchronized(subs) {
                    subSeq++
                    subs.addLast(JSONObject().put("n", subSeq).put("region", t.regionId).put("ar", t.ar).put("en", t.en).put("src", t.source))
                    while (subs.size > 30) subs.removeFirst()
                }
            }
        }
        if (server?.isClosed == false) return
        for (p in 8765..8775) {
            try {
                val s = ServerSocket(p, 16, InetAddress.getByName("0.0.0.0"))
                server = s; port = p
                Thread({ acceptLoop(s) }, "setup-http").apply { isDaemon = true }.start()
                Log.i(TAG, "listening on $p")
                return
            } catch (_: Exception) { }
        }
    }

    /** LAN IPv4 of the TV (Ethernet or Wi-Fi). */
    fun lanIp(): String? = runCatching {
        NetworkInterface.getNetworkInterfaces().toList().filter { it.isUp && !it.isLoopback }
            .sortedBy { if (it.name.startsWith("eth")) 0 else if (it.name.startsWith("wlan")) 1 else 2 }
            .flatMap { it.inetAddresses.toList() }
            .firstOrNull { it is Inet4Address && it.isSiteLocalAddress }?.hostAddress
    }.getOrNull()

    fun url(ctx: Context): String? {
        val ip = lanIp() ?: return null
        if (port == 0) return null
        return "http://$ip:$port/${Store(ctx).setupKey}/"
    }

    private fun acceptLoop(s: ServerSocket) {
        while (!s.isClosed) {
            val c = try { s.accept() } catch (_: Exception) { break }
            try {
                pool.execute { runCatching { handle(c) }.onFailure { Log.w(TAG, "request failed: ${it.javaClass.simpleName}") }; runCatching { c.close() } }
            } catch (_: java.util.concurrent.RejectedExecutionException) { runCatching { c.close() } }
        }
    }

    private fun readLine(inp: InputStream): String? {
        val b = ByteArrayOutputStream()
        while (true) {
            val x = inp.read()
            if (x < 0) return if (b.size() == 0) null else b.toString("UTF-8")
            if (x == '\n'.code) return b.toString("UTF-8").trimEnd('\r')
            if (b.size() > 8192) return null
            b.write(x)
        }
    }

    private fun handle(sock: Socket) {
        sock.soTimeout = 10_000
        val inp = sock.getInputStream().buffered()
        val out = sock.getOutputStream()
        val reqLine = readLine(inp) ?: return
        val parts = reqLine.split(' ')
        if (parts.size < 2) return
        val method = parts[0]
        val path = parts[1].substringBefore('?')
        val query = parts[1].substringAfter('?', "")
        var len = 0
        var headers = 0
        while (true) {
            if (++headers > 60) return
            val h = readLine(inp) ?: break
            if (h.isEmpty()) break
            if (h.startsWith("content-length:", ignoreCase = true)) len = h.substringAfter(':').trim().toIntOrNull() ?: 0
        }
        if (len !in 0..16_384) return send(out, 413, "text/plain", "too large")
        val body = ByteArray(len)
        var got = 0
        while (got < len) { val n = inp.read(body, got, len - got); if (n < 0) break; got += n }

        val store = Store(app)
        val key = store.setupKey
        if (path == "/" || path == "/favicon.ico") return send(out, 200, "text/html; charset=utf-8", "<meta charset=utf-8><p dir=rtl style='font:20px sans-serif'>امسح الـ QR اللي على شاشة التلفزيون.</p>")
        if (path == "/$key") return send(out, 302, "text/plain", "", "Location: /$key/")
        if (!path.startsWith("/$key/")) return send(out, 404, "text/plain", "not found")
        val route = path.removePrefix("/$key/")
        if (route == "" && method == "GET") return send(out, 200, "text/html; charset=utf-8", app.assets.open("setup.html").use { it.readBytes() }.toString(Charsets.UTF_8))
        val changes = method == "POST" && route in setOf("api/psn", "api/ps5", "api/overlay", "api/input", "api/unlink-psn")
        if (changes && System.currentTimeMillis() > writableUntil)
            return send(out, 200, "application/json; charset=utf-8", JSONObject().put("ok", false).put("msg", "افتح «الإعداد من الجوال» على التلفزيون، وبعدين جرّب مرة ثانية.").toString())
        val json = runCatching { JSONObject(String(body, 0, got, Charsets.UTF_8).ifBlank { "{}" }) }.getOrDefault(JSONObject())
        val res: JSONObject = when ("$method $route") {
            "GET api/status" -> status(store)
            "POST api/psn" -> psn(store, json.optString("url"))
            "POST api/ps5" -> ps5(store, json.optString("pin"), json.optString("host"))
            "GET api/scan" -> JSONObject().put("ok", true).put("consoles", JSONArray(Discovery.scan(2000).map {
                JSONObject().put("host", it.host).put("name", it.name).put("ready", it.ready).put("standby", it.standby).put("ps5", it.ps5)
            }))
            "POST api/overlay" -> JSONObject().put("ok", Perms.openOverlaySettings(app))
            "POST api/input" -> { store.hdmiInputId = json.optString("id").ifBlank { null }; JSONObject().put("ok", true) }
            "POST api/update" -> {
                // Opens the app's screen on the TV, which hands the downloaded update to Android's installer.
                if (Updater.ready == null) JSONObject().put("ok", false).put("msg", "ما فيه تحديث جاهز")
                else {
                    runCatching { app.startActivity(Intent(app, MainActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                        .putExtra(MainActivity.EXTRA_OFFER_UPDATE, true)) }
                    JSONObject().put("ok", true).put("msg", "اضغط «تثبيت» على التلفزيون بالريموت")
                }
            }
            "POST api/play" -> { scope.launch { GameLauncher.open(app) }; JSONObject().put("ok", true).put("msg", "جاري فتح اللعبة على الشاشة") }
            "GET api/subs" -> {
                val after = Regex("(?:^|&)after=(\\d+)").find(query)?.groupValues?.get(1)?.toIntOrNull() ?: 0
                val arr = synchronized(subs) { JSONArray(subs.filter { it.getInt("n") > after }) }
                JSONObject().put("ok", true).put("boot", boot).put("lines", arr)
            }
            "GET api/progress" -> progress(store)
            "POST api/fix" -> fix(json.optInt("n", -1), json.optString("ar"))
            "POST api/unlink-psn" -> { store.profiles().forEach { store.removeProfile(it) }; JSONObject().put("ok", true) }
            else -> return send(out, 404, "text/plain", "not found")
        }
        send(out, 200, "application/json; charset=utf-8", res.toString())
    }

    private fun status(store: Store): JSONObject {
        val reg = store.registration()
        val linked = store.trackerToken != null
        val code = if (linked) null else TrackerLinker.ensureCode(store, scope)
        val inputs = TvInputs.list(app)
        val picked = TvInputs.pick(app)
        return JSONObject()
            .put("ok", true)
            .put("psn", JSONArray(store.profiles().map { it.label }))
            .put("psnLogin", PsnAccount.loginUrl)
            .put("ps5", reg?.let { it.nickname.ifBlank { it.host } })
            .put("ps5Host", reg?.host)
            .put("regist", Ps5.registState)
            .put("tracker", linked)
            .put("trackerUrl", code?.let { TrackerClient.LINK_PAGE + "?code=" + it })
            .put("trackerCode", code)
            .put("trackerError", if (linked) null else TrackerLinker.error)
            .put("overlay", OverlayManager.canDraw(app))
            .put("inputs", JSONArray(inputs.map { JSONObject().put("id", it.id).put("label", it.label).put("connected", it.connected).put("selected", it.id == picked?.id) }))
            .put("play", GameLauncher.lastResult)
            .put("status", AppState.status.value)
            .put("diag", AppState.diagnosis.value)
            .put("update", Updater.ready?.first?.versionName)
            .put("version", Updater.installedName(app))
    }

    /** Second screen on the phone: overall %, what's left per category, and the closest thing to finish next. */
    /** Second screen: the 100% / platinum guide (on the TV, works offline) plus the tracker's categories when linked. */
    private fun progress(store: Store): JSONObject {
        val guide = runCatching { CompletionWatcher.snapshotJson(app) }
            .getOrElse { Log.w(TAG, "guide failed: ${it.javaClass.simpleName}"); JSONObject().put("ok", false) }
        val now = System.currentTimeMillis()
        val story = runCatching { SessionStory.get(app).let { JSONObject().put("now", JSONArray(it.currentRecap(now))).put("last", JSONArray(it.lastRecap(now))) } }
            .getOrElse { Log.w(TAG, "story failed: ${it.javaClass.simpleName}"); JSONObject() }
        return trackerProgress(store).put("guide", guide).put("story", story)
    }

    /** "Wrong translation" from the phone: the fix for one of the recent subtitle lines. Saved on the TV; shared if linked. */
    private val fixTimes = ArrayDeque<Long>()

    private fun fix(n: Int, arRaw: String): JSONObject {
        val now = System.currentTimeMillis()
        synchronized(fixTimes) {   // a person fixes a line now and then; cap it so a stray script can't flood the list
            while (fixTimes.isNotEmpty() && now - fixTimes.first() > 60_000) fixTimes.removeFirst()
            if (fixTimes.size >= 20) return JSONObject().put("ok", false).put("msg", "تصحيحات كثيرة، جرّب بعد دقيقة")
            fixTimes.addLast(now)
        }
        val ar = arRaw.trim()
        if (ar.isEmpty() || ar.length > 400) return JSONObject().put("ok", false).put("msg", "اكتب الترجمة الصحيحة (400 حرف بالكثير)")
        val line = synchronized(subs) { subs.firstOrNull { it.getInt("n") == n } }
            ?: return JSONObject().put("ok", false).put("msg", "السطر قديم، اختر سطر أحدث")
        if (line.optString("region") != Regions.SUBTITLE) return JSONObject().put("ok", false).put("msg", "التصحيح للحوار فقط")
        val en = line.optString("en"); val machine = line.optString("ar")
        if (en.isBlank()) return JSONObject().put("ok", false).put("msg", "السطر قديم، اختر سطر أحدث")
        kotlinx.coroutines.runBlocking { Translator.get(app).saveCorrection(en, ar, machine) }
        synchronized(subs) { line.put("fixed", ar) }
        scope.launch { CorrectionUploader.flush(app) }
        return JSONObject().put("ok", true).put("msg", "تم حفظ التصحيح، وراح يُستخدم من الحين")
    }

    private fun trackerProgress(store: Store): JSONObject {
        val token = store.trackerToken ?: return JSONObject().put("ok", true).put("linked", false)
        progressCache?.let { (at, v) -> if (System.currentTimeMillis() - at < 30_000) return JSONObject(v.toString()) }
        val cats = try { TrackerClient.overview(token) } catch (e: TrackerClient.Unauthorized) {
            return JSONObject().put("ok", false).put("linked", false).put("msg", "انفك ربط المتتبع، اربطه من جديد")
        } catch (e: Exception) {
            return progressCache?.second?.let { JSONObject(it.toString()) } ?: JSONObject().put("ok", false).put("linked", true).put("msg", "ما قدرت أوصل للمتتبع الحين")
        }
        // The game's own figure when the tracker has it; an older database without 0008 just falls back to the estimate.
        val totals = runCatching { TrackerClient.gameTotals(token) }.getOrNull()
        val shown = ProgressPercent.pick(totals?.total, totals?.totalAtIso, cats)
        val next = cats.filter { it.remaining > 0 }.minByOrNull { it.remaining }
        val res = JSONObject().put("ok", true).put("linked", true)
            .put("percent", shown.percent)
            .put("percent_source", if (shown.fromGame) "game" else "estimate")
            .put("percent_at", shown.gameAtIso)
            .put("map", TrackerClient.LINK_PAGE.substringBeforeLast('/') + "/#map")
            .put("next", next?.let { JSONObject().put("name", it.nameAr ?: it.nameEn).put("remaining", it.remaining) })
            .put("categories", JSONArray(cats.sortedBy { it.remaining }.map {
                JSONObject().put("name", it.nameAr ?: it.nameEn).put("current", it.current).put("required", it.required)
            }))
        progressCache = System.currentTimeMillis() to res
        return JSONObject(res.toString())
    }

    private fun psn(store: Store, pasted: String): JSONObject {
        val t = pasted.trim()
        val code = PsnAccount.codeFromRedirect(t)
            ?: Regex("[?&]code=([^&#\\s]+)").find(t)?.groupValues?.get(1)
            ?: t.takeIf { Regex("^[A-Za-z0-9_-]{4,64}$").matches(it) }
            ?: return JSONObject().put("ok", false).put("msg", "الرابط ما فيه code. انسخ الرابط كامل من شريط العنوان بعد ما تسجل دخول")
        return try {
            val id = PsnAccount.accountIdFromCode(code)
            store.addProfile(PsnProfile("PSN", id))
            JSONObject().put("ok", true).put("msg", "تم ربط حساب PSN")
        } catch (e: Exception) {
            JSONObject().put("ok", false).put("msg", "سوني رفضت الرمز (ينتهي بسرعة). سجّل دخول مرة ثانية والصق الرابط على طول")
        }
    }

    private fun ps5(store: Store, pinText: String, host: String): JSONObject {
        val pin = pinText.filter { it.isDigit() }
        if (pin.length != 8) return JSONObject().put("ok", false).put("msg", "الرمز 8 أرقام")
        val r = runBlocking { Ps5.register(store, pin.toInt(), host) }
        return r.fold(
            { JSONObject().put("ok", true).put("msg", "تم التسجيل مع $it") },
            { JSONObject().put("ok", false).put("msg", it.message ?: "فشل التسجيل") }
        )
    }

    private fun send(out: OutputStream, code: Int, type: String, body: String, extraHeader: String? = null) {
        val bytes = body.toByteArray(Charsets.UTF_8)
        val reason = when (code) { 200 -> "OK"; 302 -> "Found"; 404 -> "Not Found"; 413 -> "Payload Too Large"; else -> "Error" }
        val head = buildString {
            append("HTTP/1.1 $code $reason\r\n")
            append("Content-Type: $type\r\n")
            append("Content-Length: ${bytes.size}\r\n")
            append("Cache-Control: no-store\r\n")
            append("Referrer-Policy: no-referrer\r\n")
            append("X-Frame-Options: DENY\r\n")
            append("X-Content-Type-Options: nosniff\r\n")
            if (extraHeader != null) append("$extraHeader\r\n")
            append("Connection: close\r\n\r\n")
        }
        out.write(head.toByteArray(Charsets.UTF_8)); out.write(bytes); out.flush()
    }
}
