package ai.goldintel

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * 13.0: twenty-eight more standard formulas, each computed only from the candles the app has
 * already loaded, with its parameters in its label so every number can be compared with MT5.
 * Each function returns Double.NaN when the series is too short, and the card prints
 * «بيانات غير كافية» for it instead of a number. Nothing here is estimated or filled in.
 */
object Ind3 {

    private fun num(v: Double): String {
        if (v.isNaN()) return "بيانات غير كافية"
        val av = abs(v)
        if (av >= 100000.0) return Math.round(v / 1000.0).toString() + "k"
        if (av >= 1000.0) return String.format(java.util.Locale.US, "%.1f", v / 1000.0) + "k"
        return String.format(java.util.Locale.US, "%.3f", v)
    }

    private fun compact(x: DoubleArray): DoubleArray {
        var cnt = 0
        var i = 0
        while (i < x.size) {
            if (!x[i].isNaN()) cnt = cnt + 1
            i = i + 1
        }
        val out = DoubleArray(cnt)
        var k = 0
        i = 0
        while (i < x.size) {
            if (!x[i].isNaN()) {
                out[k] = x[i]
                k = k + 1
            }
            i = i + 1
        }
        return out
    }

    private fun sumLast(x: DoubleArray, p: Int): Double {
        if (p <= 0 || x.size < p) return Double.NaN
        var s = 0.0
        var i = x.size - p
        while (i < x.size) {
            s = s + x[i]
            i = i + 1
        }
        return s
    }

    private fun wmaLast(x: DoubleArray, p: Int): Double {
        if (p <= 0 || x.size < p) return Double.NaN
        val d = p * (p + 1) / 2.0
        var s = 0.0
        var k = 0
        while (k < p) {
            s = s + x[x.size - 1 - k] * (p - k).toDouble()
            k = k + 1
        }
        return s / d
    }

    // 1) Chande Momentum Oscillator(14).
    fun cmo(c: DoubleArray, p: Int): Double {
        if (c.size < p + 1) return Double.NaN
        var up = 0.0
        var dn = 0.0
        var i = c.size - p
        while (i < c.size) {
            val d = c[i] - c[i - 1]
            if (d > 0.0) up = up + d
            if (d < 0.0) dn = dn - d
            i = i + 1
        }
        if (up + dn == 0.0) return Double.NaN
        return 100.0 * (up - dn) / (up + dn)
    }

    // 2) Detrended Price Oscillator(20): the close shifted back, minus its SMA.
    fun dpo(c: DoubleArray, p: Int): Double {
        val n = c.size
        val shift = p / 2 + 1
        if (n < p + shift + 1) return Double.NaN
        val sma = sumLast(c, p) / p
        if (sma.isNaN()) return Double.NaN
        return c[n - 1 - shift] - sma
    }

    // 3) Klinger(34,55,13): trend-volume flow, its fast/slow EMA difference and its signal.
    fun klinger(h: DoubleArray, l: DoubleArray, c: DoubleArray, v: DoubleArray,
                pf: Int, ps: Int, psig: Int): Ind2.Pair2 {
        val n = c.size
        if (n < ps + psig + 2) return Ind2.Pair2(Double.NaN, Double.NaN)
        val flow = DoubleArray(n)
        var trend = 1.0
        var i = 1
        while (i < n) {
            val hlc = (h[i] + l[i] + c[i]) / 3.0
            val prev = (h[i - 1] + l[i - 1] + c[i - 1]) / 3.0
            if (hlc > prev) trend = 1.0
            if (hlc < prev) trend = -1.0
            flow[i] = v[i] * trend
            i = i + 1
        }
        val ef = Ind.ema(flow, pf)
        val es = Ind.ema(flow, ps)
        val kvo = DoubleArray(n) { Double.NaN }
        i = 0
        while (i < n) {
            if (!ef[i].isNaN() && !es[i].isNaN()) kvo[i] = ef[i] - es[i]
            i = i + 1
        }
        val line = compact(kvo)
        if (line.size < 2) return Ind2.Pair2(Double.NaN, Double.NaN)
        if (line.size < psig + 1) return Ind2.Pair2(line[line.size - 1], Double.NaN)
        return Ind2.Pair2(line[line.size - 1], Ind.last(Ind.ema(line, psig)))
    }

