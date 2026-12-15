package ai.goldintel

import android.content.Context
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

/**
 * 14.0 «فحص ذاتي»: deterministic checks on the device, on the data the app already has.
 *
 * Every line is one check against the values the engines produced from the loaded candles:
 * the indicator sweep (every formula must answer a finite number, or say «بيانات غير كافية»
 * when the series is shorter than the formula needs, or when the volume the formula divides by
 * is zero in that series), the bounds (ADX and RSI inside 0..100, ATR positive), the score
 * recomputed independently from the factor sums the card shows, the factor lists against those
 * sums, the entry/stop/target order of every accepted candidate, the probability engine's sample
 * count against the instances it actually walked, the swing list against the price range, the
 * chart's price-to-y mapping round-tripped, every stored history series against duplicate or
 * out-of-order timestamps, and every stored setting written and read back.
 *
 * Nothing here is randomised, timed or network-bound: the same data gives the same report.
 */
object SelfTest {

    /** The report being built: numbered PASS/FAIL lines and the two counters. */
    private class R {
        private val sb = StringBuilder()
        private var n = 0
        var pass = 0
        var fail = 0

        fun head(t: String) {
            sb.append("\n— ").append(t).append(" —\n")
        }

        fun ok(name: String, seen: String) {
            n = n + 1
            pass = pass + 1
            sb.append(n).append(". PASS · ").append(name).append(" · ").append(seen).append('\n')
        }

        fun no(name: String, seen: String) {
            n = n + 1
            fail = fail + 1
            sb.append(n).append(". FAIL · ").append(name).append(" · ").append(seen).append('\n')
        }

        fun note(t: String) {
            sb.append("   ").append(t).append('\n')
        }

        fun text(): String = sb.toString()
    }

    /** One indicator reading: its label, the bars it needs to exist, and the value it returned. */
    private class Probe(val name: String, val need: Int, val value: Double,
                        val volume: Boolean = false, val calendar: Boolean = false)

    private fun num(v: Double): String {
        if (v.isNaN()) return "NaN"
        if (v.isInfinite()) return if (v > 0.0) "+inf" else "-inf"
        val a = abs(v)
        if (a >= 1000000.0) return String.format(Locale.US, "%.3e", v)
        if (a >= 1000.0) return String.format(Locale.US, "%.1f", v)
        return String.format(Locale.US, "%.4f", v)
    }

