package app.gtavi.companion.ui

import android.graphics.Color
import android.os.Bundle
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ProgressBar
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import app.gtavi.companion.completion.Completion
import app.gtavi.companion.completion.CompletionData
import app.gtavi.companion.completion.CompletionStore
import app.gtavi.companion.completion.CompletionWatcher
import app.gtavi.companion.data.Store
import app.gtavi.companion.tracker.TrackerClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** "Your progress": % to 100, platinum, story, next step, and the mission checklist. */
class ProgressActivity : AppCompatActivity() {
    private lateinit var body: LinearLayout
    private var trackerValues: Map<String, Double> = emptyMap()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        CompletionWatcher.ensureStarted(applicationContext)
        val root = Ui.column(this)
        root.addView(Ui.text(this, "تقدّمك: 100% والبلاتينيوم", 26f, true))
        body = Ui.column(this).apply { setPadding(0, 0, 0, 0) }
        root.addView(body)
        setContentView(android.widget.ScrollView(this).apply { addView(root) })
        lifecycleScope.launch { CompletionWatcher.changes.collect { render() } }
        lifecycleScope.launch {
            val token = Store(this@ProgressActivity).trackerToken ?: return@launch
            val cats = withContext(Dispatchers.IO) { runCatching { TrackerClient.overview(token) }.getOrNull() } ?: return@launch
            trackerValues = cats.associate { it.id to it.current.toDouble() }
            render()
        }
    }

    private fun render() {
        val d: CompletionData = CompletionWatcher.load(this) ?: run { body.removeAllViews(); body.addView(Ui.text(this, "ملف البيانات ناقص في التطبيق.")); return }
        val local = CompletionStore(this).state()
        val merged = trackerValues.toMutableMap().apply { for ((k, v) in local.categoryValues) put(k, maxOf(v, this[k] ?: 0.0)) }
        val p = Completion.progress(d, local.copy(categoryValues = merged))
        body.removeAllViews()
        for (line in Completion.summary(p)) body.addView(Ui.text(this, line, 20f, true, color = if (line.startsWith("انتبه")) Color.parseColor("#FFB347") else Color.parseColor("#7EE787")))
        fun bar(pct: Double) = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { max = 1000; progress = (pct * 10).toInt() }
        body.addView(Ui.text(this, "الإنجاز الكلي: ${p.pct100}%" + if (p.pct100FromGame) "" else " (تقدير)", 22f, true)); body.addView(bar(p.pct100))
        body.addView(Ui.text(this, "الكؤوس: ${p.trophiesEarned}/${p.trophiesTotal}" + if (p.platinum) "  🏆 البلاتينيوم عندك" else "  باقي ${p.trophiesTotal - p.trophiesEarned} للبلاتينيوم", 22f, true)); body.addView(bar(p.trophyPct))
        body.addView(Ui.text(this, "القصة: ${p.storyDone}/${p.storyTotal}", 22f, true)); body.addView(bar(p.storyPct))
        CompletionWatcher.lastEvent.value.takeIf { it.isNotBlank() }?.let { body.addView(Ui.text(this, "آخر شيء قريته: $it", 16f)) }
        body.addView(Ui.text(this, "خطوتك الجاية", 20f, true))
        for ((i, s) in p.steps.withIndex()) body.addView(Ui.text(this, "${i + 1}. ${s.textAr}", 18f, color = if (s.type == "warning") Color.parseColor("#FFB347") else Color.parseColor("#E6EDF3")))
        p.nextMission?.let { m ->
            body.addView(Ui.button(this, "خلصت ${m.nameEn}") { CompletionStore(this).toggleMission(m.id, true); render() })
            body.addView(Ui.button(this, "القصة خلصت عندي كلها") { CompletionStore(this).setStoryComplete(true); render() })
        }
        body.addView(Ui.text(this, "مهمات القصة", 20f, true))
        for (ch in 1..5) {
            val list = d.missions.filter { it.chapter == ch }
            body.addView(Ui.text(this, "الفصل $ch: ${list.count { it.id in local.missionsDone }}/${list.size}", 18f, true))
            for (m in list) body.addView(CheckBox(this).apply {
                text = "${m.nameEn}  ${m.nameAr}"; isChecked = m.id in local.missionsDone; setTextColor(Color.WHITE); textSize = 16f
                setOnCheckedChangeListener { _, c -> CompletionStore(this@ProgressActivity).toggleMission(m.id, c) }
            })
        }
    }
}
