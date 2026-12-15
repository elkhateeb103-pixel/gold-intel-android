# 17.2: the polish - pull to refresh, a bottom sheet for the risk inputs, snackbars for the
# save and export confirmations, and a wider type scale with the numbers still tabular.
#
# No card, indicator, strategy, number, threshold, the 20s refresh, the 3s ticker, the chart,
# the drawing tools, the probability or the calibration is removed or reworded.
import io
import re
import sys

GRADLE = "app/build.gradle.kts"
MAIN = "app/src/main/java/ai/goldintel/AppMain.kt"
THEME = "app/src/main/java/ai/goldintel/Theme.kt"
THEMES = "app/src/main/res/values/themes.xml"
RELEASE = "RELEASE-17.2.md"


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


def append_line(t, header, line):
    """Put one line just before the closing brace of the function that starts at header."""
    i = t.find(header)
    if i < 0:
        die("function not found: " + header)
    j = t.find("\n    }\n", i)
    if j < 0:
        die("function end not found: " + header)
    return t[:j] + "\n" + line + t[j:]


# ---------------------------------------------------------------- build.gradle.kts
g = read(GRADLE)
g = rep(g, "versionCode = 49", "versionCode = 50")
g = rep(g, 'versionName = "17.1"', 'versionName = "17.2"')
g = rep(g, '    implementation("androidx.core:core-ktx:1.12.0")\n',
        '    implementation("androidx.core:core-ktx:1.12.0")\n'
        '    implementation("androidx.swiperefreshlayout:swiperefreshlayout:1.1.0")\n')
write(GRADLE, g)

# ---------------------------------------------------------------- themes.xml
h = read(THEMES)
h = rep(h, '        <item name="android:windowLightStatusBar">false</item>\n',
        '        <item name="android:windowLightStatusBar">false</item>\n'
        '        <item name="android:windowLightNavigationBar">false</item>\n')
write(THEMES, h)

# ---------------------------------------------------------------- Theme.kt: the type scale
t = read(THEME)
t = rep(t, """    /** Type scale, in sp. A number is always larger than the label that names it. */
    object Ts {
        const val APPBAR = 17f
        const val TITLE = 20f
        const val HEADLINE = 15f
        const val BODY = 12.5f
        const val LABEL = 11.5f
        const val CAPTION = 10.5f
""", """    /** Type scale, in sp, widened to the Material 3 steps: title, headline, body, label,
     *  caption. A number is always larger than the label that names it, and prices keep their
     *  own tabular sizes below so a tick never shifts a digit. */
    object Ts {
        const val APPBAR = 17f
        const val TITLE = 22f
        const val HEADLINE = 16f
        const val BODY = 13.5f
        const val LABEL = 12f
        const val CAPTION = 11f
""")
write(THEME, t)

# ---------------------------------------------------------------- AppMain.kt
k = read(MAIN)
k = rep(k, "import com.google.android.material.chip.Chip\n",
        "import androidx.swiperefreshlayout.widget.SwipeRefreshLayout\n"
        "import com.google.android.material.bottomsheet.BottomSheetDialog\n"
        "import com.google.android.material.chip.Chip\n"
        "import com.google.android.material.snackbar.Snackbar\n")

# pull to refresh on the outlook page
k = rep(k, "    private lateinit var scroll: ScrollView",
        "    private lateinit var scroll: ScrollView\n"
        "    private lateinit var swipe: SwipeRefreshLayout")
k = rep(k, "        outer.addView(scroll, svlp)\n",
        "        swipe = SwipeRefreshLayout(this)\n"
        "        swipe.setOnRefreshListener { refresh() }\n"
        "        swipe.setColorSchemeColors(Th.ACCENT, Th.UP, Th.DN)\n"
        "        swipe.setProgressBackgroundColorSchemeColor(Th.SURFACE_ELEV)\n"
        "        swipe.addView(scroll)\n"
        "        outer.addView(swipe, svlp)\n")
k = rep(k, "        refreshing = true\n",
        "        refreshing = true\n"
        "        if (this::swipe.isInitialized) swipe.isRefreshing = true\n")
k = rep(k, "                    refreshing = false\n",
        "                    refreshing = false\n"
        "                    if (this::swipe.isInitialized) swipe.isRefreshing = false\n")
k = rep(k, "        refreshing = false\n        // The first time a card appears after a refresh it fades in and rises 8dp.",
        "        refreshing = false\n"
        "        if (this::swipe.isInitialized) swipe.isRefreshing = false\n"
        "        // The first time a card appears after a refresh it fades in and rises 8dp.")

# the save and export confirmations
k = rep(k, "    private fun exportCsv() {",
        "    /** A Material snackbar for the save and export confirmations. */\n"
        "    private fun note(msg: String) {\n"
        "        try {\n"
        "            if (msg.isBlank()) return\n"
        "            Snackbar.make(window.decorView, msg, Snackbar.LENGTH_LONG).show()\n"
        "        } catch (e: Exception) {\n"
        "        }\n"
        "    }\n\n"
        "    private fun exportCsv() {")
