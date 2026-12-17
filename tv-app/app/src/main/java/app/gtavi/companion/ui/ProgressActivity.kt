package app.gtavi.companion.ui

import android.graphics.Color
import android.os.Bundle
import android.os.SystemClock
import android.view.View
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import app.gtavi.companion.completion.Completion
import app.gtavi.companion.completion.CompletionData
import app.gtavi.companion.completion.CompletionStore
import app.gtavi.companion.completion.CompletionWatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** "Your progress": % to 100, platinum, story, next step, the mission checklist and trophies. */
class ProgressActivity : AppCompatActivity() {
    private lateinit var body: LinearLayout
    private lateinit var scroll: ScrollView
    private lateinit var store: CompletionStore
    private var lastPress = 0L
    private val warn = Color.parseColor("#FFB347")
    private val good = Color.parseColor("#7EE787")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        CompletionWatcher.ensureStarted(applicationContext)
        store = CompletionStore(this)
        val root = Ui.column(this)
        root.addView(Ui.text(this, "تقدّمك: 100% والبلاتينيوم", 26f, true))
        body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(body)
        scroll = ScrollView(this).apply { addView(root) }
        setContentView(scroll)
        lifecycleScope.launch { CompletionWatcher.changes.collect { render() } }
        lifecycleScope.launch { withContext(Dispatchers.IO) { CompletionWatcher.refreshTracker(applicationContext) } }
    }

    /** One press per 1.5 s, so a double OK can't tick the next mission too. */
    private fun guarded(f: () -> Unit) { val t = SystemClock.elapsedRealtime(); if (t - lastPress < 1500) return; lastPress = t; f(); render() }

    private fun render() {
        val d: CompletionData = CompletionWatcher.load(this) ?: run { body.removeAllViews(); body.addView(Ui.text(this, "ملف البيانات ناقص في التطبيق.")); return }
        // Keep the remote's place: remember which view had focus and the scroll position, rebuild, then restore.
        val focusedKey = currentFocus?.tag as? String
        val y = scroll.scrollY
        val local = store.state()
        val p = Completion.progress(d, CompletionWatcher.merged(local))
        val storyComplete = (local.storyPct ?: 0.0) >= 100
        body.removeAllViews()
        fun num(v: Double) = Completion.fmtNum(v, "")
        fun bar(pct: Double) = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { max = 1000; progress = (pct * 10).toInt() }
        fun key(v: View, k: String) = v.apply { tag = k }

        for (line in Completion.summary(p)) body.addView(Ui.text(this, line, 20f, true, color = if (line.startsWith("انتبه")) warn else good))
        body.addView(Ui.text(this, "الإنجاز الكلي: ${num(p.pct100)}%" + if (p.pct100FromGame) "" else " (تقدير، الرقم الرسمي في شاشة Progress باللعبة)", 22f, true)); body.addView(bar(p.pct100))
        body.addView(Ui.text(this, "الكؤوس: ${p.trophiesEarned}/${p.trophiesTotal}" + if (p.platinum) "  البلاتينيوم عندك 🏆" else "  باقي ${p.trophiesTotal - p.trophiesEarned} للبلاتينيوم", 22f, true)); body.addView(bar(p.trophyPct))
        body.addView(Ui.text(this, "القصة: ${p.storyDone}/${p.storyTotal}", 22f, true)); body.addView(bar(p.storyPct))
        CompletionWatcher.lastEvent.value.takeIf { it.isNotBlank() }?.let { body.addView(Ui.text(this, "آخر شيء قريته من الشاشة: $it", 16f)) }
        if (store.canUndo()) body.addView(key(Ui.button(this, "تراجع عن آخر قراءة (لو كانت غلط)") { guarded { store.undo() } }, "undo"))

        body.addView(Ui.text(this, "خطوتك الجاية", 20f, true))
        for ((i, s) in p.steps.withIndex()) body.addView(Ui.text(this, "${i + 1}. ${s.textAr}", 18f, color = if (s.type == "warning") warn else Color.parseColor("#E6EDF3")))
        p.nextMission?.let { m -> body.addView(key(Ui.button(this, "خلصت ${m.nameEn}") { guarded { store.toggleMission(m.id, true) } }, "done-next")) }
        if (storyComplete) body.addView(key(Ui.button(this, "رجّع القصة لتعليم المهمات وحدة وحدة") { guarded { store.setStoryComplete(false) } }, "story-undo"))
        else if (p.nextMission != null) body.addView(key(Ui.button(this, "القصة خلصت عندي كلها") { guarded { store.setStoryComplete(true) } }, "story-all"))

        body.addView(Ui.text(this, "مهمات القصة" + if (storyComplete) " (كلها محسوبة)" else "", 20f, true))
        for (ch in 1..5) {
            val list = d.missions.filter { it.chapter == ch }
            body.addView(Ui.text(this, "الفصل $ch: ${list.count { storyComplete || it.id in local.missionsDone }}/${list.size}", 18f, true))
            for (m in list) body.addView(key(CheckBox(this).apply {
                text = "${m.nameEn}  ${m.nameAr}"; isChecked = storyComplete || m.id in local.missionsDone; isEnabled = !storyComplete
                setTextColor(Color.WHITE); textSize = 16f
                setOnCheckedChangeListener { _, c -> store.toggleMission(m.id, c); body.post { render() } }
            }, "m:" + m.id))
        }
        body.addView(Ui.text(this, "الكؤوس (علّم اللي طلعت لك لو التلفزيون ما شافها)", 20f, true))
        for (t in d.trophies) {
            val st = p.trophyStatus[t.id]
            body.addView(key(CheckBox(this).apply {
                text = "${t.nameEn}  ${t.nameAr}" + if (st == "derived") "  (محسوبة)" else ""
                isChecked = st != null; isEnabled = st != "derived"
                setTextColor(Color.WHITE); textSize = 16f
                setOnCheckedChangeListener { _, c -> store.toggleTrophy(t.id, c); body.post { render() } }
            }, "t:" + t.id))
            body.addView(Ui.text(this, t.howAr, 14f))
        }
        scroll.post {
            scroll.scrollTo(0, y)
            focusedKey?.let { k -> body.findViewWithTag<View>(k)?.requestFocus() }
        }
    }
}
