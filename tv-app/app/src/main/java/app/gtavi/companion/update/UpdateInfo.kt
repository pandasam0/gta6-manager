package app.gtavi.companion.update

import org.json.JSONObject

/**
 * What the download link says about the newest build (version.json, written next to leonida.apk by CI).
 * Only the app's own link is accepted as the download address, so a changed file can't send the TV elsewhere.
 */
data class UpdateInfo(val versionCode: Int, val versionName: String, val url: String, val sha256: String, val size: Long) {
    fun isNewerThan(installedCode: Long) = versionCode > installedCode

    companion object {
        const val BASE = "https://leonida-apk.vercel.app"
        const val INFO_URL = "$BASE/version.json"
        const val APK_URL = "$BASE/leonida.apk"
        /** Larger than any build so far (about 70 MB) with room to grow; anything bigger is refused. */
        const val MAX_SIZE = 200L * 1024 * 1024

        fun parse(text: String): UpdateInfo? = runCatching {
            val o = JSONObject(text)
            val code = o.getInt("versionCode")
            val name = o.getString("versionName")
            val url = o.optString("url", APK_URL)
            val sha = o.getString("sha256").lowercase()
            val size = o.getLong("size")
            if (code <= 0 || url != APK_URL || !Regex("^[0-9a-f]{64}$").matches(sha) || size <= 0 || size > MAX_SIZE) return null
            if (!Regex("^[0-9A-Za-z._-]{1,20}$").matches(name)) return null
            UpdateInfo(code, name, url, sha, size)
        }.getOrNull()
    }
}
