package ai.goldintel

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Twenty additional rule-based setups. Every one is a plain condition on the
 *  candles the app already has: no guesswork, no invented levels. */
object Extra {

    fun ideas(cs: List<C>, a: Double, htf: String): List<Triple<String, String, String>> {
        val out = ArrayList<Triple<String, String, String>>()
        val n = cs.size
        if (n < 60 || a.isNaN() || a <= 0) return out
        val c = DoubleArray(n) { cs[it].c }
        val h = DoubleArray(n) { cs[it].h }
        val l = DoubleArray(n) { cs[it].l }
        val price = c[n - 1]
        val up = htf == "up"
        val down = htf == "down"
        val e200 = Ind.last(Ind.ema(c, 200))
        val rsi = Ind.rsi(c, 14)
        val r = Ind.last(rsi)
        val rPrev = if (rsi.size > 1) rsi[rsi.size - 2] else Double.NaN

        fun add(name: String, dir: String, note: String) {
            out.add(Triple(name, dir, note))
        }

        // 1 EMA200 filter
        if (!e200.isNaN()) {
            if (up && price > e200) add("فوق EMA200", "buy", "السعر فوق متوسط 200 مع ترند صاعد")
            if (down && price < e200) add("تحت EMA200", "sell", "السعر تحت متوسط 200 مع ترند هابط")
        }

        // 2 Donchian 20 breakout
        var hh = h[n - 21]
        var ll = l[n - 21]
        var i = n - 21
        while (i < n - 1) {
            if (h[i] > hh) hh = h[i]
            if (l[i] < ll) ll = l[i]
            i = i + 1
        }
        if (c[n - 1] > hh && up) add("اختراق دونشيان", "buy", "إغلاق فوق أعلى 20 شمعة السابقة")
        if (c[n - 1] < ll && down) add("كسر دونشيان", "sell", "إغلاق تحت أدنى 20 شمعة السابقة")

        // 3 RSI 50 cross
        if (!r.isNaN() && !rPrev.isNaN()) {
            if (rPrev < 50 && r > 50 && up) add("تقاطع RSI 50", "buy", "RSI قطع 50 لفوق")
            if (rPrev > 50 && r < 50 && down) add("تقاطع RSI 50", "sell", "RSI قطع 50 لتحت")
        }

        // 4 three consecutive closes
        if (n > 4) {
            if (c[n - 1] > c[n - 2] && c[n - 2] > c[n - 3] && c[n - 3] > c[n - 4] && up) {
                add("ثلاث شموع صاعدة", "buy", "ثلاث إغلاقات متتالية أعلى")
            }
            if (c[n - 1] < c[n - 2] && c[n - 2] < c[n - 3] && c[n - 3] < c[n - 4] && down) {
                add("ثلاث شموع هابطة", "sell", "ثلاث إغلاقات متتالية أدنى")
            }
        }

        // 5 morning star / evening star (3 candles)
        if (n > 3) {
            val a1 = cs[n - 3]
            val a2 = cs[n - 2]
            val a3 = cs[n - 1]
            val body1 = abs(a1.c - a1.o)
            val body3 = abs(a3.c - a3.o)
            if (a1.c < a1.o && body1 > a && body3 > a && a3.c > a3.o && a3.c > (a1.o + a1.c) / 2) {
                add("نجمة الصباح", "buy", "شمعة هابطة كبيرة ثم شمعة صاعدة كبيرة")
            }
            if (a1.c > a1.o && body1 > a && body3 > a && a3.c < a3.o && a3.c < (a1.o + a1.c) / 2) {
                add("نجمة المساء", "sell", "شمعة صاعدة كبيرة ثم هابطة كبيرة")
            }
            if (a2.h < min(a1.h, a3.h) && a2.l > max(a1.l, a3.l)) {
                if (a3.c > max(a1.o, a1.c) && up) add("اختراق الشمعة الداخلية", "buy", "إغلاق فوق الشمعة الحاضنة")
                if (a3.c < min(a1.o, a1.c) && down) add("كسر الشمعة الداخلية", "sell", "إغلاق تحت الشمعة الحاضنة")
            }
        }

        // 6 tweezer
        if (n > 2) {
            if (abs(cs[n - 1].l - cs[n - 2].l) < 0.1 * a && cs[n - 1].c > cs[n - 1].o && up) {
                add("ملقط قاع", "buy", "قاعين متساويين تقريبًا وإغلاق صاعد")
            }
            if (abs(cs[n - 1].h - cs[n - 2].h) < 0.1 * a && cs[n - 1].c < cs[n - 1].o && down) {
                add("ملقط قمة", "sell", "قمتين متساويتين تقريبًا وإغلاق هابط")
            }
        }

        // 7 VWAP rejection
        val vw = Ext.vwap(cs)
        if (!vw.isNaN()) {
            if (cs[n - 1].l < vw && price > vw && up) add("رفض VWAP", "buy", "كسr VWAP ثم إغلاق فوقه")
            if (cs[n - 1].h > vw && price < vw && down) add("رفض VWAP", "sell", "اختراق VWAP ثم إغلاق تحته")
        }

        // 8 round number reaction
        val round = Math.round(price / 10.0) * 10.0
        if (abs(price - round) < 0.3 * a) {
            if (cs[n - 1].c > cs[n - 1].o && up) add("ارتداد رقم دائري", "buy", "قرب رقم دائري " + fmt(round))
            if (cs[n - 1].c < cs[n - 1].o && down) add("ارتداد رقم دائري", "sell", "قرب رقم دائري " + fmt(round))
        }

        // 9 failed breakout (trap)
        if (h[n - 1] > hh && c[n - 1] < hh) add("فخ صاعد", "sell", "اختراق فاشل فوق القمة وإغلاق تحتها")
        if (l[n - 1] < ll && c[n - 1] > ll) add("فخ هابط", "buy", "كسر فاشل تحت القاع وإغلاق فوقه")

        // 10 previous day high/low
        val day = cs[n - 1].t / 86400000L
        var pdh = Double.NaN
        var pdl = Double.NaN
        i = n - 1
        // step back over today first, or yesterday is the day that is skipped
        while (i >= 0 && cs[i].t / 86400000L >= day) i = i - 1
        while (i >= 0 && cs[i].t / 86400000L == day - 1) {
            if (pdh.isNaN()) pdh = cs[i].h
            pdh = max(pdh, cs[i].h)
            if (pdl.isNaN()) pdl = cs[i].l
            pdl = min(pdl, cs[i].l)
            i = i - 1
        }
        if (!pdh.isNaN() && price > pdh && up) add("اختراق قمة أمس", "buy", "إغلاق فوق أعلى سعر أمس")
        if (!pdl.isNaN() && price < pdl && down) add("كسر قاع أمس", "sell", "إغلاق تحت أدنى سعر أمس")

        // 11 Asian range breakout (00:00-07:00 UTC)
        var ah = Double.NaN
        var al = Double.NaN
        i = n - 1
        // Only today's own 00:00-07:59 UTC bars: the walk stops at the day boundary,
        // so yesterday's Asian hours can no longer widen the range.
        while (i >= 0 && cs[i].t / 86400000L >= day) {
            val hr = (cs[i].t / 3600000L) % 24L
            if (hr <= 7L) {
                if (ah.isNaN()) ah = cs[i].h
                ah = max(ah, cs[i].h)
                if (al.isNaN()) al = cs[i].l
                al = min(al, cs[i].l)
            }
            i = i - 1
        }
        if (!ah.isNaN() && price > ah && up) add("اختراق نطاق آسيا", "buy", "إغلاق فوق نطاق آسيا اليومي")
        if (!al.isNaN() && price < al && down) add("كسر نطاق آسيا", "sell", "إغلاق تحت نطاق آسيا اليومي")

        // 12 volume spike with direction
        val vr = Ext.volRatio(cs, 20)
        if (!vr.isNaN() && vr > 1.8) {
            if (cs[n - 1].c > cs[n - 1].o && up) add("فوليوم عالي صاعد", "buy", "حجم أعلى من المتوسط 1.8 مرة")
            if (cs[n - 1].c < cs[n - 1].o && down) add("فوليوم عالي هابط", "sell", "حجم أعلى من المتوسط 1.8 مرة")
        }

        // 13 OBV turning up with price
        val obv = Ext.obvSlope(cs, 10)
        if (!obv.isNaN()) {
            if (obv > 0 && up && cs[n - 1].c > cs[n - 1].o) add("OBV صاعد", "buy", "تجميع واضح في آخر 10 شموع")
            if (obv < 0 && down && cs[n - 1].c < cs[n - 1].o) add("OBV هابط", "sell", "توزيع واضح في آخر 10 شموع")
        }

        // 14 ATR expansion breakout
        val atrPrev = Ind.atr(h, l, c, 14)[n - 6]
        if (!atrPrev.isNaN() && a > atrPrev * 1.4) {
            if (price > c[n - 2] && up) add("توسع تذبذب صاعد", "buy", "ATR زاد 40% مع إغلاق أعلى")
            if (price < c[n - 2] && down) add("توسع تذبذب هابط", "sell", "ATR زاد 40% مع إغلاق أدنى")
        }

        // 15 EMA20 slope continuation
        val e20a = Ind.ema(c, 20)
        if (e20a.size > 4) {
            val slope = e20a[e20a.size - 1] - e20a[e20a.size - 4]
            if (slope > 0.2 * a && up) add("ميل EMA20 صاعد", "buy", "الميل صاعد في آخر 3 شموع")
            if (slope < -0.2 * a && down) add("ميل EMA20 هابط", "sell", "الميل هابط في آخر 3 شموع")
        }

        // 16 close near extreme of candle (strength)
        val rng = cs[n - 1].h - cs[n - 1].l
        if (rng > 0) {
            val closePos = (cs[n - 1].c - cs[n - 1].l) / rng
            if (closePos > 0.8 && up) add("إغلاق قوي صاعد", "buy", "الإغلاق في أعلى 20% من الشمعة")
            if (closePos < 0.2 && down) add("إغلاق قوي هابط", "sell", "الإغلاق في أدنى 20% من الشمعة")
        }

        // 17 higher low continuation
        if (n > 40) {
            val l1 = l[n - 30]
            val l2 = l[n - 10]
            if (l2 > l1 && price > l2 && up) add("قاع أعلى", "buy", "قاع أعلى جديد مع استمرار الترند")
            val h1 = h[n - 30]
            val h2 = h[n - 10]
            if (h2 < h1 && price < h2 && down) add("قمة أدنى", "sell", "قمة أدنى جديدة مع استمرار الترند")
        }

        return out
    }
}
