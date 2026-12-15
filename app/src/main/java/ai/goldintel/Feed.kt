package ai.goldintel

import android.content.Context
import java.util.ArrayList
import java.util.Locale
import kotlin.math.abs

/**
 * What the screen and the background monitor work from: candles, a live price, where they came
 * from, and how late the source is. Every field is either read from the bridge, read from the
 * public feed or left empty; nothing is filled in with a guess.
 *
 * lateMin is how many minutes the newest 5m bar is past the end of its own five minutes. It is
 * always shown, and it never stops the analysis: the engines always work from the newest candles
 * available. Only a source that has really stopped is stale, and only that silences a notification.
 */
data class Feed(
    val c5: List<C>,
    val c15: List<C>,
    val c1h: List<C>,
    val price: Double?,
    val priceAt: Long,
    val bridge: Boolean,
    val bridgeError: String,
    val stale: Boolean,
    val staleWhy: String,
    val lateMin: Int,
    val spread: Double,
    val spreadAvg: Double,
    val spreadBlock: String,
    val spreadNote: String,
    val c1m: List<C> = ArrayList<C>(),
    val c30m: List<C> = ArrayList<C>(),
    val c4h: List<C> = ArrayList<C>(),
    val c1d: List<C> = ArrayList<C>()
) {
    /** 15.1: the candles of one timeframe, whatever card is asking for them. */
    fun series(tf: String): List<C> = when (tf) {
        "1m" -> c1m
        "15m" -> c15
        "30m" -> c30m
        "1h" -> c1h
        "4h" -> c4h
        "1d" -> c1d
        else -> c5
    }
}

object Fd {

    /** One 5m bar lasts this long: its age is counted from the end of that window. */
    const val BAR_MS = 5L * 60L * 1000L

    /** The bridge feeds the terminal's own bar, so two minutes past the close means it stopped. */
    const val BRIDGE_LATE_MAX_MS = 2L * 60L * 1000L

    /** The public feed publishes the 5m bar 10-15 minutes late by design: 30 minutes is stale. */
    const val PUBLIC_LATE_MAX_MS = 30L * 60L * 1000L

    /** A bridge tick older than this is stale. */
    const val TICK_MAX_MS = 30L * 1000L

    fun fmt3(v: Double): String = String.format(Locale.US, "%.3f", v)

    fun load(ctx: Context): Feed {
        val now = System.currentTimeMillis()
        val has = Br.base(ctx).isNotEmpty()
        var bridgeOk = false
        var bridgeWhy = ""
        var tick: Btick? = null
        var c5: List<C> = ArrayList<C>()
        var c15: List<C> = ArrayList<C>()
        var c1h: List<C> = ArrayList<C>()
        var c1m: List<C> = ArrayList<C>()
        var price: Double? = null
        var priceAt = 0L
        var offset = 0L

        if (has) {
            try {
                val t = Br.tick(ctx)
                val a5 = Br.candles(ctx, "5m", 500)
                val a15 = Br.candles(ctx, "15m", 500)
                val a1h = Br.candles(ctx, "1h", 500)
                // 15.2: the minute bars come from the terminal only; without it the
                // series stays empty and the page says so instead of guessing.
                c1m = try {
                    Br.candles(ctx, "1m", 500)
                } catch (e: Exception) {
                    ArrayList<C>()
                }
                if (a5.size >= 60 && a15.size >= 60 && a1h.size >= 60) {
                    tick = t
                    c5 = a5
                    c15 = a15
                    c1h = a1h
                    bridgeOk = true
                    // MT5 stamps candles and ticks in the broker's server time, which can run
                    // ahead of the phone clock. The offset read from the newest candle turns a
                    // server stamp back into the phone's own clock: no age is guessed.
                    val ahead = a5[a5.size - 1].t - now
                    if (ahead > 60000L && ahead < 86400000L) offset = ahead
                    price = t.bid
                    priceAt = t.time - offset
                } else {
                    bridgeWhy = "الجسر رجع شموع أقل من المطلوب"
                }
            } catch (e: Exception) {
                bridgeWhy = e.message ?: "الجسر مش متاح"
            }
        }

        if (!bridgeOk) {
            try {
                c5 = Net.candles("5m", "5d")
                c15 = Net.candles("15m", "1mo")
                c1h = Net.candles("1h", "2y")
                offset = 0L
                val s = Net.spot()
                if (s != null) {
                    price = s
                    priceAt = System.currentTimeMillis()
                } else {
                    price = c5[c5.size - 1].c
                    priceAt = c5[c5.size - 1].t
                }
            } catch (e: Exception) {
                val m = e.message ?: "فشل"
                if (has) throw RuntimeException("الجسر: " + bridgeWhy + " · البيانات العامة: " + m)
                throw RuntimeException(m)
            }
        }

        val lastOpen = c5[c5.size - 1].t
        // How far the newest 5m bar is past the end of its own five-minute window.
        val lateMs = (now + offset) - lastOpen - BAR_MS
        val lateMin = if (lateMs <= 0L) 0 else (lateMs / 60000L).toInt()
        var stale = false
        var why = ""
        if (bridgeOk) {
            if (lateMs > BRIDGE_LATE_MAX_MS) {
                stale = true
                why = "آخر شمعة 5m أقدم من دقيقتين"
            }
            val tk = tick
            if (tk != null) {
                val tAge = (now + offset) - tk.time
                if (tAge > TICK_MAX_MS) {
                    stale = true
                    why = if (why.isEmpty()) "تيك الجسر أقدم من 30 ثانية"
                    else why + " · تيك الجسر أقدم من 30 ثانية"
                }
            }
        } else if (lateMs > PUBLIC_LATE_MAX_MS) {
            stale = true
            why = "آخر شمعة 5m أقدم من 30 دقيقة"
        }

        // 15.2: the wider timeframes. 30m comes from the same feed, 4h is built from the
        // hour bars above, and the day comes from the daily series already cached here.
        var c30: List<C> = ArrayList<C>()
        try {
            c30 = Net.candles("30m", "1mo")
        } catch (e: Exception) {
            c30 = ArrayList<C>()
        }
        val c4h = Tf.resample(c1h, 4)
        var c1d = Hist.cached(ctx, "1d")
        if (c1d.size < 60) {
            c1d = try {
                Net.candles("1d", "2y")
            } catch (e: Exception) {
                Hist.cached(ctx, "1d")
            }
        }

        var spread = Double.NaN
        var avg = Double.NaN
        var block = ""
        var note = ""
        if (bridgeOk && tick != null && tick.spread > 0.0) {
            spread = tick.spread
            avg = Br.avg(ctx)
            if (!avg.isNaN() && spread > Br.SPREAD_MULT * avg) {
                block = "سبريد عالي: الحالي " + fmt3(spread) + " والمتوسط " + fmt3(avg)
            }
            Br.push(ctx, spread)
        } else {
            note = "فحص السبريد غير متاح: مفيش جسر MT5"
        }

        return Feed(
            c5 = c5, c15 = c15, c1h = c1h, price = price, priceAt = priceAt,
            bridge = bridgeOk, bridgeError = bridgeWhy, stale = stale, staleWhy = why,
            lateMin = lateMin, spread = spread, spreadAvg = avg, spreadBlock = block,
            spreadNote = note,
            c1m = c1m, c30m = c30, c4h = c4h, c1d = c1d
        )
    }

