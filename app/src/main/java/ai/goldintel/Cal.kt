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
 * The live screen can only judge the last page of candles. Here every number is computed from the
 * deepest series the app has for that timeframe, and each one is printed with its sample size and
 * the dates it covers, so nothing looks deeper than it is.
 *
 * What is real and what is missing, stated once and printed on the card:
 *  - the candles, the score of every point, the entry, the stop and the three targets are the
 *    app's own rule set (STOP_ATR, TP1/TP2/TP3) applied at that bar and walked forward with the
 *    same bar-by-bar rule the backtest uses: a bar that touches the stop and a target at once is
 *    counted as the stop;
 *  - the higher timeframe bias comes from the cached series one step up (5m/15m read the hour,
 *    the hour reads the day), found at the candle's own timestamp;
 *  - dollar, yield, silver, the news window and the spread are not available historically, so
 *    they go in as غير متاح and the score is normalised over the weight that was actually there.
 *
 * A timeframe with fewer than 3 decided points prints «عينة صغيرة» instead of a percentage, and
 * a series too short for the timeframe prints «بيانات غير كافية لهذا الفريم».
 */
object Cal {

    private const val BARS = 200
    private const val WINDOW = 400
    private const val MAX_EVAL = 600
    private const val SMALL = 10

    private var text = ""
    private var builtAt = 0L
    private var stamp = ""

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

    // ------------------------- one timeframe -------------------------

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

    private fun idea(m: LinkedHashMap<String, Tally>, name: String, buy: Boolean,
                     cs: List<C>, i: Int, price: Double, atr: Double,
                     hi60: Double, lo60: Double, at: Long) {
        val t = tradeOf(price, atr, buy, hi60, lo60)
        pick(m, name).add(walk(cs, i, buy, t), at)
    }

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
            val win = ArrayList<C>(i - from + 1)
            var k = from
            while (k <= i) {
                win.add(cs[k])
                k = k + 1
            }
            val w = win.size
            val cl = DoubleArray(w) { win[it].c }
            val hi = DoubleArray(w) { win[it].h }
            val lo = DoubleArray(w) { win[it].l }
            val vo = DoubleArray(w) { win[it].v }
            val price = cl[w - 1]
            val atr = Ind.last(Ind.atr(hi, lo, cl, 14))
            val e20 = Ind.last(Ind.ema(cl, 20))
            val e50 = Ind.last(Ind.ema(cl, 50))
            if (atr.isNaN() || atr <= 0.0 || e20.isNaN() || e50.isNaN()) {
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
            var hi60 = hi[w - 1]
            var lo60 = lo[w - 1]
            var q = w - 60
            if (q < 0) q = 0
            var z = q
            while (z < w) {
                if (hi[z] > hi60) hi60 = hi[z]
                if (lo[z] < lo60) lo60 = lo[z]
                z = z + 1
            }
            val at = win[w - 1].t
            val hb = if (htf.isEmpty()) Wt.NA else htfAt(htf, at)
            val vw = Ext.vwap(win)
            val bb = Ext.bb(cl)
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
            val vsnap = Wt.snapshot(hi, lo, cl, vo)
            val sc = Wt.judge(dir, vsnap, ex).total
            bands[bandOf(sc)].add(walk(cs, i, buy, tradeOf(price, atr, buy, hi60, lo60)), at)
            eval = eval + 1

            val up = hb == 1
            val down = hb == -1
            val premium = price > (hi60 + lo60) / 2.0
            if (up && price <= e20 + 0.2 * atr && !premium) {
                idea(strats, "ارتداد EMA20", true, cs, i, price, atr, hi60, lo60, at)
            }
            if (down && price >= e20 - 0.2 * atr && premium) {
                idea(strats, "ارتداد EMA20", false, cs, i, price, atr, hi60, lo60, at)
            }
            if (up && price <= e50 + 0.3 * atr && !premium) {
                idea(strats, "ارتداد EMA50", true, cs, i, price, atr, hi60, lo60, at)
            }
            if (down && price >= e50 - 0.3 * atr && premium) {
                idea(strats, "ارتداد EMA50", false, cs, i, price, atr, hi60, lo60, at)
            }
            if (!vw.isNaN()) {
                if (up && price <= vw + 0.3 * atr && price >= vw - 0.6 * atr) {
                    idea(strats, "ارتداد VWAP", true, cs, i, price, atr, hi60, lo60, at)
                }
                if (down && price >= vw - 0.3 * atr && price <= vw + 0.6 * atr) {
                    idea(strats, "ارتداد VWAP", false, cs, i, price, atr, hi60, lo60, at)
                }
            }
            if (!bb.upper.isNaN() && bb.width < 0.006) {
                if (price > bb.upper) {
                    idea(strats, "انفجار بولينجر", true, cs, i, price, atr, hi60, lo60, at)
                }
                if (price < bb.lower) {
                    idea(strats, "انفجار بولينجر", false, cs, i, price, atr, hi60, lo60, at)
                }
            }
            if (w > 22) {
                var hh = hi[w - 21]
                var ll = lo[w - 21]
                var m = w - 21
                while (m < w - 1) {
                    if (hi[m] > hh) hh = hi[m]
                    if (lo[m] < ll) ll = lo[m]
                    m = m + 1
                }
                if (price > hh && price - hh < 1.0 * atr) {
                    idea(strats, "اختراق وريتست", true, cs, i, price, atr, hi60, lo60, at)
                }
                if (price < ll && ll - price < 1.0 * atr) {
                    idea(strats, "اختراق وريتست", false, cs, i, price, atr, hi60, lo60, at)
                }
                if (hi[w - 1] > hh && price < hh) {
                    idea(strats, "اختلاس سيولة", false, cs, i, price, atr, hi60, lo60, at)
                }
                if (lo[w - 1] < ll && price > ll) {
                    idea(strats, "اختلاس سيولة", true, cs, i, price, atr, hi60, lo60, at)
                }
            }
            val rsi = Ind.last(Ind.rsi(cl, 14))
            if (!rsi.isNaN() && !bb.lower.isNaN()) {
                if (rsi < 32.0 && price <= bb.lower + 0.3 * atr) {
                    idea(strats, "ارتداد رينج", true, cs, i, price, atr, hi60, lo60, at)
                }
                if (rsi > 68.0 && price >= bb.upper - 0.3 * atr) {
                    idea(strats, "ارتداد رينج", false, cs, i, price, atr, hi60, lo60, at)
                }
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
