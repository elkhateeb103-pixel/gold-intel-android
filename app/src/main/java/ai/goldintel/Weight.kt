package ai.goldintel

/**
 * 10.0 unified scoring.
 *
 * Every computed input the app already produces now moves the candidate score by a stated
 * weight: the twenty indicators of Ind2.kt, the market structure and its break, RSI and MACD,
 * the active chart patterns, the nearest swing above and below the price, VWAP and EMA200, and
 * the context items the app already reads (dollar, yield, silver, session, news, spread).
 *
 * One table holds the weights. It sums to 100. A component that agrees with the candidate
 * direction adds its weight, one that disagrees subtracts it, one that is neutral contributes
 * nothing, and one that could not be computed contributes nothing and is reported «غير متاح».
 * The score is the signed sum normalised by the weight that was actually available, so the same
 * score means the same thing on a timeframe with every input present and on one with fewer.
 *
 * Nothing here is estimated: each reading is either a sign of a value Ind2/Ind computed or the
 * neutral state of its own zone. The breakdown strings are produced inside judge(), in the same
 * pass that produced the score, so the card can never show a reason the score did not use.
 */
object Wt {

    /** Unavailable: the input could not be computed from the loaded candles. */
    const val NA = -9

    /** Neutral: computed, but its own zone says nothing for either direction. */
    const val NEUTRAL = 0

    /** One row of the weight table: a computed input, its two readings and its weight. */
    data class Rule(val key: String, val label: String, val up: String, val down: String,
                    val weight: Int, val directional: Boolean = true)

    /** The whole weight table, in one place, readable, summing to 100. */
    val RULES: List<Rule> = listOf(
        Rule("htf", "اتجاه 1h", "صاعد", "هابط", 6),
        Rule("structure", "بنية السوق", "قمم وقيعان صاعدة", "قمم وقيعان هابطة", 5),
        Rule("bos", "كسر البنية", "لأعلى", "لتحت", 4),
        Rule("rsi", "RSI", "فوق 50", "تحت 50", 3),
        Rule("macd", "MACD", "هيستوجرام موجب", "هيستوجرام سالب", 3),
        Rule("st", "سوبرترند", "صاعد", "هابط", 4),
        Rule("kelt", "كيلتنر", "فوق الوسط", "تحت الوسط", 3),
        Rule("donch", "دونشيان", "فوق الوسط", "تحت الوسط", 3),
        Rule("ichi", "إيشيموكو", "فوق السحابة", "تحت السحابة", 4),
        Rule("psar", "PSAR", "صاعد", "هابط", 3),
        Rule("aroon", "أرون", "صاعد غالب", "هابط غالب", 3),
        Rule("vortex", "فورتكس", "موجب غالب", "سالب غالب", 3),
        Rule("dmi", "DMI", "شراء غالب", "بيع غالب", 5),
        Rule("trix", "TRIX", "موجب", "سالب", 2),
        Rule("uo", "المذبذب النهائي", "منطقة بيع مفرط", "منطقة شراء مفرط", 2),
        Rule("williams", "Williams R", "منطقة بيع مفرط", "منطقة شراء مفرط", 2),
        Rule("roc", "ROC", "موجب", "سالب", 2),
        Rule("momentum", "الزخم", "موجب", "سالب", 2),
        Rule("cmf", "CMF", "موجب", "سالب", 4),
        Rule("ad", "A/D", "صاعد", "هابط", 2),
        Rule("force", "Force Index", "موجب", "سالب", 2),
        Rule("elder", "Elder Ray", "قوة شراء", "قوة بيع", 2),
        Rule("stochrsi", "StochRSI", "منطقة بيع مفرط", "منطقة شراء مفرط", 2),
        Rule("hull", "Hull MA", "فوق الخط", "تحت الخط", 3),
        Rule("z", "z-score", "ممتدة لتحت", "ممتدة لفوق", 2),
        Rule("patterns", "النماذج النشطة", "صاعدة", "هابطة", 5),
        Rule("levels", "أقرب دعم ومقاومة", "الدعم أقرب", "المقاومة أقرب", 4),
        Rule("vwap", "VWAP", "فوق VWAP", "تحت VWAP", 3),
        Rule("ema200", "EMA200", "فوق", "تحت", 2),
        Rule("dollar", "الدولار", "هابط مؤيد", "صاعد ضاغط", 2),
        Rule("yield", "عائد السندات", "هابط مؤيد", "صاعد ضاغط", 2),
        Rule("silver", "الفضة", "صاعدة مؤيدة", "هابطة ضاغطة", 1),
        Rule("session", "الجلسة", "سيولة كويسة", "سيولة آسيا ضعيفة", 2, false),
        Rule("news", "الأخبار", "مفيش خبر قريب", "قرب خبر قوي", 2, false),
        Rule("spread", "السبريد", "طبيعي", "مرتفع", 1, false)
    )

