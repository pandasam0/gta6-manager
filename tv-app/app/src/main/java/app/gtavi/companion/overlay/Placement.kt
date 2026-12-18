package app.gtavi.companion.overlay

/**
 * Where to put the Arabic line in "over the English line" mode.
 * Input: the English text's box as fractions of the region crop, the region as fractions of the frame,
 * and the screen size. The PS5 picture fills the TV screen, so frame fractions are screen fractions.
 */
object Placement {
    data class Box(val x: Int, val y: Int, val w: Int, val h: Int)

    fun overLine(
        boxL: Float, boxT: Float, boxR: Float, boxB: Float,
        rgL: Float, rgT: Float, rgR: Float, rgB: Float,
        screenW: Int, screenH: Int, padPx: Int = 12, minWidthFrac: Float = 0.35f
    ): Box? {
        if (boxR <= boxL || boxB <= boxT || screenW <= 0 || screenH <= 0) return null
        val l = rgL + boxL.coerceIn(0f, 1f) * (rgR - rgL)
        val r = rgL + boxR.coerceIn(0f, 1f) * (rgR - rgL)
        val t = rgT + boxT.coerceIn(0f, 1f) * (rgB - rgT)
        val b = rgT + boxB.coerceIn(0f, 1f) * (rgB - rgT)
        var w = ((r - l) * screenW).toInt() + 2 * padPx
        val minW = (minWidthFrac * screenW).toInt()
        var cx = ((l + r) / 2f * screenW).toInt()
        if (w < minW) w = minW
        if (w > screenW) w = screenW
        cx = cx.coerceIn(w / 2, screenW - w / 2)
        val h = ((b - t) * screenH).toInt() + 2 * padPx
        val y = ((t * screenH).toInt() - padPx).coerceIn(0, (screenH - h).coerceAtLeast(0))
        return Box(cx - w / 2, y, w, h)
    }
}
