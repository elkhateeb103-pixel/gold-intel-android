package ai.goldintel

import android.animation.ValueAnimator
import android.content.Context
import android.content.res.Resources
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.util.TypedValue
import android.view.Gravity
import android.content.res.ColorStateList
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

/**
 * 16.0 — the design system, in one place.
 *
 * Every surface, gap, radius, type size, colour and animation the app draws comes from here,
 * so no screen hand-styles its own card any more. The old names (BG, CARD, CARD_EDGE, TX, MU,
 * ACC, UP, DN) keep their exact values, so every card that already reads them still displays
 * the same thing it always did.
 *
 * Framework classes only: GradientDrawable, StateListDrawable, ValueAnimator. No new dependency.
 */
object Th {

    /* ------------------------------------------------------------------ colours */

    /* Legacy names: unchanged values, so nothing already on screen changes colour. */
    const val BG = 0xFF07090C.toInt()
    const val CARD = 0xFF10161D.toInt()
    const val CARD_EDGE = 0xFF1E2833.toInt()
    const val TX = 0xFFE9EEF4.toInt()
    const val MU = 0xFF8493A5.toInt()
    const val ACC = 0xFFF0B90B.toInt()
    const val UP = 0xFF16C784.toInt()
    const val DN = 0xFFEA3943.toInt()

    /* Semantic names: every new view reads these. */
    const val SURFACE = 0xFF10161D.toInt()
    const val SURFACE_ELEV = 0xFF151E28.toInt()
    const val DIVIDER = 0xFF1B2530.toInt()
    const val TEXT_PRIMARY = 0xFFE9EEF4.toInt()
    const val TEXT_SECONDARY = 0xFF8493A5.toInt()
    const val ACCENT = 0xFFF0B90B.toInt()
    const val WARN = 0xFFFFA53B.toInt()
    const val MUTED = 0xFF5E6B7A.toInt()
    const val ON_ACCENT = 0xFF12161B.toInt()

    /* ------------------------------------------------------------------ tokens */

    /** Spacing scale, in dp. Nothing in the app picks a gap outside this. */
    object Sp {
        const val XS = 4
        const val S = 8
        const val M = 12
        const val L = 16
        const val XL = 24
        const val XXL = 32
    }

    /** Radii scale, in dp. */
    object Rad {
        const val BAR = 2
        const val SMALL = 8
        const val CARD = 16
        const val PILL = 999
    }

    /** Type scale, in sp, widened to the Material 3 steps: title, headline, body, label,
     *  caption. A number is always larger than the label that names it, and prices keep their
     *  own tabular sizes below so a tick never shifts a digit. */
    object Ts {
        const val APPBAR = 17f
        const val TITLE = 22f
        const val HEADLINE = 16f
        const val BODY = 13.5f
        const val LABEL = 12f
        const val CAPTION = 11f
        const val NUM_XL = 33f
        const val NUM_L = 21f
        const val NUM_M = 16f
        const val NUM_S = 13f
    }

    /* ------------------------------------------------------------------ density */

