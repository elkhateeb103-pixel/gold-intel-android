package ai.goldintel

import android.content.Context
import android.content.res.Resources
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

/** One place for the look: colours, rounded surfaces, type scale. */
object Th {

    const val BG = 0xFF07090C.toInt()
    const val CARD = 0xFF10161D.toInt()
    const val CARD_EDGE = 0xFF1E2833.toInt()
    const val TX = 0xFFE9EEF4.toInt()
    const val MU = 0xFF8493A5.toInt()
    const val ACC = 0xFFF0B90B.toInt()
    const val UP = 0xFF16C784.toInt()
    const val DN = 0xFFEA3943.toInt()

    fun dp(c: Context, v: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), c.resources.displayMetrics).toInt()

    private fun dpSys(v: Int): Int =
        (v * Resources.getSystem().displayMetrics.density).toInt()

    fun round(fill: Int, edge: Int, radiusDp: Int, c: Context): GradientDrawable {
        val d = GradientDrawable()
        d.shape = GradientDrawable.RECTANGLE
        d.cornerRadius = dp(c, radiusDp).toFloat()
        d.setColor(fill)
        if (edge != 0) d.setStroke(dp(c, 1), edge)
        return d
    }

    /** Same surface without a Context, for views built inside an Activity. */
    fun round(fill: Int, edge: Int, radiusDp: Int): GradientDrawable {
        val d = GradientDrawable()
        d.shape = GradientDrawable.RECTANGLE
        d.cornerRadius = dpSys(radiusDp).toFloat()
        d.setColor(fill)
        if (edge != 0) d.setStroke(dpSys(1), edge)
        return d
    }

    fun text(c: Context, t: String, size: Float, color: Int, bold: Boolean = false): TextView {
        val v = TextView(c)
        v.text = t
        v.setTextSize(TypedValue.COMPLEX_UNIT_SP, size)
        v.setTextColor(color)
        v.setLineSpacing(0f, 1.15f)
        if (bold) v.setTypeface(Typeface.DEFAULT_BOLD)
        return v
    }

    fun action(c: Context, label: String, accent: Boolean = false): Button {
        val b = Button(c)
        b.text = label
        b.isAllCaps = false
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
        b.setTextColor(if (accent) 0xFF12161B.toInt() else TX)
        b.background = round(if (accent) ACC else 0xFF1A2129.toInt(), CARD_EDGE, 14, c)
        b.stateListAnimator = null
        val lp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(c, 46))
        lp.topMargin = dp(c, 8)
        b.layoutParams = lp
        return b
    }
}
