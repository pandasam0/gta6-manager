package app.gtavi.companion.ui

import android.graphics.Bitmap
import android.graphics.Color
import android.os.Bundle
import android.widget.ImageView
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import app.gtavi.companion.data.Store
import app.gtavi.companion.tracker.TrackerClient
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.security.SecureRandom

/** Shows a pairing code + QR. On the phone, open the tracker's link page (signed in) and enter the code once. */
class LinkActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val store = Store(this)
        val root = Ui.column(this)
        root.addView(Ui.text(this, "ربط المتتبع", 26f, true))
        val info = Ui.text(this, "جاري توليد الكود...", 22f, true)
        val hint = Ui.text(this, "", 16f)
        val img = ImageView(this)
        root.addView(info); root.addView(img, android.widget.LinearLayout.LayoutParams(Ui.dp(this, 260), Ui.dp(this, 260))); root.addView(hint)
        setContentView(android.widget.ScrollView(this).apply { addView(root) })

        lifecycleScope.launch {
            val token = store.pendingToken ?: ByteArray(32).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }
            store.pendingToken = token
            try {
                val code = withContext(Dispatchers.IO) { TrackerClient.linkStart(token) }
                info.text = "الكود: $code"
                val url = TrackerClient.LINK_PAGE + "?code=" + code
                hint.text = "من جوالك (وأنت مسجّل دخول في المتتبع) افتح:\n${TrackerClient.LINK_PAGE}\nوأدخل الكود، أو امسح الـ QR. الكود صالح 15 دقيقة."
                img.setImageBitmap(qr(url))
                while (true) {
                    delay(3000)
                    val st = withContext(Dispatchers.IO) { runCatching { TrackerClient.linkStatus(token) }.getOrDefault("error") }
                    if (st == "approved") { store.trackerToken = token; store.pendingToken = null; info.text = "تم الربط بنجاح"; hint.text = ""; delay(1500); finish(); break }
                    if (st == "expired" || st == "none") { info.text = "انتهت صلاحية الكود. ارجع وافتح الشاشة من جديد."; store.pendingToken = null; break }
                }
            } catch (e: Exception) {
                info.text = "تعذّر الاتصال بالمتتبع: ${e.message}"
                hint.text = "تأكد من تشغيل ملف supabase/migrations/0006_tv_link.sql في Supabase SQL Editor."
            }
        }
    }

    private fun qr(text: String): Bitmap {
        val m = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 260, 260)
        val bmp = Bitmap.createBitmap(260, 260, Bitmap.Config.ARGB_8888)
        for (x in 0 until 260) for (y in 0 until 260) bmp.setPixel(x, y, if (m[x, y]) Color.BLACK else Color.WHITE)
        return bmp
    }
}
