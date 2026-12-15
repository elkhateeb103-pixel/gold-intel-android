package ai.goldintel

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * 13.0: sixteen more formations, all read from the same 3-bar swing rule the text analysis
 * already uses, with their boundaries printed so the reading can be checked on the chart.
 * Each one ends with «✓ مكسور» when the newest close is outside its boundary, or «لسه» while
 * it is still inside. Nothing is drawn, scored or guessed here.
 */
object Pat3 {

    data class PV(val i: Int, val price: Double, val high: Boolean)

    private fun pivots(cs: List<C>): List<PV> {
        val out = ArrayList<PV>()
        val n = cs.size
        var k = 3
        while (k < n - 3) {
            var hh = true
            var ll = true
            var j = k - 3
            while (j <= k + 3) {
                if (j != k) {
                    if (cs[j].h >= cs[k].h) hh = false
                    if (cs[j].l <= cs[k].l) ll = false
                }
                j = j + 1
            }
            if (hh) out.add(PV(k, cs[k].h, true))
            if (ll) out.add(PV(k, cs[k].l, false))
            k = k + 1
        }
        return out
    }

    fun patterns(cs: List<C>, atr: Double): List<String> {
        val out = ArrayList<String>()
        val n = cs.size
        if (n < 40 || atr.isNaN() || atr <= 0.0) return out
        val p = pivots(cs)
        val highs = p.filter { it.high }
        val lows = p.filter { !it.high }
        val last = cs[n - 1].c
        val tol = 0.25 * atr

        // 1 and 2) broadening top and broadening bottom.
        if (highs.size >= 3 && lows.size >= 3) {
            val h1 = highs[highs.size - 3]
            val h2 = highs[highs.size - 2]
            val h3 = highs[highs.size - 1]
            val l1 = lows[lows.size - 3]
            val l2 = lows[lows.size - 2]
            val l3 = lows[lows.size - 1]
            if (h3.price > h2.price && h2.price > h1.price &&
                l3.price < l2.price && l2.price < l1.price) {
                out.add("قمة عريضة - قمم صاعدة وقيعان هابطة")
            }
            if (h3.price < h2.price && h2.price < h1.price &&
                l3.price > l2.price && l2.price > l1.price) {
                out.add("قاع عريض - قمم هابطة وقيعان صاعدة")
            }
        }

        // 3) diamond: the last two swings converge after a wide range.
        if (highs.size >= 2 && lows.size >= 2) {
            val hA = highs[highs.size - 2]
            val hB = highs[highs.size - 1]
            val lA = lows[lows.size - 2]
            val lB = lows[lows.size - 1]
            if (hB.price < hA.price && lB.price > lA.price && (hA.price - lA.price) > 2.0 * atr) {
                out.add("الماس - توسع ثم تقارب، حد علوي " + fmt(hB.price) +
                    " وسفلي " + fmt(lB.price))
            }
        }

        // 4 and 5) the two triangles, this time confirmed by volume.
        val vr = Ext.volRatio(cs, 20)
        if (highs.size >= 2 && lows.size >= 2) {
            val hA = highs[highs.size - 2]
            val hB = highs[highs.size - 1]
            val lA = lows[lows.size - 2]
            val lB = lows[lows.size - 1]
            if (abs(hB.price - hA.price) <= tol && lB.price > lA.price && !vr.isNaN() && vr > 1.2) {
                val note = if (last > hB.price) "✓ مكسور" else "لسه"
                out.add("مثلث صاعد + حجم - قمة " + fmt(hB.price) + " - " + note)
            }
            if (abs(lB.price - lA.price) <= tol && hB.price < hA.price && !vr.isNaN() && vr > 1.2) {
                val note = if (last < lB.price) "✓ مكسور" else "لسه"
                out.add("مثلث هابط + حجم - قاع " + fmt(lB.price) + " - " + note)
            }
        }

        // 6 and 7) cup and saucer from three lows.
        if (lows.size >= 3) {
            val a1 = lows[lows.size - 3]
            val a2 = lows[lows.size - 2]
            val a3 = lows[lows.size - 1]
            if (a2.price < a1.price - 1.0 * atr && a2.price < a3.price - 1.0 * atr &&
                abs(a1.price - a3.price) <= 1.0 * atr && a3.i - a1.i >= 12) {
                val rim = max(a1.price, a3.price)
                val note = if (last > rim) "✓ مكسور" else "لسه"
                out.add("كوب - قاع " + fmt(a2.price) + " وحافتين " + fmt(a1.price) +
                    "/" + fmt(a3.price) + " - " + note)
            }
            if (a2.price < a1.price && a2.price < a3.price &&
                abs(a1.price - a3.price) <= 0.6 * atr && a3.i - a1.i >= 20 &&
                (min(a1.price, a3.price) - a2.price) <= 1.2 * atr) {
                val rim = max(a1.price, a3.price)
                val note = if (last > rim) "✓ مكسور" else "لسه"
                out.add("صحن - تقوس واسع " + fmt(a2.price) + " - " + note)
            }
        }

        // 8 and 9) head and shoulders that failed, the price back through the shoulder.
        if (highs.size >= 3) {
            val l = highs[highs.size - 3]
            val m = highs[highs.size - 2]
            val r = highs[highs.size - 1]
            if (m.price > l.price && m.price > r.price && abs(l.price - r.price) <= 1.5 * tol) {
                var neck = Double.NaN
                var k = 0
                while (k < lows.size) {
                    val s = lows[k]
                    if (s.i > l.i && s.i < r.i && (neck.isNaN() || s.price < neck)) neck = s.price
                    k = k + 1
                }
                if (!neck.isNaN() && last > r.price && last > neck) {
                    out.add("فشل رأس وكتفين - السعر رجع فوق الكتف " + fmt(r.price))
                }
            }
        }
        if (lows.size >= 3) {
            val l = lows[lows.size - 3]
            val m = lows[lows.size - 2]
            val r = lows[lows.size - 1]
            if (m.price < l.price && m.price < r.price && abs(l.price - r.price) <= 1.5 * tol) {
                var neck = Double.NaN
                var k = 0
                while (k < highs.size) {
                    val s = highs[k]
                    if (s.i > l.i && s.i < r.i && (neck.isNaN() || s.price > neck)) neck = s.price
                    k = k + 1
                }
                if (!neck.isNaN() && last < r.price && last < neck) {
                    out.add("فشل رأس وكتفين مقلوب - السعر رجع تحت الكتف " + fmt(r.price))
                }
            }
        }

        // 10) triple top whose third peak is lower than the other two.
        if (highs.size >= 3) {
            val a1 = highs[highs.size - 3]
            val a2 = highs[highs.size - 2]
            val a3 = highs[highs.size - 1]
            if (abs(a1.price - a2.price) <= tol && a2.price - a3.price >= 0.3 * atr &&
                a3.i - a1.i >= 8) {
                out.add("قمة ثلاثية بقمم هابطة - " + fmt(a1.price) + "/" + fmt(a2.price) +
                    "/" + fmt(a3.price))
            }
        }

        // 11) pennant: a fast move, then a tight few bars, then a break in the move's direction.
        if (n >= 30) {
            val move = cs[n - 6].c - cs[n - 16].c
            var pHi = cs[n - 6].h
            var pLo = cs[n - 6].l
            var k = n - 6
            while (k < n) {
                if (cs[k].h > pHi) pHi = cs[k].h
                if (cs[k].l < pLo) pLo = cs[k].l
                k = k + 1
            }
            if (abs(move) >= 1.5 * atr && pHi - pLo <= 0.9 * atr) {
                var note = "لسه"
                if (move > 0.0 && last > pHi) note = "✓ مكسور لأعلى"
                if (move < 0.0 && last < pLo) note = "✓ مكسور لتحت"
                out.add("راية استمرارية - " + fmt(pLo) + " إلى " + fmt(pHi) + " - " + note)
            }
        }

        // 12) wedge reversal: both lines lean one way but the lower one closes the gap.
        if (highs.size >= 2 && lows.size >= 2) {
            val hA = highs[highs.size - 2]
            val hB = highs[highs.size - 1]
            val lA = lows[lows.size - 2]
            val lB = lows[lows.size - 1]
            val dh = hB.price - hA.price
            val dl = lB.price - lA.price
            if (dh > 0.0 && dl > 0.0 && dl > dh * 1.5) {
                val note = if (last < lB.price) "✓ كسر لتحت" else "لسه"
                out.add("وتد انعكاسي صاعد - " + note)
            }
            if (dh < 0.0 && dl < 0.0 && dh < dl * 1.5) {
                val note = if (last > hB.price) "✓ كسر لأعلى" else "لسه"
                out.add("وتد انعكاسي هابط - " + note)
            }
        }

        // 13) double top that broke its neckline and came back to it.
        if (highs.size >= 2) {
            val a = highs[highs.size - 2]
            val b = highs[highs.size - 1]
            if (abs(a.price - b.price) <= tol && b.i - a.i >= 5) {
                var neck = Double.NaN
                var k = 0
                while (k < lows.size) {
                    val s = lows[k]
                    if (s.i > a.i && s.i < b.i && (neck.isNaN() || s.price < neck)) neck = s.price
                    k = k + 1
                }
                if (!neck.isNaN() && last < neck && neck - last <= 0.6 * atr) {
                    out.add("قمة مزدوجة مع ريتست - الرقبة " + fmt(neck) + " والسعر تحتها")
                }
            }
        }

        // 14) range expansion: one bar wider than two ATR.
        val lastRange = cs[n - 1].h - cs[n - 1].l
        if (lastRange > 2.0 * atr) {
            out.add("توسع نطاق - عرض الشمعة " + fmt(lastRange) + " أكبر من 2 ATR")
        }

        // 15) range contraction: the last ten bars inside 60% of the ten before them.
        if (n >= 45) {
            var inHi = cs[n - 10].h
            var inLo = cs[n - 10].l
            var k = n - 10
            while (k < n) {
                if (cs[k].h > inHi) inHi = cs[k].h
                if (cs[k].l < inLo) inLo = cs[k].l
                k = k + 1
            }
            var outHi = cs[n - 20].h
            var outLo = cs[n - 20].l
            k = n - 20
            while (k < n - 10) {
                if (cs[k].h > outHi) outHi = cs[k].h
                if (cs[k].l < outLo) outLo = cs[k].l
                k = k + 1
            }
            if ((inHi - inLo) < 0.6 * (outHi - outLo)) {
                out.add("انضغاط نطاق - " + fmt(inLo) + " إلى " + fmt(inHi) +
                    " أضيق من 60% من اللي قبله")
            }
        }

        // 16) island reversal: a gap in and a gap back out within three bars.
        var k = n - 4
        if (k < 1) k = 1
        while (k < n - 1) {
            if (cs[k].l > cs[k - 1].h && cs[k + 1].h < cs[k].l) {
                out.add("جزيرة انعكاسية (قمة) - فجوة لفوق وبعدها فجوة لتحت")
            }
            if (cs[k].h < cs[k - 1].l && cs[k + 1].l > cs[k].h) {
                out.add("جزيرة انعكاسية (قاع) - فجوة لتحت وبعدها فجوة لفوق")
            }
            k = k + 1
        }

        if (out.size > 8) return ArrayList(out.subList(0, 8))
        return out
    }
}
