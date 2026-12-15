# 15.0 patch: every candidate gets an entry zone and a target zone instead of a single number.
#
# The stop stays one decisive price. The width of a zone comes from the candle's own ATR
# (Zn.HALF_ATR on each side of the computed level) and the entry zone is clipped to the nearest
# swing on each side, so the band sits on real structure instead of a cosmetic fixed number.
# The tracking engine fills an entry when price trades anywhere inside the zone, and a target
# counts as reached when price touches the inner edge of its zone; the stop order and the
# touching-both-is-a-loss rule are unchanged. The chart draws shaded bands instead of lines.
#
# Every anchor must match exactly once; if one does not, the script stops before building.
import io
import re
import sys

APP = "app/src/main/java/ai/goldintel/AppMain.kt"
EXT = "app/src/main/java/ai/goldintel/Ext.kt"
FEED = "app/src/main/java/ai/goldintel/Feed.kt"
LOGS = "app/src/main/java/ai/goldintel/Logs.kt"
PROB = "app/src/main/java/ai/goldintel/Prob.kt"
SNAP = "app/src/main/java/ai/goldintel/Snap.kt"
NOTIFY = "app/src/main/java/ai/goldintel/Notify.kt"
ZONES = "app/src/main/java/ai/goldintel/Zones.kt"
GRADLE = "app/build.gradle.kts"
RELEASE = "RELEASE-15.0.md"

RELEASE_TEXT = """# Gold Intel 15.0 — مناطق الدخول والأهداف

النسخة 15.0 · versionCode جديد · مبني من نفس الشجرة.

## الجديد

- كل توصية بقى ليها **منطقة دخول** بدل رقم واحد: عرضها من ATR نفسه (0.15 ATR على كل جانب)،
  ومقصوصة على أقرب قمة فوق السعر وأقرب قاع تحته، يعني الشريط واقف على بنية حقيقية.
- كل هدف بقى **منطقة هدف** بنفس القاعدة (الهدف ± 0.15 ATR)، والرقم الأوسط هو نفس الرقم المحسوب
  اللي كان بيظهر قبل كده — مفيش هدف ولا وقف ولا سكور اتغير.
- تتبع الصفقات: الدخول بيتحسب **ملموس** لما السعر يتداول في أي مكان جوه منطقة الدخول، والهدف
  بيتحسب **واصل** لما السعر يلمس الحد الداخلي لمنطقة الهدف (الحد اللي السعر يوصله الأول).
  منطق الوقف زي ما هو، و«لمس الوقف والهدف في نفس الشمعة = خسارة» زي ما هو.
- الاحتمال التاريخي بيرمي على نفس الحدود الجديدة، فأرقامه بتتحسب على نفس القاعدة اللي الكارت بيعرضها.
- الشارت بيرسم المناطق كأشرطة مظللة بدل الخطوط المتقطعة، وخط الوقف فضل خط واحد واضح.

## العرض

«منطقة الدخول 3718.40 – 3722.00 · الوسط 3720.20»، والهدف الأول والتاني والتالت بنفس الشكل،
والرقم الأوسط ظاهر جنب كل منطقة.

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


ZONES_KT = """package ai.goldintel

/**
 * 15.0: the zones a candidate is traded from.
 *
 * A level on its own is a number nobody can fill. Every candidate now carries an entry zone and
 * one zone per target, while the stop stays a single decisive price. The width comes from the
 * candle's own ATR, never from a fixed cosmetic number: HALF_ATR of the ATR on each side of the
 * computed level. The entry zone is clipped to the nearest swing on each side, so the band sits
 * on real structure instead of hanging in the middle of nowhere.
 *
 * The midpoint is always the number the engines computed. Nothing here changes a target, a stop,
 * the score or the 0.2/0.5/1% spacing: it only says where around that number the trade lives.
 */
object Zn {

    /** Half the width of a zone, in ATR. One constant for the entry and for every target. */
    const val HALF_ATR = 0.15

    data class B(val lo: Double, val hi: Double) {
        val ok: Boolean get() = !lo.isNaN() && !hi.isNaN() && hi > lo
        val mid: Double get() = (lo + hi) / 2.0
    }

    fun none(): B = B(Double.NaN, Double.NaN)

    /** The nearest swing high above the price and swing low below it, on the same 3-bar rule. */
    data class Lv(val above: Double, val below: Double)

