package ai.goldintel

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * 9.0: twenty standard indicator formulas computed only from the candles the app already
 * loaded, plus the card text that shows them grouped by timeframe with the parameters in
 * every label so each number can be compared with MT5. Every function returns Double.NaN
 * when the series is too short, and the card prints «بيانات غير كافية» for it instead of a
 * number. No value here is estimated, smoothed from nothing or filled in.
 */
object Ind2 {

    data class St(val line: Double, val up: Boolean)

    data class Donch(val upper: Double, val mid: Double, val lower: Double)

    data class Ichi(val tenkan: Double, val kijun: Double, val senkouA: Double, val senkouB: Double)

    data class Sar(val value: Double, val up: Boolean)

    data class Pair2(val a: Double, val b: Double)

    private fun na(v: Double): String = if (v.isNaN()) "بيانات غير كافية" else fmt(v)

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

    private fun wma(x: DoubleArray, p: Int): DoubleArray {
        val out = DoubleArray(x.size) { Double.NaN }
        if (p <= 0 || x.size < p) return out
        val denom = p * (p + 1) / 2.0
        var i = p - 1
        while (i < x.size) {
            var s = 0.0
            var k = 0
            while (k < p) {
                s = s + x[i - k] * (p - k).toDouble()
                k = k + 1
            }
            out[i] = s / denom
            i = i + 1
        }
        return out
    }

    private fun hh(h: DoubleArray, i: Int, p: Int): Double {
        if (i - p + 1 < 0 || i >= h.size) return Double.NaN
        var v = h[i - p + 1]
        var k = i - p + 1
        while (k <= i) {
            if (h[k] > v) v = h[k]
            k = k + 1
        }
        return v
    }

    private fun ll(l: DoubleArray, i: Int, p: Int): Double {
        if (i - p + 1 < 0 || i >= l.size) return Double.NaN
        var v = l[i - p + 1]
        var k = i - p + 1
        while (k <= i) {
            if (l[k] < v) v = l[k]
            k = k + 1
        }
        return v
    }

    // 1) Supertrend(10,3): ATR(10) bands carried forward, line flips on a close through it.
    fun supertrend(h: DoubleArray, l: DoubleArray, c: DoubleArray, p: Int, mult: Double): St {
        val n = c.size
        if (n < p + 2) return St(Double.NaN, false)
        val atr = Ind.atr(h, l, c, p)
        var fu = Double.NaN
        var fl = Double.NaN
        var up = true
        var started = false
        var i = 1
        while (i < n) {
            val a = atr[i]
            if (a.isNaN()) {
                i = i + 1
                continue
            }
            val hl = (h[i] + l[i]) / 2.0
            val bu = hl + mult * a
            val bl = hl - mult * a
            if (!started) {
                fu = bu
                fl = bl
                started = true
            } else {
                if (bu < fu || c[i - 1] > fu) fu = bu
                if (bl > fl || c[i - 1] < fl) fl = bl
            }
            if (up) {
                if (c[i] < fl) up = false
            } else {
                if (c[i] > fu) up = true
            }
            i = i + 1
        }
        if (!started) return St(Double.NaN, false)
        return St(if (up) fl else fu, up)
    }

    // 2) Keltner channels(20,2): EMA20 middle, 2 x ATR(20) bands.
    fun keltner(h: DoubleArray, l: DoubleArray, c: DoubleArray, p: Int, mult: Double): Ext.Bands {
        val n = c.size
        if (n < p + 1) return Ext.Bands(Double.NaN, Double.NaN, Double.NaN, Double.NaN)
        val mid = Ind.last(Ind.ema(c, p))
        val a = Ind.last(Ind.atr(h, l, c, p))
        if (mid.isNaN() || a.isNaN()) return Ext.Bands(Double.NaN, Double.NaN, Double.NaN, Double.NaN)
        val w = if (mid == 0.0) Double.NaN else 2.0 * mult * a / mid
        return Ext.Bands(mid + mult * a, mid, mid - mult * a, w)
    }

