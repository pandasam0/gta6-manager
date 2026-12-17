package app.gtavi.companion.data

/** Which screen regions get translated. Default: only the bottom subtitles; menus, phone, missions, hints and map are opt-in toggles. */
class TranslationPolicy(private val enabled: (String) -> Boolean, private val paused: () -> Boolean) {
    fun shouldTranslate(regionId: String): Boolean = !paused() && enabled(regionId)

    companion object {
        /** Money is never translated; subtitle is the only default-on region. */
        fun defaultOn(regionId: String) = regionId == Regions.SUBTITLE
        fun translatable(regionId: String) = regionId != Regions.MONEY
    }
}
