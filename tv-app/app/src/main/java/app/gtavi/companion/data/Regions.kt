package app.gtavi.companion.data

import android.content.SharedPreferences

/** Region as fractions of the frame (0..1). Editable in Settings. */
data class Region(val id: String, val label: String, var l: Float, var t: Float, var r: Float, var b: Float, val fast: Boolean) {
    fun save(p: SharedPreferences) = p.edit().putFloat("rg_${id}_l", l).putFloat("rg_${id}_t", t).putFloat("rg_${id}_r", r).putFloat("rg_${id}_b", b).apply()
    fun load(p: SharedPreferences) {
        l = p.getFloat("rg_${id}_l", l); t = p.getFloat("rg_${id}_t", t); r = p.getFloat("rg_${id}_r", r); b = p.getFloat("rg_${id}_b", b)
    }
}

object Regions {
    const val SUBTITLE = "subtitle"
    const val MISSION = "mission"
    const val ALERTS = "alerts"
    const val MONEY = "money"

    /** Defaults for a 16:9 HUD. Calibrate in Settings using the crop previews on the test screen. */
    fun defaults(): List<Region> = listOf(
        Region(SUBTITLE, "الترجمة السفلية", 0.08f, 0.84f, 0.92f, 0.95f, fast = true),
        Region(MISSION, "نتيجة المهمة (وسط)", 0.25f, 0.30f, 0.75f, 0.60f, fast = false),
        Region(ALERTS, "التنبيهات (أعلى اليسار)", 0.02f, 0.03f, 0.40f, 0.25f, fast = false),
        Region(MONEY, "الفلوس (أعلى اليمين)", 0.78f, 0.03f, 0.98f, 0.12f, fast = false)
    )

    fun load(p: SharedPreferences): List<Region> = defaults().onEach { it.load(p) }
}