    /** The maximum the table can give: 100. */
    fun maxWeight(): Int {
        var s = 0
        var i = 0
        while (i < RULES.size) {
            s = s + RULES[i].weight
            i = i + 1
        }
        return s
    }

    /**
     * What one candidate is worth, with the reasons that made it and the three numbers the card
     * needs beside the score: the weight that was actually available, and how many factors stood
     * on each side of it.
     */
    data class Out(val total: Int, val forSum: Int, val againstSum: Int, val avail: Int,
                   val forCount: Int, val againstCount: Int,
                   val forIt: List<String>, val against: List<String>, val missing: List<String>)

    /** Every candle-based input read once per timeframe, so the twenty formulas do not run per idea. */
    fun snapshot(h: DoubleArray, l: DoubleArray, c: DoubleArray, vol: DoubleArray): HashMap<String, Int> {
        val m = HashMap<String, Int>()
        var i = 0
        while (i < RULES.size) {
            m[RULES[i].key] = NA
            i = i + 1
        }
        val n = c.size
        if (n < 30) return m
        val last = c[n - 1]
        val atr = Ind.last(Ind.atr(h, l, c, 14))
        val st = Ind2.supertrend(h, l, c, 10, 3.0)
        m["st"] = if (st.line.isNaN()) NA else if (st.up) 1 else -1
        val kb = Ind2.keltner(h, l, c, 20, 2.0)
        m["kelt"] = if (kb.mid.isNaN()) NA else if (last >= kb.mid) 1 else -1
        val dc = Ind2.donchian(h, l, 20)
        m["donch"] = if (dc.mid.isNaN()) NA else if (last >= dc.mid) 1 else -1
        val ich = Ind2.ichimoku(h, l)
        if (ich.senkouA.isNaN() || ich.senkouB.isNaN()) {
            m["ichi"] = NA
        } else {
            val cloud = (ich.senkouA + ich.senkouB) / 2.0
            m["ichi"] = if (last >= cloud) 1 else -1
        }
        val ps = Ind2.psar(h, l, 0.02, 0.2)
        m["psar"] = if (ps.value.isNaN()) NA else if (ps.up) 1 else -1
        val ar = Ind2.aroon(h, l, 14)
        m["aroon"] = if (ar.a.isNaN() || ar.b.isNaN()) NA else if (ar.a >= ar.b) 1 else -1
        val vx = Ind2.vortex(h, l, c, 14)
        m["vortex"] = if (vx.a.isNaN() || vx.b.isNaN()) NA else if (vx.a >= vx.b) 1 else -1
        val dm = Ind2.dmi(h, l, c, 14)
        m["dmi"] = if (dm.a.isNaN() || dm.b.isNaN()) NA else if (dm.a >= dm.b) 1 else -1
        val tx = Ind2.trix(c, 15)
        m["trix"] = if (tx.isNaN()) NA else if (tx > 0) 1 else -1
        val uo = Ind2.uo(h, l, c, 7, 14, 28)
        m["uo"] = when {
            uo.isNaN() -> NA
            uo <= 30.0 -> 1
            uo >= 70.0 -> -1
            else -> NEUTRAL
        }
        val wr = Ind2.williams(h, l, c, 14)
        m["williams"] = when {
            wr.isNaN() -> NA
            wr <= -80.0 -> 1
            wr >= -20.0 -> -1
            else -> NEUTRAL
        }
        val rc = Ind2.roc(c, 9)
        m["roc"] = if (rc.isNaN()) NA else if (rc > 0) 1 else -1
        val mo = Ind2.momentum(c, 10)
        m["momentum"] = if (mo.isNaN()) NA else if (mo > 0) 1 else -1
        val cf = Ind2.cmf(h, l, c, vol, 20)
        m["cmf"] = if (cf.isNaN()) NA else if (cf > 0) 1 else -1
        val ad = Ind2.adSlope(h, l, c, vol, 20)
        m["ad"] = if (ad.isNaN()) NA else if (ad > 0) 1 else -1
        val fi = Ind2.force(c, vol, 13)
        m["force"] = if (fi.isNaN()) NA else if (fi > 0) 1 else -1
        val er = Ind2.elder(h, l, c, 13)
        m["elder"] = if (er.a.isNaN() || er.b.isNaN()) NA else if (er.a + er.b > 0) 1 else -1
        val sr = Ind2.stochRsi(c, 14, 14)
        m["stochrsi"] = when {
            sr.isNaN() -> NA
            sr <= 20.0 -> 1
            sr >= 80.0 -> -1
            else -> NEUTRAL
        }
        val hu = Ind2.hma(c, 21)
        m["hull"] = if (hu.isNaN()) NA else if (last >= hu) 1 else -1
        val z = Ind2.zScore(c, 20)
        m["z"] = when {
            z.isNaN() -> NA
            z <= -2.0 -> 1
            z >= 2.0 -> -1
            else -> NEUTRAL
        }
        val r = Ind.last(Ind.rsi(c, 14))
        m["rsi"] = if (r.isNaN()) NA else if (r >= 50.0) 1 else -1
        val hist = Ind.macdHist(c)
        m["macd"] = if (hist.isNaN()) NA else if (hist > 0) 1 else -1

        // Market structure and its break, from the swing pivots of these same candles.
        val hi = ArrayList<Int>()
        val lo = ArrayList<Int>()
        var k = 3
        while (k < n - 3) {
            var isHi = true
            var isLo = true
            var j = k - 3
            while (j <= k + 3) {
                if (j != k) {
                    if (h[j] >= h[k]) isHi = false
                    if (l[j] <= l[k]) isLo = false
                }
                j = j + 1
            }
            if (isHi) hi.add(k)
            if (isLo) lo.add(k)
            k = k + 1
        }
        if (hi.size >= 2 && lo.size >= 2) {
            val h1 = h[hi[hi.size - 1]]
            val h0 = h[hi[hi.size - 2]]
            val l1 = l[lo[lo.size - 1]]
            val l0 = l[lo[lo.size - 2]]
            m["structure"] = if (h1 > h0 && l1 > l0) 1 else if (h1 < h0 && l1 < l0) -1 else NEUTRAL
        } else {
            m["structure"] = NA
        }
        var bos = NEUTRAL
        if (hi.isNotEmpty()) {
            val idx = hi[hi.size - 1]
            var q = idx + 1
            while (q < n) {
                if (c[q] > h[idx]) {
                    bos = 1
                    break
                }
                q = q + 1
            }
        }
        if (bos == NEUTRAL && lo.isNotEmpty()) {
            val idx = lo[lo.size - 1]
            var q = idx + 1
            while (q < n) {
                if (c[q] < l[idx]) {
                    bos = -1
                    break
                }
                q = q + 1
            }
        }
        m["bos"] = bos

        // Nearest swing above and below the price, measured against ATR.
        var res = Double.NaN
        var sup = Double.NaN
        for (idx in hi) {
            if (h[idx] > last && (res.isNaN() || h[idx] < res)) res = h[idx]
        }
        for (idx in lo) {
            if (l[idx] < last && (sup.isNaN() || l[idx] > sup)) sup = l[idx]
        }
        if (atr.isNaN() || atr <= 0.0) {
            m["levels"] = NA
        } else if (!res.isNaN() && res - last <= 0.5 * atr) {
            m["levels"] = -1
        } else if (!sup.isNaN() && last - sup <= 0.5 * atr) {
            m["levels"] = 1
        } else if (res.isNaN() && sup.isNaN()) {
            m["levels"] = NA
        } else {
            m["levels"] = NEUTRAL
        }
        return m
    }

