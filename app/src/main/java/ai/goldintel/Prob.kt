package ai.goldintel

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * 13.0: a real historical result for the best candidate, not a score.
 *
 * For the candidate's own strategy, timeframe and direction this walks the loaded candles bar by
 * bar and asks the same function that produced the live setup — Ext.barIdeas — whether that setup
 * existed on that bar, evaluated only on the candles up to it. Each instance is then walked
 * forward exactly like Logs.decide does: the stop is tested before any target and a bar that
 * touches both counts as a loss. What comes out is a frequency on the loaded range, with its
 * sample size written next to it. It is not a prediction and no probability is invented: an empty
 * or thin sample says so instead of printing a number.
 */
object Prob {

    /** Fewer decided instances than this and no rate or forecast is printed. */
    const val SMALL = 20

    /** How far back the replay looks, and how many bars it may evaluate. */
    private const val WINDOW_BARS = 1500
    private const val SUB_BARS = 500
    private const val MAX_EVAL = 400

    /** 1 cent lot on this account is one ounce, the same unit the risk calculator uses. */
    private const val OZ_PER_LOT = 1.0

    data class S(val n: Int, val tp1: Int, val tp2: Int, val tp3: Int, val stop: Int,
                 val barsSum: Int, val sumWin: Double, val sumLoss: Double, val sumRisk: Double,
                 val sumWinR: Double, val from: Long, val to: Long)

    private fun empty(): S = S(0, 0, 0, 0, 0, 0, 0.0, 0.0, 0.0, 0.0, 0L, 0L)

    /** The 1h bias at every 1h bar, the same test Sig.view uses: close, EMA20, EMA50 in order. */
    private fun biases(c1h: List<C>): IntArray {
        val n = c1h.size
        val out = IntArray(n)
        if (n < 60) return out
        val c = DoubleArray(n) { c1h[it].c }
        val e20 = Ind.ema(c, 20)
        val e50 = Ind.ema(c, 50)
        var i = 0
        while (i < n) {
            if (!e20[i].isNaN() && !e50[i].isNaN()) {
                if (c[i] > e20[i] && e20[i] > e50[i]) out[i] = 1
                if (c[i] < e20[i] && e20[i] < e50[i]) out[i] = -1
            }
            i = i + 1
        }
        return out
    }

    /** The structure of one bar, by the same 3-bar swing rule and up/down test Sig.scan uses. */
    private fun structureAt(sub: List<C>): String {
        val n = sub.size
        if (n < 12) return "range"
        val hi = ArrayList<Int>()
        val lo = ArrayList<Int>()
        var k = 3
        while (k < n - 3) {
            var isHi = true
            var isLo = true
            var j = k - 3
            while (j <= k + 3) {
                if (j != k) {
                    if (sub[j].h >= sub[k].h) isHi = false
                    if (sub[j].l <= sub[k].l) isLo = false
                }
                j = j + 1
            }
            if (isHi) hi.add(k)
            if (isLo) lo.add(k)
            k = k + 1
        }
        if (hi.size >= 2 && lo.size >= 2) {
            val h1 = sub[hi[hi.size - 1]].h
            val h0 = sub[hi[hi.size - 2]].h
            val l1 = sub[lo[lo.size - 1]].l
            val l0 = sub[lo[lo.size - 2]].l
            if (h1 > h0 && l1 > l0) return "up"
            if (h1 < h0 && l1 < l0) return "down"
        }
        return "range"
    }

