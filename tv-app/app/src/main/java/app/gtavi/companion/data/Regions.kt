package app.gtavi.companion.data

import android.content.SharedPreferences

/** Region as fractions of the frame (0..1). Editable in Settings. */
/** [alwaysRead]: read even when not translated (progress tracking needs it). Others are read only while their translation is on. */
data class Region(val id: String, val label: String, var l: Float, var t: Float, var r: Float, var b: Float, val fast: Boolean, val alwaysRead: Boolean = true) {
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
    const val PHONE = "phone"
    const val MENU = "menu"
    const val MAP = "map"

    /** Regions shown line by line in a box next to where they are on screen (not as one subtitle sentence). */
    fun multiLine(id: String) = id == PHONE || id == MENU || id == MAP

    /** Defaults for a 16:9 HUD. Calibrate in Settings using the crop previews on the test screen. */
    fun defaults(): List<Region> = listOf(
        // Tall enough for two- and three-line subtitles (they grow upward from the bottom); side text is dropped by SubtitleLines.
        Region(SUBTITLE, "الترجمة السفلية", 0.10f, 0.76f, 0.90f, 0.96f, fast = true),
        Region(MISSION, "المهام ونتائجها (وسط)", 0.25f, 0.30f, 0.75f, 0.60f, fast = false),
        Region(ALERTS, "التلميحات والتنبيهات (أعلى اليسار)", 0.02f, 0.03f, 0.40f, 0.25f, fast = false),
        Region(MONEY, "الفلوس (أعلى اليمين)", 0.78f, 0.03f, 0.98f, 0.12f, fast = false),
        Region(PHONE, "رسائل الجوال (يمين)", 0.66f, 0.28f, 0.98f, 0.92f, fast = false, alwaysRead = false),
        Region(MENU, "القوائم والإعدادات", 0.04f, 0.12f, 0.62f, 0.92f, fast = false, alwaysRead = false),
        Region(MAP, "الخريطة واسم المنطقة (أسفل اليمين)", 0.70f, 0.80f, 0.98f, 0.97f, fast = false, alwaysRead = false)
    )

    fun load(p: SharedPreferences): List<Region> = defaults().onEach { it.load(p) }
}
