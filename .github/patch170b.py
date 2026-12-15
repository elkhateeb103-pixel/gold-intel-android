# 17.1: the shell moves to Material - toolbar, bottom navigation, cards, buttons, chips.
#
# Nothing on a page is removed or reworded: the same cards, the same numbers, the same
# thresholds, the same 20s refresh and 3s ticker. Only how the shell draws them changes.
import io
import os
import re
import sys

GRADLE = "app/build.gradle.kts"
MAIN = "app/src/main/java/ai/goldintel/AppMain.kt"
THEME = "app/src/main/java/ai/goldintel/Theme.kt"
SIG = "app/src/main/java/ai/goldintel/SigPage.kt"
THEMES = "app/src/main/res/values/themes.xml"
RELEASE = "RELEASE-17.1.md"

CHART = "\u0627\u0644\u0634\u0627\u0631\u062a"   # the chart tab


def die(msg):
    sys.exit("PATCH FAILED: " + msg)


def read(p):
    return io.open(p, encoding="utf-8").read()


def write(p, t):
    io.open(p, "w", encoding="utf-8").write(t)


def rep(t, old, new, n=1):
    c = t.count(old)
    if c != n:
        die("expected %d match, found %d for: %s" % (n, c, old[:70]))
    return t.replace(old, new)


def resub(t, pattern, repl, n=1):
    out, count = re.subn(pattern, repl, t, count=n)
    if count != n:
        die("expected %d regex match, found %d for: %s" % (n, count, pattern[:70]))
    return out


# ---------------------------------------------------------------- build.gradle.kts
g = read(GRADLE)
g = rep(g, "versionCode = 48", "versionCode = 49")
g = rep(g, 'versionName = "17.0"', 'versionName = "17.1"')
write(GRADLE, g)

# ---------------------------------------------------------------- Theme.kt
t = read(THEME)
t = rep(t, "import android.view.View\n",
        "import android.content.res.ColorStateList\n" +
        "import android.view.View\n" +
        "import android.view.ViewGroup\n" +
        "import android.widget.FrameLayout\n" +
        "import com.google.android.material.button.MaterialButton\n" +
        "import com.google.android.material.card.MaterialCardView\n")

# card(): a real MaterialCardView around the same vertical body.
t = rep(t, """    /** A card: the surface, the 16dp padding and the 12dp gap all come from the tokens. */
    fun card(c: Context): LinearLayout {
        val body = LinearLayout(c)
        body.orientation = LinearLayout.VERTICAL
        body.background = cardBg(c)
        body.setPadding(dp(c, Sp.L), dp(c, Sp.L), dp(c, Sp.L), dp(c, Sp.L))
        val lp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        lp.topMargin = dp(c, Sp.M)
        body.layoutParams = lp
        return body
    }
""", """    /** A card: a real MaterialCardView - 16dp radius, its own elevation and a 1dp edge - around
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
""")

# action(): MaterialButton, same 46dp height and same two looks, real states and ripple.
t = rep(t, """    /** The primary and ghost buttons: same height, same radius, pressed state included. */
    fun action(c: Context, label: String, accent: Boolean = false): Button {
        val b = Button(c)
        b.text = label
        b.isAllCaps = false
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, Ts.NUM_S)
        b.setTextColor(if (accent) ON_ACCENT else TEXT_PRIMARY)
        b.setTypeface(if (accent) sansBold() else sans())
        b.background = press(
            if (accent) ACCENT else SURFACE_ELEV,
            if (accent) 0xFFD2A006.toInt() else 0xFF232F3B.toInt(),
            if (accent) 0 else CARD_EDGE, Rad.CARD, c)
        b.stateListAnimator = null
        b.isClickable = true
        val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(c, 46))
        lp.topMargin = dp(c, Sp.S)
        b.layoutParams = lp
        return b
    }
""", """    /** The primary and ghost buttons: MaterialButton, same height, same radius, real states. */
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
""")

# MCard itself, appended at the end of the file.
t = t + """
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
"""
write(THEME, t)

# the bar's active indicator takes this app's raised surface, never a Material default
h = read(THEMES)
h = rep(h, '        <item name="colorOutline">@color/gold_edge</item>\n',
        '        <item name="colorOutline">@color/gold_edge</item>\n'
        '        <item name="colorSecondaryContainer">@color/gold_surface_elev</item>\n'
        '        <item name="colorOnSecondaryContainer">@color/gold_accent</item>\n')