    // 3) Donchian(20): highest high, middle, lowest low of the last 20 bars.
    fun donchian(h: DoubleArray, l: DoubleArray, p: Int): Donch {
        val i = h.size - 1
        if (i - p + 1 < 0) return Donch(Double.NaN, Double.NaN, Double.NaN)
        var hi = h[i - p + 1]
        var lo = l[i - p + 1]
        var k = i - p + 1
        while (k <= i) {
            if (h[k] > hi) hi = h[k]
            if (l[k] < lo) lo = l[k]
            k = k + 1
        }
        return Donch(hi, (hi + lo) / 2.0, lo)
    }

    // 4) Ichimoku(9,26,52): senkou A and B are the values of 26 bars ago (past data only).
    fun ichimoku(h: DoubleArray, l: DoubleArray): Ichi {
        val n = h.size
        if (n < 79) return Ichi(Double.NaN, Double.NaN, Double.NaN, Double.NaN)
        val i = n - 1
        val tenkan = (hh(h, i, 9) + ll(l, i, 9)) / 2.0
        val kijun = (hh(h, i, 26) + ll(l, i, 26)) / 2.0
        val back = i - 26
        val ta = (hh(h, back, 9) + ll(l, back, 9)) / 2.0
        val kb = (hh(h, back, 26) + ll(l, back, 26)) / 2.0
        val senkouA = (ta + kb) / 2.0
        val senkouB = (hh(h, back, 52) + ll(l, back, 52)) / 2.0
        return Ichi(tenkan, kijun, senkouA, senkouB)
    }

    // 5) Parabolic SAR(0.02, 0.2).
    fun psar(h: DoubleArray, l: DoubleArray, step: Double, maxAf: Double): Sar {
        val n = h.size
        if (n < 5) return Sar(Double.NaN, false)
        var up = true
        var af = step
        var ep = h[0]
        var sar = l[0]
        var i = 1
        while (i < n) {
            sar = sar + af * (ep - sar)
            if (up) {
                if (l[i] < sar) {
                    up = false
                    sar = ep
                    ep = l[i]
                    af = step
                } else if (h[i] > ep) {
                    ep = h[i]
                    af = min(maxAf, af + step)
                }
            } else {
                if (h[i] > sar) {
                    up = true
                    sar = ep
                    ep = h[i]
                    af = step
                } else if (l[i] < ep) {
                    ep = l[i]
                    af = min(maxAf, af + step)
                }
            }
            i = i + 1
        }
        return Sar(sar, up)
    }

    // 6) Aroon(14): up and down in percent.
    fun aroon(h: DoubleArray, l: DoubleArray, p: Int): Pair2 {
        val i = h.size - 1
        if (i - p < 0) return Pair2(Double.NaN, Double.NaN)
        var hi = h[i]
        var hiAt = i
        var lo = l[i]
        var loAt = i
        var k = i - p
        while (k <= i) {
            if (h[k] >= hi) {
                hi = h[k]
                hiAt = k
            }
            if (l[k] <= lo) {
                lo = l[k]
                loAt = k
            }
            k = k + 1
        }
        return Pair2(100.0 * (p - (i - hiAt)) / p, 100.0 * (p - (i - loAt)) / p)
    }

    // 7) Vortex(14): VI+ and VI-.
    fun vortex(h: DoubleArray, l: DoubleArray, c: DoubleArray, p: Int): Pair2 {
        val n = c.size
        if (n < p + 1) return Pair2(Double.NaN, Double.NaN)
        var vp = 0.0
        var vm = 0.0
        var trSum = 0.0
        var i = n - p
        while (i < n) {
            vp = vp + abs(h[i] - l[i - 1])
            vm = vm + abs(l[i] - h[i - 1])
            trSum = trSum + max(h[i] - l[i], max(abs(h[i] - c[i - 1]), abs(l[i] - c[i - 1])))
            i = i + 1
        }
        if (trSum == 0.0) return Pair2(Double.NaN, Double.NaN)
        return Pair2(vp / trSum, vm / trSum)
    }

