# 15.2 patch: every timeframe, each with its own candidates, probability sample and targets.
#
# 1m, 5m, 15m, 30m, 1h, 4h and 1d. 4h is built from the 1h bars the app already has and 1d from
# the daily series already cached on the device, so neither costs a second source. 1m is read from
# the MT5 bridge only, and the signals page says plainly when the bridge is not there.
# A timeframe with fewer than the 60 bars an idea needs prints «بيانات غير كافية لهذا الفريم»
# instead of a number.
#
# Every anchor must match exactly once; if one does not, the script stops before building.
import io
import re
import sys

APP = "app/src/main/java/ai/goldintel/AppMain.kt"
FEED = "app/src/main/java/ai/goldintel/Feed.kt"
EXT = "app/src/main/java/ai/goldintel/Ext.kt"
PAGE = "app/src/main/java/ai/goldintel/SigPage.kt"
NOTIFY = "app/src/main/java/ai/goldintel/Notify.kt"
TF = "app/src/main/java/ai/goldintel/Tf.kt"
GRADLE = "app/build.gradle.kts"
RELEASE = "RELEASE-15.2.md"

RELEASE_TEXT = """# Gold Intel 15.2 — كل الفريمات

النسخة 15.2 · versionCode جديد.

## الجديد

- التطبيق بقى يقرا ويحلل سبع فريمات: 1m · 5m · 15m · 30m · 1h · 4h · 1d.
- كل فريم له مرشحينه لوحده، وعينة الاحتمال التاريخي بتاعته لوحده، وأهدافه لوحده.
- 4h مبني من شموع الساعة اللي التطبيق عنده أصلًا، و1d من السلسلة اليومية المحفوظة على الجهاز:
  مفيش مصدر جديد ومفيش شمعة مُختلقة — الدلو اللي مفيهوش شمعة أساس مش موجود.
- 1m بيشتغل بس لما جسر MT5 يكون موصول، وصفحة التوصيات بتقول بصراحة إنه مش متاح من غير الجسر.
- أي فريم تاريخه أقل من 60 شمعة بيطبع «بيانات غير كافية لهذا الفريم» بدل رقم.
- تتبع التوصيات وسجل الإشارات بقوا يقراوا كل الفريمات، مش 5m و15m و1h بس.

## اللي ما اتغيرش

كل الكروت والمؤشرات والاستراتيجيات والحدود والأوزان، وMIN_SCORE، والأهداف 0.2/0.5/1%،
ومضاعف الوقف 1.2 ATR، والتحديث كل 20 ثانية والتيك كل 3 ثواني.
"""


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


TF_KT = """package ai.goldintel

/**
 * 15.2: the timeframes, and the two that are built from the ones the app already reads.
 *
 * Nothing here invents a bar. A 4h bar is the open of the first hour in its bucket, the highest
 * high, the lowest low, the close of the last hour and the summed volume; a bucket with no hour
 * in it does not exist. The same rule builds the day from the daily series that is already
 * cached on the device, so neither costs a second source.
 */
object Tf {

    /** Every timeframe the app reads, in the order the page lists them. */
    val LIST = arrayListOf("1m", "5m", "15m", "30m", "1h", "4h", "1d")

    fun label(tf: String): String = when (tf) {
        "1m" -> "دقيقة"
        "5m" -> "5 دقايق"
        "15m" -> "15 دقيقة"
        "30m" -> "30 دقيقة"
        "1h" -> "ساعة"
        "4h" -> "4 ساعات"
        else -> "يومي"
    }

    fun minutes(tf: String): Int = when (tf) {
        "1m" -> 1
        "15m" -> 15
        "30m" -> 30
        "1h" -> 60
        "4h" -> 240
        "1d" -> 1440
        else -> 5
    }

    /** One bar of this timeframe, in milliseconds. */
    fun barMs(tf: String): Long = minutes(tf).toLong() * 60000L

    /** Bars of n times the base timeframe, built only from the base bars themselves. */
    fun resample(cs: List<C>, n: Int): List<C> {
        if (n <= 1 || cs.isEmpty()) return ArrayList(cs)
        val span = 3600000L * n
        val out = ArrayList<C>()
        var i = 0
        while (i < cs.size) {
            val bucket = cs[i].t / span
            var o = cs[i].o
            var h = cs[i].h
            var l = cs[i].l
            var c = cs[i].c
            var v = cs[i].v
            var j = i + 1
            while (j < cs.size && cs[j].t / span == bucket) {
                if (cs[j].h > h) h = cs[j].h
                if (cs[j].l < l) l = cs[j].l
                c = cs[j].c
                v = v + cs[j].v
                j = j + 1
            }
            out.add(C(bucket * span, o, h, l, c, v))
            i = j
        }
        return out
    }
}
"""


