package app.gtavi.companion.ui

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Bundle
import android.widget.ImageView
import android.widget.LinearLayout
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import app.gtavi.companion.data.Store
import app.gtavi.companion.overlay.OverlayManager
import app.gtavi.companion.setup.SetupServer
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** TV side of the phone setup: one QR. Everything else happens on the phone; this screen just shows the checklist. */
class SetupActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        SetupServer.ensureStarted(this)
        val store = Store(this)
        val root = Ui.column(this)
        root.addView(Ui.text(this, "الإعداد من الجوال", 28f, true))
        root.addView(Ui.text(this, "امسح الكود بكاميرا الجوال (الجوال على نفس الواي فاي)، وكمّل كل شيء من هناك.", 18f))
        val row = Ui.row(this)
        val img = ImageView(this)
        row.addView(img, LinearLayout.LayoutParams(Ui.dp(this, 280), Ui.dp(this, 280)))
        val side = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(Ui.dp(this@SetupActivity, 24), 0, 0, 0) }
        val urlText = Ui.text(this, "", 16f)
        val checks = Ui.text(this, "", 22f, true)
        side.addView(checks); side.addView(urlText)
        row.addView(side)
        root.addView(row)
        val overlayBtn = Ui.button(this, "صلاحية العرض فوق التطبيقات") { Perms.openOverlaySettings(this) }
        val playBtn = Ui.button(this, "افتح اللعبة") { startActivity(Intent(this, PlayActivity::class.java)) }
        val bar = Ui.row(this)
        bar.addView(playBtn); bar.addView(overlayBtn)
        bar.addView(Ui.button(this, "رجوع") { finish() })
        root.addView(bar)
        setContentView(android.widget.ScrollView(this).apply { addView(root) })
        playBtn.requestFocus()

        lifecycleScope.launch {
            var shownUrl: String? = null
            while (true) {
                if (lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) SetupServer.openWriteWindow()
                val url = SetupServer.url(this@SetupActivity)
                if (url != shownUrl) {
                    shownUrl = url
                    if (url != null) { img.setImageBitmap(qr(url)); urlText.text = "أو اكتب في متصفح الجوال:\n$url" }
                    else { img.setImageBitmap(null); urlText.text = "التلفزيون مو متصل بالشبكة" }
                }
                val reg = store.registration()
                val ov = OverlayManager.canDraw(this@SetupActivity)
                fun mark(ok: Boolean, s: String) = (if (ok) "✓ " else "○ ") + s
                checks.text = listOf(
                    mark(store.profiles().isNotEmpty(), "حساب PSN"),
                    mark(reg != null, "الـ PS5" + (reg?.let { " (${it.nickname.ifBlank { it.host }})" } ?: "")),
                    mark(store.trackerToken != null, "المتتبع"),
                    mark(ov, "صلاحية الترجمة فوق الشاشة")
                ).joinToString("\n")
                overlayBtn.visibility = if (ov) android.view.View.GONE else android.view.View.VISIBLE
                delay(2000)
            }
        }
    }

    private fun qr(text: String): Bitmap {
        val size = 280
        val m = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size)
        val px = IntArray(size * size) { i -> if (m[i % size, i / size]) Color.BLACK else Color.WHITE }
        return Bitmap.createBitmap(px, size, size, Bitmap.Config.ARGB_8888)
    }
}