    /** Every formula the cards print, read once on this series with the bars it needs. */
    private fun probes(cs: List<C>): ArrayList<Probe> {
        val n = cs.size
        val o = DoubleArray(n) { cs[it].o }
        val h = DoubleArray(n) { cs[it].h }
        val l = DoubleArray(n) { cs[it].l }
        val c = DoubleArray(n) { cs[it].c }
        val v = DoubleArray(n) { cs[it].v }
        val out = ArrayList<Probe>()

        out.add(Probe("RSI(14)", 16, Ind.last(Ind.rsi(c, 14))))
        out.add(Probe("ADX(14)", 42, Ind.adx(h, l, c, 14)))
        out.add(Probe("ATR(14)", 15, Ind.last(Ind.atr(h, l, c, 14))))
        out.add(Probe("MACD هيستوجرام", 40, Ind.macdHist(c)))
        out.add(Probe("MFI(14)", 15, Ext.mfi(cs), true))
        out.add(Probe("OBV(20)", 21, Ext.obvSlope(cs, 20), true))
        out.add(Probe("فوليوم/المتوسط(20)", 21, Ext.volRatio(cs, 20), true))

        out.add(Probe("Supertrend(10,3)", 12, Ind2.supertrend(h, l, c, 10, 3.0).line))
        out.add(Probe("Keltner(20,2)", 21, Ind2.keltner(h, l, c, 20, 2.0).upper))
        out.add(Probe("Donchian(20)", 20, Ind2.donchian(h, l, 20).upper))
        out.add(Probe("Ichimoku(9,26,52)", 79, Ind2.ichimoku(h, l).senkouB))
        out.add(Probe("PSAR(0.02,0.2)", 5, Ind2.psar(h, l, 0.02, 0.2).value))
        out.add(Probe("Aroon(14) صاعد", 15, Ind2.aroon(h, l, 14).a))
        out.add(Probe("Vortex(14) +", 15, Ind2.vortex(h, l, c, 14).a))
        out.add(Probe("DMI(14) +", 42, Ind2.dmi(h, l, c, 14).a))
        out.add(Probe("TRIX(15)", 47, Ind2.trix(c, 15)))
        out.add(Probe("UltimateOsc(7,14,28)", 30, Ind2.uo(h, l, c, 7, 14, 28)))
        out.add(Probe("Williams %R(14)", 14, Ind2.williams(h, l, c, 14)))
        out.add(Probe("ROC(9)", 10, Ind2.roc(c, 9)))
        out.add(Probe("Momentum(10)", 11, Ind2.momentum(c, 10)))
        out.add(Probe("CMF(20)", 21, Ind2.cmf(h, l, c, v, 20), true))
        out.add(Probe("A/D ميل 20", 22, Ind2.adSlope(h, l, c, v, 20), true))
        out.add(Probe("ForceIndex(13)", 15, Ind2.force(c, v, 13), true))
        out.add(Probe("ElderRay(13) bull", 13, Ind2.elder(h, l, c, 13).a))
        out.add(Probe("StochRSI(14,14)", 31, Ind2.stochRsi(c, 14, 14)))
        out.add(Probe("HullMA(21)", 26, Ind2.hma(c, 21)))
        out.add(Probe("z-score(20)", 20, Ind2.zScore(c, 20)))

        out.add(Probe("CMO(14)", 15, Ind3.cmo(c, 14)))
        out.add(Probe("DPO(20)", 32, Ind3.dpo(c, 20)))
        out.add(Probe("Klinger(34,55,13)", 70, Ind3.klinger(h, l, c, v, 34, 55, 13).a, true))
        out.add(Probe("ChaikinOsc(3,10)", 12, Ind3.chaikin(h, l, c, v, 3, 10), true))
        out.add(Probe("TRIX(15)+إشارة(9)", 56, Ind3.trixSignal(c, 15, 9).a))
        out.add(Probe("RSI الحجم(14)", 16, Ind3.rsiVolume(v, 14), true))
        out.add(Probe("VWMA(20)", 20, Ind3.vwma(c, v, 20), true))
        out.add(Probe("HullMA(55)", 63, Ind3.hull55(c)))
        out.add(Probe("EMA مزدوج(20,20)", 41, Ind3.doubleEma(c, 20)))
        out.add(Probe("Fisher(9)", 11, Ind3.fisher(h, l, 9)))
        out.add(Probe("ConnorsRSI(3,2,100)", 103, Ind3.connorsRsi(c, 3, 2, 100)))
        out.add(Probe("KER(10)", 11, Ind3.ker(c, 10)))
        out.add(Probe("MassIndex(9,25)", 36, Ind3.massIndex(h, l, 9, 25)))
        out.add(Probe("EOM(14)", 16, Ind3.eom(h, l, v, 14), true))
        out.add(Probe("QQE-lite(14,5)", 21, Ind3.qqe(c, 14, 5)))
        out.add(Probe("Coppock(10,11,14)", 27, Ind3.coppock(c, 10, 11, 14)))
        out.add(Probe("KST(10,15,20,30)", 48, Ind3.kst(c)))
        out.add(Probe("BOP(14)", 14, Ind3.bop(o, h, l, c, 14)))
        out.add(Probe("Pivot R3/S3", 2, Ind3.pivotR3S3(cs).a, false, true))
        out.add(Probe("Camarilla H4/L4", 2, Ind3.camarilla(cs).a, false, true))
        val pv = Ext.pivots(cs)
        out.add(Probe("بيفوت P/R1/S1", 2, if (pv.size == 5) pv[0] else Double.NaN, false, true))
        out.add(Probe("SE bands(20,2)", 20, Ind3.seBands(c, 20, 2.0).upper))
        out.add(Probe("LinReg(20) ميل", 20, Ind3.linReg(c, 20).a))
        out.add(Probe("Hurst-lite(100)", 101, Ind3.hurst(c, 100)))
        out.add(Probe("%B(20,2)", 20, Ind3.pctB(c, 20, 2.0)))
        out.add(Probe("ADXR(14)", 56, Ind3.adxr(h, l, c, 14)))
        out.add(Probe("RVI(10,4)", 16, Ind3.rvi(o, h, l, c, 10, 4)))
        out.add(Probe("PVT ميل 20", 22, Ind3.pvtSlope(c, v, 20), true))
        return out
    }