    /** The score of one direction, and the exact reasons behind it. */
    fun judge(dir: String, snap: HashMap<String, Int>, extras: HashMap<String, Int>): Out {
        val buy = dir == "buy"
        var forSum = 0
        var againstSum = 0
        var avail = 0
        var forCount = 0
        var againstCount = 0
        val facts = ArrayList<Triple<Int, String, Boolean>>()
        val missing = ArrayList<String>()
        var i = 0
        while (i < RULES.size) {
            val r = RULES[i]
            var sign = NA
            val a = snap[r.key]
            if (a != null) sign = a
            val b = extras[r.key]
            if (b != null) sign = b
            if (sign == NA) {
                missing.add(r.label)
            } else if (sign != NEUTRAL) {
                avail = avail + r.weight
                val agree = if (r.directional) (if (buy) sign > 0 else sign < 0) else sign > 0
                val word = if (sign > 0) r.up else r.down
                var text = "+" + r.weight + " " + r.label + " " + word
                if (!agree) text = "-" + r.weight + " " + r.label + " " + word +
                    (if (buy) " ضد الشراء" else " ضد البيع")
                if (agree) {
                    forSum = forSum + r.weight
                    forCount = forCount + 1
                } else {
                    againstSum = againstSum + r.weight
                    againstCount = againstCount + 1
                }
                facts.add(Triple(r.weight, text, agree))
            }
            i = i + 1
        }
        facts.sortByDescending { it.first }
        val forIt = ArrayList<String>()
        val against = ArrayList<String>()
        var k = 0
        while (k < facts.size) {
            val f = facts[k]
            if (f.third) {
                if (forIt.size < 5) forIt.add(f.second)
            } else {
                if (against.size < 5) against.add(f.second)
            }
            k = k + 1
        }
        var total = 50
        if (avail > 0) {
            total = Math.round(50.0 + 50.0 * (forSum - againstSum).toDouble() / avail.toDouble()).toInt()
        }
        if (total > 100) total = 100
        if (total < 0) total = 0
        return Out(total, forSum, againstSum, avail, forCount, againstCount,
            forIt, against, missing)
    }