    fun dp(c: Context, v: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), c.resources.displayMetrics).toInt()

    private fun dpSys(v: Int): Int =
        (v * Resources.getSystem().displayMetrics.density).toInt()

    /* ------------------------------------------------------------------ type */

    /** One family for the whole app: the system sans, which carries Arabic and Latin together. */
    fun sans(): Typeface = Typeface.create("sans-serif", Typeface.NORMAL)

    fun sansBold(): Typeface = Typeface.create("sans-serif", Typeface.BOLD)

    /** Tabular monospace: every digit the same width, so a price never shifts as it ticks. */
    fun mono(bold: Boolean = false): Typeface =
        if (bold) Typeface.create(Typeface.MONOSPACE, Typeface.BOLD) else Typeface.MONOSPACE

    fun text(c: Context, t: String, size: Float, color: Int, bold: Boolean = false): TextView {
        val v = TextView(c)
        v.text = t
        v.setTextSize(TypedValue.COMPLEX_UNIT_SP, size)
        v.setTextColor(color)
        v.setLineSpacing(0f, 1.2f)
        v.setTypeface(if (bold) sansBold() else sans())
        return v
    }

    /** A named field: the same family, the same line spacing, the size the scale gives it. */
    fun label(c: Context, t: String, size: Float = Ts.BODY, color: Int = TEXT_PRIMARY,
              bold: Boolean = false): TextView = text(c, t, size, color, bold)

    /** Numbers, prices and percentages: tabular monospace, Latin digits. */
    fun number(c: Context, t: String, size: Float = Ts.NUM_S, color: Int = TEXT_PRIMARY,
               bold: Boolean = false): TextView {
        val v = text(c, t, size, color, bold)
        v.setTypeface(mono(bold))
        return v
    }

    fun caption(c: Context, t: String, size: Float = Ts.CAPTION,
                color: Int = TEXT_SECONDARY): TextView = text(c, t, size, color)

    /* ------------------------------------------------------------------ bidi */

    /** Isolate a run of Latin or numbers so RTL never reverses it inside an Arabic line. */
    fun iso(t: String): String = "\u2066" + t + "\u2069"

    /** A label and its value in one line: label first, value isolated and pinned left. */
    fun kvLine(k: String, v: String): String = k + " " + iso(v)

    /* ------------------------------------------------------------------ surfaces */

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

    /** The page: one subtle vertical gradient, lightest at the top, instead of a flat colour. */
    fun pageBg(c: Context): GradientDrawable =
        GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(0xFF0C1118.toInt(), BG, 0xFF05070A.toInt()))

    /** The card surface: a 1px border of a slightly lighter surface, no shadow. */
    fun cardBg(c: Context): GradientDrawable = round(SURFACE, CARD_EDGE, Rad.CARD, c)

    /** A card that glows in its own colour: 2px border, the surface kept as the fill. */
    fun glow(c: Context, edge: Int): GradientDrawable {
        val d = GradientDrawable()
        d.shape = GradientDrawable.RECTANGLE
        d.cornerRadius = dp(c, Rad.CARD).toFloat()
        d.setColor(SURFACE_ELEV)
        d.setStroke(dp(c, 2), edge)
        return d
    }

    /** The one small dot the app uses as an indicator. */
    fun dot(c: Context, color: Int): GradientDrawable {
        val d = GradientDrawable()
        d.shape = GradientDrawable.OVAL
        d.setColor(color)
        d.setSize(dp(c, 10), dp(c, 10))
        return d
    }

    /** Pressed-state feedback: the fill shifts, the shape stays. */
    private fun press(normal: Int, pressed: Int, edge: Int, radiusDp: Int, c: Context): StateListDrawable {
        val s = StateListDrawable()
        s.addState(intArrayOf(-android.R.attr.state_enabled),
            round(0xFF161C24.toInt(), edge, radiusDp, c))
        s.addState(intArrayOf(android.R.attr.state_pressed),
            round(pressed, edge, radiusDp, c))
        s.addState(intArrayOf(), round(normal, edge, radiusDp, c))
        return s
    }

    /* ------------------------------------------------------------------ building blocks */

    /** A card: a real MaterialCardView - 16dp radius, its own elevation and a 1dp edge - around
     *  the same vertical body every card was already built on, so no call site changes. */
    fun card(c: Context): MCard {
        val card = MCard(c)
        card.setCardBackgroundColor(SURFACE)
        card.setCardElevation(dp(c, 3).toFloat())
        card.setStrokeColor(CARD_EDGE)
        card.setStrokeWidth(dp(c, 1))
        card.setRadius(dp(c, Rad.CARD).toFloat())
        card.content.setPadding(dp(c, Sp.L), dp(c, Sp.L), dp(c, Sp.L), dp(c, Sp.L))
        val lp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        lp.topMargin = dp(c, Sp.M)
        card.layoutParams = lp
        return card
    }

    /** A section header: a small accent bar and the title at the headline size. */
    fun sectionHeader(c: Context, title: String): LinearLayout {
        val row = LinearLayout(c)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        val bar = View(c)
        bar.background = round(ACCENT, 0, Rad.BAR, c)
        row.addView(bar, LinearLayout.LayoutParams(dp(c, 3), dp(c, 14)))
        val t = label(c, title, Ts.HEADLINE, TEXT_PRIMARY, true)
        t.setPadding(dp(c, Sp.S), 0, 0, 0)
        row.addView(t)
        return row
    }

    /** Key and value on one row: the label on the right, the value pinned left, never reversed. */
    fun kvRow(c: Context, k: String, v: String, vColor: Int = TEXT_PRIMARY,
              note: String = ""): LinearLayout {
        val row = LinearLayout(c)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.setPadding(0, dp(c, Sp.XS), 0, dp(c, Sp.XS))
        row.addView(label(c, k, Ts.LABEL, TEXT_SECONDARY))
        row.addView(View(c), LinearLayout.LayoutParams(0, dp(c, 1), 1f))
        val col = LinearLayout(c)
        col.orientation = LinearLayout.VERTICAL
        val vt = number(c, iso(v), Ts.NUM_S, vColor)
        vt.gravity = Gravity.END
        col.addView(vt)
        if (note.isNotEmpty()) {
            val nt = caption(c, note)
            nt.gravity = Gravity.END
            col.addView(nt)
        }
        row.addView(col)
        return row
    }

    fun divider(c: Context): View {
        val v = View(c)
        v.setBackgroundColor(DIVIDER)
        v.layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(c, 1))
        return v
    }

    /** A pill chip: the round shape the app uses for tags, states and filters. */
    fun pill(c: Context, t: String, color: Int, on: Boolean): TextView {
        val v = TextView(c)
        v.text = t
        v.setTextSize(TypedValue.COMPLEX_UNIT_SP, Ts.LABEL)
        v.setTextColor(if (on) ON_ACCENT else color)
        v.setTypeface(sans())
        v.setLineSpacing(0f, 1.15f)
        v.setPadding(dp(c, Sp.S + 2), dp(c, Sp.XS + 1), dp(c, Sp.S + 2), dp(c, Sp.XS + 1))
        v.background = round(if (on) ACCENT else SURFACE_ELEV, if (on) 0 else color, Rad.PILL, c)
        return v
    }

    /** The primary and ghost buttons: MaterialButton, same height, same radius, real states. */
    fun action(c: Context, label: String, accent: Boolean = false): MaterialButton {
        val b = MaterialButton(c)
        b.text = label
        b.isAllCaps = false
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, Ts.NUM_S)
        b.setTextColor(if (accent) ON_ACCENT else TEXT_PRIMARY)
        b.setTypeface(if (accent) sansBold() else sans())
        b.setCornerRadius(dp(c, Rad.CARD))
        b.setInsetTop(0)
        b.setInsetBottom(0)
        b.backgroundTintList = ColorStateList.valueOf(if (accent) ACCENT else SURFACE_ELEV)
        if (!accent) {
            b.setStrokeWidth(dp(c, 1))
            b.strokeColor = ColorStateList.valueOf(CARD_EDGE)
        }
        b.stateListAnimator = null
        b.isClickable = true
        val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(c, 46))
        lp.topMargin = dp(c, Sp.S)
        b.layoutParams = lp
        return b
    }

    /* ------------------------------------------------------------------ navigation */

    /** One bottom-bar tab. The active one sits on an accent pill. */
    fun navTab(c: Context, t: String, active: Boolean): TextView {
        val v = TextView(c)
        v.text = t
        v.gravity = Gravity.CENTER
        v.setPadding(0, dp(c, 10), 0, dp(c, 10))
        paintNavTab(v, active, c)
        return v
    }

    /** Repaints a tab in place, so switching never rebuilds the bar. */
    fun paintNavTab(v: TextView, active: Boolean, c: Context) {
        v.setTextSize(TypedValue.COMPLEX_UNIT_SP, if (active) Ts.BODY + 0.5f else Ts.BODY)
        v.setTextColor(if (active) ON_ACCENT else TEXT_SECONDARY)
        v.setTypeface(if (active) sansBold() else sans())
        v.background = if (active) round(ACCENT, 0, Rad.PILL, c)
        else round(0, 0, Rad.PILL, c)
    }

    /* ------------------------------------------------------------------ motion */

    /** A page swap: the new cards come in from 35% opacity, never a blank frame. */
    fun fadeIn(v: View, dur: Long = 150L) {
        v.alpha = 0.35f
        val a = ValueAnimator.ofFloat(0.35f, 1f)
        a.duration = dur
        a.interpolator = DecelerateInterpolator()
        a.addUpdateListener { an -> v.alpha = an.animatedValue as Float }
        a.start()
    }

    /** A card's first appearance: fades in and rises 8dp. Under 200ms. */
    fun reveal(v: View, dyDp: Int = 8, dur: Long = 170L, delay: Long = 0L) {
        val dy = dpSys(dyDp).toFloat()
        v.alpha = 0f
        v.translationY = dy
        val a = ValueAnimator.ofFloat(0f, 1f)
        a.duration = dur
        a.startDelay = delay
        a.interpolator = DecelerateInterpolator()
        a.addUpdateListener { an ->
            val f = an.animatedValue as Float
            v.alpha = f
            v.translationY = dy * (1f - f)
        }
        a.start()
    }

    /** Every visible card of a page, one just after the other. */
    fun revealAll(parent: LinearLayout, dyDp: Int = 8, dur: Long = 170L, step: Long = 18L) {
        var i = 0
        while (i < parent.childCount) {
            val ch = parent.getChildAt(i)
            if (ch.visibility == View.VISIBLE) reveal(ch, dyDp, dur, step * i)
            i = i + 1
        }
    }

    /** A tab's own short scale-up, 140ms, right when it becomes active. */
    fun pop(v: View, dur: Long = 140L) {
        val a = ValueAnimator.ofFloat(0.94f, 1f)
        a.duration = dur
        a.interpolator = AccelerateDecelerateInterpolator()
        a.addUpdateListener { an ->
            val f = an.animatedValue as Float
            v.scaleX = f
            v.scaleY = f
        }
        a.start()
    }
}

