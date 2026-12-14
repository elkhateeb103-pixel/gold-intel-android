package ai.goldintel

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Extra analytics: oscillators, bands, volume tools, fib, zones, and four
 *  independent strategies. Every number is computed here; nothing is fetched
 *  from an external indicator service and nothing is filled in when missing. */
object Ext {

    data class Bands(val upper: Double, val mid: Double, val lower: Double, val width: Double)

    fun bb(c: DoubleArray, p: Int = 20, m: Double = 2.0): Bands {
        if (c.size < p) return Bands(Double.NaN, Double.NaN, Double.NaN, Double.NaN)
        var s = 0.0
        for (i in c.size - p until c.size) s = s + c[i]
        val mid = s / p
        var sq = 0.0
        for (i in c.size - p until c.size) sq = sq + (c[i] - mid) * (c[i] - mid)
        val sd = Math.sqrt(sq / p)
        return Bands(mid + m * sd, mid, mid - m * sd,
            if (mid == 0.0) Double.NaN else (2 * m * sd) / mid)
    }

    fun stoch(h: DoubleArray, l: DoubleArray, c: DoubleArray, p: Int = 14): Double {
        if (h.size < p) return Double.NaN
        var hh = h[h.size - p]
        var ll = l[l.size - p]
        for (i in h.size - p until h.size) {
            if (h[i] > hh) hh = h[i]
            if (l[i] < ll) ll = l[i]
        }
        val rng = hh - ll
        if (rng == 0.0) return 50.0
        return (c[c.size - 1] - ll) / rng * 100.0
    }

    fun cci(h: DoubleArray, l: DoubleArray, c: DoubleArray, p: Int = 20): Double {
        if (h.size < p) return Double.NaN
        val tp = DoubleArray(h.size)
        for (i in 0 until h.size) tp[i] = (h[i] + l[i] + c[i]) / 3.0
        var s = 0.0
        for (i in tp.size - p until tp.size) s = s + tp[i]
        val ma = s / p
        var dev = 0.0
        for (i in tp.size - p until tp.size) dev = dev + abs(tp[i] - ma)
        dev = dev / p
        if (dev == 0.0) return 0.0
        return (tp[tp.size - 1] - ma) / (0.015 * dev)
    }

    fun vwap(cs: List<C>): Double {
        if (cs.isEmpty()) return Double.NaN
        val day = cs[cs.size - 1].t / 86400000L
        var pv = 0.0
        var v = 0.0
        var i = cs.size - 1
        while (i >= 0 && cs[i].t / 86400000L == day) {
            val tp = (cs[i].h + cs[i].l + cs[i].c) / 3.0
            pv = pv + tp * cs[i].v
            v = v + cs[i].v
            i = i - 1
        }
        if (v <= 0.0) return Double.NaN
        return pv / v
    }

    fun mfi(cs: List<C>, p: Int = 14): Double {
        if (cs.size < p + 1) return Double.NaN
        var pos = 0.0
        var neg = 0.0
        var i = cs.size - p
        while (i < cs.size) {
            val tp = (cs[i].h + cs[i].l + cs[i].c) / 3.0
            val prev = (cs[i - 1].h + cs[i - 1].l + cs[i - 1].c) / 3.0
            val flow = tp * cs[i].v
            if (tp > prev) pos = pos + flow
            if (tp < prev) neg = neg + flow
            i = i + 1
        }
        if (pos + neg == 0.0) return 50.0
        return 100.0 * pos / (pos + neg)
    }

    fun pivots(cs: List<C>): DoubleArray {
        if (cs.size < 10) return DoubleArray(0)
        val day = cs[cs.size - 1].t / 86400000L
        var hi = Double.NaN
        var lo = Double.NaN
        var cl = Double.NaN
        var i = cs.size - 1
        while (i >= 0 && cs[i].t / 86400000L == day - 1) {
            if (hi.isNaN()) hi = cs[i].h
            hi = max(hi, cs[i].h)
            if (lo.isNaN()) lo = cs[i].l
            lo = min(lo, cs[i].l)
            cl = cs[i].c
            i = i - 1
        }
        if (hi.isNaN() || lo.isNaN() || cl.isNaN()) return DoubleArray(0)
        val p = (hi + lo + cl) / 3.0
        return doubleArrayOf(p, 2 * p - lo, 2 * p - hi, p + (hi - lo), p - (hi - lo))
    }

