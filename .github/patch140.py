# 14.0 patch: the defects the deep audit found in 13.1, plus the self-test screen.
#
# 1) Ext.pivots / Ind3.prevDay / Extra (previous day) / Set3 (previous week) never found the
#    previous period: each walk started on the newest bar, which belongs to *today*, so the
#    "is it yesterday" test failed on the first step and the range came back empty. Every day-
#    level card and every pivot setup was therefore permanently dead. Fixed by stepping back
#    over today first.
# 2) Extra 11 (Asian range) walked past today's 00:00-07:00 and picked up yesterday's Asian
#    hours too, so the printed range was two days wide.
# 3) Ind.rsi returned 100 on a perfectly flat series (no gains and no losses) - an undefined
#    ratio reported as overbought. It reads 50 when both averages are zero.
# 4) Hist.cached now sorts the series and drops a repeated timestamp before the engines read it.
# 5) Cal's calibration text is @Volatile so the worker thread's result is visible to the card.
# 6) The chart's price-to-y mapping is one function used by the drawing and by the self-test,
#    which round-trips it.
# 7) SelfTest.kt: the deterministic on-device checks, wired to a card and a button.
#
# Every anchor must match exactly once; if one does not, the script stops before building.
import io
import re
import sys

APP = "app/src/main/java/ai/goldintel/AppMain.kt"
EXT = "app/src/main/java/ai/goldintel/Ext.kt"
IND3 = "app/src/main/java/ai/goldintel/Ind3.kt"
EXTRA = "app/src/main/java/ai/goldintel/Extra.kt"
SET3 = "app/src/main/java/ai/goldintel/Set3.kt"
HIST = "app/src/main/java/ai/goldintel/Hist.kt"
CAL = "app/src/main/java/ai/goldintel/Cal.kt"
GRADLE = "app/build.gradle.kts"
SELFTEST = "app/src/main/java/ai/goldintel/SelfTest.kt"
RELEASE = "RELEASE-14.0.md"


def die(msg):
    sys.exit("PATCH FAILED: " + msg)


def read(p):
    with io.open(p, encoding="utf-8") as f:
        return f.read()


def write(p, s):
    with io.open(p, "w", encoding="utf-8", newline="\n") as f:
        f.write(s)


def sub(src, old, new, tag):
    n = src.count(old)
    if n == 0:
        if new in src:
            print("  " + tag + ": already applied")
            return src
        die(tag + ": anchor not found")
    if n != 1:
        die(tag + ": expected 1 match, found " + str(n))
    print("  " + tag + ": patched")
    return src.replace(old, new, 1)


def drop_in(path, body, tag):
    if body.strip() == "":
        die(tag + ": empty body")
    if not path.endswith(".kt"):
        die(tag + ": this drop-in is only for kotlin files")
    write(path, body)
    print(tag + ": written")


# ------------------------------------------------------------------ AppMain.kt