    fun srcLine(f: Feed): String {
        val sb = StringBuilder()
        sb.append(if (f.bridge) "المصدر: جسر MT5" else "المصدر: بيانات عامة")
        if (!f.bridge && f.bridgeError.isNotEmpty()) sb.append(" · ").append(f.bridgeError)
        if (f.stale) sb.append(" · بيانات قديمة")
        return sb.toString()
    }

    fun spreadLine(f: Feed): String {
        if (f.spread.isNaN()) return f.spreadNote
        val sb = StringBuilder("السبريد ").append(fmt3(f.spread))
        if (f.spreadAvg.isNaN()) sb.append(" · المتوسط لسه مش متاح")
        else sb.append(" · متوسط آخر ").append(Br.SPREAD_WINDOW).append(": ").append(fmt3(f.spreadAvg))
        if (f.spreadBlock.isNotEmpty()) sb.append(" · ").append(f.spreadBlock)
        return sb.toString()
    }
}

/**
 * The guards that sit between the engines and the screen or a notification. Nothing here changes
 * a score, a target, a stop or an existing threshold: it only blocks a candidate and says why.
 *
 * Late data is not one of those blocks any more: the analysis always runs on the newest candles
 * and the screen shows the delay as a warning line. Only a source that has really stopped is
 * stale, and that is handled where the notification is sent.
 */
object Gd {

    fun atrOf(cs: List<C>): Double {
        if (cs.size < 20) return Double.NaN
        val n = cs.size
        val h = DoubleArray(n) { cs[it].h }
        val l = DoubleArray(n) { cs[it].l }
        val c = DoubleArray(n) { cs[it].c }
        return Ind.last(Ind.atr(h, l, c, 14))
    }

    fun apply(f: Feed, list: List<Sig.Cand>): List<Sig.Cand> {
        val out = ArrayList<Sig.Cand>()
        for (cd in list) {
            val bl = ArrayList<String>()
            for (b in cd.blockers) bl.add(b)
            if (f.spreadBlock.isNotEmpty()) bl.add(f.spreadBlock)
            val cs = f.series(cd.tf)
            val atr = atrOf(cs)
            val px = f.price
            if (px != null && !atr.isNaN() && atr > 0.0 && abs(px - cd.entry) > 0.5 * atr) {
                bl.add("السعر بعد عن الدخول")
            }
            val ok = cd.ok && bl.size == cd.blockers.size
            // Every field the candidate came in with is carried through: this guard only adds a
            // blocker and recomputes ok. Drop one here and the score keeps its value while the
            // reasons behind it disappear from the card.
            out.add(Sig.Cand(
                tf = cd.tf, dir = cd.dir, entry = cd.entry, stop = cd.stop,
                tp1 = cd.tp1, tp2 = cd.tp2, tp3 = cd.tp3, rr = cd.rr,
                score = cd.score, ok = ok, blockers = bl,
                structure = cd.structure, pd = cd.pd, bos = cd.bos,
                eta1 = cd.eta1, eta2 = cd.eta2, eta3 = cd.eta3, strategy = cd.strategy,
                factorsFor = cd.factorsFor, factorsAgainst = cd.factorsAgainst,
                missing = cd.missing, forSum = cd.forSum, againstSum = cd.againstSum,
                avail = cd.avail, forCount = cd.forCount, againstCount = cd.againstCount,
                entryLo = cd.entryLo, entryHi = cd.entryHi,
                tp1Lo = cd.tp1Lo, tp1Hi = cd.tp1Hi,
                tp2Lo = cd.tp2Lo, tp2Hi = cd.tp2Hi,
                tp3Lo = cd.tp3Lo, tp3Hi = cd.tp3Hi
            ))
        }
        out.sortByDescending { it.score }
        return out
    }
}