    /**
     * Every decided instance of this setup on the loaded candles, walked forward. Only instances
     * with a real exit are counted: a setup still open at the end of the data is not a result.
     */
    fun sample(cs: List<C>, c1h: List<C>, tf: String, strat: String, dir: String): S {
        val n = cs.size
        if (n < 130) return empty()
        val buy = dir == "buy"
        val bias = biases(c1h)
        val times = LongArray(c1h.size) { c1h[it].t }
        var start = n - 1 - WINDOW_BARS
        if (start < 60) start = 60
        val end = n - 2
        if (end <= start) return empty()
        val span = end - start
        var step = span / MAX_EVAL
        if (step < 1) step = 1
        val structure = strat == "بنية السوق"

        var nn = 0
        var t1 = 0
        var t2 = 0
        var t3 = 0
        var st = 0
        var barsSum = 0
        var sumWin = 0.0
        var sumLoss = 0.0
        var sumRisk = 0.0
        var sumWinR = 0.0
        var from = 0L
        var to = 0L

        var ptr = 0
        var i = start
        while (i <= end) {
            while (ptr + 1 < times.size && times[ptr + 1] <= cs[i].t) ptr = ptr + 1
            var htf = "range"
            if (ptr < bias.size) {
                if (bias[ptr] > 0) htf = "up"
                if (bias[ptr] < 0) htf = "down"
            }
            var low = i + 1 - SUB_BARS
            if (low < 0) low = 0
            val sub = cs.subList(low, i + 1)
            var found = false
            var a = Double.NaN
            var entry = Double.NaN
            var hi = Double.NaN
            var lo = Double.NaN
            if (structure) {
                val s2 = structureAt(sub)
                if ((buy && s2 == "up") || (!buy && s2 == "down")) {
                    found = true
                    entry = sub[sub.size - 1].c
                    val nn2 = sub.size
                    val h = DoubleArray(nn2) { sub[it].h }
                    val l = DoubleArray(nn2) { sub[it].l }
                    val c = DoubleArray(nn2) { sub[it].c }
                    a = Ind.last(Ind.atr(h, l, c, 14))
                    var hh = h[nn2 - 60]
                    var ll = l[nn2 - 60]
                    var q = nn2 - 60
                    while (q < nn2) {
                        if (h[q] > hh) hh = h[q]
                        if (l[q] < ll) ll = l[q]
                        q = q + 1
                    }
                    hi = hh
                    lo = ll
                }
            } else {
                val bar = try {
                    Ext.barIdeas(tf, sub, htf, null)
                } catch (e: Exception) {
                    null
                }
                if (bar != null) {
                    var q = 0
                    while (q < bar.ideas.size) {
                        val id = bar.ideas[q]
                        if (id.first == strat && id.second == dir) found = true
                        q = q + 1
                    }
                    a = bar.a
                    entry = bar.price
                    hi = bar.hi
                    lo = bar.lo
                }
            }
            if (!found || a.isNaN() || a <= 0.0 || entry.isNaN()) {
                i = i + step
                continue
            }

            // The same stop this app puts on the candidate: STOP_ATR behind the entry, and never
            // inside the 60-bar extreme.
            val buf = 0.25 * a
            var stop = if (buy) entry - Tune.STOP_ATR * a else entry + Tune.STOP_ATR * a
            if (buy) stop = min(stop, lo - buf)
            if (!buy) stop = max(stop, hi + buf)
            val risk = abs(entry - stop)
            if (risk <= 1e-9) {
                i = i + step
                continue
            }
            val tp1m = Tune.tp1(entry, buy)
            val tp2m = Tune.tp2(entry, buy)
            val tp3m = Tune.tp3(entry, buy)
            // 15.0: a target counts as reached on the inner edge of its zone, the same
            // edge the live tracking waits for, and the gain counted is that edge.
            val zw = Zn.HALF_ATR * a
            val tp1 = if (buy) tp1m - zw else tp1m + zw
            val tp2 = if (buy) tp2m - zw else tp2m + zw
            val tp3 = if (buy) tp3m - zw else tp3m + zw

            // Forward walk, exactly as Logs.decide: the stop first, a bar touching both is a loss.
            var reached = 0
            var barsTp1 = 0
            var stopped = false
            var k = i + 1
            while (k < n) {
                val bar = cs[k]
                val hitStop = if (buy) bar.l <= stop else bar.h >= stop
                if (hitStop && reached == 0) {
                    stopped = true
                    break
                }
                if (reached == 0) {
                    if (buy) {
                        if (bar.h >= tp1) {
                            reached = 1
                            barsTp1 = k - i
                        }
                    } else {
                        if (bar.l <= tp1) {
                            reached = 1
                            barsTp1 = k - i
                        }
                    }
                }
                if (reached == 1) {
                    if (buy) {
                        if (bar.h >= tp2) reached = 2
                    } else {
                        if (bar.l <= tp2) reached = 2
                    }
                }
                if (reached == 2) {
                    if (buy) {
                        if (bar.h >= tp3) {
                            reached = 3
                            break
                        }
                    } else {
                        if (bar.l <= tp3) {
                            reached = 3
                            break
                        }
                    }
                }
                k = k + 1
            }
            if (!stopped && reached == 0) {
                i = i + step
                continue
            }
            if (from == 0L) from = cs[i].t
            to = cs[i].t
            nn = nn + 1
            sumRisk = sumRisk + risk
            if (stopped) {
                st = st + 1
                sumLoss = sumLoss + risk
            } else {
                t1 = t1 + 1
                barsSum = barsSum + barsTp1
                if (reached >= 2) t2 = t2 + 1
                if (reached >= 3) t3 = t3 + 1
                var gain = abs(tp1 - entry)
                if (reached >= 3) gain = abs(tp3 - entry)
                else if (reached >= 2) gain = abs(tp2 - entry)
                sumWin = sumWin + gain
                sumWinR = sumWinR + gain / risk
            }
            i = i + step
        }

        return S(nn, t1, t2, t3, st, barsSum, sumWin, sumLoss, sumRisk, sumWinR, from, to)
    }