    // 4) Chaikin Oscillator(3,10): EMA3 minus EMA10 of the accumulation line.
    fun chaikin(h: DoubleArray, l: DoubleArray, c: DoubleArray, v: DoubleArray,
                fp: Int, sp: Int): Double {
        val n = c.size
        if (n < sp + 2) return Double.NaN
        val ad = DoubleArray(n)
        var run = 0.0
        var i = 0
        while (i < n) {
            val rng = h[i] - l[i]
            if (rng > 0.0) run = run + ((c[i] - l[i]) - (h[i] - c[i])) / rng * v[i]
            ad[i] = run
            i = i + 1
        }
        val f = Ind.last(Ind.ema(ad, fp))
        val s = Ind.last(Ind.ema(ad, sp))
        if (f.isNaN() || s.isNaN()) return Double.NaN
        return f - s
    }

    // 5) TRIX(15) and its signal EMA(9).
    fun trixSignal(c: DoubleArray, p: Int, sig: Int): Ind2.Pair2 {
        if (c.size < p * 3 + sig + 2) return Ind2.Pair2(Double.NaN, Double.NaN)
        var x = compact(c)
        x = compact(Ind.ema(x, p))
        if (x.size < p + 2) return Ind2.Pair2(Double.NaN, Double.NaN)
        x = compact(Ind.ema(x, p))
        if (x.size < p + 2) return Ind2.Pair2(Double.NaN, Double.NaN)
        x = compact(Ind.ema(x, p))
        if (x.size < 3) return Ind2.Pair2(Double.NaN, Double.NaN)
        val roc = DoubleArray(x.size) { Double.NaN }
        var i = 1
        while (i < x.size) {
            if (x[i - 1] != 0.0) roc[i] = 100.0 * (x[i] - x[i - 1]) / x[i - 1]
            i = i + 1
        }
        val r = compact(roc)
        if (r.size < 2) return Ind2.Pair2(Double.NaN, Double.NaN)
        val line = r[r.size - 1]
        if (r.size < sig + 1) return Ind2.Pair2(line, Double.NaN)
        return Ind2.Pair2(line, Ind.last(Ind.ema(r, sig)))
    }

    // 6) RSI of volume(14): is the money behind the move growing or fading.
    fun rsiVolume(v: DoubleArray, p: Int): Double {
        val r = Ind.last(Ind.rsi(v, p))
        return r
    }

    // 7) Volume weighted moving average(20).
    fun vwma(c: DoubleArray, v: DoubleArray, p: Int): Double {
        val n = c.size
        if (n < p || v.size != n) return Double.NaN
        var pv = 0.0
        var vv = 0.0
        var i = n - p
        while (i < n) {
            pv = pv + c[i] * v[i]
            vv = vv + v[i]
            i = i + 1
        }
        if (vv <= 0.0) return Double.NaN
        return pv / vv
    }

    // 8) Hull MA(55): the same Hull formula on a slower period than the 21 already in Ind2.
    fun hull55(c: DoubleArray): Double = Ind2.hma(c, 55)

    // 9) Double EMA(20,20): an EMA of an EMA, a slower trend line than one EMA gives.
    fun doubleEma(c: DoubleArray, p: Int): Double {
        val x = compact(Ind.ema(compact(c), p))
        if (x.size < p + 1) return Double.NaN
        return Ind.last(Ind.ema(x, p))
    }

