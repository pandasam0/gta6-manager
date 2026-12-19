package app.gtavi.companion.overlay

/**
 * A short line over the game (top of the screen) that says whether the app is reading the picture.
 * While playing on the TV's HDMI input the player can't see the app's own screen, so without this
 * a session that never connected just looks like "no translation".
 */
object StatusChip {
    /** First notice after this long without a connected session, so a normal start (a few seconds) shows nothing. */
    const val FIRST_AFTER_MS = 15_000L
    /** Then repeated this often while it stays disconnected. */
    const val REPEAT_MS = 60_000L

    /** Notices only while the player is likely on the PS5 input: this long after «افتح اللعبة». Never over live TV or other apps otherwise. */
    const val PLAY_WINDOW_MS = 4 * 3_600_000L

    fun shouldWarn(nowMs: Long, playRequestedAtMs: Long): Boolean =
        playRequestedAtMs > 0 && nowMs - playRequestedAtMs in 0 until PLAY_WINDOW_MS

    fun connected(): String = "رفيق ليونيدا متصل: الترجمة شغالة"

    fun notConnected(status: String): String {
        val s = status.trim().ifEmpty { "ما بدأ الاتصال" }
        return "رفيق ليونيدا ما يشوف صورة اللعبة: $s"
    }
}