def patch_app():
    src = read(APP)
    if "private lateinit var selfT: TextView" in src:
        print("AppMain: already applied")
        return

    src = sub(src,
              "            if (!a.isNaN() && !b.isNaN()) {\n"
              "                out[i] = if (b == 0.0) 100.0 else 100.0 - 100.0 / (1.0 + a / b)\n"
              "            }\n",
              "            if (!a.isNaN() && !b.isNaN()) {\n"
              "                // A series with no losses and no gains at all is flat, not overbought:\n"
              "                // the ratio is undefined there, so it reads 50 instead of a false 100.\n"
              "                out[i] = if (b == 0.0) {\n"
              "                    if (a == 0.0) 50.0 else 100.0\n"
              "                } else {\n"
              "                    100.0 - 100.0 / (1.0 + a / b)\n"
              "                }\n"
              "            }\n",
              "rsi flat series")

    src = sub(src,
              "    fun view(tf: String, cs: List<C>): V {\n"
              "        val n = cs.size\n",
              "    fun view(tf: String, cs: List<C>): V {\n"
              "        val n = cs.size\n"
              "        if (n < 2) return V(tf, \"range\", Double.NaN, Double.NaN, Double.NaN)\n",
              "view empty guard")

    src = sub(src,
              "    private fun yv(price: Double, lo: Double, span: Double, hgt: Float): Float {\n"
              "        return (hgt * (1.0 - (price - lo) / span)).toFloat()\n"
              "    }\n",
              "    private fun yv(price: Double, lo: Double, span: Double, hgt: Float): Float =\n"
              "        yFor(price, lo, span, hgt)\n",
              "chart yv")

    src = sub(src,
              "        val y = (hgt * (1.0 - (v - lo) / span)).toFloat()\n",
              "        val y = yv(v, lo, span, hgt)\n",
              "chart level y")

    src = sub(src,
              "    companion object {\n"
              "        const val K_ANALYSIS = \"chart_analysis_on\"\n"
              "    }\n",
              "    companion object {\n"
              "        const val K_ANALYSIS = \"chart_analysis_on\"\n"
              "\n"
              "        /** The one price-to-y mapping: the drawing and the self-test both use it. */\n"
              "        fun yFor(price: Double, lo: Double, span: Double, hgt: Float): Float =\n"
              "            (hgt * (1.0 - (price - lo) / span)).toFloat()\n"
              "\n"
              "        /** The same mapping read backwards: the price a y on the chart stands for. */\n"
              "        fun priceFor(y: Float, lo: Double, span: Double, hgt: Float): Double =\n"
              "            lo + (1.0 - y.toDouble() / hgt.toDouble()) * span\n"
              "    }\n",
              "chart mapping")

    src = sub(src,
              "    private lateinit var storeT: TextView\n",
              "    private lateinit var storeT: TextView\n"
              "    private lateinit var selfT: TextView\n",
              "selfT field")

    src = sub(src,
              "        val copyBtn = Th.action(this, \"نسخ التقرير\")\n",
              "        val stc = head(\"فحص ذاتي - على البيانات المحمّلة\")\n"
              "        selfT = Th.text(this, \"لسه ما اتشغّلش · بيفحص المؤشرات والحدود والسكور والعوامل \" +\n"
              "            \"وترتيب المرشحين والاحتمال والقمم والشارت والسلاسل والإعدادات\", 11f, Th.TX)\n"
              "        selfT.setPadding(0, Th.dp(this, 8), 0, 0)\n"
              "        stc.addView(selfT)\n"
              "        val selfB = Th.action(this, \"شغّل الفحص الذاتي\")\n"
              "        selfB.setOnClickListener { runSelfTest(selfB) }\n"
              "        stc.addView(selfB)\n"
              "\n"
              "        val copyBtn = Th.action(this, \"نسخ التقرير\")\n",
              "self-test card")

    src = sub(src,
              "        addGroup(lc, bc, hcard, ccard, fc, dg, tech, tc, jc, copyBtn, foot)\n",
              "        addGroup(lc, bc, hcard, ccard, fc, dg, tech, tc, jc, stc, copyBtn, foot)\n",
              "self-test group")

    src = sub(src,
              "    private fun copyReport() {\n",
              "    /** The self-test runs off the UI thread on the data already on screen, then copies\n"
              "     *  itself: the report is in the card and on the clipboard, ready to paste. */\n"
              "    private fun runSelfTest(b: Button) {\n"
              "        val f = snapFeed\n"
              "        if (f == null) {\n"
              "            selfT.setTextColor(Th.ACC)\n"
              "            selfT.text = \"مفيش بيانات محمّلة لسه · اضغط تحديث الآن وبعدين شغّل الفحص\"\n"
              "            return\n"
              "        }\n"
              "        val cands = lastCands ?: emptyList()\n"
              "        b.isEnabled = false\n"
              "        b.text = \"بيفحص…\"\n"
              "        selfT.setTextColor(Th.TX)\n"
              "        selfT.text = \"بيفحص…\"\n"
              "        Thread {\n"
              "            val out = try {\n"
              "                SelfTest.run(this, f, cands)\n"
              "            } catch (e: Exception) {\n"
              "                \"FAIL · الفحص وقع: \" + (e.message ?: \"خطأ\")\n"
              "            }\n"
              "            ui.post {\n"
              "                selfT.setTextColor(if (out.contains(\"FAIL\")) Th.ACC else Th.TX)\n"
              "                selfT.text = out\n"
              "                b.isEnabled = true\n"
              "                b.text = \"شغّل الفحص الذاتي\"\n"
              "                try {\n"
              "                    val cm = getSystemService(ClipboardManager::class.java)\n"
              "                    if (cm == null) {\n"
              "                        status.text = \"الحافظة مش متاحة · التقرير في الكارت\"\n"
              "                    } else {\n"
              "                        cm.setPrimaryClip(ClipData.newPlainText(\"gold-intel-selftest\", out))\n"
              "                        status.text = \"الفحص الذاتي اتنسخ للحافظة\"\n"
              "                    }\n"
              "                } catch (e: Exception) {\n"
              "                    status.text = \"نسخ الفحص فشل: \" + (e.message ?: \"خطأ\")\n"
              "                }\n"
              "            }\n"
              "        }.start()\n"
              "    }\n"
              "\n"
              "    private fun copyReport() {\n",
              "runSelfTest")

    write(APP, src)