    // 10) Fisher transform(9): the mid price pushed through the inverse tanh curve.
    fun fisher(h: DoubleArray, l: DoubleArray, p: Int): Double {
        val n = h.size
        if (n < p + 2) return Double.NaN
        var val1 = 0.0
        var fish = 0.0
        var i = n - p
        while (i < n) {
            var hi = h[i]
            var lo = l[i]
            var k = i - p + 1
            if (k < 0) k = 0
            while (k <= i) {
                if (h[k] > hi) hi = h[k]
                if (l[k] < lo) lo = l[k]
                k = k + 1
            }
            val mid = (h[i] + l[i]) / 2.0
            val rng = hi - lo
            var x = 0.0
            if (rng > 0.0) x = 2.0 * ((mid - lo) / rng - 0.5)
            val1 = 0.66 * x + 0.67 * val1
            if (val1 > 0.99) val1 = 0.99
            if (val1 < -0.99) val1 = -0.99
            fish = 0.5 * Math.log((1.0 + val1) / (1.0 - val1)) + 0.5 * fish
            i = i + 1
        }
        if (fish.isNaN()) return Double.NaN
        return fish
    }

    // 11) Connors RSI(3,2,100): RSI(3), RSI of the up/down streak, and the percent rank of the
    // one-bar return over the last 100 bars, averaged.
    fun connorsRsi(c: DoubleArray, rp: Int, sp: Int, rankP: Int): Double {
        val n = c.size
        if (n < rankP + 3) return Double.NaN
        val r1 = Ind.last(Ind.rsi(c, rp))
        val streak = DoubleArray(n)
        var i = 1
        while (i < n) {
            if (c[i] > c[i - 1]) {
                streak[i] = if (streak[i - 1] > 0.0) streak[i - 1] + 1.0 else 1.0
            } else if (c[i] < c[i - 1]) {
                streak[i] = if (streak[i - 1] < 0.0) streak[i - 1] - 1.0 else -1.0
            } else {
                streak[i] = 0.0
            }
            i = i + 1
        }
        val rs = Ind.last(Ind.rsi(streak, sp))
        val ret = DoubleArray(n)
        i = 1
        while (i < n) {
            if (c[i - 1] != 0.0) ret[i] = (c[i] - c[i - 1]) / c[i - 1]
            i = i + 1
        }
        val cur = ret[n - 1]
        var cnt = 0
        var tot = 0
        i = n - 1 - rankP
        if (i < 1) i = 1
        while (i < n - 1) {
            tot = tot + 1
            if (ret[i] < cur) cnt = cnt + 1
            i = i + 1
        }
        if (tot == 0) return Double.NaN
        val rank = 100.0 * cnt / tot
        if (r1.isNaN() || rs.isNaN()) return Double.NaN
        return (r1 + rs + rank) / 3.0
    }

    // 12) Kaufman efficiency ratio(10): net move divided by the path walked.
    fun ker(c: DoubleArray, p: Int): Double {
        val n = c.size
        if (n < p + 1) return Double.NaN
        var path = 0.0
        var i = n - p
        while (i < n) {
            path = path + abs(c[i] - c[i - 1])
            i = i + 1
        }
        if (path == 0.0) return Double.NaN
        return abs(c[n - 1] - c[n - 1 - p]) / path
    }

    // 13) Mass Index(9,25): the range's EMA ratio summed over 25 bars.
    fun massIndex(h: DoubleArray, l: DoubleArray, ep: Int, sp: Int): Double {
        val n = h.size
        if (n < ep + sp + 2) return Double.NaN
        val rng = DoubleArray(n) { h[it] - l[it] }
        val x = compact(Ind.ema(rng, ep))
        if (x.size < ep + 1) return Double.NaN
        val e2 = Ind.ema(x, ep)
        val ratio = DoubleArray(e2.size) { Double.NaN }
        var i = 0
        while (i < e2.size) {
            if (!e2[i].isNaN() && e2[i] != 0.0) ratio[i] = x[i] / e2[i]
            i = i + 1
        }
        val r = compact(ratio)
        val s = sumLast(r, sp)
        if (s.isNaN()) return Double.NaN
        return s
    }

