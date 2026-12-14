package ai.goldintel

import kotlin.math.abs

/** Historical check of one rule set, with an honest out-of-sample split and a
 *  sensitivity pass over the stop setting.
 *
 *  Rule: trade only with the EMA20/EMA50 trend, skip the thin liquidity hours
 *  (21:00-01:59 UTC), stop at N x ATR, targets at the configured percentages.
 *  A bar that touches both stop and target counts as a loss (no ticks).
 *
 *  The history is split 60% / 40%. The stop variants are judged on the second
 *  half only, so the winner is not the one that fits the part it was picked on. */
object Bt {

    data class One(val n: Int, val tp1: Int, val tp2: Int, val tp3: Int, val sl: Int, val rSum: Double)

    data class Stats(val all: One, val firstHalf: One, val secondHalf: One,
                     val fromTs: Long, val toTs: Long, val sens: List<One>, val sensStop: List<Double>)

    private fun pct(part: Int, n: Int): String =
        if (n == 0) "—" else String.format(java.util.Locale.US, "%.1f", 100.0 * part / n) + "%"

    fun text(o: One, title: String): String {
        val sb = StringBuilder(title)
        sb.append("\nصفقات: ").append(o.n)
        sb.append(" · TP1 ").append(pct(o.tp1, o.n))
        sb.append(" · TP2 ").append(pct(o.tp2, o.n))
        sb.append(" · TP3 ").append(pct(o.tp3, o.n))
        sb.append(" · وقف ").append(pct(o.sl, o.n))
        val avg = if (o.n == 0) 0.0 else o.rSum / o.n
        sb.append("\nمتوسط R: ").append(String.format(java.util.Locale.US, "%.2f", avg))
        return sb.toString()
    }

    private class Acc {
        var n = 0; var tp1 = 0; var tp2 = 0; var tp3 = 0; var sl = 0; var rSum = 0.0
        fun one() = One(n, tp1, tp2, tp3, sl, rSum)
    }

    private fun walk(c5: List<C>, stopAtr: Double, from: Int, to: Int, maxBarsAhead: Int = 200): One {
        val n = c5.size
        if (n < 120 || from >= to) return One(0, 0, 0, 0, 0, 0.0)
        val c = DoubleArray(n) { c5[it].c }
        val h = DoubleArray(n) { c5[it].h }
        val l = DoubleArray(n) { c5[it].l }
        val e20 = Ind.ema(c, 20)
        val e50 = Ind.ema(c, 50)
        val a = Ind.atr(h, l, c, 14)
        val acc = Acc()

        var i = from
        while (i < to - 2) {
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
            val risk = stopAtr * atrV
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
            acc.n = acc.n + 1
            when (outcome) {
                "tp1" -> { acc.tp1 = acc.tp1 + 1; acc.rSum = acc.rSum + abs(t1 - entry) / risk }
                "tp2" -> { acc.tp2 = acc.tp2 + 1; acc.rSum = acc.rSum + abs(t2 - entry) / risk }
                "tp3" -> { acc.tp3 = acc.tp3 + 1; acc.rSum = acc.rSum + abs(t3 - entry) / risk }
                else -> { acc.sl = acc.sl + 1; acc.rSum = acc.rSum - 1.0 }
            }
            i = j
        }
        return acc.one()
    }

    fun run(c5: List<C>): Stats {
        val n = c5.size
        if (n < 120) {
            val z = One(0, 0, 0, 0, 0, 0.0)
            return Stats(z, z, z, 0L, 0L, ArrayList<One>(), ArrayList<Double>())
        }
        val split = (n * 0.6).toInt()
        val all = walk(c5, Tune.STOP_ATR, 60, n)
        val first = walk(c5, Tune.STOP_ATR, 60, split)
        val second = walk(c5, Tune.STOP_ATR, split, n)

        val variants = ArrayList<Double>()
        variants.add(1.0)
        variants.add(1.2)
        variants.add(1.5)
        val outs = ArrayList<One>()
        for (v in variants) outs.add(walk(c5, v, split, n))

        return Stats(all, first, second, c5[0].t, c5[n - 1].t, outs, variants)
    }

    private fun avgR(o: One): Double = if (o.n == 0) 0.0 else o.rSum / o.n

    fun report(s: Stats): String {
        if (s.all.n == 0) return "مفيش عينة كفاية على البيانات المتاحة - مش هحكم على القاعدة"
        val sb = StringBuilder()
        sb.append(text(s.all, "كل العينة"))
        sb.append("\n\n")
        sb.append(text(s.firstHalf, "النص الأول (بناء)"))
        sb.append("\n\n")
        sb.append(text(s.secondHalf, "النص التاني (اختبار)"))
        sb.append("\n\nحساسية الوقف على النص التاني:\n")
        var bestIdx = -1
        var bestR = -99.0
        var k = 0
        while (k < s.sens.size) {
            val o = s.sens[k]
            val r = avgR(o)
            sb.append("وقف ").append(s.sensStop[k]).append("×ATR: ")
            sb.append(o.n).append(" صفقة · TP1 ").append(pct(o.tp1, o.n))
            sb.append(" · متوسط R ").append(String.format(java.util.Locale.US, "%.2f", r))
            if (o.n >= 10 && r > bestR) {
                bestR = r
                bestIdx = k
            }
            sb.append("\n")
            k = k + 1
        }
        if (bestIdx < 0) {
            sb.append("العينة صغيرة على المقارنة - مفيش حكم")
        } else {
            sb.append("الأفضل على النص التاني: وقف ").append(s.sensStop[bestIdx]).append("×ATR")
            sb.append(" (متوسط R ").append(String.format(java.util.Locale.US, "%.2f", bestR)).append(")")
            val cur = Tune.STOP_ATR
            if (abs(cur - s.sensStop[bestIdx]) > 0.001) {
                sb.append("\nالتطبيق شغال حاليًا بـ").append(cur).append("×ATR، والفرق ده قرارك")
            } else {
                sb.append("\nده نفس إعداد التطبيق حاليًا")
            }
        }
        sb.append("\nالقاعدة: مع الترند EMA20/50، بدون ساعات 21-01، أهداف مركبة")
        sb.append("\nالنتايج مش وعد - عينة صغيرة معناها ثقة أقل")
        return sb.toString()
    }
}
