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

    /** After two sessions in a row that connected but never sent a picture, one size down: 1080p -> 720p -> 540p.
     *  A small picture is better than none (yesterday's TV played at 540p and read lines; 1080p sent nothing). */
    fun fallback(preset: Int, fails: Int): Int? = when {
        fails < 2 -> null
        preset >= P1080 -> P720
        preset == P720 -> P540
        else -> null
    }

    /** Settings button: 1080p -> 720p -> 540p -> 1080p. */
    fun next(preset: Int): Int = when { preset >= P1080 -> P720; preset == P720 -> P540; else -> P1080 }

    /**
     * Which size to ask for, given the player's choice and how earlier sessions went. Only a session that connected
     * but never produced a picture counts against a size; picking another size in Settings starts over.
     */
    class Picker(
        /** A size that an earlier run stepped down to (kept across app restarts), for the choice it was made under. */
        private var cap: Int = Int.MAX_VALUE,
        private var choiceSeen: Int = Int.MIN_VALUE,
    ) {
        private var fails = 0

        fun next(choice: Int): Int {
            if (choice != choiceSeen) { choiceSeen = choice; cap = Int.MAX_VALUE; fails = 0 }
            return minOf(choice, cap)
        }

        /**
         * @param connected false for a session the PS5 turned away (busy, refused): it says nothing about the size, so it
         *   neither counts nor clears earlier failures. (Before, a «Remote Play in use» refusal between two 1080p sessions
         *   with no picture reset the count, and the TV never stepped down.)
         * @return the smaller size now in use, when this result made it step down (for a message), else null.
         */
        fun report(preset: Int, connected: Boolean, noPicture: Boolean): Int? {
            if (!connected) return null
            fails = if (noPicture) fails + 1 else 0
            val lower = fallback(preset, fails) ?: return null
            cap = lower; fails = 0
            return lower
        }

        /** The size this picker is capped at, to keep across restarts (null: no cap). */
        fun capped(): Int? = cap.takeIf { it != Int.MAX_VALUE }
    }
}
