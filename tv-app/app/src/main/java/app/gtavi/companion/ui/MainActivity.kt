package app.gtavi.companion.ui

import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import app.gtavi.companion.AppState
import app.gtavi.companion.data.Regions
import app.gtavi.companion.data.Store
import app.gtavi.companion.service.CompanionService
import app.gtavi.companion.service.IdleStatus
import app.gtavi.companion.update.Updater
import app.gtavi.companion.setup.SetupServer
import kotlinx.coroutines.launch

/** Phase 1 test screen: connection status, per-region crop preview, OCR text, and read latency. */
class MainActivity : AppCompatActivity() {
    private class RegionView(val img: ImageView, val txt: TextView)
    private val views = HashMap<String, RegionView>()
    private lateinit var status: TextView
    private lateinit var stats: TextView
    private lateinit var tracker: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val store = Store(this)
        val root = Ui.column(this)
        root.addView(Ui.text(this, "رفيق ليونيدا: شاشة التجربة", 26f, true))
        root.addView(Ui.text(this, "النسخة " + Updater.installedName(this), 15f))
        app.gtavi.companion.completion.CompletionWatcher.ensureStarted(applicationContext)
        root.addView(Ui.button(this, "تقدّمي: 100% والبلاتينيوم") { startActivity(Intent(this, ProgressActivity::class.java)) })
        status = Ui.text(this, "", 20f, true); root.addView(status)
        stats = Ui.text(this, "", 15f); root.addView(stats)
        tracker = Ui.text(this, "", 15f); root.addView(tracker)

        val play = Ui.button(this, "افتح اللعبة") { startActivity(Intent(this, PlayActivity::class.java)) }.apply { textSize = 24f }
        val top = Ui.row(this)
        top.addView(play)
        top.addView(Ui.button(this, "الإعداد من الجوال") { startActivity(Intent(this, SetupActivity::class.java)) })
        root.addView(top)
        play.requestFocus()

        val bar = Ui.row(this)
        // PSN sign-in happens on the phone (Sony's page fails inside the TV WebView: "The connection to the server timed out").
        bar.addView(Ui.button(this, "ربط حساب PSN") { startActivity(Intent(this, SetupActivity::class.java)) })
        bar.addView(Ui.button(this, "تسجيل الـ PS5") { startActivity(Intent(this, RegistActivity::class.java)) })
        bar.addView(Ui.button(this, "تشغيل") { CompanionService.start(this, explicit = true) })
        bar.addView(Ui.button(this, "إيقاف") { CompanionService.stop(this, byUser = true); AppState.status.value = "متوقف" })
        bar.addView(Ui.button(this, "صلاحية العرض فوق التطبيقات") {
            if (android.provider.Settings.canDrawOverlays(this)) status.text = "صلاحية العرض ممنوحة"
            else if (!Perms.openOverlaySettings(this)) status.text = "على التلفزيون: الإعدادات > التطبيقات > وصول خاص > العرض فوق التطبيقات"
        })
        bar.addView(Ui.button(this, "ربط المتتبع") { startActivity(Intent(this, LinkActivity::class.java)) })
        bar.addView(Ui.button(this, "تعيين زر اللوحة") {
            AppState.learnKey.value = true
            status.text = "اضغط الآن الزر المطلوب في الريموت (يلزم تفعيل خدمة إمكانية الوصول لرفيق ليونيدا)"
            runCatching { startActivity(Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        })
        bar.addView(Ui.button(this, "إيقاف/تشغيل الترجمة مؤقتًا") {
            AppState.translationPaused.value = !AppState.translationPaused.value
            status.text = if (AppState.translationPaused.value) "الترجمة متوقفة مؤقتًا" else "الترجمة تعمل"
        })
        bar.addView(Ui.button(this, "تعيين زر الإيقاف المؤقت") {
            AppState.learnPauseKey.value = true
            status.text = "اضغط الزر المطلوب في الريموت (الافتراضي الأزرق)"
        })
        bar.addView(Ui.button(this, "تعيين زر «ترجمة خاطئة»") {
            AppState.learnReportKey.value = true
            status.text = "اضغط الزر المطلوب في الريموت (الافتراضي الأخضر). وقت اللعب يفتح لك تصحيح آخر سطر."
        })
        bar.addView(Ui.button(this, "تصحيح ترجمة") { startActivity(Intent(this, CorrectionActivity::class.java)) })
        bar.addView(Ui.button(this, "الإعدادات") { startActivity(Intent(this, SettingsActivity::class.java)) })
        bar.addView(Ui.button(this, "تحديث التطبيق") {
            status.text = "البحث عن تحديث..."
            lifecycleScope.launch {
                val r = Updater.check(this@MainActivity)
                status.text = if (r == null) "عندك آخر نسخة (أو ما قدرت أوصل للرابط)" else "تحديث ${r.first.versionName} جاهز"
                if (r != null && lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) Updater.offer(this@MainActivity, force = true)
            }
        })
        root.addView(android.widget.HorizontalScrollView(this).apply { addView(bar) })

        for (rg in Regions.defaults()) {
            root.addView(Ui.text(this, rg.label, 17f, true))
            val row = Ui.row(this)
            val img = ImageView(this).apply { adjustViewBounds = true; maxHeight = Ui.dp(this@MainActivity, 80); minimumWidth = Ui.dp(this@MainActivity, 240) }
            val txt = Ui.text(this, "—", 16f)
            row.addView(img, LinearLayout.LayoutParams(Ui.dp(this, 320), Ui.dp(this, 80)))
            row.addView(txt)
            root.addView(row)
            views[rg.id] = RegionView(img, txt)
        }
        val scroll = android.widget.ScrollView(this).apply { addView(root) }
        setContentView(scroll)
        // Always open at the top with focus on "افتح اللعبة": the focus request above runs before the view is attached,
        // and a test run caught the screen opening scrolled down to the region previews with the play button off-screen.
        scroll.post { scroll.scrollTo(0, 0); play.requestFocus() }
        SetupServer.ensureStarted(this)
        // First run: go straight to the phone setup (one QR) instead of the test screen.
        if (savedInstanceState == null && (store.registration() == null || store.profiles().isEmpty())) {
            startActivity(Intent(this, SetupActivity::class.java))
        }

        lifecycleScope.launch { AppState.status.collect { status.text = it } }
        lifecycleScope.launch { AppState.trackerInfo.collect { tracker.text = it } }
        lifecycleScope.launch { AppState.diagnosis.collect { stats.text = statsLine() } }
        lifecycleScope.launch {
            AppState.frames.collect { stats.text = statsLine() }
        }
        lifecycleScope.launch {
            AppState.translations.collect { t ->
                val v = views[t.regionId] ?: return@collect
                v.txt.text = v.txt.text.toString().substringBefore("\n→") + "\n→ " + t.ar + "\n(" + t.source + ": ترجمة " + t.translateMs + " ms | المجموع " + (t.readMs + t.translateMs) + " ms)"
            }
        }
        lifecycleScope.launch {
            AppState.readings.collect { r ->
                val v = views[r.regionId] ?: return@collect
                r.crop?.let { v.img.setImageBitmap(it) }
                v.txt.text = "قراءة ${r.cropMs + r.ocrMs} ms (قص ${r.cropMs} + OCR ${r.ocrMs})\n" + (r.text.ifBlank { "(لا نص)" })
            }
        }
    }

    private var statusAtPause: String? = null

    override fun onPause() {
        statusAtPause = AppState.status.value
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        showIdleOrStart()
        // A newer build downloads in the background; the installer opens here (one press on «تثبيت»).
        val fromPhone = intent?.getBooleanExtra(EXTRA_OFFER_UPDATE, false) == true
        intent?.removeExtra(EXTRA_OFFER_UPDATE)
        lifecycleScope.launch {
            // The download can take minutes: only open the installer if the player is still on this screen.
            if (Updater.check(this@MainActivity) != null && lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED))
                Updater.offer(this@MainActivity, force = fromPhone)
        }
    }