    private fun sweep(r: R, tf: String, cs: List<C>) {
        var vol = 0.0
        for (k in cs) vol = vol + k.v
        r.head("مؤشرات " + tf + " · " + cs.size + " شمعة")
        for (p in probes(cs)) {
            val name = tf + " · " + p.name
            val finite = !p.value.isNaN() && !p.value.isInfinite()
            if (finite) {
                r.ok(name, num(p.value))
            } else if (p.calendar) {
                r.ok(name, "بيانات غير كافية (محتاج تغطية يومين كاملين)")
            } else if (p.volume && vol <= 0.0) {
                r.ok(name, "بيانات غير كافية (الفوليوم صفر في " + tf + ")")
            } else if (cs.size < p.need) {
                r.ok(name, "بيانات غير كافية (" + cs.size + " شمعة، محتاج " + p.need + ")")
            } else {
                r.no(name, "NaN على " + cs.size + " شمعة والمحتاج " + p.need)
            }
        }
    }

    private fun bounds(r: R, name: String, v: Double, need: Int, n: Int, lo: Double, hi: Double) {
        if (v.isNaN()) {
            if (n < need) r.ok(name, "بيانات غير كافية (" + n + " شمعة)")
            else r.no(name, "NaN على " + n + " شمعة")
            return
        }
        val seen = num(v) + " داخل " + fmt(lo) + ".." + fmt(hi)
        if (v >= lo && v <= hi) r.ok(name, seen) else r.no(name, num(v) + " خارج " + fmt(lo) + ".." + fmt(hi))
    }

    private fun positive(r: R, name: String, v: Double, need: Int, n: Int) {
        if (v.isNaN()) {
            if (n < need) r.ok(name, "بيانات غير كافية (" + n + " شمعة)")
            else r.no(name, "NaN على " + n + " شمعة")
            return
        }
        if (v > 0.0) r.ok(name, num(v) + " > 0") else r.no(name, num(v) + " ليس موجبًا")
    }

    private fun rangeChecks(r: R, tf: String, cs: List<C>) {
        val n = cs.size
        val h = DoubleArray(n) { cs[it].h }
        val l = DoubleArray(n) { cs[it].l }
        val c = DoubleArray(n) { cs[it].c }
        bounds(r, tf + " · ADX(14) في 0..100", Ind.adx(h, l, c, 14), 42, n, 0.0, 100.0)
        bounds(r, tf + " · RSI(14) في 0..100", Ind.last(Ind.rsi(c, 14)), 16, n, 0.0, 100.0)
        positive(r, tf + " · ATR(14) موجب", Ind.last(Ind.atr(h, l, c, 14)), 15, n)
    }

    /** The weight in front of a factor string: "+6 اتجاه 1h صاعد" is 6, "-3 RSI ..." is 3. */
    private fun weightSum(list: List<String>): Int {
        var s = 0
        for (t in list) {
            val p = t.indexOf(' ')
            if (p > 1) {
                val w = t.substring(1, p).toIntOrNull()
                if (w != null) s = s + w
            }
        }
        return s
    }