    fun fib(high: Double, low: Double): DoubleArray {
        val r = high - low
        return doubleArrayOf(high, high - 0.236 * r, high - 0.382 * r,
            high - 0.5 * r, high - 0.618 * r, high - 0.786 * r, low)
    }

    data class Zone(val kind: String, val top: Double, val bottom: Double)

    fun zones(cs: List<C>, atr: Double): List<Zone> {
        val out = ArrayList<Zone>()
        if (cs.size < 10 || atr.isNaN() || atr <= 0) return out
        val n = cs.size
        var i = n - 60
        if (i < 2) i = 2
        while (i < n) {
            if (cs[i].l > cs[i - 2].h && (cs[i].l - cs[i - 2].h) > 0.25 * atr) {
                out.add(Zone("FVG صاعد", cs[i].l, cs[i - 2].h))
            }
            if (cs[i].h < cs[i - 2].l && (cs[i - 2].l - cs[i].h) > 0.25 * atr) {
                out.add(Zone("FVG هابط", cs[i - 2].l, cs[i].h))
            }
            val body = abs(cs[i].c - cs[i].o)
            if (body > 1.0 * atr) {
                if (cs[i].c > cs[i].o && cs[i - 1].c < cs[i - 1].o) {
                    out.add(Zone("Order Block صاعد", max(cs[i - 1].o, cs[i - 1].c), cs[i - 1].l))
                }
                if (cs[i].c < cs[i].o && cs[i - 1].c > cs[i - 1].o) {
                    out.add(Zone("Order Block هابط", cs[i - 1].h, min(cs[i - 1].o, cs[i - 1].c)))
                }
            }
            i = i + 1
        }
        return out
    }

    fun diag(c5: List<C>, c15: List<C>, c1h: List<C>): String {
        val sb = StringBuilder()
        val names = ArrayList<String>()
        names.add("5m")
        names.add("15m")
        names.add("1h")
        val sets = ArrayList<List<C>>()
        sets.add(c5)
        sets.add(c15)
        sets.add(c1h)
        var k = 0
        while (k < 3) {
            val cs = sets[k]
            if (cs.size < 60) {
                sb.append(names[k]).append(": بيانات غير كافية\n")
                k = k + 1
                continue
            }
            val c = DoubleArray(cs.size) { cs[it].c }
            val h = DoubleArray(cs.size) { cs[it].h }
            val l = DoubleArray(cs.size) { cs[it].l }
            val a = Ind.last(Ind.atr(h, l, c, 14))
            val b = bb(c)
            sb.append(names[k])
            sb.append(" | RSI ").append(nz(Ind.last(Ind.rsi(c, 14))))
            sb.append(" | ADX ").append(nz(Ind.adx(h, l, c, 14)))
            sb.append(" | ATR ").append(nz(a))
            sb.append("\n   BB ").append(nz(b.upper)).append(" / ").append(nz(b.mid)).append(" / ").append(nz(b.lower))
            sb.append(" | Stoch ").append(nz(stoch(h, l, c)))
            sb.append(" | CCI ").append(nz(cci(h, l, c)))
            sb.append("\n   VWAP ").append(nz(vwap(cs)))
            sb.append(" | MFI ").append(nz(mfi(cs)))
            val p = pivots(cs)
            if (p.size == 5) {
                sb.append(" | P ").append(nz(p[0])).append(" R1 ").append(nz(p[1])).append(" S1 ").append(nz(p[2]))
            }
            sb.append("\n")
            k = k + 1
        }
        val n5 = c5.size
        if (n5 > 60) {
            val h5 = DoubleArray(n5) { c5[it].h }
            val l5 = DoubleArray(n5) { c5[it].l }
            val c5a = DoubleArray(n5) { c5[it].c }
            val a5 = Ind.last(Ind.atr(h5, l5, c5a, 14))
            var hi = h5[n5 - 60]
            var lo = l5[n5 - 60]
            var i = n5 - 60
            while (i < n5) {
                if (h5[i] > hi) hi = h5[i]
                if (l5[i] < lo) lo = l5[i]
                i = i + 1
            }
            val f = fib(hi, lo)
            sb.append("Fib 0.382/0.5/0.618: ")
            sb.append(nz(f[2])).append(" / ").append(nz(f[3])).append(" / ").append(nz(f[4])).append("\n")
            val zs = zones(c5, a5)
            sb.append("مناطق 5m: ")
            if (zs.isEmpty()) sb.append("لا يوجد")
            var z = 0
            while (z < zs.size && z < 4) {
                sb.append(zs[z].kind).append(" ").append(nz(zs[z].bottom)).append("-").append(nz(zs[z].top)).append("  ")
                z = z + 1
            }
        }
        return sb.toString()
    }