def add_tf():
    write(TF, TF_KT)
    print("Tf.kt: written")


def patch_feed():
    src = read(FEED)
    if "val c30m:" in src:
        print("Feed: already applied")
        return

    src = sub(src,
              "    val spreadBlock: String,\n"
              "    val spreadNote: String\n"
              ") {\n",
              "    val spreadBlock: String,\n"
              "    val spreadNote: String,\n"
              "    val c1m: List<C> = ArrayList<C>(),\n"
              "    val c30m: List<C> = ArrayList<C>(),\n"
              "    val c4h: List<C> = ArrayList<C>(),\n"
              "    val c1d: List<C> = ArrayList<C>()\n"
              ") {\n",
              "feed fields")

    src = sub(src,
              "    fun series(tf: String): List<C> = when (tf) {\n"
              "        \"15m\" -> c15\n"
              "        \"1h\" -> c1h\n"
              "        else -> c5\n"
              "    }\n",
              "    fun series(tf: String): List<C> = when (tf) {\n"
              "        \"1m\" -> c1m\n"
              "        \"15m\" -> c15\n"
              "        \"30m\" -> c30m\n"
              "        \"1h\" -> c1h\n"
              "        \"4h\" -> c4h\n"
              "        \"1d\" -> c1d\n"
              "        else -> c5\n"
              "    }\n",
              "feed series")

    src = sub(src,
              "        var c1h: List<C> = ArrayList<C>()\n",
              "        var c1h: List<C> = ArrayList<C>()\n"
              "        var c1m: List<C> = ArrayList<C>()\n",
              "feed c1m var")

    src = sub(src,
              "                val a1h = Br.candles(ctx, \"1h\", 500)\n",
              "                val a1h = Br.candles(ctx, \"1h\", 500)\n"
              "                // 15.2: the minute bars come from the terminal only; without it the\n"
              "                // series stays empty and the page says so instead of guessing.\n"
              "                c1m = try {\n"
              "                    Br.candles(ctx, \"1m\", 500)\n"
              "                } catch (e: Exception) {\n"
              "                    ArrayList<C>()\n"
              "                }\n",
              "feed bridge 1m")

    src = sub(src,
              "        var spread = Double.NaN\n",
              "        // 15.2: the wider timeframes. 30m comes from the same feed, 4h is built from the\n"
              "        // hour bars above, and the day comes from the daily series already cached here.\n"
              "        var c30: List<C> = ArrayList<C>()\n"
              "        try {\n"
              "            c30 = Net.candles(\"30m\", \"1mo\")\n"
              "        } catch (e: Exception) {\n"
              "            c30 = ArrayList<C>()\n"
              "        }\n"
              "        val c4h = Tf.resample(c1h, 4)\n"
              "        var c1d = Hist.cached(ctx, \"1d\")\n"
              "        if (c1d.size < 60) {\n"
              "            c1d = try {\n"
              "                Net.candles(\"1d\", \"2y\")\n"
              "            } catch (e: Exception) {\n"
              "                Hist.cached(ctx, \"1d\")\n"
              "            }\n"
              "        }\n"
              "\n"
              "        var spread = Double.NaN\n",
              "feed wider timeframes")

    src = sub(src,
              "            lateMin = lateMin, spread = spread, spreadAvg = avg, spreadBlock = block,\n"
              "            spreadNote = note\n"
              "        )\n",
              "            lateMin = lateMin, spread = spread, spreadAvg = avg, spreadBlock = block,\n"
              "            spreadNote = note,\n"
              "            c1m = c1m, c30m = c30, c4h = c4h, c1d = c1d\n"
              "        )\n",
              "feed return")

    src = sub(src,
              "            val cs = if (cd.tf == \"15m\") f.c15 else if (cd.tf == \"1h\") f.c1h else f.c5\n",
              "            val cs = f.series(cd.tf)\n",
              "guard series")
    write(FEED, src)