# ------------------------------------------------------------------ Ext.kt

def patch_ext():
    src = read(EXT)
    if "step back over today first" in src:
        print("Ext: already applied")
        return
    src = sub(src,
              "        var i = cs.size - 1\n"
              "        while (i >= 0 && cs[i].t / 86400000L == day - 1) {\n",
              "        var i = cs.size - 1\n"
              "        // The newest bar belongs to today: step back over today first, or yesterday's\n"
              "        // range is never reached and every daily pivot stays empty.\n"
              "        while (i >= 0 && cs[i].t / 86400000L >= day) i = i - 1\n"
              "        while (i >= 0 && cs[i].t / 86400000L == day - 1) {\n",
              "pivots previous day")
    write(EXT, src)


# ------------------------------------------------------------------ Ind3.kt

def patch_ind3():
    src = read(IND3)
    if "step back over today first" in src:
        print("Ind3: already applied")
        return
    src = sub(src,
              "        var i = cs.size - 1\n"
              "        while (i >= 0 && cs[i].t / 86400000L == day - 1) {\n",
              "        var i = cs.size - 1\n"
              "        // Same rule as Ext.pivots: today's bars come first and must be stepped over.\n"
              "        while (i >= 0 && cs[i].t / 86400000L >= day) i = i - 1\n"
              "        while (i >= 0 && cs[i].t / 86400000L == day - 1) {\n",
              "prevDay previous day")
    write(IND3, src)


# ------------------------------------------------------------------ Extra.kt

def patch_extra():
    src = read(EXTRA)
    if "step back over today first" in src:
        print("Extra: already applied")
        return
    src = sub(src,
              "        i = n - 1\n"
              "        while (i >= 0 && cs[i].t / 86400000L == day - 1) {\n",
              "        i = n - 1\n"
              "        // step back over today first, or yesterday is the day that is skipped\n"
              "        while (i >= 0 && cs[i].t / 86400000L >= day) i = i - 1\n"
              "        while (i >= 0 && cs[i].t / 86400000L == day - 1) {\n",
              "previous day high low")

    src = sub(src,
              "        i = n - 1\n"
              "        while (i >= 0 && cs[i].t / 3600000L % 24L == day) {\n"
              "            i = i - 1\n"
              "        }\n"
              "        i = n - 1\n"
              "        while (i >= 0) {\n"
              "            val hr = (cs[i].t / 3600000L) % 24L\n"
              "            if (hr > 7) {\n"
              "                i = i - 1\n"
              "                continue\n"
              "            }\n"
              "            if (cs[i].t / 86400000L < day - 1) break\n"
              "            if (ah.isNaN()) ah = cs[i].h\n"
              "            ah = max(ah, cs[i].h)\n"
              "            if (al.isNaN()) al = cs[i].l\n"
              "            al = min(al, cs[i].l)\n"
              "            i = i - 1\n"
              "        }\n",
              "        i = n - 1\n"
              "        // Only today's own 00:00-07:59 UTC bars: the walk stops at the day boundary,\n"
              "        // so yesterday's Asian hours can no longer widen the range.\n"
              "        while (i >= 0 && cs[i].t / 86400000L >= day) {\n"
              "            val hr = (cs[i].t / 3600000L) % 24L\n"
              "            if (hr <= 7L) {\n"
              "                if (ah.isNaN()) ah = cs[i].h\n"
              "                ah = max(ah, cs[i].h)\n"
              "                if (al.isNaN()) al = cs[i].l\n"
              "                al = min(al, cs[i].l)\n"
              "            }\n"
              "            i = i - 1\n"
              "        }\n",
              "asian range")
    write(EXTRA, src)


# ------------------------------------------------------------------ Set3.kt

def patch_set3():
    src = read(SET3)
    if "step back over this week first" in src:
        print("Set3: already applied")
        return
    src = sub(src,
              "        i = n - 1\n"
              "        while (i >= 0 && cs[i].t / 604800000L == week - 1) {\n",
              "        i = n - 1\n"
              "        // step back over this week first, or last week's high and low are never found\n"
              "        while (i >= 0 && cs[i].t / 604800000L >= week) i = i - 1\n"
              "        while (i >= 0 && cs[i].t / 604800000L == week - 1) {\n",
              "previous week")
    write(SET3, src)