    override fun onNewIntent(i: Intent) { super.onNewIntent(i); setIntent(i) }

    companion object { const val EXTRA_OFFER_UPDATE = "offer_update" }

    /**
     * The service is not running in this process (fresh open, stopped, or the app restarted after an error):
     * say so plainly and where the last run stopped, then start it when setup is done.
     * The old screen showed a bare "غير متصل" here, which looked like a PS5 problem when the service had simply never started.
     */
    private fun showIdleOrStart() {
        if (CompanionService.running) {
            status.text = AppState.status.value
            stats.text = statsLine()
            return
        }
        val store = Store(this)
        val registered = store.registration() != null
        val hasProfile = store.profiles().isNotEmpty()
        val last = store.lastRun()
        // A message set while the player was away (e.g. «تم تعيين الزر» from the key service) stays on screen.
        val changedWhileAway = statusAtPause != null && AppState.status.value != statusAtPause
        status.text = if (changedWhileAway) AppState.status.value else IdleStatus.headline(registered, hasProfile)
        stats.text = IdleStatus.lastRun(last, System.currentTimeMillis()) ?: ""
        // Start on its own once set up, unless the last run ended in a crash (then wait for «تشغيل» so the reason stays readable).
        if (registered && hasProfile && store.autoStart && !CompanionService.userStopped(this) && last?.crash.isNullOrBlank()) {
            runCatching { CompanionService.start(this) }
            if (!changedWhileAway) status.text = "تشغيل الخدمة..."
            lifecycleScope.launch {
                kotlinx.coroutines.delay(400)
                if (CompanionService.running && !changedWhileAway) { status.text = AppState.status.value }
            }
        }
    }

    /** Picture stats plus the self-check line (why no Arabic shows, and the fix). */
    private fun statsLine(): String {
        val base = "إطارات: ${AppState.frames.value} | عمر آخر إطار: ${AppState.lastFrameAgeMs.value} ms | ${AppState.detail.value}" +
            AppState.selfCheck.takeIf { it.isNotBlank() }?.let { "\n$it" }.orEmpty()
        val d = AppState.diagnosis.value
        return if (d.isBlank()) base else "$base\nالفحص: $d"
    }

}