    // 14) Ease of Movement(14): mid-price travel per unit of box.
    fun eom(h: DoubleArray, l: DoubleArray, v: DoubleArray, p: Int): Double {
        val n = h.size
        if (n < p + 2) return Double.NaN
        val e = DoubleArray(n) { Double.NaN }
        var i = 1
        while (i < n) {
            val dist = ((h[i] + l[i]) / 2.0) - ((h[i - 1] + l[i - 1]) / 2.0)
            if (v[i] > 0.0) {
                val box = (h[i] - l[i]) / v[i]
                if (box != 0.0) e[i] = dist / box
            }
            i = i + 1
        }
        val x = compact(e)
        val s = sumLast(x, p)
        if (s.isNaN()) return Double.NaN
        return s / p
    }

    // 15) QQE-lite(14,5): the RSI against its own EMA5; positive means momentum is building.
    fun qqe(c: DoubleArray, rp: Int, sp: Int): Double {
        val r = compact(Ind.rsi(c, rp))
        if (r.size < sp + 1) return Double.NaN
        val s = Ind.last(Ind.ema(r, sp))
        if (s.isNaN()) return Double.NaN
        return r[r.size - 1] - s
    }

    // 16) Coppock(10,11,14): WMA14 of the two rate-of-change lines added together.
    fun coppock(c: DoubleArray, w1: Int, w2: Int, wp: Int): Double {
        val n = c.size
        if (n < max(w1, w2) + wp + 2) return Double.NaN
        val s = DoubleArray(n) { Double.NaN }
        var i = max(w1, w2)
        while (i < n) {
            var ok = false
            var sum = 0.0
            if (c[i - w1] != 0.0 && c[i - w2] != 0.0) {
                sum = 100.0 * (c[i] - c[i - w1]) / c[i - w1] + 100.0 * (c[i] - c[i - w2]) / c[i - w2]
                ok = true
            }
            if (ok) s[i] = sum
            i = i + 1
        }
        val x = compact(s)
        if (x.size < wp) return Double.NaN
        return wmaLast(x, wp)
    }

    // 17) Know Sure Thing(10,15,20,30 | 10,10,10,15).
    fun kst(c: DoubleArray): Double {
        val n = c.size
        if (n < 48) return Double.NaN
        var a = Double.NaN
        var b = Double.NaN
        var d = Double.NaN
        var e = Double.NaN
        var p = 10
        while (p <= 30) {
            val sm = if (p == 30) 15 else 10
            val r = DoubleArray(n) { Double.NaN }
            var i = p
            while (i < n) {
                if (c[i - p] != 0.0) r[i] = 100.0 * (c[i] - c[i - p]) / c[i - p]
                i = i + 1
            }
            val x = compact(r)
            var v = Double.NaN
            if (x.size >= sm) v = sumLast(x, sm) / sm
            if (p == 10) a = v
            if (p == 15) b = v
            if (p == 20) d = v
            if (p == 30) e = v
            p = p + 5
        }
        if (a.isNaN() || b.isNaN() || d.isNaN() || e.isNaN()) return Double.NaN
        return a + 2.0 * b + 3.0 * d + 4.0 * e
    }

    // 18) Balance of Power(14): where the close sits inside the range, averaged.
    fun bop(o: DoubleArray, h: DoubleArray, l: DoubleArray, c: DoubleArray, p: Int): Double {
        val n = c.size
        if (n < p) return Double.NaN
        var s = 0.0
        var cnt = 0
        var i = n - p
        while (i < n) {
            val rng = h[i] - l[i]
            if (rng > 0.0) {
                s = s + (c[i] - o[i]) / rng
                cnt = cnt + 1
            }
            i = i + 1
        }
        if (cnt == 0) return Double.NaN
        return s / cnt
    }

    private class Day(val hi: Double, val lo: Double, val cl: Double, val ok: Boolean)