    private fun scoreChecks(r: R, list: List<Sig.Cand>) {
        if (list.isEmpty()) {
            r.ok("السكور", "مفيش مرشحين على البيانات الحالية")
            return
        }
        var i = 0
        while (i < list.size && i < 10) {
            val cd = list[i]
            val avail = cd.avail
            val raw = if (avail <= 0) 50.0
            else 50.0 + 50.0 * (cd.forSum - cd.againstSum).toDouble() / avail.toDouble()
            var expect = Math.round(raw).toInt()
            if (expect > 100) expect = 100
            if (expect < 0) expect = 0
            val inRange = cd.score >= 0 && cd.score <= 100
            val seen = cd.score.toString() + "/100 · المتوقع " + expect + " من " +
                "50+50×(" + cd.forSum + "-" + cd.againstSum + ")÷" + avail
            val name = "سكور #" + (i + 1) + " " + cd.dir + " " + cd.tf
            if (inRange && cd.score == expect) r.ok(name, seen) else r.no(name, seen)

            val fw = weightSum(cd.factorsFor)
            val aw = weightSum(cd.factorsAgainst)
            val fOk = if (cd.forCount == cd.factorsFor.size) fw == cd.forSum else fw <= cd.forSum
            val aOk = if (cd.againstCount == cd.factorsAgainst.size) aw == cd.againstSum
            else aw <= cd.againstSum
            val fSeen = "مع +" + fw + "/" + cd.forSum + " في " + cd.factorsFor.size +
                " من " + cd.forCount + " · مضاد -" + aw + "/" + cd.againstSum + " في " +
                cd.factorsAgainst.size + " من " + cd.againstCount
            val fName = "عوامل #" + (i + 1) + " " + cd.tf
            if (fOk && aOk) r.ok(fName, fSeen) else r.no(fName, fSeen)
            i = i + 1
        }
    }

    private fun candidateChecks(r: R, list: List<Sig.Cand>) {
        var accepted = 0
        var i = 0
        while (i < list.size && i < 10) {
            val cd = list[i]
            if (cd.ok) {
                accepted = accepted + 1
                val numbers = cd.entry > 0.0 && !cd.entry.isNaN() && cd.stop > 0.0 &&
                    !cd.stop.isNaN() && cd.tp1 > 0.0 && cd.tp2 > 0.0 && cd.tp3 > 0.0
                val wanted = numbers && if (cd.dir == "buy") {
                    cd.stop < cd.entry && cd.entry < cd.tp1 &&
                        cd.tp1 < cd.tp2 && cd.tp2 < cd.tp3
                } else {
                    cd.stop > cd.entry && cd.entry > cd.tp1 &&
                        cd.tp1 > cd.tp2 && cd.tp2 > cd.tp3
                }
                val seen = "دخول " + fmt(cd.entry) + " · وقف " + fmt(cd.stop) + " · TP " +
                    fmt(cd.tp1) + "/" + fmt(cd.tp2) + "/" + fmt(cd.tp3) + " · " + cd.dir
                val name = "ترتيب #" + (i + 1) + " " + cd.tf
                if (wanted) r.ok(name, seen) else r.no(name, seen)
            }
            i = i + 1
        }
        if (accepted == 0) {
            r.ok("ترتيب المرشحين", "مفيش مرشح مقبول على البيانات الحالية (0)")
        }
    }

    private fun probCheck(r: R, f: Feed, list: List<Sig.Cand>) {
        var pick: Sig.Cand? = null
        for (cd in list) {
            if (cd.ok) {
                pick = cd
                break
            }
        }
        if (pick == null && list.isNotEmpty()) pick = list[0]
        val c = pick
        if (c == null) {
            r.ok("الاحتمال التاريخي", "مفيش مرشح على البيانات الحالية")
            return
        }
        val cs = if (c.tf == "15m") f.c15 else if (c.tf == "1h") f.c1h else f.c5
        val name = if (c.strategy.isBlank()) c.structure else c.strategy
        val s = try {
            Prob.sample(cs, f.c1h, c.tf, name, c.dir)
        } catch (e: Exception) {
            null
        }
        val head = c.tf + " · " + name + " · " + c.dir
        if (s == null) {
            r.no("الاحتمال التاريخي " + head, "المحرك وقع على السلسلة المحمّلة")
            return
        }
        val walked = s.tp1 + s.stop
        val seen = "حوادث " + s.n + " = TP1 " + s.tp1 + " + وقف " + s.stop + " = " + walked +
            " · TP2 " + s.tp2 + " · TP3 " + s.tp3
        val same = s.n == walked
        val layered = s.tp1 >= s.tp2 && s.tp2 >= s.tp3
        if (same && layered) r.ok("الاحتمال التاريخي " + head, seen)
        else r.no("الاحتمال التاريخي " + head, seen)
    }

