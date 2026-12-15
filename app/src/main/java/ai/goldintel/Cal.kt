package ai.goldintel

import android.content.Context
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * 13.1 calibration over the cached history.
 *
 * The live screen only sees the last page of candles. Here every number is computed from the
 * deepest series the app has for that timeframe, and every percentage is printed with its sample
 * size and the dates it covers, so nothing looks deeper than it is.
 *
 * The rules are the app's own: Ext.barIdeas is the same function the live scan calls, so an
 * instance counted here is the same idea the live card would show on that bar, with the same ATR
 * stop, the same three targets and the same walk forward the backtest uses (a bar that touches
 * the stop and a target at once counts as the stop).
 *
 * What is not available historically is said so on the card: the higher timeframe bias comes from
 * the cached series one step up (5m/15m read the hour, the hour reads the day) at the candle's own
 * timestamp; dollar, yield, silver, the news window and the spread do not exist in the archive, so
 * the score is normalised over the weight that was actually there.
 *
 * Fewer than 10 decided points print «عينة صغيرة» instead of a percentage, and a series too short
 * for the timeframe prints «بيانات غير كافية لهذا الفريم».
 */
object Cal {

    private const val BARS = 200
    private const val WINDOW = 400
    private const val MAX_EVAL = 600
    private const val SMALL = 10

    // Written on the loading thread and read by the card on the UI thread.
    @Volatile private var text = ""
    @Volatile private var builtAt = 0L
    @Volatile private var stamp = ""

    private val BAND_LABELS = arrayOf("أقل من 50", "50-59", "60-69", "70-79", "80-100")

    /** True when a calibration from this run of the app is still in memory and fresh. */
    fun ready(): Boolean {
        if (text.isEmpty()) return false
        return System.currentTimeMillis() - builtAt < 6L * 3600L * 1000L
    }

    fun card(c: Context): String {
        if (text.isEmpty()) return "بيتحسب أول مرة مع تحميل التاريخ · اضغط تحديث البيانات"
        return text
    }

    /** Recomputes the whole calibration when the cached series changed or it is older than 6h. */
    fun warm(c: Context) {
        val a = Hist.cached(c, "5m")
        val b = Hist.cached(c, "15m")
        val d = Hist.cached(c, "1h")
        val e = Hist.cached(c, "1d")
        val now = System.currentTimeMillis()
        val st = "" + a.size + "/" + b.size + "/" + d.size + "/" + e.size
        if (text.isNotEmpty() && st == stamp && now - builtAt < 6L * 3600L * 1000L) return
        val sb = StringBuilder()
        sb.append(block(c, "5m", "1h", a))
        sb.append("\n")
        sb.append(block(c, "15m", "1h", b))
        sb.append("\n")
        sb.append(block(c, "1h", "1d", d))
        sb.append("\n")
        sb.append(daily(e))
        sb.append("\nالقاعدة: وقف ").append(Tune.STOP_ATR).append(" ATR · أهداف ")
        sb.append(Tune.TP1_LABEL).append(" / ").append(Tune.TP2_LABEL)
        sb.append(" / ").append(Tune.TP3_LABEL)
        sb.append(" · الدخول بإغلاق الشمعة · أي شمعة تلمس الوقف وهدف مع بعض بتتحسب وقف")
        text = sb.toString()
        stamp = st
        builtAt = now
    }

    // ------------------------- counters -------------------------

    private class Tally {
        var n = 0
        var tp1 = 0
        var tp2 = 0
        var tp3 = 0
        var sl = 0
        var open = 0
        var from = 0L
        var to = 0L

        fun add(o: String, at: Long) {
            n = n + 1
            if (from == 0L || at < from) from = at
            if (at > to) to = at
            if (o == "tp1") tp1 = tp1 + 1
            else if (o == "tp2") tp2 = tp2 + 1
            else if (o == "tp3") tp3 = tp3 + 1
            else if (o == "sl") sl = sl + 1
            else open = open + 1
        }

        fun hits(): Int = tp1 + tp2 + tp3
        fun decided(): Int = tp1 + tp2 + tp3 + sl
    }

    private class Trade(val stop: Double, val tp1: Double, val tp2: Double, val tp3: Double,
                        val risk: Double)

    private fun day(t: Long): String {
        if (t <= 0L) return "—"
        val f = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        f.timeZone = TimeZone.getDefault()
        return f.format(Date(t))
    }

    private fun pctOf(a: Int, b: Int): String {
        if (b <= 0) return "—"
        return String.format(Locale.US, "%.0f", 100.0 * a / b) + "%"
    }

    private fun bandOf(sc: Int): Int {
        if (sc < 50) return 0
        if (sc < 60) return 1
        if (sc < 70) return 2
        if (sc < 80) return 3
        return 4
    }

