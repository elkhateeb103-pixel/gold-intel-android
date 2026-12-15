package ai.goldintel

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * 13.0: twenty-nine more setups. Every one is a plain condition on the candles the app already
 * has: a gap, a range, a level, a candle shape or an indicator reading, with its boundary printed
 * in the note. Nothing is guessed, nothing uses a level that is not in the loaded candles, and the
 * same function is called for the live bar and for every historical bar by Prob.kt.
 */
object Set3 {

    private fun hiIdx(cs: List<C>): ArrayList<Int> {
        val out = ArrayList<Int>()
        val n = cs.size
        var k = 3
        while (k < n - 3) {
            var isHi = true
            var j = k - 3
            while (j <= k + 3) {
                if (j != k && cs[j].h >= cs[k].h) isHi = false
                j = j + 1
            }
            if (isHi) out.add(k)
            k = k + 1
        }
        return out
    }

    private fun loIdx(cs: List<C>): ArrayList<Int> {
        val out = ArrayList<Int>()
        val n = cs.size
        var k = 3
        while (k < n - 3) {
            var isLo = true
            var j = k - 3
            while (j <= k + 3) {
                if (j != k && cs[j].l <= cs[k].l) isLo = false
                j = j + 1
            }
            if (isLo) out.add(k)
            k = k + 1
        }
        return out
    }

    private fun monthKey(t: Long): Int {
        val c = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC"))
        c.timeInMillis = t
        return c.get(java.util.Calendar.YEAR) * 12 + c.get(java.util.Calendar.MONTH)
    }

