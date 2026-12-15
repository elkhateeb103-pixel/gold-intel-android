package ai.goldintel

import java.util.Calendar
import java.util.TimeZone
import kotlin.math.abs

/**
 * 9.0 «تحليل آلي»: a short Arabic narrative built only from the numbers this app already
 * computed on the candles it already loaded. Every line names the value behind it, a conflict
 * between timeframes is said plainly, and nothing here is generated text or a guess: no
 * probability, no promise, and no direction without its evidence.
 */
object Auto {

    private fun biasAr(b: String): String = when (b) {
        "up" -> "صاعد"
        "down" -> "هابط"
        else -> "جانبي"
    }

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
        val n = cs.size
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
            sb.append(" · مفيش عامل مؤيد مسجل")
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
        if (f.c5.size < 60 || f.c15.size < 60 || f.c1h.size < 60) {
            return "بيانات غير كافية: التحليل الآلي محتاج 60 شمعة على كل فريم"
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
        val b5 = Sig.view("5m", f.c5).bias
        val b15 = Sig.view("15m", f.c15).bias
        val b1h = Sig.view("1h", f.c1h).bias
        sb.append("الاتجاه من الإغلاق مقابل EMA20 و EMA50: 5m ").append(biasAr(b5))
        sb.append(" · 15m ").append(biasAr(b15))
        sb.append(" · 1h ").append(biasAr(b1h))
        if (b5 != "range" && b1h != "range" && b5 != b1h) {
            sb.append(" · تعارض بين 5m و1h: 5m ").append(biasAr(b5))
            sb.append(" والـ1h ").append(biasAr(b1h))
        } else if (b5 == b1h && b5 != "range") {
            sb.append(" · الفريمين متوافقين")
        }
        sb.append("\n")

        sb.append("قوة الاتجاه ADX(14): 5m ").append(adxAr(Ind.adx(h5, l5, c5, 14)))
        sb.append(" · 15m ").append(adxAr(Ind.adx(h15, l15, c15, 14)))
        sb.append(" · 1h ").append(adxAr(Ind.adx(h1h, l1h, c1h, 14)))
        sb.append("\n")

        sb.append("RSI(14): 5m ").append(rsiAr(Ind.last(Ind.rsi(c5, 14))))
        sb.append(" · 1h ").append(rsiAr(Ind.last(Ind.rsi(c1h, 14))))
        sb.append("\n")

        sb.append("MACD(12,26,9) هيستوجرام: 5m ").append(histAr(Ind.macdHist(c5)))
        sb.append(" · 1h ").append(histAr(Ind.macdHist(c1h)))
        sb.append("\n")

        val vw = Ext.vwap(f.c5)
        val e200 = Ind.last(Ind.ema(c5, 200))
        sb.append("السعر ").append(fmt(px))
        if (vw.isNaN()) {
            sb.append(" · VWAP اليومي غير متاح: فوليوم اليوم صفر")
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
        sb.append("\n")

        sb.append("أقرب المستويات من قمم وقيعان 5m: ").append(levels(f.c5, px)).append("\n")

        val atr5 = Ind.last(Ind.atr(h5, l5, c5, 14))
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