    fun levels(cs: List<C>, price: Double): Lv {
        var above = Double.NaN
        var below = Double.NaN
        val n = cs.size
        if (n < 12 || price.isNaN()) return Lv(above, below)
        var k = 3
        while (k < n - 3) {
            var isHi = true
            var isLo = true
            var j = k - 3
            while (j <= k + 3) {
                if (j != k) {
                    if (cs[j].h >= cs[k].h) isHi = false
                    if (cs[j].l <= cs[k].l) isLo = false
                }
                j = j + 1
            }
            if (isHi && cs[k].h > price && (above.isNaN() || cs[k].h < above)) above = cs[k].h
            if (isLo && cs[k].l < price && (below.isNaN() || cs[k].l > below)) below = cs[k].l
            k = k + 1
        }
        return Lv(above, below)
    }

    /** A band of HALF_ATR on each side of the level, clipped to the nearest structure each side. */
    fun band(level: Double, atr: Double, above: Double, below: Double): B {
        if (level.isNaN() || atr.isNaN() || atr <= 0.0) return none()
        val w = HALF_ATR * atr
        var hi = level + w
        var lo = level - w
        if (!above.isNaN() && above > level && above < hi) hi = above
        if (!below.isNaN() && below < level && below > lo) lo = below
        if (!(hi > lo)) return none()
        return B(lo, hi)
    }

    /** A target zone: the same width rule on both sides, so its inner edge is a fixed price. */
    fun target(level: Double, atr: Double): B {
        if (level.isNaN() || atr.isNaN() || atr <= 0.0) return none()
        val w = HALF_ATR * atr
        return B(level - w, level + w)
    }

    /** The edge of a target zone price reaches first: the low for a buy, the high for a sell. */
    fun inner(b: B, buy: Boolean, fallback: Double): Double {
        if (!b.ok) return fallback
        return if (buy) b.lo else b.hi
    }

    /** «3718.40 – 3722.00 · الوسط 3720.20», or the single number when there is no band. */
    fun line(lo: Double, hi: Double, mid: Double): String {
        if (lo.isNaN() || hi.isNaN() || !(hi > lo)) return fmt(mid)
        return fmt(lo) + " – " + fmt(hi) + " · الوسط " + fmt(mid)
    }