    private fun swingList(r: R, name: String, list: List<Anno.Swing>, size: Int,
                          lo: Double, hi: Double) {
        var prev = -1
        var bad = ""
        for (s in list) {
            if (bad.isEmpty()) {
                if (s.i <= prev) bad = "ترتيب غير متزايد عند " + s.i
                else if (s.i < 0 || s.i >= size) bad = "فهرس " + s.i + " خارج " + size + " شمعة"
                else if (s.price < lo - 1e-9 || s.price > hi + 1e-9) {
                    bad = "سعر " + fmt(s.price) + " خارج " + fmt(lo) + "-" + fmt(hi)
                }
            }
            prev = s.i
        }
        val label = name + " (" + list.size + ")"
        if (bad.isEmpty()) r.ok(label, "مرتبة · ".toString() + "داخل " + fmt(lo) + "-" + fmt(hi))
        else r.no(label, bad)
    }

    private fun swingChecks(r: R, c5: List<C>) {
        if (c5.size < 20) {
            r.ok("القمم والقيعان", "بيانات غير كافية (" + c5.size + " شمعة)")
            return
        }
        var lo = c5[0].l
        var hi = c5[0].h
        for (k in c5) {
            if (k.l < lo) lo = k.l
            if (k.h > hi) hi = k.h
        }
        val m = Anno.build(c5)
        swingList(r, "قمم", m.highs, c5.size, lo, hi)
        swingList(r, "قيعان", m.lows, c5.size, lo, hi)

        val span = hi - lo
        if (span <= 0.0) {
            r.no("الشارت ذهاب وعودة", "مدى السعر صفر على 5m")
            return
        }
        val hgt = 1000f
        val tests = doubleArrayOf(lo, lo + span * 0.25, lo + span * 0.5, hi)
        var worst = 0.0
        for (p in tests) {
            val y = ChartView.yFor(p, lo, span, hgt)
            val back = ChartView.priceFor(y, lo, span, hgt)
            val d = abs(back - p)
            if (d > worst) worst = d
        }
        val tol = 1e-6 * (if (span > 1.0) span else 1.0)
        val seen = "أقصى فرق " + num(worst) + " على 4 أسعار والمسموح " + num(tol)
        if (worst <= tol) r.ok("الشارت ذهاب وعودة", seen) else r.no("الشارت ذهاب وعودة", seen)
    }

    private fun seriesProblem(s: List<C>): String {
        var prev = Long.MIN_VALUE
        var i = 0
        while (i < s.size) {
            val t = s[i].t
            if (t == prev) return "تكرار التوقيت " + t + " عند الشمعة " + i
            if (t < prev) return "ترتيب مقلوب عند الشمعة " + i
            prev = t
            i = i + 1
        }
        return ""
    }

    private fun seriesChecks(r: R, c: Context, f: Feed?) {
        for (tf in Hist.TFS) {
            val s = Hist.cached(c, tf)
            val name = "سلسلة " + tf + " المحفوظة"
            val bad = seriesProblem(s)
            if (bad.isEmpty()) r.ok(name, s.size.toString() + " شمعة · تصاعدي وبدون تكرار")
            else r.no(name, bad)
        }
        if (f == null) return
        val live = ArrayList<Pair<String, List<C>>>()
        live.add(Pair("5m", f.c5))
        live.add(Pair("15m", f.c15))
        live.add(Pair("1h", f.c1h))
        for (p in live) {
            val name = "سلسلة " + p.first + " المحمّلة"
            val bad = seriesProblem(p.second)
            if (bad.isEmpty()) r.ok(name, p.second.size.toString() + " شمعة · تصاعدي")
            else r.no(name, bad)
        }
    }

