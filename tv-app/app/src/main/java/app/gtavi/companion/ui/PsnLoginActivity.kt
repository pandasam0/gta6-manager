package app.gtavi.companion.ui

import android.annotation.SuppressLint
import android.os.Bundle
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import app.gtavi.companion.data.PsnProfile
import app.gtavi.companion.data.Store
import app.gtavi.companion.remoteplay.PsnAccount
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Sign in to PSN inside a WebView. Password is typed into Sony's page only; we keep just the numeric account id. */
class PsnLoginActivity : AppCompatActivity() {
    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val label = intent.getStringExtra("label") ?: "الحساب"
        CookieManager.getInstance().removeAllCookies(null) // fresh login, allows a second account
        val web = WebView(this)
        web.settings.javaScriptEnabled = true
        web.settings.domStorageEnabled = true
        web.settings.userAgentString = web.settings.userAgentString.replace("; wv", "")
        // Sony's sign-in spans several Sony domains; WebView blocks their cookies by default.
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, true)
        web.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, req: WebResourceRequest): Boolean = handle(req.url.toString())
            private fun handle(url: String): Boolean {
                val code = PsnAccount.codeFromRedirect(url) ?: return false
                lifecycleScope.launch {
                    try {
                        val id = withContext(Dispatchers.IO) { PsnAccount.accountIdFromCode(code) }
                        Store(this@PsnLoginActivity).addProfile(PsnProfile(label, id))
                        Toast.makeText(this@PsnLoginActivity, "تم ربط الحساب", Toast.LENGTH_LONG).show()
                    } catch (e: Exception) {
                        Toast.makeText(this@PsnLoginActivity, "فشل الربط: ${e.message}", Toast.LENGTH_LONG).show()
                    }
                    finish()
                }
                return true
            }
        }
        setContentView(web)
        web.loadUrl(PsnAccount.loginUrl)
    }
}