# ------------------------------------------------------------------ Hist.kt

def patch_hist():
    src = read(HIST)
    if "out.sortBy { it.t }" in src:
        print("Hist: already applied")
        return
    src = sub(src,
              "        } catch (e: Exception) {\n"
              "            out.clear()\n"
              "        }\n"
              "        synchronized(lock) { memo[tf] = out }\n"
              "        return out\n",
              "        } catch (e: Exception) {\n"
              "            out.clear()\n"
              "        }\n"
              "        // The engines read a series as strictly increasing time: sort it here and drop a\n"
              "        // repeated timestamp, so one bad line on disk cannot shift a search or a slice.\n"
              "        out.sortBy { it.t }\n"
              "        val clean = ArrayList<C>(out.size)\n"
              "        var prevT = Long.MIN_VALUE\n"
              "        for (k in out) {\n"
              "            if (k.t > prevT) {\n"
              "                clean.add(k)\n"
              "                prevT = k.t\n"
              "            }\n"
              "        }\n"
              "        synchronized(lock) { memo[tf] = clean }\n"
              "        return clean\n",
              "cached sort and dedupe")
    write(HIST, src)


# ------------------------------------------------------------------ Cal.kt

def patch_cal():
    src = read(CAL)
    if "@Volatile private var text" in src:
        print("Cal: already applied")
        return
    src = sub(src,
              "    private var text = \"\"\n"
              "    private var builtAt = 0L\n"
              "    private var stamp = \"\"\n",
              "    // Written on the loading thread and read by the card on the UI thread.\n"
              "    @Volatile private var text = \"\"\n"
              "    @Volatile private var builtAt = 0L\n"
              "    @Volatile private var stamp = \"\"\n",
              "cal volatile")
    write(CAL, src)


# ------------------------------------------------------------------ gradle

def patch_gradle():
    g = read(GRADLE)
    if 'versionName = "14.0"' in g:
        print("Gradle: already applied")
        return
    m = re.search(r"versionCode = (\d+)", g)
    if m is None:
        die("Gradle/code: no versionCode line")
    nxt = int(m.group(1)) + 1
    g = re.sub(r"versionCode = \d+", "versionCode = " + str(nxt), g, count=1)
    if re.search(r'versionName = "[^"]*"', g) is None:
        die("Gradle/name: no versionName line")
    g = re.sub(r'versionName = "[^"]*"', 'versionName = "14.0"', g, count=1)
    write(GRADLE, g)
    print("Gradle: bumped to 14.0 (" + str(nxt) + ")")


# ------------------------------------------------------------------ verify

def verify():
    app = read(APP)
    for probe in ("private lateinit var selfT: TextView", "SelfTest.run(this, f, cands)",
                  "fun yFor(", "fun priceFor(", "if (a == 0.0) 50.0",
                  "addGroup(lc, bc, hcard, ccard, fc, dg, tech, tc, jc, stc, copyBtn, foot)"):
        if probe not in app:
            die("AppMain missing: " + probe)
    for path, probe in ((EXT, "while (i >= 0 && cs[i].t / 86400000L >= day) i = i - 1"),
                        (IND3, "while (i >= 0 && cs[i].t / 86400000L >= day) i = i - 1"),
                        (EXTRA, "while (i >= 0 && cs[i].t / 86400000L >= day) i = i - 1"),
                        (EXTRA, "if (hr <= 7L) {"),
                        (SET3, "while (i >= 0 && cs[i].t / 604800000L >= week) i = i - 1"),
                        (HIST, "out.sortBy { it.t }"),
                        (CAL, "@Volatile private var text")):
        if probe not in read(path):
            die(path + " missing: " + probe)
    if not read(SELFTEST).startswith("package ai.goldintel"):
        die("SelfTest.kt was not written")
    g = read(GRADLE)
    if 'versionName = "14.0"' not in g:
        die("Gradle version was not bumped")
    print("verify: every marker is in place")


drop_in(SELFTEST, open(".github/selftest140.kt.txt", encoding="utf-8").read(), "SelfTest.kt")
write(RELEASE, open(".github/release140.md.txt", encoding="utf-8").read())
print("release notes: written")
patch_app()
patch_ext()
patch_ind3()
patch_extra()
patch_set3()
patch_hist()
patch_cal()
patch_gradle()
verify()
print("done")