    private fun prevDay(cs: List<C>): Day {
        if (cs.size < 10) return Day(0.0, 0.0, 0.0, false)
        val day = cs[cs.size - 1].t / 86400000L
        var hi = Double.NaN
        var lo = Double.NaN
        var cl = Double.NaN
        var i = cs.size - 1
        // Same rule as Ext.pivots: today's bars come first and must be stepped over.
        while (i >= 0 && cs[i].t / 86400000L >= day) i = i - 1
        while (i >= 0 && cs[i].t / 86400000L == day - 1) {
            if (hi.isNaN()) hi = cs[i].h
            hi = max(hi, cs[i].h)
            if (lo.isNaN()) lo = cs[i].l
            lo = min(lo, cs[i].l)
            cl = cs[i].c
            i = i - 1
        }
        if (hi.isNaN() || lo.isNaN() || cl.isNaN()) return Day(0.0, 0.0, 0.0, false)
        return Day(hi, lo, cl, true)
    }

    // 19) Pivot R3/S3 from yesterday's range.
    fun pivotR3S3(cs: List<C>): Ind2.Pair2 {
        val d = prevDay(cs)
        if (!d.ok) return Ind2.Pair2(Double.NaN, Double.NaN)
        val p = (d.hi + d.lo + d.cl) / 3.0
        return Ind2.Pair2(d.hi + 2.0 * (p - d.lo), d.lo - 2.0 * (d.hi - p))
    }

    // 20) Camarilla H4/L4(1.1).
    fun camarilla(cs: List<C>): Ind2.Pair2 {
        val d = prevDay(cs)
        if (!d.ok) return Ind2.Pair2(Double.NaN, Double.NaN)
        val r = d.hi - d.lo
        return Ind2.Pair2(d.cl + r * 1.1 / 2.0, d.cl - r * 1.1 / 2.0)
    }

    // 21) Fibonacci extensions 1.272 / 1.618 / 2.0 above the high of the range.
    fun fibExt(hi: Double, lo: Double): DoubleArray {
        val r = hi - lo
        return doubleArrayOf(hi + 0.272 * r, hi + 0.618 * r, hi + 1.0 * r)
    }

    // 22) Standard error bands(20,2): the mean plus and minus 2 standard errors.
    fun seBands(c: DoubleArray, p: Int, m: Double): Ext.Bands {
        val n = c.size
        if (n < p) return Ext.Bands(Double.NaN, Double.NaN, Double.NaN, Double.NaN)
        val mid = sumLast(c, p) / p
        if (mid.isNaN()) return Ext.Bands(Double.NaN, Double.NaN, Double.NaN, Double.NaN)
        var sq = 0.0
        var i = n - p
        while (i < n) {
            sq = sq + (c[i] - mid) * (c[i] - mid)
            i = i + 1
        }
        val sd = Math.sqrt(sq / p)
        val se = sd / Math.sqrt(p.toDouble())
        val w = if (mid == 0.0) Double.NaN else 2.0 * m * se / mid
        return Ext.Bands(mid + m * se, mid, mid - m * se, w)
    }

    // 23) Linear regression channel(20): the slope and the line's value on the last bar.
    fun linReg(c: DoubleArray, p: Int): Ind2.Pair2 {
        val n = c.size
        if (n < p || p < 3) return Ind2.Pair2(Double.NaN, Double.NaN)
        val start = n - p
        var sx = 0.0
        var sy = 0.0
        var sxx = 0.0
        var sxy = 0.0
        var i = 0
        while (i < p) {
            val x = i.toDouble()
            val y = c[start + i]
            sx = sx + x
            sy = sy + y
            sxx = sxx + x * x
            sxy = sxy + x * y
            i = i + 1
        }
        val den = p * sxx - sx * sx
        if (den == 0.0) return Ind2.Pair2(Double.NaN, Double.NaN)
        val slope = (p * sxy - sx * sy) / den
        val intercept = (sy - slope * sx) / p
        return Ind2.Pair2(slope, intercept + slope * (p - 1))
    }