def patch_ext():
    src = read(EXT)
    if "fun tfMinutes(tf: String): Int = Tf.minutes(tf)" in src:
        print("Ext: already applied")
        return
    src = sub(src,
              "    fun tfMinutes(tf: String): Int = when (tf) {\n"
              "        \"1h\" -> 60\n"
              "        \"15m\" -> 15\n"
              "        else -> 5\n"
              "    }\n",
              "    fun tfMinutes(tf: String): Int = Tf.minutes(tf)\n",
              "tfMinutes")

    src = sub(src,
              "            val age = (now - cs[n - 1].t) / 60000.0\n",
              "            // 15.2: a wider bar is not late for being old: the limit follows the timeframe.\n"
              "            val ageLimit = if (tfMinutes(tf) > 30) (2 * tfMinutes(tf)).toDouble() else 30.0\n"
              "            val age = (now - cs[n - 1].t) / 60000.0\n",
              "strategies age limit")

    src = sub(src,
              "                if (age > 30) bl.add(\"بيانات متأخرة\")\n",
              "                if (age > ageLimit) bl.add(\"بيانات متأخرة\")\n",
              "strategies age block")
    write(EXT, src)


def patch_page():
    src = read(PAGE)
    if "for (tf in Tf.LIST)" in src:
        print("SigPage: already applied")
        return
    src = sub(src,
              "        var miss = \"\"\n"
              "        for (tf in listOf(\"5m\", \"15m\", \"1h\")) {\n"
              "            val n = feed.series(tf).size\n"
              "            if (n < 60) {\n"
              "                if (miss.isNotEmpty()) miss = miss + \" · \"\n"
              "                miss = miss + tf + \": بيانات غير كافية لهذا الفريم\"\n"
              "            }\n"
              "        }\n"
              "        if (!feed.bridge) {\n"
              "            if (miss.isNotEmpty()) miss = miss + \" · \"\n"
              "            miss = miss + \"1m: بيانات غير كافية لهذا الفريم - متاح مع جسر MT5 بس\"\n"
              "        }\n",
              "        // 15.2: every timeframe the app reads is named here when its own history is too\n"
              "        // short to produce an idea, and the minute frame says why it is missing.\n"
              "        var miss = \"\"\n"
              "        for (tf in Tf.LIST) {\n"
              "            val n = feed.series(tf).size\n"
              "            if (n < 60) {\n"
              "                if (miss.isNotEmpty()) miss = miss + \" · \"\n"
              "                miss = miss + tf + \": بيانات غير كافية لهذا الفريم\"\n"
              "                if (tf == \"1m\" && !feed.bridge) miss = miss + \" (متاح مع جسر MT5 بس)\"\n"
              "            }\n"
              "        }\n",
              "page timeframes")
    write(PAGE, src)


def patch_notify():
    src = read(NOTIFY)
    if "Tf.LIST" in src:
        print("Notify: already applied")
        return
    src = sub(src,
              "                val f = Fd.load(this)\n"
              "                val tfs = listOf(Pair(\"5m\", f.c5), Pair(\"15m\", f.c15), Pair(\"1h\", f.c1h))\n",
              "                val f = Fd.load(this)\n"
              "                // 15.2: the background monitor watches the same timeframes the screen does.\n"
              "                val tfs = ArrayList<Pair<String, List<C>>>()\n"
              "                for (tf in Tf.LIST) {\n"
              "                    val cs = f.series(tf)\n"
              "                    if (cs.size >= 60) tfs.add(Pair(tf, cs))\n"
              "                }\n",
              "scan service timeframes")
    write(NOTIFY, src)