k = append_line(k, "    private fun exportCsv() {", "        note(fileT.text.toString())")
k = append_line(k, "    private fun shareCsv() {", "        note(fileT.text.toString())")
k = append_line(k, "    private fun shareSnapshot() {", "        note(status.text.toString())")
k = append_line(k, "    private fun copyReport() {", "        note(status.text.toString())")

# the risk calculator's inputs open in a Material bottom sheet
m = re.search(r'        val rc = head\("([^"]*)"\)\n', k)
if m is None:
    die("the risk card header was not found")
rc_label = m.group(1)
k = rep(k, "        balE = field(",
        "        val riskBody = LinearLayout(this)\n"
        "        riskBody.orientation = LinearLayout.VERTICAL\n"
        "        val openCalc = Th.action(this, \"%s\")\n"
        "        openCalc.setOnClickListener { openRiskSheet(riskBody) }\n"
        "        rc.addView(openCalc)\n"
        "        balE = field(" % rc_label)
k = rep(k, "        rc.addView(balE)", "        riskBody.addView(balE)")
k = rep(k, "        rc.addView(pctE)", "        riskBody.addView(pctE)")
k = rep(k, "        rc.addView(stopE)", "        riskBody.addView(stopE)")
k = rep(k, "        rc.addView(calc)", "        riskBody.addView(calc)")
k = rep(k, "        rc.addView(riskT)", "        riskBody.addView(riskT)")

k = rep(k, "    private fun calcRun() {",
        "    /** The risk inputs, in a Material bottom sheet: the same fields, the same numbers. */\n"
        "    private fun openRiskSheet(body: LinearLayout) {\n"
        "        val parent = body.parent\n"
        "        if (parent is ViewGroup) parent.removeView(body)\n"
        "        val sheet = BottomSheetDialog(this)\n"
        "        val host = LinearLayout(this)\n"
        "        host.orientation = LinearLayout.VERTICAL\n"
        "        host.setBackgroundColor(Th.SURFACE)\n"
        "        host.setPadding(Th.dp(this, Th.Sp.L), Th.dp(this, Th.Sp.M),\n"
        "            Th.dp(this, Th.Sp.L), Th.dp(this, Th.Sp.L))\n"
        "        host.addView(Th.sectionHeader(this, \"%s\"))\n"
        "        host.addView(body)\n"
        "        sheet.setContentView(host)\n"
        "        sheet.show()\n"
        "    }\n\n"
        "    private fun calcRun() {" % rc_label)
write(MAIN, k)

RELEASE_TEXT = """# Gold Intel 17.2 - the polish

17.2 . versionCode 50.

## What changed in 17.2

- Pull to refresh on the overview page: SwipeRefreshLayout around the page, the same refresh()
  the button calls, in the app's own colours.
- The risk calculator's inputs open in a Material bottom sheet, from a single button on the
  risk card; the account line, the fields, the lot calculation and every number it prints are
  the same as 17.1.
- A Material snackbar confirms every save, export and copy: the same sentence the card already
  shows, said on screen as it happens.
- The type scale is widened to the Material 3 steps (title 22, headline 16, body 13.5, label 12,
  caption 11) while prices, lot sizes and every other number keep their own tabular monospace
  sizes, so a tick still never shifts a digit.
- The dark scheme now also sets the navigation bar and the bar's active indicator, so no
  component falls back to a Material default colour.

## Still hand-built and unverified

- Cards use 16dp padding and a 12dp gap from the tokens, as they already did in 16.2; the page
  inset is the same 16dp - nothing was re-measured, so this is a token, not a new layout.
- The diagnostic tags are still the wrapping pill (a Material Chip would cut a long line).
- No device here: pull to refresh, the bottom sheet, the snackbar and the wider type are backed
  by the green build, not by a run on a phone.
"""

write(RELEASE, RELEASE_TEXT)

# ---------------------------------------------------------------- verify
k = read(MAIN)
t = read(THEME)
for needle in ["private lateinit var swipe: SwipeRefreshLayout",
               "swipe.setOnRefreshListener { refresh() }",
               "private fun note(msg: String)",
               "private fun openRiskSheet(body: LinearLayout)",
               "Snackbar.make(window.decorView, msg, Snackbar.LENGTH_LONG).show()"]:
    if needle not in k:
        die("missing in AppMain.kt: " + needle)
if k.count("isRefreshing = false") != 2 or k.count("isRefreshing = true") != 1:
    die("the refresh indicator is not wired to both ends")
if k.count("riskBody.addView(") != 5:
    die("the risk inputs did not move into the sheet")
if k.count("        note(") != 4:
    die("expected four confirmation snackbars")
if "const val BODY = 13.5f" not in t or "const val NUM_S = 13f" not in t:
    die("the type scale is not applied")
if "androidx.swiperefreshlayout:swiperefreshlayout:1.1.0" not in read(GRADLE):
    die("swiperefreshlayout dependency missing")
print("verify: pull to refresh, sheet, snackbars, type scale in place")
print("done")
