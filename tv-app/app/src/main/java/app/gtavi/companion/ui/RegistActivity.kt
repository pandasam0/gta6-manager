package app.gtavi.companion.ui

import android.os.Bundle
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import app.gtavi.companion.data.Registration
import app.gtavi.companion.data.Store
import app.gtavi.companion.remoteplay.Discovery
import app.gtavi.companion.remoteplay.Native
import app.gtavi.companion.remoteplay.RegistCallback
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** One-time registration with the PS5 (Settings > System > Remote Play > Link Device shows the 8-digit code). */
class RegistActivity : AppCompatActivity() {
    private var regPtr = 0L
    private lateinit var info: TextView
    private var profileIdx = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val store = Store(this)
        val root = Ui.column(this)
        root.addView(Ui.text(this, "تسجيل الـ PS5", 26f, true))
        root.addView(Ui.text(this, "على الـ PS5: الإعدادات > النظام > Remote Play > ربط جهاز. يظهر كود من 8 أرقام.", 16f))
        val ip = Ui.edit(this, "عنوان IP للـ PS5", store.registration()?.host ?: "")
        val pin = Ui.edit(this, "كود الربط (8 أرقام)", "", number = true)
        info = Ui.text(this, "", 16f)
        val profiles = store.profiles()
        val profBtn = Ui.button(this, "الحساب: " + (profiles.firstOrNull()?.label ?: "لا يوجد حساب، اربط PSN أولًا")) {}
        profBtn.setOnClickListener {
            if (profiles.isNotEmpty()) { profileIdx = (profileIdx + 1) % profiles.size; profBtn.text = "الحساب: " + profiles[profileIdx].label }
        }
        root.addView(ip); root.addView(pin); root.addView(profBtn)
        root.addView(Ui.button(this, "بحث تلقائي عن الـ PS5") {
            info.text = "جاري البحث..."
            lifecycleScope.launch {
                val found = withContext(Dispatchers.IO) { Discovery.scan(2000) }
                info.text = if (found.isEmpty()) "لم يُعثر على جهاز" else found.joinToString("\n") { "${it.host}  ${it.name}  ${if (it.ready) "شغّال" else if (it.standby) "سكون" else ""}" }
                found.firstOrNull()?.let { ip.setText(it.host) }
            }
        })
        root.addView(Ui.button(this, "تسجيل") {
            val p = profiles.getOrNull(profileIdx)
            val code = pin.text.toString().toIntOrNull()
            if (p == null || code == null || ip.text.isBlank()) { info.text = "أكمل الحقول واربط حساب PSN"; return@button }
            val host = ip.text.toString().trim()
            info.text = "جاري التسجيل..."
            regPtr = Native.registStart(host, true, p.accountId(), code, object : RegistCallback {
                override fun onResult(ok: Boolean, message: String?, registKey: ByteArray?, morning: ByteArray?, nickname: String?) {
                    runOnUiThread {
                        if (ok && registKey != null && morning != null) {
                            store.saveRegistration(Registration(host, true, registKey, morning, p.label, nickname ?: ""))
                            info.text = "تم التسجيل مع ${nickname ?: host}"
                        } else info.text = "فشل التسجيل: $message. تأكد من الكود وأن الشاشة مفتوحة على ربط الجهاز."
                    }
                }
            })
            if (regPtr == 0L) info.text = "تعذر بدء التسجيل"
        })
        root.addView(info)
        setContentView(android.widget.ScrollView(this).apply { addView(root) })
    }

    override fun onDestroy() { if (regPtr != 0L) Native.registStop(regPtr); super.onDestroy() }
}