write(THEMES, h)

# ---------------------------------------------------------------- SigPage.kt
s = read(SIG)
s = rep(s, "        if (c.ok) v.background = Th.glow(host, Th.UP)",
        "        if (c.ok) v.glow(Th.UP)")
s = rep(s, "                     news: List<News.Event>, at: Long): LinearLayout {",
        "                     news: List<News.Event>, at: Long): MCard {")
write(SIG, s)

# ---------------------------------------------------------------- AppMain.kt
k = read(MAIN)
k = rep(k, "import android.app.Activity\n",
        "import android.app.Activity\n"
        "import android.content.res.ColorStateList\n"
        "import com.google.android.material.bottomnavigation.BottomNavigationView\n"
        "import com.google.android.material.chip.Chip\n"
        "import com.google.android.material.navigation.NavigationBarView\n")

k = rep(k, "    private lateinit var topCard: LinearLayout",
        "    private lateinit var topCard: MCard")
k = rep(k, "    private lateinit var autoCard: LinearLayout",
        "    private lateinit var autoCard: MCard")
k = rep(k, "    private var active = -1",
        "    private var navBar: BottomNavigationView? = null\n    private var active = -1")

k = rep(k, "    private fun head(caption: String): LinearLayout {",
        "    private fun head(caption: String): MCard {")

# the two chips the user actually taps become Material Chips
k = rep(k, """    private fun chip(text: String, color: Int): TextView = Th.pill(this, text, color, false)
""", """    private fun chip(text: String, color: Int): TextView = Th.pill(this, text, color, false)

    /** A real Material Chip for the two rows the user taps: pill shape, ripple, checked paint. */
    private fun chipView(label: String): Chip {
        val c = Chip(this)
        c.text = label
        c.isCheckable = false
        c.isClickable = true
        c.chipStrokeWidth = 0f
        c.setTextSize(TypedValue.COMPLEX_UNIT_SP, Th.Ts.LABEL)
        c.setTextColor(Th.TX)
        return c
    }

    private fun paintChip(t: TextView, on: Boolean) {
        if (t is Chip) {
            t.chipBackgroundColor = ColorStateList.valueOf(if (on) Th.ACC else 0xFF1A2129.toInt())
        } else {
            t.background = Th.round(if (on) Th.ACC else 0xFF1A2129.toInt(), Th.CARD_EDGE, 12, this)
        }
        t.setTextColor(if (on) 0xFF12161B.toInt() else Th.TX)
    }
""")

k = rep(k, """        fun paintToolChips() {
            for (t in toolChips) {
                val on = t.tag == chart.toolOn()
                t.setTextColor(if (on) 0xFF12161B.toInt() else Th.TX)
                t.background = Th.round(if (on) Th.ACC else 0xFF1A2129.toInt(),
                    Th.CARD_EDGE, 12, this)
            }
        }
""", """        fun paintToolChips() {
            for (t in toolChips) paintChip(t, t.tag == chart.toolOn())
        }
""")
k = rep(k, """        fun paintOscChips() {
            for (t in oscChips) {
                val on = t.tag == chart.oscOn()
                t.setTextColor(if (on) 0xFF12161B.toInt() else Th.TX)
                t.background = Th.round(if (on) Th.ACC else 0xFF1A2129.toInt(),
                    Th.CARD_EDGE, 12, this)
            }
        }
""", """        fun paintOscChips() {
            for (t in oscChips) paintChip(t, t.tag == chart.oscOn())
        }
""")
k = rep(k, """            val t = Th.text(this, Tools.label(k), 11f, Th.TX)
            t.setPadding(Th.dp(this, 10), Th.dp(this, 6), Th.dp(this, 10), Th.dp(this, 6))
            t.tag = k
""", """            val t = chipView(Tools.label(k))
            t.tag = k
""")
k = rep(k, """            val t = Th.text(this, nm, 11f, Th.TX)
            t.setPadding(Th.dp(this, 10), Th.dp(this, 6), Th.dp(this, 10), Th.dp(this, 6))
            t.tag = nm
""", """            val t = chipView(nm)
            t.tag = nm
""")

