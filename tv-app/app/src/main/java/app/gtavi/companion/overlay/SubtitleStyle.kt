package app.gtavi.companion.overlay

/**
 * How the Arabic line looks, picked from ready-made choices (no numbers to type). Each choice is an index into its list,
 * so a stored value outside the list falls back to the default. Pure data, unit tested.
 */
data class SubtitleStyle(val size: Int = 1, val color: Int = 0, val background: Int = 2, val font: Int = 1, val width: Int = 1, val height: Int = 1) {
    class Choice<T>(val label: String, val value: T)

    val sizeSp get() = SIZES.getOrElse(size) { SIZES[1] }.value
    val textColor get() = COLORS.getOrElse(color) { COLORS[0] }.value
    val bgAlpha get() = BACKGROUNDS.getOrElse(background) { BACKGROUNDS[2] }.value
    val fontStyle get() = FONTS.getOrElse(font) { FONTS[1] }.value
    val widthFrac get() = WIDTHS.getOrElse(width) { WIDTHS[1] }.value
    val bottomPx get() = HEIGHTS.getOrElse(height) { HEIGHTS[1] }.value
    /** No box behind the text: draw a dark outline so it stays readable on bright scenes. */
    val needsOutline get() = bgAlpha < 0.3f

    fun next(field: String): SubtitleStyle = when (field) {
        "size" -> copy(size = (size + 1) % SIZES.size)
        "color" -> copy(color = (color + 1) % COLORS.size)
        "background" -> copy(background = (background + 1) % BACKGROUNDS.size)
        "font" -> copy(font = (font + 1) % FONTS.size)
        "width" -> copy(width = (width + 1) % WIDTHS.size)
        "height" -> copy(height = (height + 1) % HEIGHTS.size)
        else -> this
    }

    fun label(field: String): String = when (field) {
        "size" -> "حجم الخط: " + SIZES.getOrElse(size) { SIZES[1] }.label
        "color" -> "لون الخط: " + COLORS.getOrElse(color) { COLORS[0] }.label
        "background" -> "الخلفية: " + BACKGROUNDS.getOrElse(background) { BACKGROUNDS[2] }.label
        "font" -> "نوع الخط: " + FONTS.getOrElse(font) { FONTS[1] }.label
        "width" -> "عرض السطر: " + WIDTHS.getOrElse(width) { WIDTHS[1] }.label
        "height" -> "مكان السطر: " + HEIGHTS.getOrElse(height) { HEIGHTS[1] }.label
        else -> field
    }

    companion object {
        val FIELDS = listOf("size", "color", "background", "font", "width", "height")
        val SIZES = listOf(Choice("صغير", 22f), Choice("متوسط", 26f), Choice("كبير", 32f), Choice("كبير جدًا", 40f))
        val COLORS = listOf(Choice("أبيض", 0xFFFFFFFF.toInt()), Choice("أصفر", 0xFFFFE066.toInt()), Choice("سماوي", 0xFF7FDBFF.toInt()), Choice("أخضر فاتح", 0xFFA8F0A0.toInt()))
        val BACKGROUNDS = listOf(Choice("بدون (حواف سوداء)", 0f), Choice("خفيفة", 0.45f), Choice("متوسطة", 0.7f), Choice("معتمة", 0.92f))
        /** 0 = normal, 1 = bold, 2 = serif (Naskh-like where the TV has it). */
        val FONTS = listOf(Choice("عادي", 0), Choice("عريض", 1), Choice("نسخ", 2))
        val WIDTHS = listOf(Choice("ضيق", 0.55f), Choice("متوسط", 0.7f), Choice("عريض", 0.9f))
        val HEIGHTS = listOf(Choice("منخفض", 40), Choice("عادي", 90), Choice("أعلى", 170))
    }
}