    /**
     * 15.1: one line for the signals page - the rate with the size of the sample beside
     * it, never a rate on its own and never a forecast.
     */
    fun summary(c: Sig.Cand, cs: List<C>, c1h: List<C>): String {
        val name = if (c.strategy.isBlank()) c.structure else c.strategy
        val s = try {
            sample(cs, c1h, c.tf, name, c.dir)
        } catch (e: Exception) {
            null
        }
        if (s == null || s.n == 0) return "الاحتمال: لا يوجد تاريخ كافٍ لهذا الفريم"
        val rate = Math.round(100.0 * s.tp1 / s.n).toInt()
        val sb = StringBuilder()
        sb.append("الاحتمال: TP1 ").append(rate).append("% من ").append(s.n)
        sb.append(" حالة مشابهة · TP2 ").append(s.tp2)
        sb.append(" · TP3 ").append(s.tp3).append(" · وقف ").append(s.stop)
        if (s.n < SMALL) sb.append(" · عينة صغيرة")
        sb.append(" · ").append(day(s.from)).append(" إلى ").append(day(s.to))
        return sb.toString()
    }

    private fun day(ms: Long): String {
        val f = java.text.SimpleDateFormat("dd/MM", java.util.Locale.US)
        return f.format(java.util.Date(ms))
    }

    /** The two lines the candidate card shows: the frequency with its sample, then the forecast. */
    fun text(c: Sig.Cand, c5: List<C>, c15: List<C>, c1h: List<C>): String {
        val cs = if (c.tf == "15m") c15 else if (c.tf == "1h") c1h else c5
        val name = if (c.strategy.isBlank()) c.structure else c.strategy
        val head = "الاحتمال التاريخي (" + c.tf + " · " + name + ")"
        val s = try {
            sample(cs, c1h, c.tf, name, c.dir)
        } catch (e: Exception) {
            null
        }
        if (s == null || s.n == 0) {
            return head + ": لا يوجد تاريخ كافٍ"
        }
        val rate = Math.round(100.0 * s.tp1 / s.n).toInt()
        val sb = StringBuilder(head)
        sb.append(": TP1 ").append(rate).append("% من ").append(s.n).append(" حالة مشابهة")
        if (s.n < SMALL) sb.append(" · عينة صغيرة")
        sb.append("\nTP2 ").append(s.tp2).append(" · TP3 ").append(s.tp3)
        sb.append(" · وقف ").append(s.stop)
        sb.append(" · من ").append(day(s.from)).append(" إلى ").append(day(s.to))
        if (s.n < SMALL) {
            sb.append("\nالتوقع: مش بينطبع على عينة أقل من ").append(SMALL)
            sb.append(" حالة · كل الأرقام فوق تكرار تاريخي على المدى المحمّل مش تنبؤ")
            return sb.toString()
        }
        val ev = (s.sumWin - s.sumLoss) / s.n * OZ_PER_LOT
        val riskAvg = s.sumRisk / s.n
        val expR = if (riskAvg > 0.0) (s.sumWinR - s.stop) / s.n else Double.NaN
        val bars = if (s.tp1 > 0) s.barsSum / s.tp1 else 0
        sb.append("\nالتوقع لكل 1 لوت (1 أونصة): ").append(fmt(ev)).append("$ لكل صفقة")
        sb.append(" · R متوقع ")
        if (expR.isNaN()) sb.append("غير متاح")
        else sb.append(String.format(java.util.Locale.US, "%.2f", expR))
        sb.append(" · متوسط ").append(bars).append(" شمعة لـTP1")
        sb.append("\nتكرار تاريخي على المدى المحمّل، مش تنبؤ")
        return sb.toString()
    }
}
