package app.gtavi.companion.service

/**
 * Remote Play picture sizes (Store.resolutionPreset): 2 = 540p, 3 = 720p, 4 = 1080p.
 * Bigger is easier to read: game subtitle letters are about 13 px tall at 540p, 18 at 720p, 27 at 1080p,
 * and the text recognizer wants about 16 px or more. Rates are chiaki-ng's defaults for each size.
 * No Android types: unit-tested.
 */
object Resolution {
    data class Size(val width: Int, val height: Int, val kbps: Int)

    const val P540 = 2; const val P720 = 3; const val P1080 = 4

    fun of(preset: Int): Size = when {
        preset >= P1080 -> Size(1920, 1080, 15000)
        preset == P720 -> Size(1280, 720, 10000)
        else -> Size(960, 540, 6000)
    }

    fun label(preset: Int) = when { preset >= P1080 -> "1080p"; preset == P720 -> "720p"; else -> "540p" }

    /** After two failed sessions in a row at 1080p, try 720p (null: keep this size). Never drops to 540p on its own:
     *  text is too small there, and a failure at 720p is a network or console problem, not the size. */
    fun fallback(preset: Int, fails: Int): Int? = if (fails >= 2 && preset >= P1080) P720 else null

    /** Settings button: 1080p -> 720p -> 540p -> 1080p. */
    fun next(preset: Int): Int = when { preset >= P1080 -> P720; preset == P720 -> P540; else -> P1080 }
}
