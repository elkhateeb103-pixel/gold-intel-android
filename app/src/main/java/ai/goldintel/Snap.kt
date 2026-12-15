package ai.goldintel

import android.app.Activity
import android.content.Intent
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 9.1: one tap hands the state the last refresh already computed to Pally in Telegram.
 *
 * Nothing is sent from the app: the text goes to the Android share sheet and the owner picks the
 * app and the chat. Every number here is a value the refresh computed, or comes from the same
 * candles with the same engines the app already runs - no new source and no guessed value.
 */
object Snap {

    /** The snapshot stays near this; the candle lists go first when it does not fit. */
    const val MAX_CHARS = 2000

    private fun biasAr(b: String): String = when (b) {
        "up" -> "صاعد"
        "down" -> "هابط"
        else -> "جانبي"
    }

    private fun dirAr(dir: String): String = if (dir == "buy") "شراء" else "بيع"

    private fun n2(v: Double): String = if (v.isNaN()) "—" else fmt(v)

    private fun n1(v: Double): String = if (v.isNaN()) "—" else String.format(Locale.US, "%.1f", v)

    /** Where the price sits against a reference the engines computed, said in one word. */
    private fun side(price: Double, ref: Double): String {
        if (price.isNaN() || ref.isNaN() || ref == 0.0) return "غير متاح"
        if (price > ref) return "فوق"
        if (price < ref) return "تحت"
        return "عند"
    }

    private fun ohc(tag: String, k: C): String =
        tag + " O " + fmt(k.o) + " H " + fmt(k.h) + " L " + fmt(k.l) + " C " + fmt(k.c)

    /** Trend, ADX, RSI, ATR, the MACD sign, and the price against VWAP and EMA200. */
    private fun tfBlock(tf: String, cs: List<C>, price: Double): String {
        if (cs.size < 20) return tf + ": بيانات غير كافية"
        val n = cs.size
        val c = DoubleArray(n) { cs[it].c }
        val h = DoubleArray(n) { cs[it].h }
        val l = DoubleArray(n) { cs[it].l }
        val vw = Ext.vwap(cs)
        val e200 = Ind.last(Ind.ema(c, 200))
        val hist = Ind.macdHist(c)
        val macd = if (hist.isNaN()) "—" else if (hist > 0.0) "+" else "-"
        val sb = StringBuilder()
        sb.append(tf).append(" ").append(biasAr(Sig.view(tf, cs).bias))
        sb.append(" · ADX ").append(n1(Ind.adx(h, l, c, 14)))
        sb.append(" · RSI ").append(n1(Ind.last(Ind.rsi(c, 14))))
        sb.append(" · ATR ").append(n2(Ind.last(Ind.atr(h, l, c, 14))))
        sb.append(" · MACD ").append(macd)
        sb.append(" · VWAP ").append(side(price, vw))
        sb.append(" · EMA200 ").append(side(price, e200))
        return sb.toString()
    }

    /** One candidate: side, timeframe, the strategy it came from, entry, stop, the three targets, the score and why it was refused. */
    private fun candText(i: Int, cd: Sig.Cand, shortBlockers: Boolean): String {
        val sb = StringBuilder()
        sb.append(i).append(" ").append(dirAr(cd.dir)).append(" ").append(cd.tf)
        sb.append(" · ").append(if (cd.strategy.isEmpty()) "بنية السوق" else cd.strategy)
        sb.append(" · جودة ").append(cd.score).append("/100\n")
        sb.append("   منطقة الدخول ")
            .append(Zn.compact(cd.entryLo, cd.entryHi, cd.entry)).append("\n")
        sb.append("   وقف ").append(fmt(cd.stop))
        sb.append(" · هدف 1 ").append(Zn.compact(cd.tp1Lo, cd.tp1Hi, cd.tp1))
        sb.append(" · هدف 2 ").append(Zn.compact(cd.tp2Lo, cd.tp2Hi, cd.tp2))
        sb.append(" · هدف 3 ").append(Zn.compact(cd.tp3Lo, cd.tp3Hi, cd.tp3))
            .append("\n")
        if (cd.ok) {
            sb.append("   مقبولة")
        } else if (cd.blockers.isEmpty()) {
            sb.append("   مرفوضة: الجودة أقل من الحد")
        } else if (shortBlockers) {
            sb.append("   موانع: ").append(cd.blockers[0])
        } else {
            sb.append("   موانع: ").append(cd.blockers.joinToString(" / "))
        }
        return sb.toString()
    }

