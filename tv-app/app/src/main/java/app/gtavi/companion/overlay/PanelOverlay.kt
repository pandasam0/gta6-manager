package app.gtavi.companion.overlay

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.TextView
import app.gtavi.companion.tracker.Category
import app.gtavi.companion.tracker.Plan

/** Small "remaining for you" panel (top-right), toggled from the remote. */
class PanelOverlay(private val ctx: Context) {
    private val wm = ctx.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val ui = Handler(Looper.getMainLooper())
    private var tv: TextView? = null
    private var shown = false
    private val autoHide = Runnable { hide() }

    var plan: Plan? = null

    fun render(cats: List<Category>): String {
        val rows = cats.filter { it.remaining > 0 }.sortedBy { it.remaining }.take(8)
        return if (cats.isEmpty()) "الباقي لك: لا توجد بيانات (اربط المتتبع)" else
            "الباقي لك\n" + rows.joinToString("\n") { "${it.nameAr ?: it.nameEn}: ${it.current}/${it.required}  (باقي ${it.remaining})" } + planText()
    }

    private fun planText(): String {
        val p = plan ?: return ""
        val nx = p.next.take(4).joinToString("\n") { (if (it.missable) "⚠ " else "• ") + (if (it.kind == "trophy") "كأس: " else "سر: ") + it.name }
        return "\n\nالبلاتينيوم: ${p.trophiesDone}/${p.trophiesTotal} | الأسرار: ${p.secretsDone}/${p.secretsTotal}" + (if (nx.isNotEmpty()) "\nالتالي:\n$nx" else "")
    }

    fun toggle(cats: List<Category>) = ui.post { if (shown) hide() else show(cats, 12000) }

    fun show(cats: List<Category>, holdMs: Long) = ui.post {
        if (!OverlayManager.canDraw(ctx)) return@post
        val v = tv ?: TextView(ctx).also {
            it.layoutDirection = View.LAYOUT_DIRECTION_RTL; it.textDirection = View.TEXT_DIRECTION_RTL
            it.setTextColor(Color.WHITE); it.textSize = 20f; it.setPadding(28, 18, 28, 18)
            it.background = GradientDrawable().apply { setColor(Color.argb(200, 0, 0, 0)); cornerRadius = 18f }
            val lp = WindowManager.LayoutParams(WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN, PixelFormat.TRANSLUCENT)
            lp.gravity = Gravity.TOP or Gravity.END; lp.x = 40; lp.y = 80
            wm.addView(it, lp); tv = it
        }
        v.text = render(cats); v.visibility = View.VISIBLE; shown = true
        ui.removeCallbacks(autoHide); ui.postDelayed(autoHide, holdMs)
    }

    fun hide() = ui.post { tv?.visibility = View.GONE; shown = false }
    fun remove() = ui.post { tv?.let { runCatching { wm.removeView(it) } }; tv = null; shown = false }
}