    private fun thin(t: Long): Boolean {
        val min = ((t / 60000L) % 1440L).toInt()
        val london = min in 420..960
        val ny = min in 750..1260
        return !london && !ny
    }

    /** The trend of the series one step up, read at the candle's own timestamp. */
    private fun htfAt(cs: List<C>, t: Long): Int {
        if (cs.size < 60) return Wt.NA
        if (cs[0].t > t) return Wt.NA
        var lo = 0
        var hi = cs.size - 1
        while (lo < hi) {
            val mid = (lo + hi + 1) / 2
            if (cs[mid].t <= t) lo = mid else hi = mid - 1
        }
        if (lo < 30) return Wt.NA
        var s = lo - 199
        if (s < 0) s = 0
        val a = DoubleArray(lo - s + 1)
        var i = s
        while (i <= lo) {
            a[i - s] = cs[i].c
            i = i + 1
        }
        if (a.size < 60) return Wt.NA
        val e20 = Ind.last(Ind.ema(a, 20))
        val e50 = Ind.last(Ind.ema(a, 50))
        if (e20.isNaN() || e50.isNaN()) return Wt.NA
        val px = a[a.size - 1]
        if (px > e20 && e20 > e50) return 1
        if (px < e20 && e20 < e50) return -1
        return Wt.NEUTRAL
    }

    private fun tradeOf(price: Double, atr: Double, buy: Boolean, hi60: Double, lo60: Double): Trade {
        val buf = 0.25 * atr
        var stop = if (buy) price - Tune.STOP_ATR * atr else price + Tune.STOP_ATR * atr
        if (buy) stop = min(stop, lo60 - buf) else stop = max(stop, hi60 + buf)
        val risk = abs(price - stop)
        return Trade(stop, Tune.tp1(price, buy), Tune.tp2(price, buy), Tune.tp3(price, buy), risk)
    }

    private fun walk(cs: List<C>, i: Int, buy: Boolean, t: Trade): String {
        if (t.risk <= 1e-9) return "open"
        var j = i + 1
        var lim = i + BARS
        if (lim > cs.size - 1) lim = cs.size - 1
        while (j <= lim) {
            val k = cs[j]
            if (buy) {
                if (k.l <= t.stop) return "sl"
                if (k.h >= t.tp3) return "tp3"
                if (k.h >= t.tp2) return "tp2"
                if (k.h >= t.tp1) return "tp1"
            } else {
                if (k.h >= t.stop) return "sl"
                if (k.l <= t.tp3) return "tp3"
                if (k.l <= t.tp2) return "tp2"
                if (k.l <= t.tp1) return "tp1"
            }
            j = j + 1
        }
        return "open"
    }

    private fun pick(m: LinkedHashMap<String, Tally>, k: String): Tally {
        val have = m[k]
        if (have != null) return have
        val t = Tally()
        m[k] = t
        return t
    }

    // ------------------------- one timeframe -------------------------

