package ai.goldintel

import kotlin.math.abs

/** Historical check of one rule set, with an honest out-of-sample split.
 *
 *  Rule under test: trade only with the EMA20/EMA50 trend, skip the thin
 *  liquidity hours (21:00-01:59 UTC), stop at 1.2 x ATR, targets at the
 *  configured percentages. A bar that touches both stop and target counts as a
 *  loss (no ticks, so the pessimistic assumption).
 *
 *  The history is split 60% / 40%: if the second half looks nothing like the
 *  first, the numbers are not something to trust. Nothing here is a forecast. */
object Bt {

    data class One(val n: Int, val tp1: Int, val tp2: Int, val tp3: Int, val sl: Int, val rSum: Double)

    data class Stats(val all: One, val firstHalf: One, val secondHalf: One,
                     val fromTs: Long, val toTs: Long)

    private fun pct(part: Int, n: Int): String =
        if (n == 0) "—" else String.format(java.util.Locale.US, "%.1f", 100.0 * part / n) + "%"

    private fun pctOf(v: Double, n: Int): String =
        if (n == 0) "—" else String.format(java.util.Locale.US, "%.1f", 100.0 * v / n) + "%"

    fun text(o: One, title: String): String {
        val sb = StringBuilder(title)
        sb.append("\nصفقات: ").append(o.n)
        sb.append(" · TP1 ").append(pct(o.tp1, o.n))
        sb.append(" · TP2 ").append(pct(o.tp2, o.n))
        sb.append(" · TP3 ").append(pct(o.tp3, o.n))
        sb.append(" · وقف ").append(pct(o.sl, o.n))
        val avg = if (o.n == 0) 0.0 else o.rSum / o.n
        sb.append("\nمتوسط R: ")
        sb.append(String.format(java.util.Locale.US, "%.2f", avg))
        return sb.toString()
    }

    fun report(s: Stats): String {
        if (s.all.n == 0) return "مفيش عينة كفاية على البيانات المتاحة - مش هحكم على القاعدة"
        val sb = StringBuilder()
        sb.append(text(s.all, "كل العينة"))
        sb.append("\n\n")
        sb.append(text(s.firstHalf, "النص الأول (بناء)"))
        sb.append("\n\n")
        sb.append(text(s.secondHalf, "النص التاني (اختبار)"))
        sb.append("\n\n")
        val a = s.all
        sb.append("القاعدة: مع الترند EMA20/50، بدون ساعات 21-01، وقف 1.2 ATR")
        sb.append("\nالنتايج مش وعد - لو النص التاني مختلف خد الأرقام بحذر")
        return sb.toString()
    }

    private class Acc {
        var n = 0; var tp1 = 0; var tp2 = 0; var tp3 = 0; var sl = 0; var rSum = 0.0
        fun one() = One(n, tp1, tp2, tp3, sl, rSum)
    }

    fun run(c5: List<C>, maxBarsAhead: Int = 200): Stats {
        val n = c5.size
        if (n < 120) return Stats(One(0, 0, 0, 0, 0, 0.0), One(0, 0, 0, 0, 0, 0.0),
            One(0, 0, 0, 0, 0, 0.0), 0L, 0L)
        val c = DoubleArray(n) { c5[it].c }
        val h = DoubleArray(n) { c5[it].h }
        val l = DoubleArray(n) { c5[it].l }
        val e20 = Ind.ema(c, 20)
        val e50 = Ind.ema(c, 50)
        val a = Ind.atr(h, l, c, 14)
        val split = (n * 0.6).toInt()

        val acc = Acc()
        val acc1 = Acc()
        val acc2 = Acc()

        var i = 60
        while (i < n - 2) {
            val atrV = a[i]
            if (atrV.isNaN() || atrV <= 0 || e20[i].isNaN() || e50[i].isNaN()) {
                i = i + 1
                continue
            }
            val hour = ((c5[i].t / 3600000L) % 24L).toInt()
            if (hour >= 21 || hour <= 1) {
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
            val t3 = Tune.tp3(entry, buy)
            var outcome = ""
            var j = i + 1
            val last = minOf(n - 1, i + maxBarsAhead)
            while (j <= last) {
                if (buy) {
                    if (l[j] <= stop) { outcome = "sl"; break }
                    if (h[j] >= t3) { outcome = "tp3"; break }
                    if (h[j] >= t2) { outcome = "tp2"; break }
                    if (h[j] >= t1) { outcome = "tp1"; break }
                } else {
                    if (h[j] >= stop) { outcome = "sl"; break }
                    if (l[j] <= t3) { outcome = "tp3"; break }
                    if (l[j] <= t2) { outcome = "tp2"; break }
                    if (l[j] <= t1) { outcome = "tp1"; break }
                }
                j = j + 1
            }
            if (outcome.isEmpty()) {
                i = i + 1
                continue
            }

            fun put(ac: Acc) {
                ac.n = ac.n + 1
                when (outcome) {
                    "tp1" -> { ac.tp1 = ac.tp1 + 1; ac.rSum = ac.rSum + abs(t1 - entry) / risk }
                    "tp2" -> { ac.tp2 = ac.tp2 + 1; ac.rSum = ac.rSum + abs(t2 - entry) / risk }
                    "tp3" -> { ac.tp3 = ac.tp3 + 1; ac.rSum = ac.rSum + abs(t3 - entry) / risk }
                    else -> { ac.sl = ac.sl + 1; ac.rSum = ac.rSum - 1.0 }
                }
            }
            put(acc)
            if (i < split) put(acc1) else put(acc2)
            i = j
        }

        return Stats(acc.one(), acc1.one(), acc2.one(), c5[0].t, c5[n - 1].t)
    }
}
