package app.gtavi.companion.overlay

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.TextView
import app.gtavi.companion.data.Region
import app.gtavi.companion.data.Store

/**
 * Arabic RTL overlay above the HDMI input (SYSTEM_ALERT_WINDOW). Slots:
 *  - subtitle: near the bottom (default), or exactly over the English line ("over the line" option)
 *  - banner (top centre): mission result / alerts, auto-hides
 *  - one box per menu / phone / map region, placed over that region, auto-hides
 * The look comes from the ready-made choices in Settings ([SubtitleStyle]).
 */
class OverlayManager(private val ctx: Context) {
    private val wm = ctx.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val ui = Handler(Looper.getMainLooper())
    private val store by lazy { Store(ctx) }
    private var sub: TextView? = null
    private var banner: TextView? = null
    private val boxes = HashMap<String, TextView>()
    private val hideBanner = Runnable { banner?.visibility = View.GONE }
    private val hidePreview = Runnable { if (previewing) { previewing = false; sub?.visibility = View.GONE } }
    private var previewing = false

    companion object {
        fun canDraw(ctx: Context) = Settings.canDrawOverlays(ctx)
        const val SAMPLE = "لوسيا: لازم نطلع قبل لا توصل الشرطة."
    }

    private fun screen(): Pair<Int, Int> = wm.currentWindowMetrics.bounds.let { it.width() to it.height() }

    private fun params(gravity: Int) = WindowManager.LayoutParams(
        WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
        PixelFormat.TRANSLUCENT
    ).also { it.gravity = gravity }

    private fun make(lp: WindowManager.LayoutParams): TextView {
        val tv = TextView(ctx)
        tv.layoutDirection = View.LAYOUT_DIRECTION_RTL
        tv.textDirection = View.TEXT_DIRECTION_RTL
        tv.gravity = Gravity.CENTER
        tv.setPadding(28, 14, 28, 14)
        tv.visibility = View.GONE
        wm.addView(tv, lp)
        return tv
    }

    /** Applies the chosen look. [minBg] raises the box opacity (over-the-line mode must hide the English under it). */
    fun style(tv: TextView, st: SubtitleStyle, minBg: Float = 0f) {
        tv.textSize = st.sizeSp
        tv.setTextColor(st.textColor)
        tv.typeface = when (st.fontStyle) { 1 -> Typeface.DEFAULT_BOLD; 2 -> Typeface.create(Typeface.SERIF, Typeface.BOLD); else -> Typeface.DEFAULT }
        val a = maxOf(st.bgAlpha, minBg)
        tv.background = GradientDrawable().apply { setColor(Color.argb((a * 255).toInt(), 0, 0, 0)); cornerRadius = 18f }
        if (st.needsOutline && a < 0.3f) tv.setShadowLayer(8f, 0f, 0f, Color.BLACK) else tv.setShadowLayer(0f, 0f, 0f, 0)
    }

    private fun subtitleView(): TextView = sub ?: make(params(Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL)).also { sub = it }

    /**
     * @param at where the English line is (over-the-line mode), or null for the usual place near the bottom.
     * @param quick a first guess that the final translation will replace in the same place (shown a little dimmer).
     */
    fun showSubtitle(text: String, at: Placement.Box? = null, quick: Boolean = false) = ui.post {
        if (!canDraw(ctx)) return@post
        previewing = false; ui.removeCallbacks(hidePreview)
        val st = store.subtitleStyle
        val tv = subtitleView()
        val lp = tv.layoutParams as WindowManager.LayoutParams
        if (at != null) {
            lp.gravity = Gravity.TOP or Gravity.LEFT; lp.x = at.x; lp.y = at.y; lp.width = at.w
            tv.minHeight = at.h; tv.maxWidth = Int.MAX_VALUE
            style(tv, st, minBg = 0.92f)
        } else {
            lp.gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL; lp.x = 0; lp.y = st.bottomPx
            lp.width = WindowManager.LayoutParams.WRAP_CONTENT; tv.minHeight = 0
            tv.maxWidth = (screen().first * st.widthFrac).toInt()
            style(tv, st)
        }
        runCatching { wm.updateViewLayout(tv, lp) }
        tv.alpha = if (quick) 0.8f else 1f
        tv.text = text; tv.visibility = View.VISIBLE
    }

