package app.gtavi.companion.ui

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import app.gtavi.companion.data.Regions
import app.gtavi.companion.service.Resolution
import app.gtavi.companion.data.Store
import app.gtavi.companion.data.TranslationPolicy
import app.gtavi.companion.overlay.OverlayManager
import app.gtavi.companion.overlay.SubtitleStyle

/**
 * Settings. The subtitle look is picked from ready-made choices with a live preview (here and over the game when the
 * overlay permission is on). What gets translated is one toggle per screen area; only the bottom subtitles start on.
 * Region coordinates (fractions of the frame, 0..1) sit under "advanced".
 */
class SettingsActivity : AppCompatActivity() {
    private val fields = ArrayList<Pair<String, List<EditText>>>()
    private lateinit var store: Store
    private lateinit var sample: TextView
    private var overlay: OverlayManager? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = Store(this)
        if (OverlayManager.canDraw(this)) overlay = OverlayManager(applicationContext)
        val root = Ui.column(this)
        root.addView(Ui.text(this, "الإعدادات", 26f, true))

        // --- Look of the Arabic line ---
        root.addView(Ui.text(this, "شكل الترجمة (اضغط لتغيير الاختيار، والمعاينة تتحدث فورًا)", 18f, true))
        sample = TextView(this).apply {
            text = OverlayManager.SAMPLE; gravity = Gravity.CENTER; textDirection = TextView.TEXT_DIRECTION_RTL
            setPadding(Ui.dp(context, 16), Ui.dp(context, 8), Ui.dp(context, 16), Ui.dp(context, 8))
        }
        val stage = LinearLayout(this).apply {
            gravity = Gravity.CENTER; setPadding(Ui.dp(context, 8), Ui.dp(context, 24), Ui.dp(context, 8), Ui.dp(context, 24))
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(Color.parseColor("#6B8FB3"), Color.parseColor("#D9B77E"), Color.parseColor("#3D5A40")))
            addView(sample, LinearLayout.LayoutParams(-2, -2))
        }
        root.addView(stage, LinearLayout.LayoutParams(-1, -2))
        applySample(store.subtitleStyle)
        for (f in SubtitleStyle.FIELDS) {
            root.addView(Ui.button(this, store.subtitleStyle.label(f)) {}.also { b ->
                b.setOnClickListener {
                    val st = store.subtitleStyle.next(f); store.subtitleStyle = st
                    b.text = st.label(f); applySample(st); overlay?.preview(st, store.subtitleOverLine)
                }
            })
        }
        fun overLabel() = "مكان الترجمة: " + if (store.subtitleOverLine) "فوق السطر الإنجليزي بالضبط (يغطيه)" else "سطر مستقل أسفل الشاشة"
        root.addView(Ui.button(this, overLabel()) {}.also { b ->
            b.setOnClickListener { store.subtitleOverLine = !store.subtitleOverLine; b.text = overLabel(); overlay?.preview(store.subtitleStyle, store.subtitleOverLine) }
        })
        root.addView(Ui.button(this, "معاينة فوق اللعبة") { overlay?.preview(store.subtitleStyle, store.subtitleOverLine) })
        root.addView(Ui.button(this, "رجوع للشكل الافتراضي") {
            store.subtitleStyle = SubtitleStyle(); store.subtitleOverLine = false; recreate()
        })

        // --- What gets translated ---
        root.addView(Ui.text(this, "ما يُترجم (الافتراضي: الحوار فقط، والباقي يُقرأ للتتبع بدون ترجمة)", 18f, true))
        for (rg in Regions.defaults().filter { TranslationPolicy.translatable(it.id) }) {
            fun label() = "ترجمة " + rg.label + ": " + if (store.translateRegion(rg.id)) "نعم" else "لا"
            root.addView(Ui.button(this, label()) {}.also { b -> b.setOnClickListener { store.setTranslateRegion(rg.id, !store.translateRegion(rg.id)); b.text = label() } })
        }
        fun slangLabel() = "شرح العامية (يبسّط التعابير الشوارعية ويضيف ملاحظة): " + if (store.explainSlang) "نعم" else "لا"
        root.addView(Ui.button(this, slangLabel()) {}.also { b -> b.setOnClickListener { store.explainSlang = !store.explainSlang; b.text = slangLabel() } })

        // --- General ---
        // Also says when the app stepped down to a smaller size on its own (the choice alone would not show it).
        fun resLabel() = "دقة الصورة من الـ PS5: " + Resolution.label(store.resolutionPreset) +
            (store.resolutionCap?.takeIf { it < store.resolutionPreset }?.let { " (تعمل الآن على ${Resolution.label(it)} لأن الأكبر ما أعطى صورة)" } ?: "")
        root.addView(Ui.button(this, resLabel()) {}.also { b ->
            b.setOnClickListener { store.resolutionPreset = Resolution.next(store.resolutionPreset); b.text = resLabel() }
        })
        root.addView(Ui.button(this, "التشغيل التلقائي مع التلفزيون: " + if (store.autoStart) "نعم" else "لا") {}.also { b ->
            b.setOnClickListener { store.autoStart = !store.autoStart; b.text = "التشغيل التلقائي مع التلفزيون: " + if (store.autoStart) "نعم" else "لا" }
        })

        fun frozenLabel() = "إعادة الاتصال تلقائيًا إذا تجمّدت الصورة: " + if (store.restartFrozenStream) "نعم" else "لا"
        root.addView(Ui.button(this, frozenLabel()) {}.also { b -> b.setOnClickListener { store.restartFrozenStream = !store.restartFrozenStream; b.text = frozenLabel() } })

        // --- Advanced: region coordinates ---
        val adv = Ui.column(this).also { it.visibility = android.view.View.GONE; it.setPadding(0, 0, 0, 0) }
        root.addView(Ui.button(this, "متقدم: مناطق القراءة") { adv.visibility = if (adv.visibility == android.view.View.GONE) android.view.View.VISIBLE else android.view.View.GONE })
        adv.addView(Ui.text(this, "نسبة من الشاشة (0 إلى 1): يسار، أعلى، يمين، أسفل", 16f))
        for (rg in Regions.load(store.plain)) {
            adv.addView(Ui.text(this, rg.label, 17f, true))
            val row = Ui.row(this)
            val eds = listOf(rg.l, rg.t, rg.r, rg.b).map { Ui.edit(this, "", "%.3f".format(it), decimal = true).also { e -> row.addView(e, LinearLayout.LayoutParams(Ui.dp(this, 110), -2)) } }
            fields.add(rg.id to eds)
            adv.addView(row)
        }
        adv.addView(Ui.button(this, "حفظ المناطق") { saveRegions(); finish() })
        root.addView(adv)
        root.addView(Ui.button(this, "تم") { finish() })
        setContentView(android.widget.ScrollView(this).apply { addView(root) })
    }

    private fun applySample(st: SubtitleStyle) {
        sample.textSize = st.sizeSp
        sample.setTextColor(st.textColor)
        sample.typeface = when (st.fontStyle) { 1 -> android.graphics.Typeface.DEFAULT_BOLD; 2 -> android.graphics.Typeface.SERIF; else -> android.graphics.Typeface.DEFAULT }
        sample.setBackgroundColor(Color.argb((st.bgAlpha * 255).toInt(), 0, 0, 0))
        if (st.needsOutline) sample.setShadowLayer(6f, 0f, 0f, Color.BLACK) else sample.setShadowLayer(0f, 0f, 0f, 0)
    }

    private fun saveRegions() {
        val defaults = Regions.defaults().associateBy { it.id }
        for ((id, eds) in fields) {
            val v = eds.map { it.text.toString().toFloatOrNull()?.coerceIn(0f, 1f) }
            val d = defaults.getValue(id)
            if (v.all { it != null } && v[2]!! > v[0]!! && v[3]!! > v[1]!!) { d.l = v[0]!!; d.t = v[1]!!; d.r = v[2]!!; d.b = v[3]!!; d.save(store.plain) }
        }
    }

    override fun onDestroy() { overlay?.removeAll(); super.onDestroy() }
}
