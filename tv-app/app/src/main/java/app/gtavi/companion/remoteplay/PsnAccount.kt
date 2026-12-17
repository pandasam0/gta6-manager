package app.gtavi.companion.remoteplay

import android.util.Base64
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Resolves the numeric PSN account id needed by Remote Play.
 * Flow: user signs in inside a WebView (we never see the password), the redirect carries a one-time `code`,
 * we exchange it once, read `user_id`, keep ONLY the 8-byte account id and drop every token.
 * The client id/secret below are the public values of Sony's own Remote Play app (shipped in every open-source Remote Play client);
 * they identify the app, not the user, and grant nothing on their own.
 */
object PsnAccount {
    const val REDIRECT = "https://remoteplay.dl.playstation.net/remoteplay/redirect"
    private const val CLIENT_ID = "ba495a24-818c-472b-b12d-ff231c1b5745"
    private const val CLIENT_PUBLIC = "mvaiZkRsAsI1IBkY"
    private const val TOKEN_URL = "https://auth.api.sonyentertainmentnetwork.com/2.0/oauth/token"
    private const val SCOPE = "psn:clientapp referenceDataService:countryConfig.read pushNotification:webSocket.desktop.connect sessionManager:remotePlaySession.system.update"

    val loginUrl: String = "https://auth.api.sonyentertainmentnetwork.com/2.0/oauth/authorize?service_entity=urn:service-entity:psn&response_type=code" +
        "&client_id=$CLIENT_ID&redirect_uri=$REDIRECT&scope=" + URLEncoder.encode(SCOPE, "UTF-8") +
        "&request_locale=en_US&ui=pr&service_logo=ps&layout_type=popup&smcid=remoteplay&prompt=always&PlatformPrivacyWs1=minimal&"

    private val basic: String get() = "Basic " + Base64.encodeToString("$CLIENT_ID:$CLIENT_PUBLIC".toByteArray(), Base64.NO_WRAP)

    fun codeFromRedirect(url: String): String? =
        if (url.startsWith(REDIRECT)) Regex("[?&]code=([^&#]+)").find(url)?.groupValues?.get(1) else null

    /** Blocking. Returns base64 of the 8-byte little-endian account id. */
    fun accountIdFromCode(code: String): String {
        val body = "grant_type=authorization_code&code=${URLEncoder.encode(code, "UTF-8")}&scope=${URLEncoder.encode(SCOPE, "UTF-8")}&redirect_uri=${URLEncoder.encode(REDIRECT, "UTF-8")}&"
        val tokenUrl = app.gtavi.companion.debug.TestHooks.psnTokenUrl ?: TOKEN_URL
        val token = JSONObject(http(tokenUrl, "POST", body)).getString("access_token")
        val userId = JSONObject(http("$tokenUrl/$token", "GET", null)).getString("user_id").toLong()
        return Base64.encodeToString(ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).putLong(userId).array(), Base64.NO_WRAP)
    }

    private fun http(url: String, method: String, body: String?): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.requestMethod = method
        c.connectTimeout = 10000; c.readTimeout = 15000
        c.setRequestProperty("Authorization", basic)
        if (body != null) {
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            c.outputStream.use { it.write(body.toByteArray()) }
        }
        if (c.responseCode !in 200..299) throw IllegalStateException("HTTP ${c.responseCode}")
        return c.inputStream.bufferedReader().use { it.readText() }
    }
}