    /** The nearest 5m swing high above the price and swing low below it, with their distance. */
    private fun levelsText(c5: List<C>, price: Double, atr: Double): String {
        if (c5.size < 20) return "المستويات: شموع 5m مش كفاية"
        if (atr.isNaN() || atr <= 0.0) return "المستويات: ATR غير متاح"
        var above = Double.NaN
        var below = Double.NaN
        val n = c5.size
        var k = 3
        while (k < n - 3) {
            val hi = c5[k].h
            val lo = c5[k].l
            var isHi = true
            var isLo = true
            var j = k - 3
            while (j <= k + 3) {
                if (j != k) {
                    if (c5[j].h >= hi) isHi = false
                    if (c5[j].l <= lo) isLo = false
                }
                j = j + 1
            }
            if (isHi && hi > price && (above.isNaN() || hi < above)) above = hi
            if (isLo && lo < price && (below.isNaN() || lo > below)) below = lo
            k = k + 1
        }
        val sb = StringBuilder("المستويات:")
        if (above.isNaN()) {
            sb.append(" مقاومة: مفيش قمة فوق السعر")
        } else {
            sb.append(" مقاومة ").append(fmt(above))
            sb.append(" (+").append(fmt(above - price)).append("$ · ")
            sb.append(String.format(Locale.US, "%.2f", (above - price) / atr)).append(" ATR)")
        }
        if (below.isNaN()) {
            sb.append(" · دعم: مفيش قاع تحت السعر")
        } else {
            sb.append(" · دعم ").append(fmt(below))
            sb.append(" (-").append(fmt(price - below)).append("$ · ")
            sb.append(String.format(Locale.US, "%.2f", (price - below) / atr)).append(" ATR)")
        }
        return sb.toString()
    }

    private fun sessionText(now: Long): String {
        val h = Eight.utcHour(now)
        val name = if (h < 7) "آسيا 00-07 UTC" else if (h < 13) "لندن 07-13 UTC" else "نيويورك 13-24 UTC"
        val sb = StringBuilder("الجلسة: ").append(name)
        sb.append(" · الساعة ").append(h).append(" UTC")
        if (Eight.thinHour(now)) sb.append(" · سيولة ضعيفة 21-02 UTC")
        return sb.toString()
    }

    private fun newsText(news: List<News.Event>, now: Long): String {
        if (news.isEmpty()) return "الأخبار: تقويم الأخبار مش متاح دلوقتي"
        val sb = StringBuilder("الأخبار: ")
        val b = News.blackout(news, now)
        if (b == null) {
            sb.append("مفيش نافذة منع دلوقتي")
        } else {
            sb.append("نافذة منع 45 دقيقة حول ").append(b.title)
            sb.append(" ").append(News.whenText(b.at))
        }
        val nx = News.next(news, now, 1)
        if (nx.isNotEmpty()) {
            sb.append(" · القادم ").append(News.whenText(nx[0].at))
            sb.append(" ").append(nx[0].title)
        }
        return sb.toString()
    }

    /**
     * The plain-text snapshot. `list` is the guarded, sorted candidate list of the last refresh,
     * `feed` the candles and quote it was computed from, `news` the calendar that refresh loaded,
     * `at` the moment of that refresh.
     */
    fun text(list: List<Sig.Cand>, feed: Feed, news: List<News.Event>, at: Long): String {
        val now = if (at > 0L) at else System.currentTimeMillis()
        val c5 = feed.c5
        val c15 = feed.c15
        val c1h = feed.c1h
        val price = feed.price ?: if (c5.isEmpty()) Double.NaN else c5[c5.size - 1].c
        val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date(now))

