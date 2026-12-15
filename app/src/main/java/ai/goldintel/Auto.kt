package ai.goldintel

import java.util.Calendar
import java.util.TimeZone
import kotlin.math.abs

/**
 * 9.0 «تحليل آلي»: a short Arabic narrative built only from the numbers this app already
 * computed on the candles it already loaded. Every line names the value behind it, a conflict
 * between timeframes is said plainly, and nothing here is generated text or a guess: no
 * probability, no promise, and no direction without its evidence.
 *
 * 11.1: the card is built line by line from this text, so no line may be dropped and the card
 * must never bail out as a whole. A timeframe with fewer candles than an indicator needs says
 * «غير متاح» on its own line and the rest of the card still prints.
 */
object Auto {

    /** Below this, an indicator built on these candles is not computed at all. */
    private const val MIN_BARS = 30

    private fun biasAr(b: String): String = when (b) {
        "up" -> "صاعد"
        "down" -> "هابط"
        "na" -> "غير متاح"
        else -> "جانبي"
    }

    /** «na» means the timeframe itself could not be read, not that the market is flat. */
    private fun biasOf(tf: String, cs: List<C>): String =
        if (cs.size < MIN_BARS) "na" else Sig.view(tf, cs).bias

    private fun num(v: Double): String = if (v.isNaN()) "غير متاح" else fmt(v)

    private fun rsiAr(r: Double): String = when {
        r.isNaN() -> "غير متاح"
        r >= 70 -> "تشبع شرائي " + num(r)
        r <= 30 -> "تشبع بيعي " + num(r)
        r > 50 -> "فوق 50 بميل صاعد " + num(r)
        r < 50 -> "تحت 50 بميل هابط " + num(r)
        else -> "عند 50 " + num(r)
    }

    private fun adxAr(a: Double): String = when {
        a.isNaN() -> "غير متاح"
        a >= 25 -> "قوي " + num(a)
        a >= 20 -> "بداية اتجاه " + num(a)
        else -> "ضعيف " + num(a)
    }

    private fun histAr(v: Double): String = when {
        v.isNaN() -> "غير متاح"
        v > 0 -> "موجب " + num(v)
        v < 0 -> "سالب " + num(v)
        else -> "صفر"
    }

    private fun levels(cs: List<C>, price: Double): String {
        if (price.isNaN()) return "غير متاح · مفيش سعر محسوب"
        val n = cs.size
        if (n < 7) return "غير متاح · محتاج شموع أكتر"
        var above = Double.NaN
        var below = Double.NaN
        var k = 3
        while (k < n - 3) {
            var isHi = true
            var isLo = true
            var j = k - 3
            while (j <= k + 3) {
                if (j != k) {
                    if (cs[j].h >= cs[k].h) isHi = false
                    if (cs[j].l <= cs[k].l) isLo = false
                }
                j = j + 1
            }
            if (isHi && cs[k].h > price && (above.isNaN() || cs[k].h < above)) above = cs[k].h
            if (isLo && cs[k].l < price && (below.isNaN() || cs[k].l > below)) below = cs[k].l
            k = k + 1
        }
        val sb = StringBuilder()
        if (above.isNaN()) sb.append("مفيش قمة فوق السعر في الشموع المحمّلة")
        else sb.append("مقاومة ").append(fmt(above)).append(" تبعد ").append(fmt(above - price)).append("$")
        sb.append(" · ")
        if (below.isNaN()) sb.append("مفيش قاع تحت السعر في الشموع المحمّلة")
        else sb.append("دعم ").append(fmt(below)).append(" يبعد ").append(fmt(price - below)).append("$")
        return sb.toString()
    }

    private fun sessionAr(now: Long): String {
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC"))
        cal.timeInMillis = now
        val min = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
        val london = min in 420..960
        val ny = min in 750..1260
        val sb = StringBuilder()
        sb.append("لندن ").append(if (london) "مفتوحة" else "مقفولة")
        sb.append(" · نيويورك ").append(if (ny) "مفتوحة" else "مقفولة")
        if (london && ny) sb.append(" · تداخل (أعلى سيولة)")
        else if (!london && !ny) sb.append(" · آسيا (سيولة أضعف)")
        return sb.toString()
    }

