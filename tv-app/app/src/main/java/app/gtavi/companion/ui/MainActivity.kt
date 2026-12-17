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
        app.gtavi.companion.completion.CompletionWatcher.ensureStarted(applicationContext)
        root.addView(Ui.button(this, "تقدّمي: 100% والبلاتينيوم") { startActivity(Intent(this, ProgressActivity::class.java)) })
        status = Ui.text(this, "", 20f, true); root.addView(status)
        stats = Ui.text(this, "", 15f); root.addView(stats)
        tracker = Ui.text(this, "", 15f); root.addView(tracker)

        val bar = Ui.row(this)
        bar.addView(Ui.button(this, "ربط حساب PSN") { startActivity(Intent(this, PsnLoginActivity::class.java).putExtra("label", "الحساب ${store.profiles().size + 1}")) })
        bar.addView(Ui.button(this, "تسجيل الـ PS5") { startActivity(Intent(this, RegistActivity::class.java)) })
        bar.addView(Ui.button(this, "تشغيل") { CompanionService.start(this) })
        bar.addView(Ui.button(this, "إيقاف") { CompanionService.stop(this); AppState.status.value = "متوقف" })
        bar.addView(Ui.button(this, "صلاحية العرض فوق التطبيقات") {
            if (!android.provider.Settings.canDrawOverlays(this)) runCatching {
                startActivity(Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION, android.net.Uri.parse("package:$packageName")))
            }.onFailure { status.text = "افتح الإعدادات يدويًا، أو نفّذ: adb shell appops set $packageName SYSTEM_ALERT_WINDOW allow" }
            else status.text = "صلاحية العرض ممنوحة"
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
        bar.addView(Ui.button(this, "الإعدادات") { startActivity(Intent(this, SettingsActivity::class.java)) })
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
        setContentView(android.widget.ScrollView(this).apply { addView(root) })

        lifecycleScope.launch { AppState.status.collect { status.text = it } }
        lifecycleScope.launch { AppState.trackerInfo.collect { tracker.text = it } }
        lifecycleScope.launch {
            AppState.frames.collect { stats.text = "إطارات: $it | عمر آخر إطار: ${AppState.lastFrameAgeMs.value} ms | ${AppState.detail.value}" }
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
}