# the thin app bar becomes a MaterialToolbar around the same row
k = rep(k, """        val appBar = LinearLayout(this)
        appBar.orientation = LinearLayout.HORIZONTAL
        appBar.gravity = Gravity.CENTER_VERTICAL
""", """        val toolbar = com.google.android.material.appbar.MaterialToolbar(this)
        toolbar.setBackgroundColor(0)
        val appBar = LinearLayout(this)
        appBar.orientation = LinearLayout.HORIZONTAL
        appBar.gravity = Gravity.CENTER_VERTICAL
""")
k = rep(k, "        outer.addView(appBar)\n",
        "        toolbar.addView(appBar)\n        outer.addView(toolbar)\n")

# the chart gets the page of its own the fifth tab promises
k = rep(k, """        chart = ChartView(this)
""", """        val chartCard = head("%s")
        chart = ChartView(this)
""" % CHART)
k = rep(k, "        pc.addView(chart, clp)", "        chartCard.addView(chart, clp)")
k = rep(k, "        pc.addView(chartToggle)", "        chartCard.addView(chartToggle)")
k = rep(k, "        pc.addView(toolRow)", "        chartCard.addView(toolRow)")
k = rep(k, "        pc.addView(oscRow)", "        chartCard.addView(oscRow)")
k = rep(k, "        pc.addView(hint)", "        chartCard.addView(hint)")

# five pages, in the order the bar shows them
k = rep(k, """        addGroup(pc, topCard, autoCard, nc, cc, foot)
        addGroup(lc, bc, hcard, ccard, fc, dg, tech, tc, jc, stc, copyBtn, foot)
        addGroup(brc, rc, testBtn, bgBtn, btn, foot)
        addGroup(sg, foot)
""", """        addGroup(pc, topCard, autoCard, nc, cc, foot)
        addGroup(chartCard, foot)
        addGroup(sg, foot)
        addGroup(lc, bc, hcard, ccard, fc, dg, tech, tc, jc, stc, copyBtn, foot)
        addGroup(brc, rc, testBtn, bgBtn, btn, foot)
""")

# the hand-built tab strip becomes a BottomNavigationView
k = rep(k, """        val nav = LinearLayout(this)
        nav.orientation = LinearLayout.VERTICAL
        nav.background = Th.round(Th.SURFACE, 0, 0, this)
        nav.addView(Th.divider(this))
        val bar = LinearLayout(this)
        bar.orientation = LinearLayout.HORIZONTAL
        bar.setPadding(Th.dp(this, Th.Sp.XS), Th.dp(this, Th.Sp.S),
            Th.dp(this, Th.Sp.XS), Th.dp(this, Th.Sp.S))
""", """        val nav = BottomNavigationView(this)
        nav.setBackgroundColor(Th.SURFACE)
        nav.elevation = Th.dp(this, 8).toFloat()
        nav.setItemIconSize(0)
""")

m = re.search(r'        val names = arrayListOf\("([^"]*)", "([^"]*)", "([^"]*)", "([^"]*)"\)\n', k)
if m is None:
    die("the four tab names were not found")
look, analysis, risk, signals = m.group(1), m.group(2), m.group(3), m.group(4)
k = resub(k, r'        val names = arrayListOf\("[^"]*", "[^"]*", "[^"]*", "[^"]*"\)\n',
          '        val titles = arrayListOf("%s", "%s", "%s", "%s", "%s")\n'
          % (look, CHART, signals, analysis, risk))

k = rep(k, """        var i = 0
        while (i < names.size) {
            val t = tab(names[i])
            tabs.add(t)
            bar.addView(t)
            i = i + 1
        }
        nav.addView(bar)
        outer.addView(nav)
""", """        var i = 0
        while (i < titles.size) {
            nav.menu.add(0, i + 1, i, titles[i])
            i = i + 1
        }
        nav.setLabelVisibilityMode(NavigationBarView.LABEL_VISIBILITY_LABELED)
        nav.setItemTextColor(ColorStateList(
            arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
            intArrayOf(Th.ACCENT, Th.TEXT_SECONDARY)))
        nav.setOnItemSelectedListener { item ->
            select(item.itemId - 1)
            true
        }
        navBar = nav
        outer.addView(nav)
""")