    private fun spreadAr(f: Feed): String {
        if (f.spread.isNaN()) {
            return if (f.spreadNote.isEmpty()) "غير متاح" else f.spreadNote
        }
        var s = "الحالي " + Fd.fmt3(f.spread)
        if (!f.spreadAvg.isNaN()) s = s + " ومتوسط " + Br.SPREAD_WINDOW + " " + Fd.fmt3(f.spreadAvg)
        if (f.spreadBlock.isNotEmpty()) s = s + " · " + f.spreadBlock
        return s
    }

    private fun newsAr(news: List<News.Event>, now: Long): String {
        if (news.isEmpty()) return "تقويم الأخبار مش متاح دلوقتي"
        val b = News.blackout(news, now)
        if (b != null) return "نافذة خبر قوي مفتوحة: " + b.title + " - " + News.whenText(b.at)
        val next = News.next(news, now, 1)
        if (next.isEmpty()) return "مفيش خبر قوي قادم في التقويم"
        val e = next[0]
        return "أقرب خبر قوي: " + e.title + " - " + News.whenText(e.at)
    }

    /** 10.0: the card ends with one explicit conclusion taken from the same scored candidate. */
    private fun conclusion(news: List<News.Event>, now: Long, cands: List<Sig.Cand>): String {
        val b = News.blackout(news, now)
        if (b != null) return "الخلاصة: لا تداول · نافذة خبر قوي: " + b.title
        if (cands.isEmpty()) return "الخلاصة: لا تداول · مفيش مرشح محسوب على الشموع الحالية"
        var best = cands[0]
        for (cd in cands) if (cd.score > best.score) best = cd
        val sb = StringBuilder()
        sb.append("الخلاصة: ")
        sb.append(if (best.dir == "buy") "شراء" else "بيع")
        sb.append(" على ").append(best.tf)
        sb.append(" · الجودة ").append(best.score).append("/100")
        if (best.factorsFor.isEmpty()) {
            sb.append(if (best.forSum > 0) " · العوامل محسوبة بس مش مسجلة"
            else if (best.avail > 0) " · مفيش عامل مؤيد - كل المتاح معارض"
            else " · مفيش مكوّن متاح على الشموع المحمّلة")
        } else {
            sb.append(" · أقوى سبب: ").append(best.factorsFor[0])
        }
        if (!best.ok && best.blockers.isNotEmpty()) {
            sb.append(" · مرفوضة: ").append(best.blockers[0])
        }
        if (best.againstSum > 0 && best.againstSum >= best.forSum) {
            sb.append(" · الأدلة متعارضة: ")
            if (best.factorsAgainst.isEmpty()) sb.append("العوامل المعارضة أغلب")
            else sb.append(best.factorsAgainst[0])
        }
        return sb.toString()
    }

