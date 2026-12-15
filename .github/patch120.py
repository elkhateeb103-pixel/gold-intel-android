# 12.0 patch: a real frame for the chart, and the signal lines land on their prices.
# The plot stops short of a price scale on the right and a time axis at the bottom, one mapping
# function places every price, the visible window can be pinched and dragged, and a touch and hold
# reads the candle under the finger. Every annotation layer, every calculation and every target
# stays as it was: the chart only draws them through that one mapping.
# Every anchor must match exactly once; if one does not, the script stops before building.
import io
import sys

APP = "app/src/main/java/ai/goldintel/AppMain.kt"
GRADLE = "app/build.gradle.kts"

CHART_HEAD = "class ChartView(ctx: Activity) : View(ctx) {"
CHART_TAIL = "/** Chips that flow onto as many lines as they need; nothing is cut. */"

def _slurp(p):
    with io.open(p, encoding="utf-8") as f:
        return f.read()

CHART = ".github/chart12.kt"
NEW_CHART = _slurp(CHART).rstrip("\n")

IMPORT_ANCHOR = "import android.view.ViewGroup\n"
IMPORTS = (
    "import android.view.MotionEvent\n"
    "import android.view.ScaleGestureDetector\n"
    "import android.view.ViewConfiguration\n"
)

HEIGHT_OLD = ("        val clp = LinearLayout.LayoutParams("
              "LinearLayout.LayoutParams.MATCH_PARENT, Th.dp(this, 168))\n")
HEIGHT_NEW = ("        val clp = LinearLayout.LayoutParams("
              "LinearLayout.LayoutParams.MATCH_PARENT, Th.dp(this, 232))\n")

BACK_OLD = "        pc.addView(chartToggle)\n        paintChartToggle()\n"
BACK_NEW = (
    "        pc.addView(chartToggle)\n"
    "        val chartBack = Th.action(this, \"\\u0622\\u062e\\u0631 \\u0634\\u0645\\u0639\\u0629\")\n"
    "        chartBack.layoutParams = LinearLayout.LayoutParams(\n"
    "            LinearLayout.LayoutParams.MATCH_PARENT, Th.dp(this, 40))\n"
    "        chartBack.setOnClickListener { chart.backToLatest() }\n"
    "        pc.addView(chartBack)\n"
    "        paintChartToggle()\n"
)

def die(msg):
    sys.exit("PATCH FAILED: " + msg)


def read(p):
    with io.open(p, encoding="utf-8") as f:
        return f.read()


def write(p, s):
    with io.open(p, "w", encoding="utf-8", newline="\n") as f:
        f.write(s)


def one(src, old, new, tag):
    n = src.count(old)
    if n != 1:
        die(tag + ": expected 1 match, found " + str(n))
    return src.replace(old, new)


src = read(APP)
if "private var visCount = 0" in src:
    print("AppMain: already applied")
else:
    if CHART_HEAD not in src:
        die("ChartView head not found")
    if CHART_TAIL not in src:
        die("ChartView tail marker not found")
    start = src.index(CHART_HEAD)
    end = src.index(CHART_TAIL)
    if end <= start:
        die("ChartView markers out of order")
    src = src[:start] + NEW_CHART + "\n" + src[end:]
    src = one(src, IMPORT_ANCHOR, IMPORT_ANCHOR + IMPORTS, "imports")
    src = one(src, HEIGHT_OLD, HEIGHT_NEW, "chart height")
    src = one(src, BACK_OLD, BACK_NEW, "back to latest")
    if "fun backToLatest()" not in src:
        die("backToLatest missing after the patch")
    if src.count("private fun yv(") != 1:
        die("yv must exist exactly once")
    write(APP, src)
    print("AppMain: chart reframed, one mapping for candles and signal lines, zoom and crosshair")

g = read(GRADLE)
if 'versionName = "12.0"' in g:
    print("Gradle: already applied")
else:
    g = one(g, "versionCode = 35", "versionCode = 36", "Gradle/code")
    g = one(g, 'versionName = "11.0"', 'versionName = "12.0"', "Gradle/name")
    write(GRADLE, g)
    print("Gradle: bumped to 12.0 (36)")

print("done")
