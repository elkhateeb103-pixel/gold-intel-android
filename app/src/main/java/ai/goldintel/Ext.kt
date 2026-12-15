package ai.goldintel

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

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

    fun obvSlope(cs: List<C>, p: Int = 20): Double {
        if (cs.size < p + 1) return Double.NaN
        var obv = 0.0
        val start = cs.size - p
        var i = start
        while (i < cs.size) {
            if (cs[i].c > cs[i - 1].c) obv = obv + cs[i].v
            if (cs[i].c < cs[i - 1].c) obv = obv - cs[i].v
            i = i + 1
        }
        return obv
    }

    fun volRatio(cs: List<C>, p: Int = 20): Double {
        if (cs.size < p + 1) return Double.NaN
        var s = 0.0
        var i = cs.size - 1 - p
        while (i < cs.size - 1) {
            s = s + cs[i].v
            i = i + 1
        }
        val avg = s / p
        if (avg <= 0.0) return Double.NaN
        return cs[cs.size - 1].v / avg
    }

    fun pivots(cs: List<C>): DoubleArray {
        if (cs.size < 10) return DoubleArray(0)
        val day = cs[cs.size - 1].t / 86400000L
        var hi = Double.NaN
        var lo = Double.NaN
        var cl = Double.NaN
        var i = cs.size - 1
        // The newest bar belongs to today: step back over today first, or yesterday's
        // range is never reached and every daily pivot stays empty.
        while (i >= 0 && cs[i].t / 86400000L >= day) i = i - 1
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

    private fun piv(cs: List<C>, left: Int = 3): List<Triple<Int, Double, Boolean>> {
        val out = ArrayList<Triple<Int, Double, Boolean>>()
        val n = cs.size
        var k = left
        while (k < n - left) {
            var hh = true
            var ll = true
            var j = k - left
            while (j <= k + left) {
                if (j != k) {
                    if (cs[j].h >= cs[k].h) hh = false
                    if (cs[j].l <= cs[k].l) ll = false
                }
                j = j + 1
            }
            if (hh) out.add(Triple(k, cs[k].h, true))
            if (ll) out.add(Triple(k, cs[k].l, false))
            k = k + 1
        }
        out.sortBy { it.first }
        return out
    }

    fun patterns(cs: List<C>, atr: Double): List<String> {
        val out = ArrayList<String>()
        if (cs.size < 60 || atr.isNaN() || atr <= 0) return out
        val p = piv(cs)
        val highs = p.filter { it.third }
        val lows = p.filter { !it.third }
        val last = cs[cs.size - 1].c
        val tol = 0.25 * atr

        if (highs.size >= 2) {
            val a = highs[highs.size - 2]
            val b = highs[highs.size - 1]
            if (abs(a.second - b.second) <= tol && b.first - a.first >= 5) {
                val neck = lows.filter { it.first > a.first && it.first < b.first }
                    .minByOrNull { it.second }
                if (neck != null) {
                    val broke = last < neck.second
                    out.add("قمة مزدوجة " + fmt(a.second) + "/" + fmt(b.second) +
                        " - خط الرقبة " + fmt(neck.second) + (if (broke) " ✓ مكسور" else " (لسه)"))
                }
            }
        }
        if (lows.size >= 2) {
            val a = lows[lows.size - 2]
            val b = lows[lows.size - 1]
            if (abs(a.second - b.second) <= tol && b.first - a.first >= 5) {
                val neck = highs.filter { it.first > a.first && it.first < b.first }
                    .maxByOrNull { it.second }
                if (neck != null) {
                    val broke = last > neck.second
                    out.add("قاع مزدوج " + fmt(a.second) + "/" + fmt(b.second) +
                        " - خط الرقبة " + fmt(neck.second) + (if (broke) " ✓ مكسور" else " (لسه)"))
                }
            }
        }
        if (highs.size >= 3) {
            val l = highs[highs.size - 3]
            val h = highs[highs.size - 2]
            val r = highs[highs.size - 1]
            val midHigher = h.second > l.second && h.second > r.second
            val shoulders = abs(l.second - r.second) <= 1.5 * tol
            val between = lows.filter { it.first > l.first && it.first < r.first }
            if (midHigher && shoulders && between.size >= 2) {
                val neck = between.minByOrNull { it.second }
                if (neck != null) {
                    val broke = last < neck.second
                    out.add("رأس وكتفين - رقبة " + fmt(neck.second) + (if (broke) " ✓ مكسور" else " (لسه)"))
                }
            }
        }
        if (highs.size >= 2 && lows.size >= 2) {
            val h1 = highs[highs.size - 2]
            val h2 = highs[highs.size - 1]
            val l1 = lows[lows.size - 2]
            val l2 = lows[lows.size - 1]
            if (h2.second < h1.second && l2.second > l1.second) {
                out.add("مثلث متقارب - قمم هابطة وقيعان صاعدة")
            }
            if (abs(h2.second - h1.second) <= tol && l2.second > l1.second) {
                out.add("مثلث صاعد - قمة أفقية وقيعان صاعدة")
            }
            if (abs(l2.second - l1.second) <= tol && h2.second < h1.second) {
                out.add("مثلث هابط - قاع أفقى وقمم هابطة")
            }
        }

        // ---------- 9.0: the eight more structural patterns ----------
        // Every one of them is drawn from the swing pivots above and reported with its boundary:
        // ✓ مكسور when the newest close is beyond it, «لسه» while it is still inside.
        val cnt = cs.size
        if (lows.size >= 2 && highs.size >= 2) {
            val lh1 = highs[highs.size - 2]
            val lh2 = highs[highs.size - 1]
            val ll1 = lows[lows.size - 2]
            val ll2 = lows[lows.size - 1]
            val dh = (lh2.second - lh1.second) / max(1, lh2.first - lh1.first).toDouble()
            val dl = (ll2.second - ll1.second) / max(1, ll2.first - ll1.first).toDouble()
            val flat = 0.15 * atr
            val upper = lh2.second + dh * (cnt - 1 - lh2.first)
            val lower = ll2.second + dl * (cnt - 1 - ll2.first)
            if (dh > 0 && dl > 0 && abs(dh - dl) <= flat) {
                val note = if (last > upper) "✓ مكسور لأعلى" else "لسه"
                out.add("قناة صاعدة - حد علوي " + fmt(upper) + " وحد سفلي " + fmt(lower) + " - " + note)
            } else if (dh < 0 && dl < 0 && abs(dh - dl) <= flat) {
                val note = if (last < lower) "✓ مكسور لتحت" else "لسه"
                out.add("قناة هابطة - حد علوي " + fmt(upper) + " وحد سفلي " + fmt(lower) + " - " + note)
            } else if (dh > 0 && dl > 0 && dl - dh > flat) {
                val note = if (last < lower) "✓ مكسور لتحت" else "لسه"
                out.add("وتد صاعد - الحد السفلي " + fmt(lower) + " - " + note)
            } else if (dh < 0 && dl < 0 && dl - dh > flat) {
                val note = if (last > upper) "✓ مكسور لأعلى" else "لسه"
                out.add("وتد هابط - الحد العلوي " + fmt(upper) + " - " + note)
            }
        }

        if (highs.size >= 3) {
            val a1 = highs[highs.size - 3]
            val a2 = highs[highs.size - 2]
            val a3 = highs[highs.size - 1]
            if (abs(a1.second - a2.second) <= tol && abs(a2.second - a3.second) <= tol &&
                a3.first - a1.first >= 8) {
                val neck = lows.filter { it.first > a1.first && it.first < a3.first }
                    .minByOrNull { it.second }
                if (neck != null) {
                    val note = if (last < neck.second) "✓ مكسور" else "لسه"
                    out.add("قمة ثلاثية " + fmt(a1.second) + "/" + fmt(a2.second) + "/" + fmt(a3.second) +
                        " - خط الرقبة " + fmt(neck.second) + " - " + note)
                }
            }
        }
        if (lows.size >= 3) {
            val a1 = lows[lows.size - 3]
            val a2 = lows[lows.size - 2]
            val a3 = lows[lows.size - 1]
            if (abs(a1.second - a2.second) <= tol && abs(a2.second - a3.second) <= tol &&
                a3.first - a1.first >= 8) {
                val neck = highs.filter { it.first > a1.first && it.first < a3.first }
                    .maxByOrNull { it.second }
                if (neck != null) {
                    val note = if (last > neck.second) "✓ مكسور" else "لسه"
                    out.add("قاع ثلاثي " + fmt(a1.second) + "/" + fmt(a2.second) + "/" + fmt(a3.second) +
                        " - خط الرقبة " + fmt(neck.second) + " - " + note)
                }
            }
        }

        if (cnt >= 40) {
            var boxHi = cs[cnt - 31].h
            var boxLo = cs[cnt - 31].l
            var k = cnt - 31
            while (k < cnt - 1) {
                if (cs[k].h > boxHi) boxHi = cs[k].h
                if (cs[k].l < boxLo) boxLo = cs[k].l
                k = k + 1
            }
            if (boxHi - boxLo <= 3.0 * atr && boxHi - boxLo >= 0.8 * atr) {
                val note = when {
                    last > boxHi -> "✓ مكسور لأعلى"
                    last < boxLo -> "✓ مكسور لتحت"
                    else -> "لسه"
                }
                out.add("نطاق أفقي " + fmt(boxLo) + "-" + fmt(boxHi) + " - " + note)
            }
        }

        if (cnt >= 24) {
            val move = cs[cnt - 6].c - cs[cnt - 16].c
            var cHi = cs[cnt - 5].h
            var cLo = cs[cnt - 5].l
            var k = cnt - 5
            while (k < cnt) {
                if (cs[k].h > cHi) cHi = cs[k].h
                if (cs[k].l < cLo) cLo = cs[k].l
                k = k + 1
            }
            if (abs(move) >= 2.5 * atr && cHi - cLo <= 1.2 * atr) {
                val note = if (move > 0) {
                    if (last > cHi) "✓ مكسور لأعلى" else "لسه"
                } else {
                    if (last < cLo) "✓ مكسور لتحت" else "لسه"
                }
                out.add("علم " + (if (move > 0) "صاعد" else "هابط") + " - تجميع " +
                    fmt(cLo) + "-" + fmt(cHi) + " - " + note)
            }
            var pHi = cs[cnt - 3].h
            var pLo = cs[cnt - 3].l
            k = cnt - 3
            while (k < cnt) {
                if (cs[k].h > pHi) pHi = cs[k].h
                if (cs[k].l < pLo) pLo = cs[k].l
                k = k + 1
            }
            var pHi2 = cs[cnt - 8].h
            var pLo2 = cs[cnt - 8].l
            k = cnt - 8
            while (k < cnt - 3) {
                if (cs[k].h > pHi2) pHi2 = cs[k].h
                if (cs[k].l < pLo2) pLo2 = cs[k].l
                k = k + 1
            }
            if (abs(move) >= 2.0 * atr && (pHi - pLo) < 0.75 * (pHi2 - pLo2)) {
                val note = if (move > 0) {
                    if (last > pHi) "✓ مكسور لأعلى" else "لسه"
                } else {
                    if (last < pLo) "✓ مكسور لتحت" else "لسه"
                }
                out.add("علم مثلث - تقارب " + fmt(pLo) + "-" + fmt(pHi) + " - " + note)
            }
        }

        if (lows.size >= 2) {
            val a1 = lows[lows.size - 2]
            val a2 = lows[lows.size - 1]
            val gap = a2.first - a1.first
            if (abs(a1.second - a2.second) <= 0.35 * atr && gap >= 6 && a2.second > a1.second) {
                val neck = highs.filter { it.first > a1.first && it.first < a2.first }
                    .maxByOrNull { it.second }
                if (neck != null) {
                    val note = if (last > neck.second) "✓ مكسور" else "لسه"
                    out.add("قاعين دائريين " + fmt(a1.second) + "/" + fmt(a2.second) +
                        " - خط الرقبة " + fmt(neck.second) + " - " + note)
                }
            }
        }

        out.addAll(Pat3.patterns(cs, atr))
        if (out.isEmpty()) out.add("مفيش نموذج هندسي مكتمل على 5m دلوقتي")
        return out
    }

    /** Candle shapes: engulfing, pin bar, inside bar breakout. */
    private fun candles(cs: List<C>): List<Pair<String, String>> {
        val out = ArrayList<Pair<String, String>>()
        val n = cs.size
        if (n < 3) return out
        val a = cs[n - 2]
        val b = cs[n - 1]
        val bullEngulf = b.c > b.o && a.c < a.o && b.c >= a.o && b.o <= a.c
        val bearEngulf = b.c < b.o && a.c > a.o && b.c <= a.o && b.o >= a.c
        if (bullEngulf) out.add(Pair("ابتلاع صاعد", "buy"))
        if (bearEngulf) out.add(Pair("ابتلاع هابط", "sell"))
        val range = b.h - b.l
        if (range > 0) {
            val body = abs(b.c - b.o)
            val lower = min(b.o, b.c) - b.l
            val upper = b.h - max(b.o, b.c)
            if (lower > 2 * body && upper < body) out.add(Pair("بن بار صاعد", "buy"))
            if (upper > 2 * body && lower < body) out.add(Pair("بن بار هابط", "sell"))
        }
        if (b.h < a.h && b.l > a.l) {
            out.add(Pair("شمعة داخلية - انتظار اختراق", ""))
        }
        return out
    }

    private fun sessions(now: Long): String {
        val min = ((now / 60000L) % 1440L).toInt()
        val london = min in 420..960
        val ny = min in 750..1260
        val sb = StringBuilder()
        sb.append("الأسواق (UTC): ")
        sb.append("لندن ").append(if (london) "مفتوحة" else "مقفولة")
        sb.append(" · نيويورك ").append(if (ny) "مفتوحة" else "مقفولة")
        if (london && ny) sb.append(" · تداخل (أعلى سيولة)")
        else if (!london && !ny) sb.append(" · آسيا (سيولة أضعف)")
        return sb.toString()
    }

    private fun thinSession(now: Long): Boolean {
        val min = ((now / 60000L) % 1440L).toInt()
        val london = min in 420..960
        val ny = min in 750..1260
        return !london && !ny
    }

    private fun strength(adx: Double, e20: Double, e50: Double, atr: Double): Int {
        if (adx.isNaN() || e20.isNaN() || e50.isNaN() || atr.isNaN() || atr <= 0) return -1
        val adxPart = min(adx / 45.0, 1.0) * 60.0
        val sepPart = min(abs(e20 - e50) / atr, 2.0) / 2.0 * 40.0
        return (adxPart + sepPart).toInt().coerceIn(0, 100)
    }

    private fun freshCross(c: DoubleArray): String {
        if (c.size < 60) return ""
        val e20 = Ind.ema(c, 20)
        val e50 = Ind.ema(c, 50)
        val n = c.size
        var i = max(1, n - 4)
        while (i < n) {
            val prevDiff = e20[i - 1] - e50[i - 1]
            val diff = e20[i] - e50[i]
            if (prevDiff <= 0 && diff > 0) return "تقاطع EMA صاعد جديد (آخر 3 شموع)"
            if (prevDiff >= 0 && diff < 0) return "تقاطع EMA هابط جديد (آخر 3 شموع)"
            i = i + 1
        }
        return "مفيش تقاطع EMA جديد"
    }

    private fun changePct(symbol: String): Double {
        return try {
            val cs = Net.candlesFor(symbol, "1d", "1mo")
            if (cs.size < 6) Double.NaN else {
                val last = cs[cs.size - 1].c
                val base = cs[cs.size - 6].c
                if (base > 0) (last - base) / base * 100.0 else Double.NaN
            }
        } catch (e: Exception) {
            Double.NaN
        }
    }

    private fun crossAsset(): String {
        val sb = StringBuilder()
        val names = listOf(Pair("SI=F", "الفضة"), Pair("BZ=F", "البرنت"))
        for (p in names) {
            val pct = changePct(p.first)
            if (pct.isNaN()) sb.append(p.second).append(" غير متاح\n")
            else {
                sb.append(p.second).append(" ").append(String.format(java.util.Locale.US, "%.1f", pct)).append("%\n")
            }
        }
        return sb.toString()
    }

    private class Gate(val thin: Boolean, val newsTitle: String?,
                       val dxy: Double, val yield10: Double, val silver: Double)

    private fun gate(now: Long): Gate {
        var title: String? = null
        try {
            val b = News.blackout(News.load(), now)
            if (b != null) title = b.title
        } catch (e: Exception) {
            title = null
        }
        return Gate(thinSession(now), title, changePct("DX-Y.NYB"), changePct("^TNX"), changePct("SI=F"))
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
            val pv = pivots(cs)
            if (pv.size == 5) {
                sb.append(" | P ").append(nz(pv[0])).append(" R1 ").append(nz(pv[1])).append(" S1 ").append(nz(pv[2]))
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
            val obv = obvSlope(c5, 20)
            val vr = volRatio(c5, 20)
            sb.append("OBV آخر 20: ").append(if (obv.isNaN()) "—" else fmt(obv / 1000.0) + "k")
            sb.append(" · الفوليوم/المتوسط: ").append(nz(vr)).append("\n")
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
            sb.append("\nالنماذج (5m):\n")
            val pats = patterns(c5, a5)
            var q = 0
            while (q < pats.size) {
                sb.append("• ").append(pats[q]).append("\n")
                q = q + 1
            }

            sb.append(sessions(System.currentTimeMillis())).append("\n")
            val adx5 = Ind.adx(h5, l5, c5a, 14)
            val e20 = Ind.last(Ind.ema(c5a, 20))
            val e50 = Ind.last(Ind.ema(c5a, 50))
            val st = strength(adx5, e20, e50, a5)
            sb.append("قوة الاتجاه: ").append(if (st < 0) "—" else st.toString() + "/100")
            sb.append(" · ").append(freshCross(c5a)).append("\n")
            sb.append(crossAsset())
        }

        sb.append(Ind2.card(c5, c15, c1h))
        sb.append(Ind3.card(c5, c15, c1h))
        return sb.toString()
    }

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

    fun tfMinutes(tf: String): Int = Tf.minutes(tf)

    /** One bar's worth of setups: its ATR, the 60-bar range it sits in, and every idea the rules
     *  produce for that bar. The live scan and the historical replay in Prob.kt both come through
     *  here, so an instance counted from history is the same rule that produced the live candidate. */
    class Bar(val a: Double, val price: Double, val hi: Double, val lo: Double,
              val ideas: List<Triple<String, String, String>>)

    fun barIdeas(tf: String, cs: List<C>, htfBias: String, spot: Double?): Bar? {
        val n = cs.size
        if (n < 60) return null
        val c = DoubleArray(n) { cs[it].c }
        val h = DoubleArray(n) { cs[it].h }
        val l = DoubleArray(n) { cs[it].l }
        val a = Ind.last(Ind.atr(h, l, c, 14))
        if (a.isNaN() || a <= 0.0) return null
        val price = if (spot != null && tf == "5m") spot else c[n - 1]
        val rsi = Ind.last(Ind.rsi(c, 14))
        val bands = bb(c)
        val e20 = Ind.last(Ind.ema(c, 20))
        val e50 = Ind.last(Ind.ema(c, 50))
        val vw = vwap(cs)
        val pv = pivots(cs)
        var hi = h[n - 60]
        var lo = l[n - 60]
        var i = n - 60
        while (i < n) {
            if (h[i] > hi) hi = h[i]
            if (l[i] < lo) lo = l[i]
            i = i + 1
        }
        val premium = price > (hi + lo) / 2.0
        val fibs = fib(hi, lo)
        val cds = candles(cs)
        val ideas = ArrayList<Triple<String, String, String>>()

        if (!e20.isNaN()) {
            if (htfBias == "up" && price <= e20 + 0.2 * a && !premium) {
                ideas.add(Triple("ارتداد EMA20", "buy", "ارتداد للـEMA20 مع ترند صاعد"))
            }
            if (htfBias == "down" && price >= e20 - 0.2 * a && premium) {
                ideas.add(Triple("ارتداد EMA20", "sell", "ارتداد للـEMA20 مع ترند هابط"))
            }
        }
        if (!e50.isNaN()) {
            if (htfBias == "up" && price <= e50 + 0.3 * a && !premium) {
                ideas.add(Triple("ارتداد EMA50", "buy", "عودة للـEMA50 مع ترند صاعد"))
            }
            if (htfBias == "down" && price >= e50 - 0.3 * a && premium) {
                ideas.add(Triple("ارتداد EMA50", "sell", "عودة للـEMA50 مع ترند هابط"))
            }
        }
        if (!vw.isNaN()) {
            if (htfBias == "up" && price <= vw + 0.3 * a && price >= vw - 0.6 * a) {
                ideas.add(Triple("ارتداد VWAP", "buy", "عند VWAP اليومي مع ترند صاعد"))
            }
            if (htfBias == "down" && price >= vw - 0.3 * a && price <= vw + 0.6 * a) {
                ideas.add(Triple("ارتداد VWAP", "sell", "عند VWAP اليومي مع ترند هابط"))
            }
        }
        if (pv.size == 5) {
            if (abs(price - pv[2]) < 0.4 * a && htfBias == "up") {
                ideas.add(Triple("ارتداد بيفوت", "buy", "عند الدعم S1 اليومي"))
            }
            if (abs(price - pv[1]) < 0.4 * a && htfBias == "down") {
                ideas.add(Triple("ارتداد بيفوت", "sell", "عند المقاومة R1 اليومية"))
            }
        }
        if (htfBias == "up") {
            if (abs(price - fibs[3]) < 0.35 * a || abs(price - fibs[4]) < 0.35 * a) {
                ideas.add(Triple("فيبو مع الترند", "buy", "عند 0.5 أو 0.618 فيبو مع ترند صاعد"))
            }
        }
        if (htfBias == "down") {
            if (abs(price - fibs[2]) < 0.35 * a || abs(price - fibs[3]) < 0.35 * a) {
                ideas.add(Triple("فيبو مع الترند", "sell", "عند 0.382 أو 0.5 فيبو مع ترند هابط"))
            }
        }
        if (!bands.upper.isNaN() && bands.width < 0.006) {
            if (price > bands.upper) {
                ideas.add(Triple("انفجار بولينجر", "buy", "اختراق علوي بعد انضغاط التذبذب"))
            }
            if (price < bands.lower) {
                ideas.add(Triple("انفجار بولينجر", "sell", "كسر سفلي بعد انضغاط التذبذب"))
            }
        }
        for (cd in cds) {
            if (cd.second == "buy" && htfBias == "up") {
                ideas.add(Triple("شموع", "buy", cd.first + " مع ترند صاعد"))
            }
            if (cd.second == "sell" && htfBias == "down") {
                ideas.add(Triple("شموع", "sell", cd.first + " مع ترند هابط"))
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
        ideas.addAll(Extra.ideas(cs, a, htfBias))
        ideas.addAll(Set3.ideas(cs, a, htfBias))
        return Bar(a, price, hi, lo, ideas)
    }

    fun strategies(tfs: List<Pair<String, List<C>>>, spot: Double?, minScore: Int): List<Sig.Cand> {
        val out = ArrayList<Sig.Cand>()
        val now = System.currentTimeMillis()
        val g = gate(now)
        var htfBias = "range"
        for (p in tfs) {
            if (p.first == "1h" && p.second.size > 60) htfBias = Sig.view("1h", p.second).bias
        }
        for (p in tfs) {
            val tf = p.first
            val cs = p.second
            val n = cs.size
            if (n < 60) continue
            val bar = barIdeas(tf, cs, htfBias, spot) ?: continue
            val a = bar.a
            val price = bar.price
            val hi = bar.hi
            val lo = bar.lo
            // 15.0: one structure read per timeframe, used by every idea on this bar.
            val zlv = Zn.levels(cs, price)
            // 15.2: a wider bar is not late for being old: the limit follows the timeframe.
            val ageLimit = if (tfMinutes(tf) > 30) (2 * tfMinutes(tf)).toDouble() else 30.0
            val age = (now - cs[n - 1].t) / 60000.0
            val vw = vwap(cs)
            val pats = patterns(cs, a)
            val bullPattern = pats.any { it.contains("قاع مزدوج") || it.contains("رأس وكتفين") || it.contains("مثلث صاعد") }
            val bearPattern = pats.any { it.contains("قمة مزدوجة") || it.contains("مثلث هابط") }
            val c = DoubleArray(n) { cs[it].c }
            val h = DoubleArray(n) { cs[it].h }
            val l = DoubleArray(n) { cs[it].l }
            val vsnap = Wt.snapshot(h, l, c, DoubleArray(n) { cs[it].v })
            val e200 = Ind.last(Ind.ema(c, 200))

            for (idea in bar.ideas) {
                val strat = idea.first
                val d = idea.second
                val isBuy = d == "buy"
                val buf = 0.25 * a
                var stop = if (isBuy) price - Tune.STOP_ATR * a else price + Tune.STOP_ATR * a
                if (isBuy) stop = min(stop, lo - buf)
                if (!isBuy) stop = max(stop, hi + buf)
                val risk = abs(price - stop)
                if (risk <= 1e-9) continue
                val tp1 = Tune.tp1(price, isBuy)
                val tp2 = Tune.tp2(price, isBuy)
                val tp3 = Tune.tp3(price, isBuy)
                val rr = abs(tp1 - price) / risk
                val ez = Zn.band(price, a, zlv.above, zlv.below)
                val z1 = Zn.target(tp1, a)
                val z2 = Zn.target(tp2, a)
                val z3 = Zn.target(tp3, a)

                val ex = HashMap<String, Int>()
                ex["htf"] = if (htfBias == "up") 1 else if (htfBias == "down") -1 else Wt.NEUTRAL
                ex["patterns"] = if (bullPattern) 1 else if (bearPattern) -1 else Wt.NEUTRAL
                ex["vwap"] = if (vw.isNaN()) Wt.NA else if (price >= vw) 1 else -1
                ex["ema200"] = if (e200.isNaN()) Wt.NA else if (price >= e200) 1 else -1
                ex["dollar"] = when {
                    g.dxy.isNaN() -> Wt.NA
                    g.dxy > 0.4 -> -1
                    g.dxy < -0.4 -> 1
                    else -> Wt.NEUTRAL
                }
                ex["yield"] = when {
                    g.yield10.isNaN() -> Wt.NA
                    g.yield10 > 0.4 -> -1
                    g.yield10 < -0.4 -> 1
                    else -> Wt.NEUTRAL
                }
                ex["silver"] = when {
                    g.silver.isNaN() -> Wt.NA
                    g.silver > 0.5 -> 1
                    g.silver < -0.5 -> -1
                    else -> Wt.NEUTRAL
                }
                ex["session"] = if (g.thin) -1 else 1
                ex["news"] = if (g.newsTitle != null) -1 else 1
                ex["spread"] = Wt.NA
                val wres = Wt.judge(d, vsnap, ex)
                val sc = wres.total

                val bl = ArrayList<String>()
                if (g.thin) bl.add("سيولة آسيا ضعيفة")
                if (g.newsTitle != null) bl.add("قرب خبر قوي: " + g.newsTitle)
                if (sc < minScore) bl.add("الجودة " + sc + " أقل من " + minScore)
                if (age > ageLimit) bl.add("بيانات متأخرة")

                out.add(Sig.Cand(tf, d, price, stop, tp1, tp2, tp3, rr, sc, bl.isEmpty(), bl,
                    strat, idea.third, strat,
                    eta(abs(tp1 - price), a, tfMinutes(tf)),
                    eta(abs(tp2 - price), a, tfMinutes(tf)),
                    eta(abs(tp3 - price), a, tfMinutes(tf)),
                    strat,
                    factorsFor = wres.forIt, factorsAgainst = wres.against,
                    missing = wres.missing, forSum = wres.forSum, againstSum = wres.againstSum,
                    avail = wres.avail, forCount = wres.forCount,
                    againstCount = wres.againstCount,
                    entryLo = ez.lo, entryHi = ez.hi,
                    tp1Lo = z1.lo, tp1Hi = z1.hi,
                    tp2Lo = z2.lo, tp2Hi = z2.hi,
                    tp3Lo = z3.lo, tp3Hi = z3.hi))
            }
        }

        val best = ArrayList<Sig.Cand>()
        val seen = HashSet<String>()
        out.sortByDescending { it.score }
        for (cand in out) {
            val key = cand.tf + "|" + cand.dir + "|" + cand.structure
            if (!seen.contains(key)) {
                seen.add(key)
                best.add(cand)
            }
        }
        return best
    }
}