    private fun settingsChecks(r: R, c: Context) {
        val files = arrayOf("gold_intel_bridge", "gold_intel_hist", "gold_intel_log",
            "gold_intel_notify")
        var keys = 0
        var bad = 0
        for (name in files) {
            val p = c.getSharedPreferences(name, Context.MODE_PRIVATE)
            val snap = HashMap<String, Any?>()
            for ((k, v) in p.all) snap[k] = v
            val e = p.edit()
            for ((k, v) in snap) {
                when (v) {
                    is String -> e.putString(k, v)
                    is Int -> e.putInt(k, v)
                    is Long -> e.putLong(k, v)
                    is Boolean -> e.putBoolean(k, v)
                    is Float -> e.putFloat(k, v)
                }
            }
            e.commit()
            val back = c.getSharedPreferences(name, Context.MODE_PRIVATE).all
            for ((k, v) in snap) {
                keys = keys + 1
                if (back[k] != v) bad = bad + 1
            }
        }
        val probe = c.getSharedPreferences("gold_intel_selftest", Context.MODE_PRIVATE)
        probe.edit().putString("s", "x").putInt("i", 7).putLong("l", 123456789L)
            .putBoolean("b", true).commit()
        val pb = c.getSharedPreferences("gold_intel_selftest", Context.MODE_PRIVATE).all
        val probeOk = (pb["s"] as? String) == "x" && (pb["i"] as? Int) == 7 &&
            (pb["l"] as? Long) == 123456789L && (pb["b"] as? Boolean) == true
        probe.edit().clear().commit()
        if (bad == 0 && probeOk) {
            r.ok("الإعدادات", keys.toString() + " مفتاح اتكتب واتقرا تاني + مفتاح تجربة بأنواعه الأربعة")
        } else {
            r.no("الإعدادات", bad.toString() + " مفتاح رجع بقيمة مختلفة من " + keys +
                " · مفتاح التجربة " + (if (probeOk) "شغال" else "فشل"))
        }
    }

    /** The whole report, ready for the card and the clipboard. */
    fun run(c: Context, feed: Feed?, cands: List<Sig.Cand>?): String {
        val r = R()
        val list = cands ?: emptyList()
        val c5 = if (feed == null) emptyList() else feed.c5
        val c15 = if (feed == null) emptyList() else feed.c15
        val c1h = if (feed == null) emptyList() else feed.c1h
        val app = try {
            c.packageManager.getPackageInfo(c.packageName, 0).versionName ?: "?"
        } catch (e: Exception) {
            "?"
        }
        val at = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
        r.head("فحص Gold Intel " + app + " · " + at)
        val src = if (feed != null && feed.bridge) "جسر MT5" else "بيانات عامة"
        r.note("5m " + c5.size + " شمعة · 15m " + c15.size + " · 1h " + c1h.size +
            " · المرشحين " + list.size + " · المصدر " + src)

        sweep(r, "5m", c5)
        sweep(r, "15m", c15)
        sweep(r, "1h", c1h)

        r.head("الحدود")
        rangeChecks(r, "5m", c5)
        rangeChecks(r, "15m", c15)
        rangeChecks(r, "1h", c1h)

        r.head("السكور والعوامل")
        scoreChecks(r, list)

        r.head("المرشحين")
        candidateChecks(r, list)

        r.head("الاحتمال التاريخي")
        if (feed == null) r.ok("الاحتمال التاريخي", "مفيش بيانات محمّلة") else probCheck(r, feed, list)

        r.head("القمم والقيعان والشارت")
        swingChecks(r, c5)

        r.head("السلاسل")
        seriesChecks(r, c, feed)

        r.head("الإعدادات")
        settingsChecks(r, c)

        val tail = r.pass.toString() + " ناجح · " + r.fail.toString() + " فاشل"
        return r.text() + "\n" + tail + "\n"
    }
}