# select(): the bar now shows which page is open, the pages themselves are unchanged
k = rep(k, """        content.removeAllViews()
        for (v in groups[i]) content.addView(v)
        var k = 0
        while (k < tabs.size) {
            val on = k == i
            Th.paintNavTab(tabs[k], on, this)
            if (on) Th.pop(tabs[k])
            k = k + 1
        }
        Th.fadeIn(content, 150L)
""", """        content.removeAllViews()
        for (v in groups[i]) content.addView(v)
        val bar = navBar
        if (bar != null && bar.selectedItemId != i + 1) bar.selectedItemId = i + 1
        Th.fadeIn(content, 150L)
""")

# the best-candidate card glows through the card, not through a swapped background
k = rep(k, "            topCard.background = Th.glow(this, Th.ACCENT)\n",
        "            topCard.glow(Th.ACCENT)\n", 2)
k = rep(k, "            topCard.background = Th.glow(this, if (c.dir == \"buy\") Th.UP else Th.DN)\n",
        "            topCard.glow(if (c.dir == \"buy\") Th.UP else Th.DN)\n")

# fillAuto() clears the body of the card, not the card's own children
k = rep(k, "        if (autoCard.childCount > 1) autoCard.removeViews(1, autoCard.childCount - 1)",
        "        val cbody = autoCard.content\n"
        "        if (cbody.childCount > 1) cbody.removeViews(1, cbody.childCount - 1)")
k = rep(k, "            autoCard.addView(v)", "            cbody.addView(v)")
write(MAIN, k)

RELEASE_TEXT = """# Gold Intel 17.1 - the Material shell

17.1 . versionCode 49.

## What changed in 17.1

- The bottom bar is a Material BottomNavigationView with five items - the overview, the chart,
  the signals, the analysis and the risk page - each with its own ripple and active state.
- The thin app bar is a MaterialToolbar: the app name, the live price and the source dot in the
  same row, the same colours, the same 3 second update.
- The chart now has the page of its own that the bar names: the same ChartView, the same 240dp,
  the same analysis toggle, the same four drawing tools, the same three oscillators and the same
  hint line, all inside a card on the chart page instead of inside the price card.
- Every card is a MaterialCardView with a 16dp radius, real elevation and its 1dp edge; the
  best-candidate card and the accepted signal cards glow through the card itself.
- Every button is a MaterialButton with a real ripple, the same 46dp height and the same two
  looks; the drawing-tool and oscillator rows are real Material Chips.
- Every number, threshold, indicator, strategy, the 20 second refresh, the 3 second ticker, the
  notifications, the probability and the calibration are untouched.

## Still hand-built

- The diagnostic tags are still the wrapping pill (a Material Chip would cut a long line).
- The page switching still re-parents the same views with the same cross-fade.
- No device here: opening the app, the ripple and the elevation are backed by the green build,
  not by a run on a phone.
"""

write(RELEASE, RELEASE_TEXT)

# ---------------------------------------------------------------- verify
k = read(MAIN)
t = read(THEME)
s = read(SIG)
for needle, where in [
    ("class MCard(c: Context) : MaterialCardView(c)", "Theme.kt"),
    ("fun card(c: Context): MCard", "Theme.kt"),
    ("fun action(c: Context, label: String, accent: Boolean = false): MaterialButton", "Theme.kt"),
]:
    if needle not in t:
        die("missing in Theme.kt: " + needle)
if "val nav = BottomNavigationView(this)" not in k:
    die("the bottom bar is not a BottomNavigationView")
if "nav.menu.add(0, i + 1, i, titles[i])" not in k:
    die("the five items were not added")
if ('"%s"' % CHART) not in k:
    die("the chart tab is missing")
if "chartCard.addView(chart, clp)" not in k:
    die("the chart did not move to its page")
if k.count("\n        addGroup(") != 5:
    die("expected five pages")
if "bar.selectedItemId = i + 1" not in k:
    die("select() does not drive the bar")
if "v.glow(Th.UP)" not in s:
    die("SigPage did not move to the card glow")
if "Mcard" in k or "MCard(" in k and "class MCard" not in t:
    die("card type half-applied")
print("verify: toolbar, five-item bar, Material cards, buttons and chips in place")
print("done")
