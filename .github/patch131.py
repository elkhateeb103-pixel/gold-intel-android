# 13.1 patch: real, free, deep history for backtesting and calibration.
# Hist.kt (loader, disk cache, honest per-series report) and Cal.kt (score bands and the rule
# statistics over the deepest series) are already in the tree. This script wires them into the
# screen and the backtest, adds the two cards, and bumps the version.
# Every anchor must match exactly once; if one does not, the script stops before building.
import io
import re
import sys

APP = "app/src/main/java/ai/goldintel/AppMain.kt"
GRADLE = "app/build.gradle.kts"

FIELDS_OLD = "    private lateinit var btT: TextView\n"
FIELDS_NEW = (FIELDS_OLD +
              "    private lateinit var histT: TextView\n"
              "    private lateinit var calT: TextView\n")

LOAD_OLD = '    private var report = ""\n'
LOAD_NEW = LOAD_OLD + "    private var histLoading = false\n"

CARD_OLD = "        bc.addView(btT)\n"
CARD_NEW = (
    CARD_OLD +
    '        val hcard = head("البيانات التاريخية")\n'
    '        histT = Th.text(this, "مفيش بيانات محفوظة بعد · التحميل يبدأ لوحده", 10.5f, Th.TX)\n'
    "        histT.setPadding(0, Th.dp(this, 8), 0, 0)\n"
    "        hcard.addView(histT)\n"
    '        val histB = Th.action(this, "تحديث البيانات")\n'
    "        histB.setOnClickListener { histGo(true) }\n"
    "        hcard.addView(histB)\n"
    "\n"
    '        val ccard = head("المعايرة على التاريخ - فرق السكور والقواعد")\n'
    '        calT = Th.text(this, "بيتحسب أول مرة مع تحميل التاريخ", 10.5f, Th.TX)\n'
    "        calT.setPadding(0, Th.dp(this, 8), 0, 0)\n"
    "        ccard.addView(calT)\n"
)

GROUP_OLD = "        addGroup(lc, bc, fc, dg, tech, tc, jc, copyBtn, foot)\n"
GROUP_NEW = "        addGroup(lc, bc, hcard, ccard, fc, dg, tech, tc, jc, copyBtn, foot)\n"

SHOW_OLD = "        newsT.text = News.text(news, nowMs)\n"
SHOW_NEW = ("        histT.text = Hist.card(this)\n"
            "        calT.text = Cal.card(this)\n" + SHOW_OLD)

PATCH_OLD = ("    /** The toggle reads its own state: accent while the layers are on, muted while they are off. */\n"
             "    private fun paintChartToggle() {\n")
PATCH_NEW = (
    "    /** The history is fetched and calibrated off the UI thread; only these two cards repaint. */\n"
    "    private fun histGo(force: Boolean) {\n"
    "        if (histLoading) return\n"
    "        if (!force && !Hist.due(this) && Cal.ready()) return\n"
    "        histLoading = true\n"
    '        if (this::histT.isInitialized) histT.text = Hist.card(this) + "\\nبيحدّث…"\n'
    "        Thread {\n"
    "            try {\n"
    "                Hist.sync(this, force)\n"
    "            } catch (e: Exception) {\n"
    "                e.printStackTrace()\n"
    "            }\n"
    "            try {\n"
    "                Cal.warm(this)\n"
    "            } catch (e: Exception) {\n"
    "                e.printStackTrace()\n"
    "            }\n"
    "            ui.post {\n"
    "                histLoading = false\n"
    "                if (this::histT.isInitialized) histT.text = Hist.card(this)\n"
    "                if (this::calT.isInitialized) calT.text = Cal.card(this)\n"
    "            }\n"
    "        }.start()\n"
    "    }\n"
    "\n" + PATCH_OLD)

START_OLD = "        select(0)\n        return outer\n"
START_NEW = "        select(0)\n        histGo(false)\n        return outer\n"

BT_OLD = "                val bt = Bt.run(f.c5)\n"
BT_NEW = '                val bt = Bt.run(Hist.deep(this, "5m", f.c5))\n'
BT15_OLD = "                val bt15 = Bt.run(f.c15)\n"
BT15_NEW = '                val bt15 = Bt.run(Hist.deep(this, "15m", f.c15))\n'

REF_OLD = "        refreshing = true\n"
REF_NEW = "        refreshing = true\n        histGo(false)\n"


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
if "private lateinit var histT: TextView" in src:
    print("AppMain: already applied")
else:
    src = one(src, FIELDS_OLD, FIELDS_NEW, "fields")
    src = one(src, LOAD_OLD, LOAD_NEW, "histLoading")
    src = one(src, CARD_OLD, CARD_NEW, "cards")
    src = one(src, GROUP_OLD, GROUP_NEW, "group")
    src = one(src, SHOW_OLD, SHOW_NEW, "show")
    src = one(src, PATCH_OLD, PATCH_NEW, "histGo")
    src = one(src, START_OLD, START_NEW, "start")
    src = one(src, BT_OLD, BT_NEW, "backtest 5m")
    src = one(src, BT15_OLD, BT15_NEW, "backtest 15m")
    src = one(src, REF_OLD, REF_NEW, "refresh hook")
    for probe in ("histGo(false)", "histGo(true)", "Hist.sync(this, force)",
                  'Hist.deep(this, "5m"', 'Hist.deep(this, "15m"'):
        if probe not in src:
            die("missing after patch: " + probe)
    if src.count("histGo(") < 3:
        die("histGo is not wired at all three places")
    write(APP, src)
    print("AppMain: history cards, loader hook and deep backtest wired")

g = read(GRADLE)
if 'versionName = "13.1"' in g:
    print("Gradle: already applied")
else:
    m = re.search(r"versionCode = (\d+)", g)
    if m is None:
        die("Gradle/code: no versionCode line")
    nxt = int(m.group(1)) + 1
    g = re.sub(r"versionCode = \d+", "versionCode = " + str(nxt), g, count=1)
    if re.search(r'versionName = "[^"]*"', g) is None:
        die("Gradle/name: no versionName line")
    g = re.sub(r'versionName = "[^"]*"', 'versionName = "13.1"', g, count=1)
    write(GRADLE, g)
    print("Gradle: bumped to 13.1 (" + str(nxt) + ")")

print("done")
