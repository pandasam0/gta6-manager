package app.gtavi.companion.ui

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView

/** Tiny programmatic UI helpers (D-pad friendly, RTL). */
object Ui {
    fun dp(c: Context, v: Int) = (v * c.resources.displayMetrics.density).toInt()

    fun column(c: Context): LinearLayout = LinearLayout(c).apply {
        orientation = LinearLayout.VERTICAL
        layoutDirection = View.LAYOUT_DIRECTION_RTL
        setPadding(dp(c, 48), dp(c, 24), dp(c, 48), dp(c, 24))
    }

    fun text(c: Context, s: String, size: Float = 18f, bold: Boolean = false, color: Int = Color.parseColor("#E6EDF3")) = TextView(c).apply {
        text = s; textSize = size; setTextColor(color)
        if (bold) setTypeface(typeface, Typeface.BOLD)
        textDirection = View.TEXT_DIRECTION_RTL
        gravity = Gravity.START
    }

    fun button(c: Context, s: String, onClick: () -> Unit) = Button(c).apply {
        text = s; textSize = 18f; isAllCaps = false
        setOnClickListener { onClick() }
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).also { it.setMargins(dp(c, 6), dp(c, 6), dp(c, 6), dp(c, 6)) }
    }

    fun row(c: Context): LinearLayout = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }

    fun edit(c: Context, hint: String, value: String = "", number: Boolean = false, decimal: Boolean = false) = EditText(c).apply {
        this.hint = hint; setText(value); textSize = 18f; setTextColor(Color.WHITE); setHintTextColor(Color.GRAY)
        inputType = when { decimal -> InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL; number -> InputType.TYPE_CLASS_NUMBER; else -> InputType.TYPE_CLASS_TEXT }
        setSingleLine()
    }
}