    /**
     * The breakdown under the best candidate: the strongest five factors with the idea and the
     * strongest five against it, each with its weight and the reading that triggered it, then how
     * many factors stood on each side and their sums, every component that could not be computed,
     * and the arithmetic that turned those sums into the score. Every number here is one judge()
     * produced for this same candidate, so the card can never contradict its own score, and an
     * empty side is never called empty while its sum proves otherwise.
     */
    fun breakdown(c: Sig.Cand): String {
        val sb = StringBuilder()
        sb.append("\nمع التوصية")
        if (c.forSum > 0) {
            sb.append(" (+").append(c.forSum)
            if (c.forCount > 0) {
                sb.append(" · ").append(c.forCount)
                sb.append(if (c.forCount == 1) " عامل)" else " عوامل)")
            } else {
                sb.append(")")
            }
        }
        sb.append(": ")
        if (c.factorsFor.isEmpty()) {
            if (c.forSum > 0) sb.append("اتحسبت بس مش مسجلة")
            else if (c.avail > 0) sb.append("مفيش عامل مؤيد - كل المتاح معارض")
            else sb.append("مفيش مكوّن متاح على الشموع المحمّلة")
        } else {
            var i = 0
            while (i < c.factorsFor.size && i < 5) {
                if (i > 0) sb.append(" · ")
                sb.append(c.factorsFor[i])
                i = i + 1
            }
            if (c.forCount > c.factorsFor.size) {
                sb.append(" · وكمان ").append(c.forCount - c.factorsFor.size).append(" عوامل")
            }
        }
        sb.append("\nضد التوصية")
        if (c.againstSum > 0) {
            sb.append(" (-").append(c.againstSum)
            if (c.againstCount > 0) {
                sb.append(" · ").append(c.againstCount)
                sb.append(if (c.againstCount == 1) " عامل)" else " عوامل)")
            } else {
                sb.append(")")
            }
        }
        sb.append(": ")
        if (c.factorsAgainst.isEmpty()) {
            if (c.againstSum > 0) sb.append("اتحسبت بس مش مسجلة")
            else if (c.avail > 0) sb.append("مفيش عامل معارض - كل المتاح مؤيد")
            else sb.append("مفيش مكوّن متاح على الشموع المحمّلة")
        } else {
            var i = 0
            while (i < c.factorsAgainst.size && i < 5) {
                if (i > 0) sb.append(" · ")
                sb.append(c.factorsAgainst[i])
                i = i + 1
            }
            if (c.againstCount > c.factorsAgainst.size) {
                sb.append(" · وكمان ").append(c.againstCount - c.factorsAgainst.size).append(" عوامل")
            }
        }
        if (c.missing.isNotEmpty()) {
            sb.append("\nغير متاح (").append(c.missing.size).append("): ")
            var i = 0
            while (i < c.missing.size) {
                if (i > 0) sb.append(" · ")
                sb.append(c.missing[i])
                i = i + 1
            }
        }
        if (c.avail > 0) {
            val raw = 50.0 + 50.0 * (c.forSum - c.againstSum).toDouble() / c.avail.toDouble()
            val calc = StringBuilder()
            calc.append("50 + 50 × (").append(c.forSum).append(" -").append(" ").append(c.againstSum)
            calc.append(") ÷ ").append(c.avail).append(" = ").append(c.score).append("/100")
            if (raw > 100.0 || raw < 0.0) {
                calc.append(" · الحد ").append(if (raw > 100.0) 100 else 0)
            }
            sb.append("\nالحساب: \u202A").append(calc).append("\u202C")
        }
        return sb.toString()
    }

    /** The weight table as text, for the report and for the saved snapshot. */
    fun tableText(): String {
        val sb = StringBuilder()
        var i = 0
        while (i < RULES.size) {
            val r = RULES[i]
            if (i > 0) sb.append(" · ")
            sb.append(r.label).append(" ").append(r.weight)
            i = i + 1
        }
        sb.append(" · المجموع ").append(maxWeight())
        return sb.toString()
    }
}