    /** The same band without the word, for a list where one line carries three of them. */
    fun compact(lo: Double, hi: Double, mid: Double): String {
        if (lo.isNaN() || hi.isNaN() || !(hi > lo)) return fmt(mid)
        return fmt(lo) + " – " + fmt(hi)
    }
}
"""


def add_zones():
    write(ZONES, ZONES_KT)
    print("Zones.kt: written")


# ------------------------------------------------------------------ AppMain.kt

def patch_app():
    src = read(APP)
    if "val entryLo: Double = Double.NaN" in src:
        print("AppMain: already applied")
        return

    src = sub(src,
              "                    val avail: Int = 0, val forCount: Int = 0, val againstCount: Int = 0)\n",
              "                    val avail: Int = 0, val forCount: Int = 0, val againstCount: Int = 0,\n"
              "                    val entryLo: Double = Double.NaN, val entryHi: Double = Double.NaN,\n"
              "                    val tp1Lo: Double = Double.NaN, val tp1Hi: Double = Double.NaN,\n"
              "                    val tp2Lo: Double = Double.NaN, val tp2Hi: Double = Double.NaN,\n"
              "                    val tp3Lo: Double = Double.NaN, val tp3Hi: Double = Double.NaN)\n",
              "cand zones")

    src = sub(src,
              "            val pd = if (price > (rHigh + rLow) / 2) \"premium\" else \"discount\"\n",
              "            val pd = if (price > (rHigh + rLow) / 2) \"premium\" else \"discount\"\n"
              "            // 15.0: one structure read per timeframe, used by both directions.\n"
              "            val zlv = Zn.levels(cs, price)\n",
              "scan levels")

    src = sub(src,
              "                    avail = wres.avail, forCount = wres.forCount,\n"
              "                    againstCount = wres.againstCount))\n",
              "                    avail = wres.avail, forCount = wres.forCount,\n"
              "                    againstCount = wres.againstCount,\n"
              "                    entryLo = Zn.band(price, a, zlv.above, zlv.below).lo,\n"
              "                    entryHi = Zn.band(price, a, zlv.above, zlv.below).hi,\n"
              "                    tp1Lo = Zn.target(tp1, a).lo, tp1Hi = Zn.target(tp1, a).hi,\n"
              "                    tp2Lo = Zn.target(tp2, a).lo, tp2Hi = Zn.target(tp2, a).hi,\n"
              "                    tp3Lo = Zn.target(tp3, a).lo, tp3Hi = Zn.target(tp3, a).hi))\n",
              "scan zones")

    src = sub(src,
              "    private val chip = Paint().apply { isAntiAlias = true }\n",
              "    private val chip = Paint().apply { isAntiAlias = true }\n"
              "\n"
              "    /** 15.0: the shaded fill of an entry or target zone. */\n"
              "    private val bandFill = Paint().apply {\n"
              "        isAntiAlias = true\n"
              "        style = Paint.Style.FILL\n"
              "    }\n"
              "\n"
              "    private var sEntryLo = Double.NaN\n"
              "    private var sEntryHi = Double.NaN\n"
              "    private var sTp1Lo = Double.NaN\n"
              "    private var sTp1Hi = Double.NaN\n"
              "    private var sTp2Lo = Double.NaN\n"
              "    private var sTp2Hi = Double.NaN\n"
              "    private var sTp3Lo = Double.NaN\n"
              "    private var sTp3Hi = Double.NaN\n",
              "chart zone fields")

    src = sub(src,
              "        sDir = dir\n"
              "        sScore = score\n"
              "        invalidate()\n"
              "    }\n",
              "        sDir = dir\n"
              "        sScore = score\n"
              "        invalidate()\n"
              "    }\n"
              "\n"
              "    /** 15.0: the zones of the same candidate, drawn as shaded bands over the candles. */\n"
              "    fun setZones(entryLo: Double?, entryHi: Double?, tp1Lo: Double?, tp1Hi: Double?,\n"
              "                 tp2Lo: Double?, tp2Hi: Double?, tp3Lo: Double?, tp3Hi: Double?) {\n"
              "        sEntryLo = entryLo ?: Double.NaN\n"
              "        sEntryHi = entryHi ?: Double.NaN\n"
              "        sTp1Lo = tp1Lo ?: Double.NaN\n"
              "        sTp1Hi = tp1Hi ?: Double.NaN\n"
              "        sTp2Lo = tp2Lo ?: Double.NaN\n"
              "        sTp2Hi = tp2Hi ?: Double.NaN\n"
              "        sTp3Lo = tp3Lo ?: Double.NaN\n"
              "        sTp3Hi = tp3Hi ?: Double.NaN\n"
              "        invalidate()\n"
              "    }\n",
              "chart setZones")

    src = sub(src,
              "        level(canvas, w, hh, lo, span, sEntry, Th.ACC, \"E\")\n"
              "        level(canvas, w, hh, lo, span, sStop, Th.DN, \"SL\")\n"
              "        level(canvas, w, hh, lo, span, sTp1, Th.UP, \"TP1\")\n"
              "        level(canvas, w, hh, lo, span, sTp2, Th.UP, \"TP2\")\n"
              "        level(canvas, w, hh, lo, span, sTp3, Th.UP, \"TP3\")\n",
              "        // 15.0: the entry and every target are bands; the stop stays one decisive line.\n"
              "        zone(canvas, w, hh, lo, span, sEntryLo, sEntryHi, sEntry, Th.ACC, \"دخول\")\n"
              "        level(canvas, w, hh, lo, span, sStop, Th.DN, \"SL\")\n"
              "        zone(canvas, w, hh, lo, span, sTp1Lo, sTp1Hi, sTp1, Th.UP, \"هدف 1\")\n"
              "        zone(canvas, w, hh, lo, span, sTp2Lo, sTp2Hi, sTp2, Th.UP, \"هدف 2\")\n"
              "        zone(canvas, w, hh, lo, span, sTp3Lo, sTp3Hi, sTp3, Th.UP, \"هدف 3\")\n",
              "chart bands")

    src = sub(src,
              "    private fun level(canvas: Canvas, w: Float, hgt: Float, lo: Double, span: Double,\n",
              "    /**\n"
              "     * 15.0: one zone as a shaded band on the same price-to-y mapping as everything else,\n"
              "     * with a hairline at the midpoint number. A candidate stored before the zones has no\n"
              "     * band and falls back to the single dashed line it always had.\n"
              "     */\n"
              "    private fun zone(canvas: Canvas, w: Float, hgt: Float, lo: Double, span: Double,\n"
              "                     zLo: Double, zHi: Double, mid: Double?, color: Int, name: String) {\n"
              "        if (mid == null || mid.isNaN()) return\n"
              "        if (zLo.isNaN() || zHi.isNaN() || !(zHi > zLo)) {\n"
              "            level(canvas, w, hgt, lo, span, mid, color, name)\n"
              "            return\n"
              "        }\n"
              "        val yTop = yv(zHi, lo, span, hgt)\n"
              "        val yBot = yv(zLo, lo, span, hgt)\n"
              "        bandFill.color = (color and 0x00FFFFFF) or 0x33000000\n"
              "        canvas.drawRect(0f, yTop, w, yBot, bandFill)\n"
              "        val ym = yv(mid, lo, span, hgt)\n"
              "        dash.color = color\n"
              "        canvas.drawLine(0f, ym, w, ym, dash)\n"
              "        tag.color = color\n"
              "        canvas.drawText(name + \" \" + fmt(zLo) + \" – \" + fmt(zHi), 4f * dens,\n"
              "            ty(ym - 3f * dens, hgt), tag)\n"
              "    }\n"
              "\n"
              "    private fun level(canvas: Canvas, w: Float, hgt: Float, lo: Double, span: Double,\n",
              "chart zone drawing")

    src = sub(src,
              "            chart.setSignal(c.entry, c.stop, c.tp1, c.tp2, c.tp3, c.dir, c.score)\n",
              "            chart.setSignal(c.entry, c.stop, c.tp1, c.tp2, c.tp3, c.dir, c.score)\n"
              "            chart.setZones(c.entryLo, c.entryHi, c.tp1Lo, c.tp1Hi,\n"
              "                c.tp2Lo, c.tp2Hi, c.tp3Lo, c.tp3Hi)\n",
              "top card zones")

    old_cand = ("    private fun candidateText(c: Sig.Cand): String {\n"
                "        val sb = StringBuilder()\n"
                "        sb.append(\"دخول \").append(fmt(c.entry)).append(\" · وقف \").append(fmt(c.stop))\n"
                "        sb.append(\" (\").append(fmt(abs(c.entry - c.stop))).append(\" نقطة)\\n\")\n"
                "        sb.append(ltr(\"TP1 \" + fmt(c.tp1) + \" (\" + Tune.TP1_LABEL + \")\"))\n"
                "        sb.append(\" في \").append(c.eta1).append(\"\\n\")\n"
                "        sb.append(ltr(\"TP2 \" + fmt(c.tp2) + \" (\" + Tune.TP2_LABEL + \")\"))\n"
                "        sb.append(\" في \").append(c.eta2).append(\"\\n\")\n"
                "        sb.append(ltr(\"TP3 \" + fmt(c.tp3) + \" (\" + Tune.TP3_LABEL + \")\"))\n"
                "        sb.append(\" في \").append(c.eta3).append(\"\\n\")\n"
                "        sb.append(\"عائد/مخاطرة \").append(fmt(c.rr)).append(\" · الجودة \")"
                ".append(c.score).append(\"/100\")\n"
                "        return sb.toString()\n"
                "    }\n")
    new_cand = ("    private fun candidateText(c: Sig.Cand): String {\n"
                "        val sb = StringBuilder()\n"
                "        sb.append(\"منطقة الدخول \").append(Zn.line(c.entryLo, c.entryHi, c.entry))\n"
                "        sb.append(\"\\nوقف \").append(fmt(c.stop))\n"
                "        sb.append(\" (\").append(fmt(abs(c.entry - c.stop))).append(\" نقطة)\\n\")\n"
                "        sb.append(ltr(\"TP1 \" + Tune.TP1_LABEL + \" · \"))\n"
                "        sb.append(\"منطقة الهدف الأول \").append(Zn.line(c.tp1Lo, c.tp1Hi, c.tp1))\n"
                "        sb.append(\" · في \").append(c.eta1).append(\"\\n\")\n"
                "        sb.append(ltr(\"TP2 \" + Tune.TP2_LABEL + \" · \"))\n"
                "        sb.append(\"منطقة الهدف التاني \").append(Zn.line(c.tp2Lo, c.tp2Hi, c.tp2))\n"
                "        sb.append(\" · في \").append(c.eta2).append(\"\\n\")\n"
                "        sb.append(ltr(\"TP3 \" + Tune.TP3_LABEL + \" · \"))\n"
                "        sb.append(\"منطقة الهدف التالت \").append(Zn.line(c.tp3Lo, c.tp3Hi, c.tp3))\n"
                "        sb.append(\" · في \").append(c.eta3).append(\"\\n\")\n"
                "        sb.append(\"عائد/مخاطرة \").append(fmt(c.rr)).append(\" · الجودة \")"
                ".append(c.score).append(\"/100\")\n"
                "        return sb.toString()\n"
                "    }\n")
    src = sub(src, old_cand, new_cand, "candidate text")

    src = sub(src,
              "            sb.append(\"\\n   دخول \").append(fmt(cd.entry)).append(\" · وقف \")"
              ".append(fmt(cd.stop))\n"
              "            sb.append(\"\\n   TP1 \").append(fmt(cd.tp1)).append(\" في \").append(cd.eta1)\n"
              "            sb.append(\" | TP2 \").append(fmt(cd.tp2)).append(\" في \").append(cd.eta2)\n"
              "            sb.append(\" | TP3 \").append(fmt(cd.tp3)).append(\" في \").append(cd.eta3)\n",
              "            sb.append(\"\\n   دخول \")\n"
              "                .append(Zn.compact(cd.entryLo, cd.entryHi, cd.entry))\n"
              "            sb.append(\" · وقف \").append(fmt(cd.stop))\n"
              "            sb.append(\"\\n   هدف 1 \")\n"
              "                .append(Zn.compact(cd.tp1Lo, cd.tp1Hi, cd.tp1))\n"
              "            sb.append(\" في \").append(cd.eta1)\n"
              "            sb.append(\" | هدف 2 \")\n"
              "                .append(Zn.compact(cd.tp2Lo, cd.tp2Hi, cd.tp2))\n"
              "            sb.append(\" في \").append(cd.eta2)\n"
              "            sb.append(\" | هدف 3 \")\n"
              "                .append(Zn.compact(cd.tp3Lo, cd.tp3Hi, cd.tp3))\n"
              "            sb.append(\" في \").append(cd.eta3)\n",
              "list zones")

    write(APP, src)


# ------------------------------------------------------------------ Ext.kt

def patch_ext():
    src = read(EXT)
    if "zlv" in src:
        print("Ext: already applied")
        return

    src = sub(src,
              "            val hi = bar.hi\n"
              "            val lo = bar.lo\n"
              "            val age = (now - cs[n - 1].t) / 60000.0\n",
              "            val hi = bar.hi\n"
              "            val lo = bar.lo\n"
              "            // 15.0: one structure read per timeframe, used by every idea on this bar.\n"
              "            val zlv = Zn.levels(cs, price)\n"
              "            val age = (now - cs[n - 1].t) / 60000.0\n",
              "strategies levels")

    src = sub(src,
              "                val rr = abs(tp1 - price) / risk\n",
              "                val rr = abs(tp1 - price) / risk\n"
              "                val ez = Zn.band(price, a, zlv.above, zlv.below)\n"
              "                val z1 = Zn.target(tp1, a)\n"
              "                val z2 = Zn.target(tp2, a)\n"
              "                val z3 = Zn.target(tp3, a)\n",
              "strategies zones")

    src = sub(src,
              "                    avail = wres.avail, forCount = wres.forCount,\n"
              "                    againstCount = wres.againstCount))\n",
              "                    avail = wres.avail, forCount = wres.forCount,\n"
              "                    againstCount = wres.againstCount,\n"
              "                    entryLo = ez.lo, entryHi = ez.hi,\n"
              "                    tp1Lo = z1.lo, tp1Hi = z1.hi,\n"
              "                    tp2Lo = z2.lo, tp2Hi = z2.hi,\n"
              "                    tp3Lo = z3.lo, tp3Hi = z3.hi))\n",
              "strategies cand zones")
    write(EXT, src)


# ------------------------------------------------------------------ Feed.kt (the guard)

def patch_feed():
    src = read(FEED)
    if "cd.entryLo" in src:
        print("Feed: already applied")
        return
    src = sub(src,
              "                avail = cd.avail, forCount = cd.forCount, againstCount = cd.againstCount\n"
              "            ))\n",
              "                avail = cd.avail, forCount = cd.forCount, againstCount = cd.againstCount,\n"
              "                entryLo = cd.entryLo, entryHi = cd.entryHi,\n"
              "                tp1Lo = cd.tp1Lo, tp1Hi = cd.tp1Hi,\n"
              "                tp2Lo = cd.tp2Lo, tp2Hi = cd.tp2Hi,\n"
              "                tp3Lo = cd.tp3Lo, tp3Hi = cd.tp3Hi\n"
              "            ))\n",
              "guard zones")
    write(FEED, src)


# ------------------------------------------------------------------ Logs.kt

def patch_logs():
    src = read(LOGS)
    if "val entryLo: Double = Double.NaN" in src:
        print("Logs: already applied")
        return

    src = sub(src,
              "    var state: String,\n"
              "    var entryTouched: Boolean\n"
              ")\n",
              "    var state: String,\n"
              "    var entryTouched: Boolean,\n"
              "    // 15.0: the zones this signal was issued with. A record stored before them has none\n"
              "    // and keeps the single-price rule it was created under.\n"
              "    val entryLo: Double = Double.NaN,\n"
              "    val entryHi: Double = Double.NaN,\n"
              "    val tp1Lo: Double = Double.NaN,\n"
              "    val tp1Hi: Double = Double.NaN,\n"
              "    val tp2Lo: Double = Double.NaN,\n"
              "    val tp2Hi: Double = Double.NaN,\n"
              "    val tp3Lo: Double = Double.NaN,\n"
              "    val tp3Hi: Double = Double.NaN\n"
              ")\n",
              "sigrec zones")

    src = sub(src,
              "                        o.optBoolean(\"entryTouched\", false)\n"
              "                    ))\n",
              "                        o.optBoolean(\"entryTouched\", false),\n"
              "                        o.optDouble(\"entryLo\", Double.NaN),\n"
              "                        o.optDouble(\"entryHi\", Double.NaN),\n"
              "                        o.optDouble(\"tp1Lo\", Double.NaN),\n"
              "                        o.optDouble(\"tp1Hi\", Double.NaN),\n"
              "                        o.optDouble(\"tp2Lo\", Double.NaN),\n"
              "                        o.optDouble(\"tp2Hi\", Double.NaN),\n"
              "                        o.optDouble(\"tp3Lo\", Double.NaN),\n"
              "                        o.optDouble(\"tp3Hi\", Double.NaN)\n"
              "                    ))\n",
              "sigrec load")

    src = sub(src,
              "            o.put(\"entryTouched\", s.entryTouched)\n",
              "            o.put(\"entryTouched\", s.entryTouched)\n"
              "            o.put(\"entryLo\", s.entryLo)\n"
              "            o.put(\"entryHi\", s.entryHi)\n"
              "            o.put(\"tp1Lo\", s.tp1Lo)\n"
              "            o.put(\"tp1Hi\", s.tp1Hi)\n"
              "            o.put(\"tp2Lo\", s.tp2Lo)\n"
              "            o.put(\"tp2Hi\", s.tp2Hi)\n"
              "            o.put(\"tp3Lo\", s.tp3Lo)\n"
              "            o.put(\"tp3Hi\", s.tp3Hi)\n",
              "sigrec save")

    old_decide = ("    private fun decide(s: SigRec, cs: List<C>): Pair<String, Boolean> {\n"
                  "        val buy = s.dir == \"buy\"\n"
                  "        var touched = false\n"
                  "        var seen = false\n"
                  "        var state = \"\"\n"
                  "        for (k in cs) {\n"
                  "            if (k.t <= s.createdAt) continue\n"
                  "            seen = true\n"
                  "            if (s.entry > 0) {\n"
                  "                if (buy && k.l <= s.entry) touched = true\n"
                  "                if (!buy && k.h >= s.entry) touched = true\n"
                  "            }\n"
                  "            val hitStop = if (buy) k.l <= s.stop else k.h >= s.stop\n"
                  "            if (hitStop) {\n"
                  "                state = \"stop\"\n"
                  "                break\n"
                  "            }\n"
                  "            var tgt = \"\"\n"
                  "            if (buy) {\n"
                  "                if (s.tp3 > 0 && k.h >= s.tp3) tgt = \"tp3\"\n"
                  "                else if (s.tp2 > 0 && k.h >= s.tp2) tgt = \"tp2\"\n"
                  "                else if (s.tp1 > 0 && k.h >= s.tp1) tgt = \"tp1\"\n"
                  "            } else {\n"
                  "                if (s.tp3 > 0 && k.l <= s.tp3) tgt = \"tp3\"\n"
                  "                else if (s.tp2 > 0 && k.l <= s.tp2) tgt = \"tp2\"\n"
                  "                else if (s.tp1 > 0 && k.l <= s.tp1) tgt = \"tp1\"\n"
                  "            }\n")
    new_decide = ("    private fun decide(s: SigRec, cs: List<C>): Pair<String, Boolean> {\n"
                  "        val buy = s.dir == \"buy\"\n"
                  "        var touched = false\n"
                  "        var seen = false\n"
                  "        var state = \"\"\n"
                  "        // 15.0: the entry is filled when a bar trades anywhere inside its zone, and a\n"
                  "        // target is reached on the inner edge of its zone, the side price gets to first.\n"
                  "        val zoned = !s.entryLo.isNaN() && !s.entryHi.isNaN()\n"
                  "        val g1 = Zn.inner(Zn.B(s.tp1Lo, s.tp1Hi), buy, s.tp1)\n"
                  "        val g2 = Zn.inner(Zn.B(s.tp2Lo, s.tp2Hi), buy, s.tp2)\n"
                  "        val g3 = Zn.inner(Zn.B(s.tp3Lo, s.tp3Hi), buy, s.tp3)\n"
                  "        for (k in cs) {\n"
                  "            if (k.t <= s.createdAt) continue\n"
                  "            seen = true\n"
                  "            if (s.entry > 0) {\n"
                  "                if (zoned) {\n"
                  "                    if (k.h >= s.entryLo && k.l <= s.entryHi) touched = true\n"
                  "                } else {\n"
                  "                    if (buy && k.l <= s.entry) touched = true\n"
                  "                    if (!buy && k.h >= s.entry) touched = true\n"
                  "                }\n"
                  "            }\n"
                  "            val hitStop = if (buy) k.l <= s.stop else k.h >= s.stop\n"
                  "            if (hitStop) {\n"
                  "                state = \"stop\"\n"
                  "                break\n"
                  "            }\n"
                  "            var tgt = \"\"\n"
                  "            if (buy) {\n"
                  "                if (s.tp3 > 0 && k.h >= g3) tgt = \"tp3\"\n"
                  "                else if (s.tp2 > 0 && k.h >= g2) tgt = \"tp2\"\n"
                  "                else if (s.tp1 > 0 && k.h >= g1) tgt = \"tp1\"\n"
                  "            } else {\n"
                  "                if (s.tp3 > 0 && k.l <= g3) tgt = \"tp3\"\n"
                  "                else if (s.tp2 > 0 && k.l <= g2) tgt = \"tp2\"\n"
                  "                else if (s.tp1 > 0 && k.l <= g1) tgt = \"tp1\"\n"
                  "            }\n")
    src = sub(src, old_decide, new_decide, "decide zones")

    src = sub(src,
              "                sigs.add(SigRec(id, now, cd.tf, cd.dir, strat, cd.entry, cd.stop,\n"
              "                    cd.tp1, cd.tp2, cd.tp3, cd.score, PENDING, false))\n",
              "                sigs.add(SigRec(id, now, cd.tf, cd.dir, strat, cd.entry, cd.stop,\n"
              "                    cd.tp1, cd.tp2, cd.tp3, cd.score, PENDING, false,\n"
              "                    cd.entryLo, cd.entryHi, cd.tp1Lo, cd.tp1Hi,\n"
              "                    cd.tp2Lo, cd.tp2Hi, cd.tp3Lo, cd.tp3Hi))\n",
              "record zones")

    src = sub(src,
              "            sb.append(\" · دخول \").append(fmt(s.entry))\n",
              "            sb.append(\" · دخول \").append(Zn.compact(s.entryLo, s.entryHi, s.entry))\n",
              "track zones")
    write(LOGS, src)


# ------------------------------------------------------------------ Prob.kt

def patch_prob():
    src = read(PROB)
    if "Zn.HALF_ATR" in src:
        print("Prob: already applied")
        return
    src = sub(src,
              "            val tp1 = Tune.tp1(entry, buy)\n"
              "            val tp2 = Tune.tp2(entry, buy)\n"
              "            val tp3 = Tune.tp3(entry, buy)\n",
              "            val tp1m = Tune.tp1(entry, buy)\n"
              "            val tp2m = Tune.tp2(entry, buy)\n"
              "            val tp3m = Tune.tp3(entry, buy)\n"
              "            // 15.0: a target counts as reached on the inner edge of its zone, the same\n"
              "            // edge the live tracking waits for, and the gain counted is that edge.\n"
              "            val zw = Zn.HALF_ATR * a\n"
              "            val tp1 = if (buy) tp1m - zw else tp1m + zw\n"
              "            val tp2 = if (buy) tp2m - zw else tp2m + zw\n"
              "            val tp3 = if (buy) tp3m - zw else tp3m + zw\n",
              "prob inner edges")
    write(PROB, src)


# ------------------------------------------------------------------ Snap.kt

def patch_snap():
    src = read(SNAP)
    if "Zn.compact" in src:
        print("Snap: already applied")
        return
    src = sub(src,
              "        sb.append(\"   دخول \").append(fmt(cd.entry)).append(\" · وقف \").append(fmt(cd.stop))\n"
              "        sb.append(\" · TP1 \").append(fmt(cd.tp1)).append(\" · TP2 \").append(fmt(cd.tp2))\n"
              "        sb.append(\" · TP3 \").append(fmt(cd.tp3)).append(\"\\n\")\n",
              "        sb.append(\"   منطقة الدخول \")\n"
              "            .append(Zn.compact(cd.entryLo, cd.entryHi, cd.entry)).append(\"\\n\")\n"
              "        sb.append(\"   وقف \").append(fmt(cd.stop))\n"
              "        sb.append(\" · هدف 1 \").append(Zn.compact(cd.tp1Lo, cd.tp1Hi, cd.tp1))\n"
              "        sb.append(\" · هدف 2 \").append(Zn.compact(cd.tp2Lo, cd.tp2Hi, cd.tp2))\n"
              "        sb.append(\" · هدف 3 \").append(Zn.compact(cd.tp3Lo, cd.tp3Hi, cd.tp3))\n"
              "            .append(\"\\n\")\n",
              "snap zones")
    write(SNAP, src)


# ------------------------------------------------------------------ Notify.kt

def patch_notify():
    src = read(NOTIFY)
    if "Zn.compact" in src:
        print("Notify: already applied")
        return
    src = sub(src,
              "        var text = \"دخول \" + fmt(pick.entry) + \" · وقف \" + fmt(pick.stop) +\n"
              "            \" · TP1 \" + fmt(pick.tp1) + \" · جودة \" + pick.score + \"/100\"\n",
              "        var text = \"منطقة الدخول \" + Zn.compact(pick.entryLo, pick.entryHi, pick.entry) +\n"
              "            \" · وقف \" + fmt(pick.stop) +\n"
              "            \" · هدف 1 \" + Zn.compact(pick.tp1Lo, pick.tp1Hi, pick.tp1) +\n"
              "            \" · جودة \" + pick.score + \"/100\"\n",
              "notify zones")
    write(NOTIFY, src)


# ------------------------------------------------------------------ gradle

def patch_gradle():
    g = read(GRADLE)
    if 'versionName = "15.0"' in g:
        print("Gradle: already applied")
        return
    m = re.search(r"versionCode = (\d+)", g)
    if m is None:
        die("Gradle/code: no versionCode line")
    nxt = int(m.group(1)) + 1
    g = re.sub(r"versionCode = \d+", "versionCode = " + str(nxt), g, count=1)
    if re.search(r'versionName = "[^"]*"', g) is None:
        die("Gradle/name: no versionName line")
    g = re.sub(r'versionName = "[^"]*"', 'versionName = "15.0"', g, count=1)
    write(GRADLE, g)
    print("Gradle: bumped to 15.0 (" + str(nxt) + ")")


def verify():
    z = read(ZONES)
    for probe in ("object Zn", "const val HALF_ATR = 0.15", "fun band(",
                  "fun target(", "fun inner(", "fun line(", "fun compact("):
        if probe not in z:
            die("Zones.kt missing: " + probe)
    app = read(APP)
    for probe in ("val entryLo: Double = Double.NaN", "fun setZones(",
                  "zone(canvas, w, hh, lo, span, sEntryLo, sEntryHi, sEntry, Th.ACC",
                  "chart.setZones(c.entryLo", "منطقة الدخول",
                  "bandFill.color = (color and 0x00FFFFFF) or 0x33000000"):
        if probe not in app:
            die("AppMain missing: " + probe)
    ext = read(EXT)
    for probe in ("val zlv = Zn.levels(cs, price)",
                  "val ez = Zn.band(price, a, zlv.above, zlv.below)"):
        if probe not in ext:
            die("Ext missing: " + probe)
    if "entryLo = cd.entryLo" not in read(FEED):
        die("Feed: guard does not carry the zones")
    lg = read(LOGS)
    for probe in ("val entryLo: Double = Double.NaN", "val zoned = !s.entryLo.isNaN()",
                  "Zn.inner(Zn.B(s.tp1Lo, s.tp1Hi), buy, s.tp1)"):
        if probe not in lg:
            die("Logs missing: " + probe)
    if "Zn.HALF_ATR * a" not in read(PROB):
        die("Prob: inner edges are not in the walk")
    if "Zn.compact" not in read(SNAP) or "Zn.compact" not in read(NOTIFY):
        die("Snap or Notify does not print the zones")
    g = read(GRADLE)
    if 'versionName = "15.0"' not in g:
        die("Gradle version was not bumped")
    print("verify: every marker is in place")


add_zones()
patch_app()
patch_ext()
patch_feed()
patch_logs()
patch_prob()
patch_snap()
patch_notify()
patch_gradle()
write(RELEASE, RELEASE_TEXT)
print("release notes: written")
verify()
print("done")
