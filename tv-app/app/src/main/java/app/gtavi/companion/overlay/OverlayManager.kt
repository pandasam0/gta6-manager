package app.gtavi.companion.overlay

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.TextView
import app.gtavi.companion.data.Store

/**
 * Arabic RTL overlay above the HDMI input (SYSTEM_ALERT_WINDOW). Two slots:
 *  - subtitle (bottom): stays until the line changes or disappears
 *  - banner (top centre): mission result / alerts, auto-hides
 * Size, position and opacity come from Settings.
 */
class OverlayManager(private val ctx: Context) {
    private val wm = ctx.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val ui = Handler(Looper.getMainLooper())
    private var sub: TextView? = null
    private var banner: TextView? = null
    private val hideBanner = Runnable { banner?.visibility = View.GONE }

    companion object { fun canDraw(ctx: Context) = Settings.canDrawOverlays(ctx) }

    private fun make(store: Store, bottom: Boolean): TextView {
        val tv = TextView(ctx)
        tv.layoutDirection = View.LAYOUT_DIRECTION_RTL
        tv.textDirection = View.TEXT_DIRECTION_RTL
        tv.gravity = Gravity.CENTER
        tv.setTextColor(Color.WHITE)
        tv.setPadding(28, 14, 28, 14)
        tv.visibility = View.GONE
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        )
        lp.gravity = (if (bottom) Gravity.BOTTOM else Gravity.TOP) or Gravity.CENTER_HORIZONTAL
        lp.y = if (bottom) store.overlayBottomPx else 60
        wm.addView(tv, lp)
        return tv
    }

    private fun style(tv: TextView, store: Store) {
        tv.textSize = store.overlayTextSp
        val bg = GradientDrawable().apply { setColor(Color.argb((store.overlayOpacity * 255).toInt(), 0, 0, 0)); cornerRadius = 18f }
        tv.background = bg
        tv.maxWidth = (ctx.resources.displayMetrics.widthPixels * store.overlayWidthFrac).toInt()
    }

    fun showSubtitle(text: String) = ui.post {
        if (!canDraw(ctx)) return@post
        val store = Store(ctx)
        val tv = sub ?: make(store, true).also { sub = it }
        style(tv, store); tv.text = text; tv.visibility = View.VISIBLE
    }

    fun clearSubtitle() = ui.post { sub?.visibility = View.GONE }

    fun showBanner(text: String, holdMs: Long = 6000) = ui.post {
        if (!canDraw(ctx)) return@post
        val store = Store(ctx)
        val tv = banner ?: make(store, false).also { banner = it }
        style(tv, store); tv.text = text; tv.visibility = View.VISIBLE
        ui.removeCallbacks(hideBanner); ui.postDelayed(hideBanner, holdMs)
    }

    fun removeAll() = ui.post {
        sub?.let { runCatching { wm.removeView(it) } }; banner?.let { runCatching { wm.removeView(it) } }
        sub = null; banner = null
    }
}