    // 8) DMI+(14) and DMI-(14) as a percent of ATR, Wilder smoothing.
    fun dmi(h: DoubleArray, l: DoubleArray, c: DoubleArray, p: Int): Pair2 {
        val n = h.size
        if (n < p * 3) return Pair2(Double.NaN, Double.NaN)
        val pd = DoubleArray(n)
        val md = DoubleArray(n)
        var i = 1
        while (i < n) {
            val upM = h[i] - h[i - 1]
            val dnM = l[i - 1] - l[i]
            if (upM > dnM && upM > 0.0) pd[i] = upM
            if (dnM > upM && dnM > 0.0) md[i] = dnM
            i = i + 1
        }
        val t = Ind.wilder(Ind.tr(h, l, c), p)
        val a = Ind.wilder(pd, p)
        val b = Ind.wilder(md, p)
        val lastT = Ind.last(t)
        val lastA = Ind.last(a)
        val lastB = Ind.last(b)
        if (lastT.isNaN() || lastT == 0.0 || lastA.isNaN() || lastB.isNaN()) {
            return Pair2(Double.NaN, Double.NaN)
        }
        return Pair2(100.0 * lastA / lastT, 100.0 * lastB / lastT)
    }

    // 9) TRIX(15): rate of change of a tripled EMA.
    fun trix(c: DoubleArray, p: Int): Double {
        val x = compact(c)
        if (x.size < p * 3 + 2) return Double.NaN
        val e1 = compact(Ind.ema(x, p))
        if (e1.size < p + 2) return Double.NaN
        val e2 = compact(Ind.ema(e1, p))
        if (e2.size < p + 2) return Double.NaN
        val e3 = compact(Ind.ema(e2, p))
        if (e3.size < 2) return Double.NaN
        val a = e3[e3.size - 1]
        val b = e3[e3.size - 2]
        if (b == 0.0) return Double.NaN
        return 100.0 * (a - b) / b
    }

    // 10) Ultimate Oscillator (7,14,28).
    fun uo(h: DoubleArray, l: DoubleArray, c: DoubleArray, p1: Int, p2: Int, p3: Int): Double {
        val n = c.size
        if (n < p3 + 2) return Double.NaN
        val bp = DoubleArray(n)
        val trs = DoubleArray(n)
        var i = 1
        while (i < n) {
            val loLow = min(l[i], c[i - 1])
            val hiHigh = max(h[i], c[i - 1])
            bp[i] = c[i] - loLow
            trs[i] = hiHigh - loLow
            i = i + 1
        }
        val a1 = uoAvg(bp, trs, n, p1)
        val a2 = uoAvg(bp, trs, n, p2)
        val a3 = uoAvg(bp, trs, n, p3)
        if (a1.isNaN() || a2.isNaN() || a3.isNaN()) return Double.NaN
        return 100.0 * (4.0 * a1 + 2.0 * a2 + a3) / 7.0
    }

    private fun uoAvg(bp: DoubleArray, trs: DoubleArray, n: Int, p: Int): Double {
        if (n < p) return Double.NaN
        var sbp = 0.0
        var str = 0.0
        var k = n - p
        while (k < n) {
            sbp = sbp + bp[k]
            str = str + trs[k]
            k = k + 1
        }
        if (str == 0.0) return Double.NaN
        return sbp / str
    }

    // 11) Williams %R(14).
    fun williams(h: DoubleArray, l: DoubleArray, c: DoubleArray, p: Int): Double {
        val i = c.size - 1
        if (i - p + 1 < 0) return Double.NaN
        val hi = hh(h, i, p)
        val lo = ll(l, i, p)
        if (hi.isNaN() || lo.isNaN() || hi == lo) return Double.NaN
        return -100.0 * (hi - c[i]) / (hi - lo)
    }

