package app.gtavi.companion.tracker

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class Category(val id: String, val nameEn: String, val nameAr: String?, val required: Int, val current: Int) {
    val remaining get() = (required - current).coerceAtLeast(0)
}

data class PlanItem(val kind: String, val name: String, val missable: Boolean)
data class Plan(val trophiesDone: Int, val trophiesTotal: Int, val secretsDone: Int, val secretsTotal: Int, val next: List<PlanItem>)

/**
 * Talks to the tracker's Supabase RPC functions (supabase/migrations/0006_tv_link.sql).
 * Only the project's publishable (anon) key is used; the TV authenticates with its own random link token.
 * No service key and no user session ever live on the TV.
 */
object TrackerClient {
    const val SB_URL = "https://tzhrbyfmsxwpjcueyyud.supabase.co"
    private const val SB_PUBLISHABLE = "sb_publishable_lzniEqYlS4OC57rcnQaHPw_bfkioOlD"
    const val LINK_PAGE = "https://gta6-manager.vercel.app/link"

    class Unauthorized : Exception("unauthorized")

    private fun rpc(fn: String, body: JSONObject): String {
        val c = URL("${app.gtavi.companion.debug.TestHooks.trackerBase ?: SB_URL}/rest/v1/rpc/$fn").openConnection() as HttpURLConnection
        c.requestMethod = "POST"; c.connectTimeout = 10000; c.readTimeout = 15000; c.doOutput = true
        c.setRequestProperty("apikey", SB_PUBLISHABLE)
        c.setRequestProperty("Authorization", "Bearer $SB_PUBLISHABLE")
        c.setRequestProperty("Content-Type", "application/json")
        c.outputStream.use { it.write(body.toString().toByteArray()) }
        val code = c.responseCode
        val text = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() } ?: ""
        if (code in 200..299) return text
        if (text.contains("unauthorized")) throw Unauthorized()
        throw IllegalStateException("HTTP $code")
    }

    fun linkStart(token: String): String = rpc("tv_link_start", JSONObject().put("p_token", token)).trim('"')
    fun linkStatus(token: String): String = rpc("tv_link_status", JSONObject().put("p_token", token)).trim('"')
    fun push(token: String, events: JSONArray): Int = rpc("tv_push", JSONObject().put("p_token", token).put("p_events", events)).trim().toIntOrNull() ?: 0

    fun plan(token: String): Plan {
        val o = JSONObject(rpc("tv_plan", JSONObject().put("p_token", token)))
        val nx = o.getJSONArray("next")
        return Plan(
            o.getJSONObject("trophies").getInt("done"), o.getJSONObject("trophies").getInt("total"),
            o.getJSONObject("secrets").getInt("done"), o.getJSONObject("secrets").getInt("total"),
            (0 until nx.length()).map { nx.getJSONObject(it) }.map { PlanItem(it.getString("kind"), it.optString("name_ar").takeIf { s -> s.isNotBlank() && s != "null" } ?: it.getString("name_en"), it.optBoolean("missable")) }
        )
    }

    fun overview(token: String): List<Category> {
        val arr = JSONArray(rpc("tv_overview", JSONObject().put("p_token", token)))
        return (0 until arr.length()).map {
            val o = arr.getJSONObject(it)
            Category(o.getString("id"), o.getString("name_en"), o.optString("name_ar").takeIf { s -> s.isNotBlank() && s != "null" },
                o.optDouble("required", 0.0).toInt(), o.optDouble("current", 0.0).toInt())
        }
    }
}
