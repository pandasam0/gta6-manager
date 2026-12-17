package app.gtavi.companion.ui

import android.os.Bundle
import android.widget.EditText
import androidx.appcompat.app.AppCompatActivity
import app.gtavi.companion.data.Regions
import app.gtavi.companion.data.Store

/** Region coordinates are fractions of the frame (0..1): left, top, right, bottom. */
class SettingsActivity : AppCompatActivity() {
    private val fields = ArrayList<Pair<String, List<EditText>>>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val store = Store(this)
        val root = Ui.column(this)
        root.addView(Ui.text(this, "الإعدادات", 26f, true))
        root.addView(Ui.text(this, "مناطق القراءة (نسبة من الشاشة، 0 إلى 1): يسار، أعلى، يمين، أسفل", 16f))
        for (rg in Regions.load(store.plain)) {
            root.addView(Ui.text(this, rg.label, 18f, true))
            val row = Ui.row(this)
            val eds = listOf(rg.l, rg.t, rg.r, rg.b).map { Ui.edit(this, "", "%.3f".format(it), decimal = true).also { e -> row.addView(e, android.widget.LinearLayout.LayoutParams(Ui.dp(this, 110), -2)) } }
            fields.add(rg.id to eds)
            root.addView(row)
        }
        root.addView(Ui.button(this, "الدقة: " + if (store.resolutionPreset >= 3) "720p" else "540p") {}.also { b ->
            b.setOnClickListener { store.resolutionPreset = if (store.resolutionPreset >= 3) 2 else 3; b.text = "الدقة: " + if (store.resolutionPreset >= 3) "720p" else "540p" }
        })
        root.addView(Ui.button(this, "التشغيل التلقائي مع التلفزيون: " + if (store.autoStart) "نعم" else "لا") {}.also { b ->
            b.setOnClickListener { store.autoStart = !store.autoStart; b.text = "التشغيل التلقائي مع التلفزيون: " + if (store.autoStart) "نعم" else "لا" }
        })
        root.addView(Ui.text(this, "ما يُترجم (الافتراضي: الترجمة السفلية فقط، والباقي يُقرأ للتتبع بدون ترجمة)", 16f, true))
        for (rg in Regions.defaults().filter { app.gtavi.companion.data.TranslationPolicy.translatable(it.id) }) {
            fun label() = "ترجمة " + rg.label + ": " + if (store.translateRegion(rg.id)) "نعم" else "لا"
            root.addView(Ui.button(this, label()) {}.also { b -> b.setOnClickListener { store.setTranslateRegion(rg.id, !store.translateRegion(rg.id)); b.text = label() } })
        }
        fun slangLabel() = "شرح العامية (يبسّط التعابير الشوارعية ويضيف ملاحظة): " + if (store.explainSlang) "نعم" else "لا"
        root.addView(Ui.button(this, slangLabel()) {}.also { b -> b.setOnClickListener { store.explainSlang = !store.explainSlang; b.text = slangLabel() } })
        root.addView(Ui.text(this, "العرض فوق اللعبة: حجم الخط، الشفافية (0-1)، العرض (0-1)، الارتفاع من الأسفل (px)", 16f))
        val orow = Ui.row(this)
        val eSp = Ui.edit(this, "", store.overlayTextSp.toString(), decimal = true)
        val eOp = Ui.edit(this, "", store.overlayOpacity.toString(), decimal = true)
        val eW = Ui.edit(this, "", store.overlayWidthFrac.toString(), decimal = true)
        val eB = Ui.edit(this, "", store.overlayBottomPx.toString(), number = true)
        for (e in listOf(eSp, eOp, eW, eB)) orow.addView(e, android.widget.LinearLayout.LayoutParams(Ui.dp(this, 110), -2))
        root.addView(orow)
        root.addView(Ui.button(this, "حفظ") {
            eSp.text.toString().toFloatOrNull()?.let { store.overlayTextSp = it.coerceIn(12f, 60f) }
            eOp.text.toString().toFloatOrNull()?.let { store.overlayOpacity = it.coerceIn(0f, 1f) }
            eW.text.toString().toFloatOrNull()?.let { store.overlayWidthFrac = it.coerceIn(0.2f, 1f) }
            eB.text.toString().toIntOrNull()?.let { store.overlayBottomPx = it.coerceIn(0, 800) }
            val defaults = Regions.defaults().associateBy { it.id }
            for ((id, eds) in fields) {
                val v = eds.map { it.text.toString().toFloatOrNull()?.coerceIn(0f, 1f) }
                val d = defaults.getValue(id)
                if (v.all { it != null } && v[2]!! > v[0]!! && v[3]!! > v[1]!!) { d.l = v[0]!!; d.t = v[1]!!; d.r = v[2]!!; d.b = v[3]!!; d.save(store.plain) }
            }
            finish()
        })
        setContentView(android.widget.ScrollView(this).apply { addView(root) })
    }
}