    // 24) Hurst-lite(100): log of the rescaled range over log of the window.
    fun hurst(c: DoubleArray, p: Int): Double {
        val n = c.size
        if (p < 20 || n < p + 1) return Double.NaN
        val r = DoubleArray(p)
        var i = n - p
        var k = 0
        while (i < n) {
            if (c[i - 1] > 0.0) r[k] = Math.log(c[i] / c[i - 1]) else r[k] = 0.0
            k = k + 1
            i = i + 1
        }
        var mean = 0.0
        i = 0
        while (i < p) {
            mean = mean + r[i]
            i = i + 1
        }
        mean = mean / p
        var cum = 0.0
        var mn = 0.0
        var mx = 0.0
        var sq = 0.0
        i = 0
        while (i < p) {
            cum = cum + (r[i] - mean)
            if (cum < mn) mn = cum
            if (cum > mx) mx = cum
            sq = sq + (r[i] - mean) * (r[i] - mean)
            i = i + 1
        }
        val rg = mx - mn
        val sd = Math.sqrt(sq / p)
        if (sd <= 0.0 || rg <= 0.0) return Double.NaN
        return Math.log(rg / sd) / Math.log(p.toDouble())
    }

    // 25) Bollinger %B(20,2): 0 at the lower band, 1 at the upper one.
    fun pctB(c: DoubleArray, p: Int, m: Double): Double {
        val b = Ext.bb(c, p, m)
        if (b.upper.isNaN() || b.lower.isNaN() || b.upper == b.lower) return Double.NaN
        return (c[c.size - 1] - b.lower) / (b.upper - b.lower)
    }

    // 26) ADX rating(14): the ADX now averaged with the ADX fourteen bars back.
    fun adxr(h: DoubleArray, l: DoubleArray, c: DoubleArray, p: Int): Double {
        val n = h.size
        if (n < p * 4) return Double.NaN
        val now = Ind.adx(h, l, c, p)
        val cut = n - p
        val h2 = DoubleArray(cut) { h[it] }
        val l2 = DoubleArray(cut) { l[it] }
        val c2 = DoubleArray(cut) { c[it] }
        val before = Ind.adx(h2, l2, c2, p)
        if (now.isNaN() || before.isNaN()) return Double.NaN
        return (now + before) / 2.0
    }

    // 27) Relative Vigor Index(10,4): close-over-open strength now against four bars ago.
    fun rvi(o: DoubleArray, h: DoubleArray, l: DoubleArray, c: DoubleArray, p: Int, sp: Int): Double {
        val n = c.size
        if (n < p + sp + 2) return Double.NaN
        val ratio = DoubleArray(n) { Double.NaN }
        var i = 0
        while (i < n) {
            val rng = h[i] - l[i]
            if (rng > 0.0) ratio[i] = (c[i] - o[i]) / rng
            i = i + 1
        }
        val x = compact(ratio)
        val a = sumLast(x, p)
        if (x.size < p + sp) return Double.NaN
        val older = DoubleArray(p) { x[x.size - p - sp + it] }
        val b = sumLast(older, p)
        if (a.isNaN() || b.isNaN()) return Double.NaN
        return (a - b) / p
    }

    // 28) PVT slope(20): volume-weighted price change over the last twenty bars.
    fun pvtSlope(c: DoubleArray, v: DoubleArray, p: Int): Double {
        val n = c.size
        if (n < p + 2) return Double.NaN
        val pvt = DoubleArray(n)
        var run = 0.0
        var i = 1
        while (i < n) {
            if (c[i - 1] != 0.0) run = run + v[i] * (c[i] - c[i - 1]) / c[i - 1]
            pvt[i] = run
            i = i + 1
        }
        return (pvt[n - 1] - pvt[n - 1 - p]) / p
    }

    // ------------------------- the card -------------------------

    fun card(c5: List<C>, c15: List<C>, c1h: List<C>): String {
        val sb = StringBuilder()
        sb.append("\n\nمؤشرات 13.0 - 28 مؤشر محسوب من الشموع المحمّلة، تلاتة في السطر\n")
        line(sb, "5m", c5)
        line(sb, "15m", c15)
        line(sb, "1h", c1h)
        return sb.toString()
    }