    private fun block(c: Context, tf: String, htfTf: String, cs: List<C>): String {
        val sb = StringBuilder()
        sb.append("— ").append(Hist.label(tf)).append(" —\n")
        val n = cs.size
        if (n < 260) {
            sb.append("بيانات غير كافية لهذا الفريم (").append(n).append(" شمعة محفوظة)\n")
            return sb.toString()
        }
        val htf = if (htfTf.isEmpty()) ArrayList<C>() else Hist.cached(c, htfTf)
        val bands = Array(5) { Tally() }
        val strats = LinkedHashMap<String, Tally>()
        var eval = 0
        var stride = (n - 60) / MAX_EVAL
        if (stride < 1) stride = 1
        var i = 60
        while (i < n - 2) {
            var from = i - WINDOW + 1
            if (from < 0) from = 0
            val win = cs.subList(from, i + 1)
            val w = win.size
            val cl = DoubleArray(w) { win[it].c }
            val hi = DoubleArray(w) { win[it].h }
            val lo = DoubleArray(w) { win[it].l }
            val vo = DoubleArray(w) { win[it].v }
            val at = win[w - 1].t
            val hb = if (htf.isEmpty()) Wt.NA else htfAt(htf, at)
            val biasStr = if (hb == 1) "up" else if (hb == -1) "down" else "range"
            val bar = Ext.barIdeas(tf, win, biasStr, null)
            if (bar == null) {
                i = i + stride
                continue
            }
            val price = bar.price
            val atr = bar.a
            if (atr.isNaN() || atr <= 0.0) {
                i = i + stride
                continue
            }
            val e20 = Ind.last(Ind.ema(cl, 20))
            val e50 = Ind.last(Ind.ema(cl, 50))
            if (e20.isNaN() || e50.isNaN()) {
                i = i + stride
                continue
            }
            var buy = false
            var dir = ""
            if (price > e20 && e20 > e50) {
                buy = true
                dir = "buy"
            } else if (price < e20 && e20 < e50) {
                buy = false
                dir = "sell"
            }
            if (dir.isEmpty()) {
                i = i + stride
                continue
            }
            val vw = Ext.vwap(win)
            val e200 = Ind.last(Ind.ema(cl, 200))
            val pats = Ext.patterns(win, atr)
            var bull = false
            var bear = false
            var p = 0
            while (p < pats.size) {
                val t = pats[p]
                if (t.contains("قاع مزدوج") || t.contains("رأس وكتفين") || t.contains("مثلث صاعد")) {
                    bull = true
                }
                if (t.contains("قمة مزدوجة") || t.contains("مثلث هابط")) bear = true
                p = p + 1
            }
            val ex = HashMap<String, Int>()
            ex["htf"] = hb
            ex["patterns"] = if (bull) 1 else if (bear) -1 else Wt.NEUTRAL
            ex["vwap"] = if (vw.isNaN()) Wt.NA else if (price >= vw) 1 else -1
            ex["ema200"] = if (e200.isNaN()) Wt.NA else if (price >= e200) 1 else -1
            ex["dollar"] = Wt.NA
            ex["yield"] = Wt.NA
            ex["silver"] = Wt.NA
            ex["news"] = Wt.NA
            ex["spread"] = Wt.NA
            ex["session"] = if (tf == "1d") Wt.NA else if (thin(at)) -1 else 1
            val sc = Wt.judge(dir, Wt.snapshot(hi, lo, cl, vo), ex).total
            bands[bandOf(sc)].add(walk(cs, i, buy, tradeOf(price, atr, buy, bar.hi, bar.lo)), at)
            eval = eval + 1

            for (idea in bar.ideas) {
                val d = idea.second
                if (d != "buy" && d != "sell") continue
                val ib = d == "buy"
                pick(strats, idea.first).add(walk(cs, i, ib, tradeOf(price, atr, ib, bar.hi, bar.lo)), at)
            }
            i = i + stride
        }

        var dec = 0
        var b = 0
        while (b < 5) {
            dec = dec + bands[b].decided()
            b = b + 1
        }
        sb.append("نقاط القياس ").append(eval).append(" من ").append(n).append(" شمعة")
        sb.append(" · محسومة ").append(dec)
        sb.append(" · من ").append(day(cs[60].t)).append(" لـ ").append(day(cs[n - 1].t))
        sb.append("\nفرق السكور (الشموع فقط):")
        var g = 0
        while (g < 5) {
            val t = bands[g]
            val d = t.decided()
            sb.append("\n").append(BAND_LABELS[g]).append(" · ")
            if (t.n == 0) {
                sb.append("مفيش عينة")
            } else if (d < SMALL) {
                sb.append("عينة صغيرة (").append(d).append(" محسومة من ").append(t.n).append(")")
            } else {
                sb.append(d).append(" محسومة · TP1 ").append(pctOf(t.hits(), d))
                sb.append(" · وقف ").append(pctOf(t.sl, d))
            }
            g = g + 1
        }
        sb.append("\nالقواعد على التاريخ:")
        if (strats.isEmpty()) {
            sb.append("\nمفيش قاعدة اشتغلت على السلسلة المحفوظة")
        } else {
            for ((name, t) in strats) {
                val d = t.decided()
                sb.append("\n").append(name).append(" · ")
                if (d < SMALL) {
                    sb.append("عينة صغيرة (").append(d).append(" من ").append(t.n).append(")")
                } else {
                    sb.append(d).append(" محسومة · TP1 ").append(pctOf(t.hits(), d))
                    sb.append(" · وقف ").append(pctOf(t.sl, d))
                }
                sb.append(" · ").append(day(t.from)).append(" لـ ").append(day(t.to))
            }
        }
        sb.append("\nغير متاح تاريخيًا: الدولار · العائد · الفضة · الأخبار · السبريد (السكور متطبع على الوزن المتاح)")
        return sb.toString()
    }

    private fun daily(cs: List<C>): String {
        val sb = StringBuilder("— يومي —\n")
        if (cs.size < 260) {
            sb.append("بيانات غير كافية لهذا الفريم (").append(cs.size).append(" شمعة محفوظة)")
            return sb.toString()
        }
        sb.append(cs.size).append(" شمعة · من ").append(day(cs[0].t))
        sb.append(" لـ ").append(day(cs[cs.size - 1].t))
        sb.append("\nالفريم اليومي مش عليه معايرة: أهداف 0.2% / 0.5% / 1% مش مناسبة لمدى اليوم،")
        sb.append(" والسلسلة دي بتتقرا لاتجاه الفريم الأعلى بتاع الساعة")
        return sb.toString()
    }
}