    private fun nz(v: Double): String = if (v.isNaN()) "—" else fmt(v)

    /** Minutes to travel `distance` at the pair's own pace.
     *  A 5m bar typically carries about 0.6 x ATR of net movement here, so the
     *  centre estimate is distance / (0.6 x ATR) bars; the range is +/- 50%.
     *  It is an estimate, labelled as one; it is not a promise. */
    fun eta(distance: Double, atr: Double, tfMinutes: Int): String {
        if (atr.isNaN() || atr <= 0 || distance <= 0) return "غير متاح"
        val bars = distance / (0.6 * atr)
        val mins = bars * tfMinutes
        val lo = Math.round(mins * 0.6).toInt()
        val hi = Math.round(mins * 1.6).toInt()
        if (hi < 2) return "أقل من دقيقتين"
        if (hi < 60) return lo.toString() + "-" + hi + " دقيقة"
        val loH = Math.round(lo / 6.0).toInt() / 10.0
        val hiH = Math.round(hi / 6.0).toInt() / 10.0
        return loH.toString() + "-" + hiH + " ساعة"
    }

    fun tfMinutes(tf: String): Int = when (tf) {
        "1h" -> 60
        "15m" -> 15
        else -> 5
    }

    fun strategies(tfs: List<Pair<String, List<C>>>, spot: Double?, minScore: Int): List<Sig.Cand> {
        val out = ArrayList<Sig.Cand>()
        var htfBias = "range"
        for (p in tfs) {
            if (p.first == "1h" && p.second.size > 60) htfBias = Sig.view("1h", p.second).bias
        }
        for (p in tfs) {
            val tf = p.first
            val cs = p.second
            val n = cs.size
            if (n < 60) continue
            val c = DoubleArray(n) { cs[it].c }
            val h = DoubleArray(n) { cs[it].h }
            val l = DoubleArray(n) { cs[it].l }
            val a = Ind.last(Ind.atr(h, l, c, 14))
            if (a.isNaN() || a <= 0) continue
            val price = if (spot != null && tf == "5m") spot else c[n - 1]
            val rsi = Ind.last(Ind.rsi(c, 14))
            val bands = bb(c)
            val e20 = Ind.last(Ind.ema(c, 20))
            val hist = Ind.macdHist(c)
            val adxv = Ind.adx(h, l, c, 14)
            val age = (System.currentTimeMillis() - cs[n - 1].t) / 60000.0

            var hi = h[n - 60]
            var lo = l[n - 60]
            var i = n - 60
            while (i < n) {
                if (h[i] > hi) hi = h[i]
                if (l[i] < lo) lo = l[i]
                i = i + 1
            }
            val mid = (hi + lo) / 2.0
            val premium = price > mid

            val ideas = ArrayList<Triple<String, String, String>>()

            if (!e20.isNaN()) {
                if (htfBias == "up" && price <= e20 + 0.2 * a && !premium) {
                    ideas.add(Triple("ارتداد EMA20", "buy", "ارتداد للـEMA20 مع ترند صاعد"))
                }
                if (htfBias == "down" && price >= e20 - 0.2 * a && premium) {
                    ideas.add(Triple("ارتداد EMA20", "sell", "ارتداد للـEMA20 مع ترند هابط"))
                }
            }
            var hh20 = h[n - 21]
            var ll20 = l[n - 21]
            i = n - 21
            while (i < n - 1) {
                if (h[i] > hh20) hh20 = h[i]
                if (l[i] < ll20) ll20 = l[i]
                i = i + 1
            }
            if (c[n - 1] > hh20 && c[n - 1] - hh20 < 1.0 * a) {
                ideas.add(Triple("اختراق وريتست", "buy", "اختراق وإعادة اختبار أعلى 20 شمعة"))
            }
            if (c[n - 1] < ll20 && ll20 - c[n - 1] < 1.0 * a) {
                ideas.add(Triple("اختراق وريتست", "sell", "كسر وإعادة اختبار أدنى 20 شمعة"))
            }
            if (!rsi.isNaN() && !bands.lower.isNaN()) {
                if (rsi < 32 && price <= bands.lower + 0.3 * a) {
                    ideas.add(Triple("ارتداد رينج", "buy", "RSI تحت 32 عند الحد السفلي"))
                }
                if (rsi > 68 && price >= bands.upper - 0.3 * a) {
                    ideas.add(Triple("ارتداد رينج", "sell", "RSI فوق 68 عند الحد الأعلى"))
                }
            }
            if (h[n - 1] > hh20 && c[n - 1] < hh20) {
                ideas.add(Triple("اختلاس سيولة", "sell", "اختلاس سيولة فوق القمة وإغلاق تحتها"))
            }
            if (l[n - 1] < ll20 && c[n - 1] > ll20) {
                ideas.add(Triple("اختلاس سيولة", "buy", "اختلاس سيولة تحت القاع وإغلاق فوقه"))
            }

            for (idea in ideas) {
                val strat = idea.first
                val d = idea.second
                val buf = 0.25 * a
                var stop = if (d == "buy") price - 1.2 * a else price + 1.2 * a
                if (d == "buy") stop = min(stop, lo - buf)
                if (d == "sell") stop = max(stop, hi + buf)
                val risk = abs(price - stop)
                if (risk <= 1e-9) continue
                val tp1 = if (d == "buy") price * 1.01 else price * 0.99
                val tp2 = if (d == "buy") price * 1.02 else price * 0.98
                val rr = abs(tp1 - price) / risk

                var sc = 0
                sc = sc + when {
                    htfBias == "up" && d == "buy" -> 15
                    htfBias == "down" && d == "sell" -> 15
                    htfBias == "range" -> 5
                    else -> 0
                }
                sc = sc + if ((d == "buy" && !premium) || (d == "sell" && premium)) 15 else 3
                sc = sc + if (!rsi.isNaN() && ((d == "buy" && rsi < 55) || (d == "sell" && rsi > 45))) 12 else 4
                sc = sc + if ((d == "buy" && hist > 0) || (d == "sell" && hist < 0)) 12 else 4
                sc = sc + if (!adxv.isNaN() && adxv >= 22) 10 else 5
                sc = sc + if (strat.contains("اختراق")) 12 else if (strat.contains("اختلاس")) 10 else 8
                sc = sc + if (tf == "5m") 8 else if (tf == "15m") 10 else 12
                sc = sc + if (age < 20) 5 else 1
                if (sc > 100) sc = 100

                val bl = ArrayList<String>()
                if (sc < minScore) bl.add("الجودة " + sc + " أقل من " + minScore)
                if (age > 30) bl.add("بيانات متأخرة")
                out.add(Sig.Cand(tf, d, price, stop, tp1, tp2, tp2, rr, sc, bl.isEmpty(), bl,
                    strat, idea.third, strat,
                    eta(abs(tp1 - price), a, tfMinutes(tf)),
                    eta(abs(tp2 - price), a, tfMinutes(tf))))
            }
        }
        return out
    }
}