    private fun line(sb: StringBuilder, tf: String, cs: List<C>) {
        sb.append("— ").append(tf).append(" —\n")
        val n = cs.size
        if (n < 40) {
            sb.append("بيانات غير كافية (").append(n).append(" شمعة)\n")
            return
        }
        val c = DoubleArray(n) { cs[it].c }
        val h = DoubleArray(n) { cs[it].h }
        val l = DoubleArray(n) { cs[it].l }
        val o = DoubleArray(n) { cs[it].o }
        val v = DoubleArray(n) { cs[it].v }
        val parts = ArrayList<String>()
        parts.add("CMO(14) " + num(cmo(c, 14)))
        parts.add("DPO(20) " + num(dpo(c, 20)))
        val kl = klinger(h, l, c, v, 34, 55, 13)
        parts.add("Klinger(34,55,13) " + num(kl.a) + "/" + num(kl.b))
        parts.add("ChaikinOsc(3,10) " + num(chaikin(h, l, c, v, 3, 10)))
        val tx = trixSignal(c, 15, 9)
        parts.add("TRIX(15)+إشارة(9) " + num(tx.a) + "/" + num(tx.b))
        parts.add("RSI الحجم(14) " + num(rsiVolume(v, 14)))
        parts.add("VWMA(20) " + num(vwma(c, v, 20)))
        parts.add("HullMA(55) " + num(hull55(c)))
        parts.add("EMA مزدوج(20,20) " + num(doubleEma(c, 20)))
        parts.add("Fisher(9) " + num(fisher(h, l, 9)))
        parts.add("ConnorsRSI(3,2,100) " + num(connorsRsi(c, 3, 2, 100)))
        parts.add("KER(10) " + num(ker(c, 10)))
        parts.add("MassIndex(9,25) " + num(massIndex(h, l, 9, 25)))
        parts.add("EOM(14) " + num(eom(h, l, v, 14)))
        parts.add("QQE-lite(14,5) " + num(qqe(c, 14, 5)))
        parts.add("Coppock(10,11,14) " + num(coppock(c, 10, 11, 14)))
        parts.add("KST(10,15,20,30) " + num(kst(c)))
        parts.add("BOP(14) " + num(bop(o, h, l, c, 14)))
        val p3 = pivotR3S3(cs)
        parts.add("Pivot R3/S3 " + num(p3.a) + "/" + num(p3.b))
        val cm = camarilla(cs)
        parts.add("Camarilla H4/L4 " + num(cm.a) + "/" + num(cm.b))
        var hi60 = h[n - 1]
        var lo60 = l[n - 1]
        var i = n - 60
        if (i < 0) i = 0
        while (i < n) {
            if (h[i] > hi60) hi60 = h[i]
            if (l[i] < lo60) lo60 = l[i]
            i = i + 1
        }
        val fe = fibExt(hi60, lo60)
        parts.add("FibExt(1.272/1.618/2) " + num(fe[0]) + "/" + num(fe[1]) + "/" + num(fe[2]))
        val se = seBands(c, 20, 2.0)
        parts.add("SE bands(20,2) " + num(se.upper) + "/" + num(se.mid) + "/" + num(se.lower))
        val lr = linReg(c, 20)
        parts.add("LinReg(20) ميل " + num(lr.a) + " وآخر " + num(lr.b))
        parts.add("Hurst-lite(100) " + num(hurst(c, 100)))
        parts.add("%B(20,2) " + num(pctB(c, 20, 2.0)))
        parts.add("ADXR(14) " + num(adxr(h, l, c, 14)))
        parts.add("RVI(10,4) " + num(rvi(o, h, l, c, 10, 4)))
        parts.add("PVT ميل 20 " + num(pvtSlope(c, v, 20)))
        var k = 0
        while (k < parts.size) {
            sb.append(parts[k])
            if (k % 3 == 2 || k == parts.size - 1) sb.append("\n") else sb.append(" | ")
            k = k + 1
        }
    }
}