/**
 * The card the whole app draws with: a MaterialCardView (16dp radius, elevation, 1dp edge)
 * wrapped around the vertical body the cards were always built on, so every addView call
 * already written in the app lands in the same place it did before.
 */
class MCard(c: Context) : MaterialCardView(c) {

    /** The vertical body: exactly what Th.card(c) used to return. */
    val content: LinearLayout = LinearLayout(c)

    init {
        content.orientation = LinearLayout.VERTICAL
        content.layoutDirection = LinearLayout.LAYOUT_DIRECTION_RTL
        setContentPadding(0, 0, 0, 0)
        super.addView(content, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT))
    }

    override fun addView(child: View) {
        content.addView(child)
    }

    override fun addView(child: View, index: Int) {
        content.addView(child)
    }

    override fun addView(child: View, params: ViewGroup.LayoutParams) {
        content.addView(child, params)
    }

    override fun addView(child: View, index: Int, params: ViewGroup.LayoutParams) {
        content.addView(child, params)
    }

    /** The glowing state of the best-candidate card: 2dp edge on the raised surface. */
    fun glow(edge: Int) {
        setCardBackgroundColor(Th.SURFACE_ELEV)
        setStrokeColor(edge)
        setStrokeWidth(Th.dp(context, 2))
    }

    /** Back to the plain surface with its 1dp edge. */
    fun plain() {
        setCardBackgroundColor(Th.SURFACE)
        setStrokeColor(Th.CARD_EDGE)
        setStrokeWidth(Th.dp(context, 1))
    }
}