    fun text(f: Feed, news: List<News.Event>, now: Long, cands: List<Sig.Cand> = emptyList()): String {
        // Only a feed with no candles at all stops the card: anything less is said on its own line.
        if (f.c5.isEmpty() || f.c15.isEmpty() || f.c1h.isEmpty()) {
            return "مفيش شموع محمّلة على كل الفريمات: التحليل الآلي مش ممكن"
        }
        val px = f.price ?: f.c5[f.c5.size - 1].c
        val h5 = DoubleArray(f.c5.size) { f.c5[it].h }
        val l5 = DoubleArray(f.c5.size) { f.c5[it].l }
        val c5 = DoubleArray(f.c5.size) { f.c5[it].c }
        val h15 = DoubleArray(f.c15.size) { f.c15[it].h }
        val l15 = DoubleArray(f.c15.size) { f.c15[it].l }
        val c15 = DoubleArray(f.c15.size) { f.c15[it].c }
        val h1h = DoubleArray(f.c1h.size) { f.c1h[it].h }
        val l1h = DoubleArray(f.c1h.size) { f.c1h[it].l }
        val c1h = DoubleArray(f.c1h.size) { f.c1h[it].c }

        val sb = StringBuilder()
        val b5 = biasOf("5m", f.c5)
        val b15 = biasOf("15m", f.c15)
        val b1h = biasOf("1h", f.c1h)
        sb.append("الاتجاه من الإغلاق مقابل EMA20 و EMA50: 5m ").append(biasAr(b5))
        sb.append(" · 15m ").append(biasAr(b15))
        sb.append(" · 1h ").append(biasAr(b1h))
        if ((b5 == "up" && b1h == "down") || (b5 == "down" && b1h == "up")) {
            sb.append(" · تعارض بين 5m و1h: 5m ").append(biasAr(b5))
            sb.append(" والـ1h ").append(biasAr(b1h))
        } else if (b5 == b1h && b5 != "range" && b5 != "na") {
            sb.append(" · الفريمين متوافقين")
        }
        sb.append("\n")

        sb.append("قوة الاتجاه ADX(14): 5m ")
        sb.append(if (f.c5.size < MIN_BARS) "غير متاح" else adxAr(Ind.adx(h5, l5, c5, 14)))
        sb.append(" · 15m ")
        sb.append(if (f.c15.size < MIN_BARS) "غير متاح" else adxAr(Ind.adx(h15, l15, c15, 14)))
        sb.append(" · 1h ")
        sb.append(if (f.c1h.size < MIN_BARS) "غير متاح" else adxAr(Ind.adx(h1h, l1h, c1h, 14)))
        sb.append("\n")

        sb.append("RSI(14): 5m ")
        sb.append(if (f.c5.size < MIN_BARS) "غير متاح" else rsiAr(Ind.last(Ind.rsi(c5, 14))))
        sb.append(" · 1h ")
        sb.append(if (f.c1h.size < MIN_BARS) "غير متاح" else rsiAr(Ind.last(Ind.rsi(c1h, 14))))
        sb.append("\n")

        sb.append("MACD(12,26,9) هيستوجرام: 5m ")
        sb.append(if (f.c5.size < MIN_BARS) "غير متاح" else histAr(Ind.macdHist(c5)))
        sb.append(" · 1h ")
        sb.append(if (f.c1h.size < MIN_BARS) "غير متاح" else histAr(Ind.macdHist(c1h)))
        sb.append("\n")

        val vw = if (f.c5.size < MIN_BARS) Double.NaN else Ext.vwap(f.c5)
        val e200 = if (f.c5.size < 200) Double.NaN else Ind.last(Ind.ema(c5, 200))
        sb.append("السعر ")
        if (px.isNaN()) {
            sb.append("غير متاح")
        } else {
            sb.append(fmt(px))
            if (vw.isNaN()) {
                sb.append(" · VWAP اليومي غير متاح")
                if (f.c5.size < MIN_BARS) sb.append(": شموع 5m أقل من ").append(MIN_BARS)
                else sb.append(": فوليوم اليوم صفر")
            } else {
                sb.append(" · ").append(if (px >= vw) "فوق" else "تحت")
                sb.append(" VWAP ").append(fmt(vw)).append(" بـ").append(fmt(abs(px - vw))).append("$")
            }
            if (e200.isNaN()) {
                sb.append(" · EMA200 غير متاح: شموع 5m أقل من 200")
            } else {
                sb.append(" · ").append(if (px >= e200) "فوق" else "تحت")
                sb.append(" EMA200 ").append(fmt(e200)).append(" بـ").append(fmt(abs(px - e200))).append("$")
            }
        }
        sb.append("\n")

        sb.append("أقرب المستويات من قمم وقيعان 5m: ").append(levels(f.c5, px)).append("\n")

        val atr5 = if (f.c5.size < MIN_BARS) Double.NaN else Ind.last(Ind.atr(h5, l5, c5, 14))
        if (f.c5.size < 60 || atr5.isNaN() || atr5 <= 0.0) {
            sb.append("النماذج النشطة على 5m: غير متاح · محتاج 60 شمعة وATR محسوب")
        } else {
            val pats = Ext.patterns(f.c5, atr5)
            val real = ArrayList<String>()
            for (p0 in pats) if (!p0.startsWith("مفيش نموذج")) real.add(p0)
            if (real.isEmpty()) {
                sb.append("النماذج النشطة على 5m: مفيش نموذج هندسي مكتمل")
            } else {
                sb.append("النماذج النشطة على 5m: ")
                var i = 0
                while (i < real.size && i < 3) {
                    if (i > 0) sb.append(" · ")
                    sb.append(real[i])
                    i = i + 1
                }
            }
        }
        sb.append("\n")

        sb.append("الجلسة: ").append(sessionAr(now))
        sb.append(" · السبريد: ").append(spreadAr(f))
        sb.append(" · الأخبار: ").append(newsAr(news, now))
        sb.append("\n")

        sb.append("مبني على القيم المحسوبة داخل التطبيق، مش نموذج لغوي")
        sb.append("\n").append(conclusion(news, now, cands))
        return sb.toString()
    }
}