    fun ideas(cs: List<C>, a: Double, htf: String): List<Triple<String, String, String>> {
        val out = ArrayList<Triple<String, String, String>>()
        val n = cs.size
        if (n < 60 || a.isNaN() || a <= 0.0) return out
        val c = DoubleArray(n) { cs[it].c }
        val h = DoubleArray(n) { cs[it].h }
        val l = DoubleArray(n) { cs[it].l }
        val o = DoubleArray(n) { cs[it].o }
        val v = DoubleArray(n) { cs[it].v }
        val price = c[n - 1]
        val up = htf == "up"
        val down = htf == "down"
        val e8 = Ind.last(Ind.ema(c, 8))
        val e20 = Ind.last(Ind.ema(c, 20))
        val e50 = Ind.last(Ind.ema(c, 50))
        val e200 = Ind.last(Ind.ema(c, 200))
        val e21s = Ind.ema(c, 21)
        val rsi = Ind.rsi(c, 14)
        val r = Ind.last(rsi)
        val hist = Ind.macdHist(c)
        val f12 = Ind.ema(c, 12)
        val s26 = Ind.ema(c, 26)
        val st = Ind2.supertrend(h, l, c, 10, 3.0)
        val kb = Ind2.keltner(h, l, c, 20, 2.0)
        val adxv = Ind.adx(h, l, c, 14)
        val stoch = Ext.stoch(h, l, c)
        val pv = Ext.pivots(cs)
        val zones = Ext.zones(cs, a)
        val vr = Ext.volRatio(cs, 20)
        val fish = Ind3.fisher(h, l, 9)
        var hi60 = h[n - 60]
        var lo60 = l[n - 60]
        var i = n - 60
        while (i < n) {
            if (h[i] > hi60) hi60 = h[i]
            if (l[i] < lo60) lo60 = l[i]
            i = i + 1
        }
        val fibs = Ext.fib(hi60, lo60)
        val day = cs[n - 1].t / 86400000L
        var hh20 = h[n - 21]
        var ll20 = l[n - 21]
        i = n - 21
        while (i < n - 1) {
            if (h[i] > hh20) hh20 = h[i]
            if (l[i] < ll20) ll20 = l[i]
            i = i + 1
        }
        val hiI = hiIdx(cs)
        val loI = loIdx(cs)

        // 1) gap fill: the newest gap still open, price back at its edge.
        var gi = -1
        i = n - 2
        val gapFrom = if (n - 30 > 1) n - 30 else 1
        while (i >= gapFrom) {
            if (cs[i].l > cs[i - 1].h + 0.05 * a || cs[i].h < cs[i - 1].l - 0.05 * a) {
                gi = i
                break
            }
            i = i - 1
        }
        if (gi > 0) {
            if (cs[gi].l > cs[gi - 1].h) {
                if (price > cs[gi].l && price - cs[gi].l < 0.6 * a) {
                    out.add(Triple("ملء الفجوة", "sell", "فجوة لفوق لسه متمليتش من " + fmt(cs[gi - 1].h)))
                }
            } else {
                if (price < cs[gi].h && cs[gi].h - price < 0.6 * a) {
                    out.add(Triple("ملء الفجوة", "buy", "فجوة لتحت لسه متمليتش من " + fmt(cs[gi - 1].l)))
                }
            }
        }

        // 2) opening range breakout: the 07:00-08:00 UTC range of today.
        var orHi = Double.NaN
        var orLo = Double.NaN
        i = n - 1
        while (i >= 0 && cs[i].t / 86400000L == day) {
            val hr = (cs[i].t / 3600000L) % 24L
            if (hr == 7L) {
                if (orHi.isNaN()) orHi = cs[i].h
                orHi = max(orHi, cs[i].h)
                if (orLo.isNaN()) orLo = cs[i].l
                orLo = min(orLo, cs[i].l)
            }
            i = i - 1
        }
        if (!orHi.isNaN() && price > orHi) {
            out.add(Triple("اختراق نطاق الافتتاح", "buy", "فوق نطاق 07:00-08:00 UTC عند " + fmt(orHi)))
        }
        if (!orLo.isNaN() && price < orLo) {
            out.add(Triple("اختراق نطاق الافتتاح", "sell", "تحت نطاق 07:00-08:00 UTC عند " + fmt(orLo)))
        }

        // 3) three drives: three higher highs (or lower lows) and the last one already given back.
        if (hiI.size >= 3) {
            val a1 = hiI[hiI.size - 3]
            val a2 = hiI[hiI.size - 2]
            val a3 = hiI[hiI.size - 1]
            if (h[a2] > h[a1] && h[a3] > h[a2] && h[a3] - price >= 0.5 * a) {
                out.add(Triple("ثلاثة دفعات", "sell", "ثلاث قمم صاعدة والزخم بدأ يهدأ تحت " + fmt(h[a3])))
            }
        }
        if (loI.size >= 3) {
            val a1 = loI[loI.size - 3]
            val a2 = loI[loI.size - 2]
            val a3 = loI[loI.size - 1]
            if (l[a2] < l[a1] && l[a3] < l[a2] && price - l[a3] >= 0.5 * a) {
                out.add(Triple("ثلاثة دفعات", "buy", "ثلاث قيعان هابطة والزخم بدأ يهدأ فوق " + fmt(l[a3])))
            }
        }

        // 4) VCP: the last ten bars inside 60% of the ten before them, above EMA20.
        if (n >= 40) {
            var inHi = cs[n - 10].h
            var inLo = cs[n - 10].l
            i = n - 10
            while (i < n) {
                if (cs[i].h > inHi) inHi = cs[i].h
                if (cs[i].l < inLo) inLo = cs[i].l
                i = i + 1
            }
            var outHi = cs[n - 20].h
            var outLo = cs[n - 20].l
            i = n - 20
            while (i < n - 10) {
                if (cs[i].h > outHi) outHi = cs[i].h
                if (cs[i].l < outLo) outLo = cs[i].l
                i = i + 1
            }
            if ((inHi - inLo) < 0.6 * (outHi - outLo) && !e20.isNaN() && price > e20) {
                out.add(Triple("انضغاط VCP", "buy", "النطاق ضاق 40% والسعر فوق EMA20"))
            }
        }

        // 5) inside-outside-inside.
        if (n >= 6) {
            val inside1 = cs[n - 4].h < cs[n - 5].h && cs[n - 4].l > cs[n - 5].l
            val outside = cs[n - 3].h > cs[n - 5].h && cs[n - 3].l < cs[n - 5].l
            val inside2 = cs[n - 2].h < cs[n - 3].h && cs[n - 2].l > cs[n - 3].l
            if (inside1 && outside && inside2) {
                if (c[n - 2] > o[n - 2]) {
                    out.add(Triple("داخل-خارج-داخل", "buy", "الشمعة الداخلية الأخيرة أغلقت صاعدة"))
                }
                if (c[n - 2] < o[n - 2]) {
                    out.add(Triple("داخل-خارج-داخل", "sell", "الشمعة الداخلية الأخيرة أغلقت هابطة"))
                }
            }
        }

        // 6) two-bar reversal: a wide bar, then the next one closes past its middle.
        if (n >= 3) {
            val b1 = cs[n - 2]
            val b2 = cs[n - 1]
            val body1 = abs(b1.c - b1.o)
            if (b1.c < b1.o && body1 > 1.0 * a && b2.c > b2.o && b2.c > (b1.o + b1.c) / 2.0) {
                out.add(Triple("انعكاس شمعتين", "buy", "شمعة هابطة كبيرة وبعدها صاعدة رجعت نصها"))
            }
            if (b1.c > b1.o && body1 > 1.0 * a && b2.c < b2.o && b2.c < (b1.o + b1.c) / 2.0) {
                out.add(Triple("انعكاس شمعتين", "sell", "شمعة صاعدة كبيرة وبعدها هابطة رجعت نصها"))
            }
        }

        // 7) key reversal: a new extreme and a close back through the previous close.
        if (n >= 3) {
            if (h[n - 1] > h[n - 2] && c[n - 1] < c[n - 2]) {
                out.add(Triple("انعكاس مفتاحي", "sell", "قمة جديدة وإغلاق تحت إغلاق الشمعة اللي قبلها"))
            }
            if (l[n - 1] < l[n - 2] && c[n - 1] > c[n - 2]) {
                out.add(Triple("انعكاس مفتاحي", "buy", "قاع جديد وإغلاق فوق إغلاق الشمعة اللي قبلها"))
            }
        }

        // 8) gap then reversal: the gap is closed in the next bar.
        if (n >= 3) {
            if (cs[n - 2].l > cs[n - 3].h + 0.2 * a && c[n - 1] < cs[n - 2].l && c[n - 1] < o[n - 2]) {
                out.add(Triple("فجوة وانعكاس", "sell", "فجوة لفوق اتقفلت بنزول تحت بدايتها"))
            }
            if (cs[n - 2].h < cs[n - 3].l - 0.2 * a && c[n - 1] > cs[n - 2].h && c[n - 1] > o[n - 2]) {
                out.add(Triple("فجوة وانعكاس", "buy", "فجوة لتحت اتقفلت بطلوع فوق بدايتها"))
            }
        }

        // 9) reversal at the second pivot levels R2 and S2.
        if (pv.size == 5) {
            if (abs(price - pv[3]) <= 0.3 * a) {
                out.add(Triple("انعكاس بيفوت", "sell", "عند R2 اليومي " + fmt(pv[3])))
            }
            if (abs(price - pv[4]) <= 0.3 * a) {
                out.add(Triple("انعكاس بيفوت", "buy", "عند S2 اليومي " + fmt(pv[4])))
            }
        }

        // 10) retest of the EMA21 that was just crossed.
        if (n >= 8) {
            var crossedUp = false
            var crossedDown = false
            i = n - 5
            while (i < n) {
                if (i >= 1 && !e21s[i].isNaN() && !e21s[i - 1].isNaN()) {
                    if (c[i - 1] < e21s[i - 1] && c[i] > e21s[i]) crossedUp = true
                    if (c[i - 1] > e21s[i - 1] && c[i] < e21s[i]) crossedDown = true
                }
                i = i + 1
            }
            val e21 = Ind.last(e21s)
            if (crossedUp && !e21.isNaN() && price - e21 <= 0.35 * a) {
                out.add(Triple("ريتست EMA21 المكسور", "buy", "تقاطع لأعلى والسعر لسه قريب من " + fmt(e21)))
            }
            if (crossedDown && !e21.isNaN() && e21 - price <= 0.35 * a) {
                out.add(Triple("ريتست EMA21 المكسور", "sell", "تقاطع لتحت والسعر لسه قريب من " + fmt(e21)))
            }
        }

        // 11) EMA ribbon alignment.
        val e21r = Ind.last(e21s)
        if (!e8.isNaN() && !e21r.isNaN() && !e50.isNaN() && !e200.isNaN()) {
            val e21 = e21r
            if (e8 > e21 && e21 > e50 && e50 > e200) {
                out.add(Triple("ترتيب شريط EMA", "buy", "8 فوق 21 فوق 50 فوق 200"))
            }
            if (e8 < e21 && e21 < e50 && e50 < e200) {
                out.add(Triple("ترتيب شريط EMA", "sell", "8 تحت 21 تحت 50 تحت 200"))
            }
        }

        // 12) RSI, MACD histogram and stochastic agreeing.
        if (!r.isNaN() && !hist.isNaN() && !stoch.isNaN()) {
            if (r > 55 && hist > 0 && stoch < 80) {
                out.add(Triple("توافق RSI وMACD وستوكاستيك", "buy", "RSI فوق 55 والهيستوجرام موجب وستوك تحت 80"))
            }
            if (r < 45 && hist < 0 && stoch > 20) {
                out.add(Triple("توافق RSI وMACD وستوكاستيك", "sell", "RSI تحت 45 والهيستوجرام سالب وستوك فوق 20"))
            }
        }

        // 13) RSI divergence at the last two swings.
        if (loI.size >= 2) {
            val a1 = loI[loI.size - 2]
            val a2 = loI[loI.size - 1]
            if (l[a2] < l[a1] && !rsi[a2].isNaN() && !rsi[a1].isNaN() && rsi[a2] > rsi[a1]) {
                out.add(Triple("دايفرجنس RSI", "buy", "قاع أدنى وRSI أعلى من القاع اللي قبله"))
            }
        }
        if (hiI.size >= 2) {
            val a1 = hiI[hiI.size - 2]
            val a2 = hiI[hiI.size - 1]
            if (h[a2] > h[a1] && !rsi[a2].isNaN() && !rsi[a1].isNaN() && rsi[a2] < rsi[a1]) {
                out.add(Triple("دايفرجنس RSI", "sell", "قمة أعلى وRSI أقل من القمة اللي قبلها"))
            }
        }

        // 14) MACD line divergence at the same swings.
        val macd = DoubleArray(n) { Double.NaN }
        i = 0
        while (i < n) {
            if (!f12[i].isNaN() && !s26[i].isNaN()) macd[i] = f12[i] - s26[i]
            i = i + 1
        }
        if (loI.size >= 2) {
            val a1 = loI[loI.size - 2]
            val a2 = loI[loI.size - 1]
            if (l[a2] < l[a1] && !macd[a2].isNaN() && !macd[a1].isNaN() && macd[a2] > macd[a1]) {
                out.add(Triple("دايفرجنس MACD", "buy", "قاع أدنى وخط MACD أعلى من القاع اللي قبله"))
            }
        }
        if (hiI.size >= 2) {
            val a1 = hiI[hiI.size - 2]
            val a2 = hiI[hiI.size - 1]
            if (h[a2] > h[a1] && !macd[a2].isNaN() && !macd[a1].isNaN() && macd[a2] < macd[a1]) {
                out.add(Triple("دايفرجنس MACD", "sell", "قمة أعلى وخط MACD أقل من القمة اللي قبلها"))
            }
        }

        // 15) the deep Fibonacci levels of the last 60 bars.
        if (up && abs(price - fibs[5]) <= 0.35 * a) {
            out.add(Triple("فيبو 0.786 عميق", "buy", "عند " + fmt(fibs[5]) + " مع ترند صاعد"))
        }
        if (down && abs(price - fibs[1]) <= 0.35 * a) {
            out.add(Triple("فيبو 0.236 عميق", "sell", "عند " + fmt(fibs[1]) + " مع ترند هابط"))
        }

        // 16 and 17) the zones already detected: order block and fair value gap retests.
        var obBuy = false
        var obSell = false
        var fvgBuy = false
        var fvgSell = false
        i = 0
        while (i < zones.size) {
            val z = zones[i]
            if (z.kind.contains("Order Block صاعد") && price > z.top && price - z.top <= 0.4 * a) obBuy = true
            if (z.kind.contains("Order Block هابط") && price < z.bottom && z.bottom - price <= 0.4 * a) obSell = true
            if (z.kind.contains("FVG صاعد") && price > z.bottom && price - z.bottom <= 0.3 * a) fvgBuy = true
            if (z.kind.contains("FVG هابط") && price < z.top && z.top - price <= 0.3 * a) fvgSell = true
            i = i + 1
        }
        if (obBuy) out.add(Triple("ريتست Order Block", "buy", "منطقة الطلب تحت السعر مباشرة"))
        if (obSell) out.add(Triple("ريتست Order Block", "sell", "منطقة العرض فوق السعر مباشرة"))
        if (fvgBuy) out.add(Triple("ملء FVG", "buy", "فجوة سعرية صاعدة قريبة تحت السعر"))
        if (fvgSell) out.add(Triple("ملء FVG", "sell", "فجوة سعرية هابطة قريبة فوق السعر"))

        // 18) a double liquidity sweep of the twenty-bar extreme, closed back inside.
        if (l[n - 2] < ll20 && l[n - 1] < ll20 && c[n - 1] > ll20) {
            out.add(Triple("كنس سيولة مزدوج", "buy", "قاع " + fmt(ll20) + " اتكسر مرتين والإغلاق رجع فوقه"))
        }
        if (h[n - 2] > hh20 && h[n - 1] > hh20 && c[n - 1] < hh20) {
            out.add(Triple("كنس سيولة مزدوج", "sell", "قمة " + fmt(hh20) + " اتكسرت مرتين والإغلاق رجع تحتها"))
        }

        // 19) momentum ignition: a wide body on a volume spike.
        val rngLast = h[n - 1] - l[n - 1]
        val bodyLast = abs(c[n - 1] - o[n - 1])
        if (rngLast > 1.5 * a && bodyLast > 0.7 * rngLast && !vr.isNaN() && vr > 1.5) {
            if (c[n - 1] > o[n - 1]) {
                out.add(Triple("اشتعال الزخم", "buy", "جسم واسع وفوليوم " + fmt(vr) + " ضعف المتوسط"))
            } else {
                out.add(Triple("اشتعال الزخم", "sell", "جسم واسع وفوليوم " + fmt(vr) + " ضعف المتوسط"))
            }
        }

        // 20) breakout out of a compressed twenty-bar range.
        val cHi = hh20
        val cLo = ll20
        if (cHi - cLo < 1.2 * a) {
            if (c[n - 1] > cHi) out.add(Triple("اختراق بعد انضغاط", "buy", "إغلاق فوق نطاق " + fmt(cHi)))
            if (c[n - 1] < cLo) out.add(Triple("كسر بعد انضغاط", "sell", "إغلاق تحت نطاق " + fmt(cLo)))
        }

        // 21) trend-day continuation from today's open.
        var dayOpen = Double.NaN
        i = n - 1
        while (i >= 0 && cs[i].t / 86400000L == day) {
            dayOpen = cs[i].o
            i = i - 1
        }
        if (!dayOpen.isNaN() && !e20.isNaN() && dayOpen > 0.0) {
            val chg = (price - dayOpen) / dayOpen * 100.0
            if (chg > 1.0 && price > e20 && c[n - 1] > c[n - 2]) {
                out.add(Triple("استمرار يوم ترند", "buy", "اليوم صاعد " + fmt(chg) + "% وفوق EMA20"))
            }
            if (chg < -1.0 && price < e20 && c[n - 1] < c[n - 2]) {
                out.add(Triple("استمرار يوم ترند", "sell", "اليوم هابط " + fmt(chg) + "% وتحت EMA20"))
            }
        }

        // 22) range fade at the edges of the twenty-bar range.
        if (!r.isNaN()) {
            if (price >= hh20 - 0.2 * a && r > 70) {
                out.add(Triple("تلاشي نطاق", "sell", "عند القمة وRSI " + fmt(r)))
            }
            if (price <= ll20 + 0.2 * a && r < 30) {
                out.add(Triple("تلاشي نطاق", "buy", "عند القاع وRSI " + fmt(r)))
            }
        }

        // 23) the previous seven-day high and low.
        val week = cs[n - 1].t / 604800000L
        var wHi = Double.NaN
        var wLo = Double.NaN
        i = n - 1
        // step back over this week first, or last week's high and low are never found
        while (i >= 0 && cs[i].t / 604800000L >= week) i = i - 1
        while (i >= 0 && cs[i].t / 604800000L == week - 1) {
            if (wHi.isNaN()) wHi = cs[i].h
            wHi = max(wHi, cs[i].h)
            if (wLo.isNaN()) wLo = cs[i].l
            wLo = min(wLo, cs[i].l)
            i = i - 1
        }
        if (!wHi.isNaN() && price > wHi) {
            out.add(Triple("قمة الأسبوع السابق", "buy", "إغلاق فوق " + fmt(wHi) + " أعلى سعر لآخر 7 أيام"))
        }
        if (!wLo.isNaN() && price < wLo) {
            out.add(Triple("قاع الأسبوع السابق", "sell", "إغلاق تحت " + fmt(wLo) + " أدنى سعر لآخر 7 أيام"))
        }

        // 24) the month open as support or resistance.
        val mk = monthKey(cs[n - 1].t)
        var mOpen = Double.NaN
        i = n - 1
        while (i >= 0 && monthKey(cs[i].t) == mk) {
            mOpen = cs[i].o
            i = i - 1
        }
        if (!mOpen.isNaN()) {
            if (price > mOpen && c[n - 1] > mOpen && price - mOpen < 1.0 * a) {
                out.add(Triple("افتتاح الشهر", "buy", "فوق افتتاح الشهر " + fmt(mOpen)))
            }
            if (price < mOpen && c[n - 1] < mOpen && mOpen - price < 1.0 * a) {
                out.add(Triple("افتتاح الشهر", "sell", "تحت افتتاح الشهر " + fmt(mOpen)))
            }
        }

        // 25) the session-open drive: the first bar of 13:00 UTC when it is wide.
        var nyFirst = -1
        i = n - 1
        while (i >= 0 && cs[i].t / 86400000L == day) {
            val hr = (cs[i].t / 3600000L) % 24L
            if (hr == 13L) nyFirst = i
            i = i - 1
        }
        if (nyFirst > 0 && n - nyFirst <= 4) {
            val rng = h[nyFirst] - l[nyFirst]
            if (rng > 1.0 * a && c[nyFirst] > o[nyFirst]) {
                out.add(Triple("انطلاقة افتتاح نيويورك", "buy", "أول شمعة بعد 13:00 UTC صاعدة بعرض " + fmt(rng)))
            }
            if (rng > 1.0 * a && c[nyFirst] < o[nyFirst]) {
                out.add(Triple("انطلاقة افتتاح نيويورك", "sell", "أول شمعة بعد 13:00 UTC هابطة بعرض " + fmt(rng)))
            }
        }

        // 26) Supertrend with ADX above 25.
        if (!st.line.isNaN() && !adxv.isNaN() && adxv > 25.0) {
            if (st.up) {
                out.add(Triple("سوبرترند مع ADX", "buy", "السوبرترند صاعد وADX " + fmt(adxv)))
            } else {
                out.add(Triple("سوبرترند مع ADX", "sell", "السوبرترند هابط وADX " + fmt(adxv)))
            }
        }

        // 27) a squeezed Keltner channel.
        if (!kb.width.isNaN() && !kb.mid.isNaN() && kb.width < 0.004) {
            if (price > kb.mid) {
                out.add(Triple("انضغاط كيلتنر", "buy", "عرض القناة " + fmt(kb.width) + " والسعر فوق الوسط"))
            } else {
                out.add(Triple("انضغاط كيلتنر", "sell", "عرض القناة " + fmt(kb.width) + " والسعر تحت الوسط"))
            }
        }

        // 28) the Fisher transform at its extremes.
        if (!fish.isNaN()) {
            if (fish < -1.5) out.add(Triple("Fisher متطرف", "buy", "Fisher " + fmt(fish)))
            if (fish > 1.5) out.add(Triple("Fisher متطرف", "sell", "Fisher " + fmt(fish)))
        }

        // 29) RSI at 20 and 80.
        if (!r.isNaN()) {
            if (r < 20.0) out.add(Triple("RSI 20/80", "buy", "RSI " + fmt(r)))
            if (r > 80.0) out.add(Triple("RSI 20/80", "sell", "RSI " + fmt(r)))
        }

        return out
    }
}
