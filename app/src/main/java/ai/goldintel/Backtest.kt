package ai.goldintel

import kotlin.math.abs

/** Historical check of one rule set on the candles the app already has.
 *
 *  The rule under test is deliberately simple and stated on screen:
 *  trade only with the EMA20/EMA50 trend, stop at 1.2 x ATR,
 *  targets at 0.5% and 1.0% of entry. A trade is counted as a loss when the
 *  stop is touched before the target, and when a single bar touches both we
 *  count it as a loss (the pessimistic assumption, since we have no ticks).
 *
 *  Nothing here is a forecast: it is the observed record of that rule on this
 *  sample, with its size reported. */
object Bt {

    data class Stats(
        val n: Int,
        val tp1First: Int,
        val tp2First: Int,
        val slFirst: Int,
        val avgR: Double,
        val fromTs: Long,
        val toTs: Long
    ) {
        val tp1Pct: Double get() = if (n == 0) 0.0 else 100.0 * tp1First / n
        val tp2Pct: Double get() = if (n == 0) 0.0 else 100.0 * tp2First / n
        val slPct: Double get() = if (n == 0) 0.0 else 100.0 * slFirst / n
    }

    fun run(c5: List<C>, maxBarsAhead: Int = 200): Stats {
        val n = c5.size
        if (n < 120) return Stats(0, 0, 0, 0, 0.0, 0L, 0L)
        val c = DoubleArray(n) { c5[it].c }
        val h = DoubleArray(n) { c5[it].h }
        val l = DoubleArray(n) { c5[it].l }
        val e20 = Ind.ema(c, 20)
        val e50 = Ind.ema(c, 50)
        val a = Ind.atr(h, l, c, 14)

        var tp1 = 0
        var tp2 = 0
        var sl = 0
        var rSum = 0.0
        var trades = 0

        var i = 60
        while (i < n - 2) {
            val atrV = a[i]
            if (atrV.isNaN() || atrV <= 0 || e20[i].isNaN() || e50[i].isNaN()) {
                i = i + 1
                continue
            }
            val buy = c[i] > e20[i] && e20[i] > e50[i]
            val sell = c[i] < e20[i] && e20[i] < e50[i]
            if (!buy && !sell) {
                i = i + 1
                continue
            }
            val entry = c[i]
            val risk = Tune.STOP_ATR * atrV
            val stop = if (buy) entry - risk else entry + risk
            val t1 = Tune.tp1(entry, buy)
            val t2 = Tune.tp2(entry, buy)
            var outcome = ""
            var j = i + 1
            val last = minOf(n - 1, i + maxBarsAhead)
            while (j <= last) {
                if (buy) {
                    if (l[j] <= stop) {
                        outcome = "sl"
                        break
                    }
                    if (h[j] >= t2) {
                        outcome = "tp2"
                        break
                    }
                    if (h[j] >= t1) {
                        outcome = "tp1"
                        break
                    }
                } else {
                    if (h[j] >= stop) {
                        outcome = "sl"
                        break
                    }
                    if (l[j] <= t2) {
                        outcome = "tp2"
                        break
                    }
                    if (l[j] <= t1) {
                        outcome = "tp1"
                        break
                    }
                }
                j = j + 1
            }
            if (outcome.isEmpty()) {
                i = i + 1
                continue
            }
            trades = trades + 1
            when (outcome) {
                "tp1" -> {
                    tp1 = tp1 + 1
                    rSum = rSum + abs(t1 - entry) / risk
                }
                "tp2" -> {
                    tp2 = tp2 + 1
                    rSum = rSum + abs(t2 - entry) / risk
                }
                else -> {
                    sl = sl + 1
                    rSum = rSum - 1.0
                }
            }
            i = j
        }

        val avg = if (trades == 0) 0.0 else rSum / trades
        return Stats(trades, tp1, tp2, sl, avg, c5[0].t, c5[n - 1].t)
    }
}