        fun assemble(shortBlockers: Boolean, candles: String): String {
            val sb = StringBuilder()
            sb.append("لقطة Gold Intel · ").append(stamp).append(" القاهرة\n")
            sb.append("المصدر: ").append(if (feed.bridge) "جسر MT5" else "بيانات عامة")
            if (!feed.bridge && feed.bridgeError.isNotEmpty()) {
                sb.append(" (").append(feed.bridgeError).append(")")
            }
            if (feed.stale) sb.append(" · بيانات متأخرة: ").append(feed.staleWhy)
            sb.append("\n")
            if (c5.isNotEmpty()) {
                val ageSec = (now - c5[c5.size - 1].t) / 1000.0
                sb.append("عمر آخر شمعة 5m: ")
                sb.append(String.format(Locale.US, "%.1f", ageSec / 60.0)).append(" دقيقة")
                sb.append(" · الشموع المحمّلة 5m ").append(c5.size)
                sb.append(" · 15m ").append(c15.size).append(" · 1h ").append(c1h.size)
                sb.append("\n")
            }
            if (feed.spread.isNaN()) {
                sb.append("السبريد: غير متاح")
            } else {
                sb.append("السبريد: ").append(Fd.fmt3(feed.spread))
                if (!feed.spreadAvg.isNaN()) {
                    sb.append(" · المتوسط ").append(Fd.fmt3(feed.spreadAvg))
                }
            }
            if (feed.spreadBlock.isNotEmpty()) sb.append(" · ").append(feed.spreadBlock)
            sb.append("\n")
            sb.append("السعر: ").append(n2(price)).append("\n")
            sb.append("الفريمات:\n")
            sb.append(tfBlock("5m", c5, price)).append("\n")
            sb.append(tfBlock("15m", c15, price)).append("\n")
            sb.append(tfBlock("1h", c1h, price)).append("\n")

            val top = if (list.size > 3) 3 else list.size
            if (top == 0) {
                sb.append("المرشحين: مفيش مرشح على الشموع الحالية\n")
            } else {
                sb.append("أقوى ").append(top).append(":\n")
                var i = 0
                while (i < top) {
                    sb.append(candText(i + 1, list[i], shortBlockers)).append("\n")
                    i = i + 1
                }
            }

            if (candles.isNotEmpty()) {
                sb.append("شموع 5m الأخيرة (الأحدث تحت) وشمعة كل فريم:\n")
                sb.append(candles)
            }

            sb.append(sessionText(now)).append("\n")
            sb.append(newsText(news, now)).append("\n")
            sb.append(levelsText(c5, price, Gd.atrOf(c5))).append("\n")
            sb.append("حد الجودة ").append(Tune.MIN_SCORE)
            sb.append(" · وقف ").append(Tune.STOP_ATR).append(" ATR")
            sb.append(" · TP ").append(Tune.TP1_LABEL).append("/").append(Tune.TP2_LABEL)
            sb.append("/").append(Tune.TP3_LABEL)
            return sb.toString().trimEnd()
        }

        val full = StringBuilder()
        if (c5.size >= 3) {
            var i = c5.size - 3
            while (i < c5.size) {
                full.append("   ").append(ohc("5m", c5[i])).append("\n")
                i = i + 1
            }
        }
        if (c15.isNotEmpty()) {
            full.append("   ").append(ohc("15m", c15[c15.size - 1])).append("\n")
        }
        if (c1h.isNotEmpty()) {
            full.append("   ").append(ohc("1h", c1h[c1h.size - 1])).append("\n")
        }

        val compact = StringBuilder()
        if (c5.isNotEmpty()) {
            compact.append("   ").append(ohc("5m", c5[c5.size - 1])).append("\n")
        }
        if (c15.isNotEmpty()) {
            compact.append("   ").append(ohc("15m", c15[c15.size - 1])).append("\n")
        }
        if (c1h.isNotEmpty()) {
            compact.append("   ").append(ohc("1h", c1h[c1h.size - 1])).append("\n")
        }

        val tries = ArrayList<String>()
        tries.add(assemble(false, full.toString()))
        tries.add(assemble(false, compact.toString()))
        tries.add(assemble(false, ""))
        tries.add(assemble(true, compact.toString()))
        tries.add(assemble(true, ""))
        for (t in tries) {
            if (t.length <= MAX_CHARS) return t
        }
        val last = tries[tries.size - 1]
        return last.substring(0, MAX_CHARS - 2) + "\n…"
    }

    /**
     * Opens the Android share sheet with the snapshot as plain text. The owner picks the app and the
     * chat there; the app never sends anything itself and never opens a chat directly.
     */
    fun share(a: Activity, body: String): Boolean {
        return try {
            val i = Intent(Intent.ACTION_SEND)
            i.type = "text/plain"
            i.putExtra(Intent.EXTRA_SUBJECT, "Gold Intel snapshot")
            i.putExtra(Intent.EXTRA_TEXT, body)
            a.startActivity(Intent.createChooser(i, "شارك مع بولي"))
            true
        } catch (e: Exception) {
            false
        }
    }
}