    // 12) Rate of Change(9) in percent.
    fun roc(c: DoubleArray, p: Int): Double {
        val i = c.size - 1
        if (i - p < 0) return Double.NaN
        if (c[i - p] == 0.0) return Double.NaN
        return 100.0 * (c[i] - c[i - p]) / c[i - p]
    }

    // 13) Momentum(10): close minus close 10 bars ago.
    fun momentum(c: DoubleArray, p: Int): Double {
        val i = c.size - 1
        if (i - p < 0) return Double.NaN
        return c[i] - c[i - p]
    }

    // 14) Chaikin Money Flow(20).
    fun cmf(h: DoubleArray, l: DoubleArray, c: DoubleArray, v: DoubleArray, p: Int): Double {
        val n = c.size
        if (n < p + 1) return Double.NaN
        var mfv = 0.0
        var vol = 0.0
        var i = n - p
        while (i < n) {
            val rng = h[i] - l[i]
            if (rng > 0.0) mfv = mfv + ((c[i] - l[i]) - (h[i] - c[i])) / rng * v[i]
            vol = vol + v[i]
            i = i + 1
        }
        if (vol <= 0.0) return Double.NaN
        return mfv / vol
    }

    // 15) Accumulation/Distribution line: the change of the last 20 bars per bar.
    fun adSlope(h: DoubleArray, l: DoubleArray, c: DoubleArray, v: DoubleArray, p: Int): Double {
        val n = c.size
        if (n < p + 2) return Double.NaN
        val ad = DoubleArray(n)
        var run = 0.0
        var i = 1
        while (i < n) {
            val rng = h[i] - l[i]
            if (rng > 0.0) run = run + ((c[i] - l[i]) - (h[i] - c[i])) / rng * v[i]
            ad[i] = run
            i = i + 1
        }
        return (ad[n - 1] - ad[n - 1 - p]) / p
    }

    // 16) Force Index(13): EMA13 of (close - previous close) x volume.
    fun force(c: DoubleArray, v: DoubleArray, p: Int): Double {
        val n = c.size
        if (n < p + 2) return Double.NaN
        val raw = DoubleArray(n)
        var i = 1
        while (i < n) {
            raw[i] = (c[i] - c[i - 1]) * v[i]
            i = i + 1
        }
        val x = compact(raw)
        if (x.size < p + 1) return Double.NaN
        return Ind.last(Ind.ema(x, p))
    }

    // 17) Elder Ray(13): bull power and bear power against EMA13.
    fun elder(h: DoubleArray, l: DoubleArray, c: DoubleArray, p: Int): Pair2 {
        val e = Ind.last(Ind.ema(c, p))
        if (e.isNaN()) return Pair2(Double.NaN, Double.NaN)
        val i = c.size - 1
        return Pair2(h[i] - e, l[i] - e)
    }

    // 18) Stochastic RSI(14,14).
    fun stochRsi(c: DoubleArray, p: Int, rp: Int): Double {
        val x = compact(Ind.rsi(c, p))
        if (x.size < rp + 1) return Double.NaN
        var hi = x[x.size - rp]
        var lo = x[x.size - rp]
        var k = x.size - rp
        while (k < x.size) {
            if (x[k] > hi) hi = x[k]
            if (x[k] < lo) lo = x[k]
            k = k + 1
        }
        if (hi == lo) return Double.NaN
        return (x[x.size - 1] - lo) / (hi - lo) * 100.0
    }

    // 19) Hull MA(21): WMA(sqrt(n)) of 2 x WMA(n/2) - WMA(n).
    fun hma(c: DoubleArray, p: Int): Double {
        val half = p / 2
        val root = Math.round(Math.sqrt(p.toDouble())).toInt()
        if (root < 1 || half < 1 || c.size < p + root) return Double.NaN
        val w1 = wma(c, p)
        val w2 = wma(c, half)
        val diff = DoubleArray(c.size) { Double.NaN }
        var i = 0
        while (i < c.size) {
            if (!w1[i].isNaN() && !w2[i].isNaN()) diff[i] = 2.0 * w2[i] - w1[i]
            i = i + 1
        }
        val x = compact(diff)
        if (x.size < root) return Double.NaN
        return Ind.last(wma(x, root))
    }