    fun clearSubtitle() = ui.post { if (!previewing) sub?.visibility = View.GONE }

    /** Shows a sample line with [st] for a few seconds (Settings: see the change on the TV right away). */
    fun preview(st: SubtitleStyle, overLine: Boolean) = ui.post {
        if (!canDraw(ctx)) return@post
        val tv = subtitleView()
        val lp = tv.layoutParams as WindowManager.LayoutParams
        val (w, h) = screen()
        if (overLine) {
            val b = Placement.overLine(0.2f, 0.15f, 0.8f, 0.85f, 0.08f, 0.84f, 0.92f, 0.95f, w, h)!!
            lp.gravity = Gravity.TOP or Gravity.LEFT; lp.x = b.x; lp.y = b.y; lp.width = b.w; tv.minHeight = b.h; tv.maxWidth = Int.MAX_VALUE
            style(tv, st, minBg = 0.92f)
        } else {
            lp.gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL; lp.x = 0; lp.y = st.bottomPx
            lp.width = WindowManager.LayoutParams.WRAP_CONTENT; tv.minHeight = 0; tv.maxWidth = (w * st.widthFrac).toInt()
            style(tv, st)
        }
        runCatching { wm.updateViewLayout(tv, lp) }
        tv.alpha = 1f; tv.text = SAMPLE; tv.visibility = View.VISIBLE
        previewing = true
        ui.removeCallbacks(hidePreview); ui.postDelayed(hidePreview, 4000)
    }

    fun showBanner(text: String, holdMs: Long = 6000) = ui.post {
        if (!canDraw(ctx)) return@post
        val tv = banner ?: make(params(Gravity.TOP or Gravity.CENTER_HORIZONTAL).also { it.y = 60 }).also { banner = it }
        style(tv, store.subtitleStyle, minBg = 0.6f)
        tv.maxWidth = (screen().first * 0.7f).toInt()
        tv.text = text; tv.visibility = View.VISIBLE
        ui.removeCallbacks(hideBanner); ui.postDelayed(hideBanner, holdMs)
    }

    /** Menu / phone / map translation in a box covering that part of the screen, line for line. */
    fun showRegion(rg: Region, text: String, holdMs: Long = 10_000) = ui.post {
        if (!canDraw(ctx)) return@post
        val (w, h) = screen()
        val tv = boxes[rg.id] ?: make(params(Gravity.TOP or Gravity.LEFT)).also { boxes[rg.id] = it }
        val lp = tv.layoutParams as WindowManager.LayoutParams
        lp.x = (rg.l * w).toInt(); lp.y = (rg.t * h).toInt(); lp.width = ((rg.r - rg.l) * w).toInt().coerceAtLeast(200)
        runCatching { wm.updateViewLayout(tv, lp) }
        val st = store.subtitleStyle
        style(tv, st, minBg = 0.85f)
        tv.textSize = (st.sizeSp * 0.8f).coerceAtLeast(18f)
        tv.gravity = Gravity.START
        tv.text = text; tv.visibility = View.VISIBLE
        val hide = Runnable { tv.visibility = View.GONE }
        tv.tag?.let { ui.removeCallbacks(it as Runnable) }
        tv.tag = hide; ui.postDelayed(hide, holdMs)
    }

    fun hideRegion(id: String) = ui.post { boxes[id]?.visibility = View.GONE }

    fun removeAll() = ui.post {
        (listOfNotNull(sub, banner) + boxes.values).forEach { v -> runCatching { wm.removeView(v) } }
        sub = null; banner = null; boxes.clear()
    }
}