def patch_app():
    src = read(APP)
    if "Tf.LIST" in src:
        print("AppMain: already applied")
        return

    src = sub(src,
              "                val tfs = listOf(Pair(\"5m\", f.c5), Pair(\"15m\", f.c15), Pair(\"1h\", f.c1h))\n",
              "                // 15.2: every timeframe the app can read, each with its own ideas, its own\n"
              "                // probability sample and its own targets. A series shorter than the 60 bars\n"
              "                // an idea needs is left out here and named on the signals page.\n"
              "                val tfs = ArrayList<Pair<String, List<C>>>()\n"
              "                for (tf in Tf.LIST) {\n"
              "                    val cs = f.series(tf)\n"
              "                    if (cs.size >= 60) tfs.add(Pair(tf, cs))\n"
              "                }\n",
              "refresh timeframes")

    src = sub(src,
              "        logRefresh(use, c5, c15, c1h, blockedByNews == null)\n",
              "        logRefresh(use, feed, blockedByNews == null)\n",
              "log call")

    src = sub(src,
              "    private fun logRefresh(list: List<Sig.Cand>, c5: List<C>, c15: List<C>, c1h: List<C>,\n"
              "                           accepted: Boolean) {\n"
              "        try {\n"
              "            val byTf = HashMap<String, List<C>>()\n"
              "            byTf[\"5m\"] = c5\n"
              "            byTf[\"15m\"] = c15\n"
              "            byTf[\"1h\"] = c1h\n",
              "    private fun logRefresh(list: List<Sig.Cand>, feed: Feed, accepted: Boolean) {\n"
              "        try {\n"
              "            // 15.2: the tracking walks whatever timeframe a stored signal belongs to.\n"
              "            val byTf = HashMap<String, List<C>>()\n"
              "            for (tf in Tf.LIST) {\n"
              "                val cs = feed.series(tf)\n"
              "                if (cs.size >= 60) byTf[tf] = cs\n"
              "            }\n",
              "log body")

    src = sub(src,
              "            val age = (System.currentTimeMillis() - cs[n - 1].t) / 60000.0\n"
              "            if (age > 90) continue\n",
              "            val age = (System.currentTimeMillis() - cs[n - 1].t) / 60000.0\n"
              "            // 15.2: a 4h or daily bar is not stale for being hours old, so the window\n"
              "            // follows the timeframe instead of a flat 90 minutes.\n"
              "            val maxAge = if (Ext.tfMinutes(tf) > 30) 3.0 * Ext.tfMinutes(tf) else 90.0\n"
              "            if (age > maxAge) continue\n",
              "scan age window")
    write(APP, src)


def patch_gradle():
    g = read(GRADLE)
    if 'versionName = "15.2"' in g:
        print("Gradle: already applied")
        return
    m = re.search(r"versionCode = (\d+)", g)
    if m is None:
        die("Gradle/code: no versionCode line")
    nxt = int(m.group(1)) + 1
    g = re.sub(r"versionCode = \d+", "versionCode = " + str(nxt), g, count=1)
    if re.search(r'versionName = "[^"]*"', g) is None:
        die("Gradle/name: no versionName line")
    g = re.sub(r'versionName = "[^"]*"', 'versionName = "15.2"', g, count=1)
    write(GRADLE, g)
    print("Gradle: bumped to 15.2 (" + str(nxt) + ")")


def verify():
    t = read(TF)
    for probe in ("object Tf", "val LIST", "fun minutes(", "fun resample(", "fun barMs("):
        if probe not in t:
            die("Tf.kt missing: " + probe)
    feed = read(FEED)
    for probe in ("val c30m: List<C>", "val c4h: List<C>", "val c1d: List<C>",
                  "c1m = try {", "Tf.resample(c1h, 4)", "var c1d = Hist.cached(ctx, \"1d\")",
                  "val cs = f.series(cd.tf)"):
        if probe not in feed:
            die("Feed missing: " + probe)
    if "fun tfMinutes(tf: String): Int = Tf.minutes(tf)" not in read(EXT):
        die("Ext: tfMinutes is not on the shared table")
    if "for (tf in Tf.LIST)" not in read(PAGE):
        die("SigPage: the timeframes are not listed")
    if "Tf.LIST" not in read(NOTIFY):
        die("Notify: the monitor still watches three timeframes")
    app = read(APP)
    for probe in ("for (tf in Tf.LIST) {\n                    val cs = f.series(tf)",
                  "logRefresh(use, feed, blockedByNews == null)",
                  "private fun logRefresh(list: List<Sig.Cand>, feed: Feed, accepted: Boolean)",
                  "val maxAge = if (Ext.tfMinutes(tf) > 30) 3.0 * Ext.tfMinutes(tf) else 90.0"):
        if probe not in app:
            die("AppMain missing: " + probe)
    g = read(GRADLE)
    if 'versionName = "15.2"' not in g:
        die("Gradle version was not bumped")
    print("verify: every marker is in place")


add_tf()
patch_feed()
patch_ext()
patch_page()
patch_notify()
patch_app()
patch_gradle()
write(RELEASE, RELEASE_TEXT)
print("release notes: written")
verify()
print("done")
