package app.gtavi.companion.ui

import android.os.Bundle
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import app.gtavi.companion.AppState
import app.gtavi.companion.play.TvInputs
import app.gtavi.companion.setup.SetupServer
import app.gtavi.companion.translate.CorrectionUploader
import app.gtavi.companion.translate.Translator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * "Wrong translation": opened from the remote's key during play (default green) or from the main screen.
 * Pick one of the last lines, fix the Arabic, save. The fix wins from now on (also for near misreads of the same line)
 * and, if the TV is linked to the tracker, is sent to the shared list. Then it goes back to the PS5's input.
 */
class CorrectionActivity : AppCompatActivity() {
    private lateinit var body: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = Ui.column(this)
        root.addView(Ui.text(this, "ترجمة خاطئة؟ اختر السطر وصحّحه", 24f, true))
        SetupServer.url(this)?.let { root.addView(Ui.text(this, "أسهل من الجوال: افتح صفحة الإعداد ($it) واضغط «ترجمة خاطئة؟» فوق السطر.", 15f)) }
        body = Ui.column(this).also { it.setPadding(0, 0, 0, 0) }
        root.addView(body)
        setContentView(android.widget.ScrollView(this).apply { addView(root) })
        list()
    }

    private fun list() {
        body.removeAllViews()
        val lines = AppState.recentLines.value.asReversed()
        if (lines.isEmpty()) { body.addView(Ui.text(this, "ما فيه سطور مترجمة بعد في هذي الجلسة.", 18f)); return }
        var first: android.view.View? = null
        for ((en, ar) in lines) {
            val b = Ui.button(this, "$ar\n$en") { edit(en, ar) }
            body.addView(b); if (first == null) first = b
        }
        first?.requestFocus()
    }

    private fun edit(en: String, machineAr: String) {
        body.removeAllViews()
        body.addView(Ui.text(this, "الإنجليزي:", 16f, true))
        body.addView(Ui.text(this, en, 18f))
        body.addView(Ui.text(this, "الترجمة الصحيحة:", 16f, true))
        val ed: EditText = Ui.edit(this, "اكتب الترجمة الصحيحة", machineAr).apply { setSingleLine(false); maxLines = 4; textDirection = TextView.TEXT_DIRECTION_RTL }
        body.addView(ed, LinearLayout.LayoutParams(-1, -2))
        val row = Ui.row(this)
        row.addView(Ui.button(this, "حفظ والرجوع للعبة") {
            val fixed = ed.text.toString().trim()
            if (fixed.isEmpty() || fixed == machineAr) { back(); return@button }
            val app = applicationContext
            lifecycleScope.launch {
                Translator.get(app).saveCorrection(en, fixed, machineAr)
                CoroutineScope(SupervisorJob() + Dispatchers.IO).launch { CorrectionUploader.flush(app) }
                AppState.status.value = "تم حفظ التصحيح"
                back()
            }
        })
        row.addView(Ui.button(this, "رجوع") { list() })
        body.addView(row)
        ed.requestFocus()
    }

    private fun back() {
        TvInputs.pick(this)?.let { TvInputs.switchTo(this, it) }
        finish()
    }
}