    // 20) z-score of the close against its 20 SMA.
    fun zScore(c: DoubleArray, p: Int): Double {
        val n = c.size
        if (n < p) return Double.NaN
        var s = 0.0
        var i = n - p
        while (i < n) {
            s = s + c[i]
            i = i + 1
        }
        val m = s / p
        var sq = 0.0
        i = n - p
        while (i < n) {
            sq = sq + (c[i] - m) * (c[i] - m)
            i = i + 1
        }
        val sd = Math.sqrt(sq / p)
        if (sd == 0.0) return Double.NaN
        return (c[n - 1] - m) / sd
    }

    // ------------------------- the card -------------------------

    fun card(c5: List<C>, c15: List<C>, c1h: List<C>): String {
        val sb = StringBuilder()
        sb.append("\n\nمؤشرات 9.0 - عشرين مؤشر محسوب من الشموع المحمّلة، تلاتة في السطر\n")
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
        val v = DoubleArray(n) { cs[it].v }
        val parts = ArrayList<String>()
        val st = supertrend(h, l, c, 10, 3.0)
        parts.add("Supertrend(10,3) " + na(st.line) + (if (st.line.isNaN()) "" else if (st.up) " صاعد" else " هابط"))
        val kb = keltner(h, l, c, 20, 2.0)
        parts.add("Keltner(20,2) " + na(kb.upper) + "/" + na(kb.mid) + "/" + na(kb.lower))
        val dc = donchian(h, l, 20)
        parts.add("Donchian(20) " + na(dc.upper) + "/" + na(dc.mid) + "/" + na(dc.lower))
        val ich = ichimoku(h, l)
        parts.add("Ichimoku(9,26,52) T " + na(ich.tenkan) + " K " + na(ich.kijun) +
            " A " + na(ich.senkouA) + " B " + na(ich.senkouB))
        val ps = psar(h, l, 0.02, 0.2)
        parts.add("PSAR(0.02,0.2) " + na(ps.value) + (if (ps.value.isNaN()) "" else if (ps.up) " صاعد" else " هابط"))
        val ar = aroon(h, l, 14)
        parts.add("Aroon(14) صاعد " + na(ar.a) + " هابط " + na(ar.b))
        val vx = vortex(h, l, c, 14)
        parts.add("Vortex(14) + " + na(vx.a) + " - " + na(vx.b))
        val dm = dmi(h, l, c, 14)
        parts.add("DMI(14) + " + na(dm.a) + " - " + na(dm.b))
        parts.add("TRIX(15) " + na(trix(c, 15)))
        parts.add("UltimateOsc(7,14,28) " + na(uo(h, l, c, 7, 14, 28)))
        parts.add("Williams %R(14) " + na(williams(h, l, c, 14)))
        parts.add("ROC(9) " + na(roc(c, 9)))
        parts.add("Momentum(10) " + na(momentum(c, 10)))
        parts.add("CMF(20) " + na(cmf(h, l, c, v, 20)))
        parts.add("A/D ميل 20 " + na(adSlope(h, l, c, v, 20)))
        parts.add("ForceIndex(13) " + na(force(c, v, 13)))
        val er = elder(h, l, c, 13)
        parts.add("ElderRay(13) bull " + na(er.a) + " bear " + na(er.b))
        parts.add("StochRSI(14,14) " + na(stochRsi(c, 14, 14)))
        parts.add("HullMA(21) " + na(hma(c, 21)))
        parts.add("z-score(20) " + na(zScore(c, 20)))
        var i = 0
        while (i < parts.size) {
            sb.append(parts[i])
            if (i % 3 == 2 || i == parts.size - 1) sb.append("\n") else sb.append(" | ")
            i = i + 1
        }
    }
}
