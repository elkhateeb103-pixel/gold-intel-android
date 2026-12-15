# 13.0: wire Ind3 / Pat3 / Set3 into the engines, and lift the setups of one bar into a
# function so the historical replay runs the same code the live scan runs.
import io
import os

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SRC = os.path.join(ROOT, 'app', 'src', 'main', 'java', 'ai', 'goldintel')


def rd(name):
    with io.open(os.path.join(SRC, name), encoding='utf-8') as f:
        return f.read()


def wr(name, s):
    with io.open(os.path.join(SRC, name), 'w', encoding='utf-8') as f:
        f.write(s)


def once(s, old, new, what):
    if old not in s:
        raise SystemExit('missing: ' + what)
    return s.replace(old, new, 1)


TAIL = '''    /** One bar's worth of setups: its ATR, the 60-bar range it sits in, and every idea the rules
     *  produce for that bar. The live scan and the historical replay in Prob.kt both come through
     *  here, so an instance counted from history is the same rule that produced the live candidate. */
    class Bar(val a: Double, val price: Double, val hi: Double, val lo: Double,
              val ideas: List<Triple<String, String, String>>)

    fun barIdeas(tf: String, cs: List<C>, htfBias: String, spot: Double?): Bar? {
        val n = cs.size
        if (n < 60) return null
        val c = DoubleArray(n) { cs[it].c }
        val h = DoubleArray(n) { cs[it].h }
        val l = DoubleArray(n) { cs[it].l }
        val a = Ind.last(Ind.atr(h, l, c, 14))
        if (a.isNaN() || a <= 0.0) return null
        val price = if (spot != null && tf == "5m") spot else c[n - 1]
        val rsi = Ind.last(Ind.rsi(c, 14))
        val bands = bb(c)
        val e20 = Ind.last(Ind.ema(c, 20))
        val e50 = Ind.last(Ind.ema(c, 50))
        val vw = vwap(cs)
        val pv = pivots(cs)
        var hi = h[n - 60]
        var lo = l[n - 60]
        var i = n - 60
        while (i < n) {
            if (h[i] > hi) hi = h[i]
            if (l[i] < lo) lo = l[i]
            i = i + 1
        }
        val premium = price > (hi + lo) / 2.0
        val fibs = fib(hi, lo)
        val cds = candles(cs)
        val ideas = ArrayList<Triple<String, String, String>>()

        if (!e20.isNaN()) {
            if (htfBias == "up" && price <= e20 + 0.2 * a && !premium) {
                ideas.add(Triple("ارتداد EMA20", "buy", "ارتداد للـEMA20 مع ترند صاعد"))
            }
            if (htfBias == "down" && price >= e20 - 0.2 * a && premium) {
                ideas.add(Triple("ارتداد EMA20", "sell", "ارتداد للـEMA20 مع ترند هابط"))
            }
        }
        if (!e50.isNaN()) {
            if (htfBias == "up" && price <= e50 + 0.3 * a && !premium) {
                ideas.add(Triple("ارتداد EMA50", "buy", "عودة للـEMA50 مع ترند صاعد"))
            }
            if (htfBias == "down" && price >= e50 - 0.3 * a && premium) {
                ideas.add(Triple("ارتداد EMA50", "sell", "عودة للـEMA50 مع ترند هابط"))
            }
        }
        if (!vw.isNaN()) {
            if (htfBias == "up" && price <= vw + 0.3 * a && price >= vw - 0.6 * a) {
                ideas.add(Triple("ارتداد VWAP", "buy", "عند VWAP اليومي مع ترند صاعد"))
            }
            if (htfBias == "down" && price >= vw - 0.3 * a && price <= vw + 0.6 * a) {
                ideas.add(Triple("ارتداد VWAP", "sell", "عند VWAP اليومي مع ترند هابط"))
            }
        }
        if (pv.size == 5) {
            if (abs(price - pv[2]) < 0.4 * a && htfBias == "up") {
                ideas.add(Triple("ارتداد بيفوت", "buy", "عند الدعم S1 اليومي"))
            }
            if (abs(price - pv[1]) < 0.4 * a && htfBias == "down") {
                ideas.add(Triple("ارتداد بيفوت", "sell", "عند المقاومة R1 اليومية"))
            }
        }
        if (htfBias == "up") {
            if (abs(price - fibs[3]) < 0.35 * a || abs(price - fibs[4]) < 0.35 * a) {
                ideas.add(Triple("فيبو مع الترند", "buy", "عند 0.5 أو 0.618 فيبو مع ترند صاعد"))
            }
        }
        if (htfBias == "down") {
            if (abs(price - fibs[2]) < 0.35 * a || abs(price - fibs[3]) < 0.35 * a) {
                ideas.add(Triple("فيبو مع الترند", "sell", "عند 0.382 أو 0.5 فيبو مع ترند هابط"))
            }
        }
        if (!bands.upper.isNaN() && bands.width < 0.006) {
            if (price > bands.upper) {
                ideas.add(Triple("انفجار بولينجر", "buy", "اختراق علوي بعد انضغاط التذبذب"))
            }
            if (price < bands.lower) {
                ideas.add(Triple("انفجار بولينجر", "sell", "كسر سفلي بعد انضغاط التذبذب"))
            }
        }
        for (cd in cds) {
            if (cd.second == "buy" && htfBias == "up") {
                ideas.add(Triple("شموع", "buy", cd.first + " مع ترند صاعد"))
            }
            if (cd.second == "sell" && htfBias == "down") {
                ideas.add(Triple("شموع", "sell", cd.first + " مع ترند هابط"))
            }
        }
        var hh20 = h[n - 21]
        var ll20 = l[n - 21]
        i = n - 21
        while (i < n - 1) {
            if (h[i] > hh20) hh20 = h[i]
            if (l[i] < ll20) ll20 = l[i]
            i = i + 1
        }
        if (c[n - 1] > hh20 && c[n - 1] - hh20 < 1.0 * a) {
            ideas.add(Triple("اختراق وريتست", "buy", "اختراق وإعادة اختبار أعلى 20 شمعة"))
        }
        if (c[n - 1] < ll20 && ll20 - c[n - 1] < 1.0 * a) {
            ideas.add(Triple("اختراق وريتست", "sell", "كسر وإعادة اختبار أدنى 20 شمعة"))
        }
        if (!rsi.isNaN() && !bands.lower.isNaN()) {
            if (rsi < 32 && price <= bands.lower + 0.3 * a) {
                ideas.add(Triple("ارتداد رينج", "buy", "RSI تحت 32 عند الحد السفلي"))
            }
            if (rsi > 68 && price >= bands.upper - 0.3 * a) {
                ideas.add(Triple("ارتداد رينج", "sell", "RSI فوق 68 عند الحد الأعلى"))
            }
        }
        if (h[n - 1] > hh20 && c[n - 1] < hh20) {
            ideas.add(Triple("اختلاس سيولة", "sell", "اختلاس سيولة فوق القمة وإغلاق تحتها"))
        }
        if (l[n - 1] < ll20 && c[n - 1] > ll20) {
            ideas.add(Triple("اختلاس سيولة", "buy", "اختلاس سيولة تحت القاع وإغلاق فوقه"))
        }
        ideas.addAll(Extra.ideas(cs, a, htfBias))
        ideas.addAll(Set3.ideas(cs, a, htfBias))
        return Bar(a, price, hi, lo, ideas)
    }

    fun strategies(tfs: List<Pair<String, List<C>>>, spot: Double?, minScore: Int): List<Sig.Cand> {
        val out = ArrayList<Sig.Cand>()
        val now = System.currentTimeMillis()
        val g = gate(now)
        var htfBias = "range"
        for (p in tfs) {
            if (p.first == "1h" && p.second.size > 60) htfBias = Sig.view("1h", p.second).bias
        }
        for (p in tfs) {
            val tf = p.first
            val cs = p.second
            val n = cs.size
            if (n < 60) continue
            val bar = barIdeas(tf, cs, htfBias, spot) ?: continue
            val a = bar.a
            val price = bar.price
            val hi = bar.hi
            val lo = bar.lo
            val age = (now - cs[n - 1].t) / 60000.0
            val vw = vwap(cs)
            val pats = patterns(cs, a)
            val bullPattern = pats.any { it.contains("قاع مزدوج") || it.contains("رأس وكتفين") || it.contains("مثلث صاعد") }
            val bearPattern = pats.any { it.contains("قمة مزدوجة") || it.contains("مثلث هابط") }
            val c = DoubleArray(n) { cs[it].c }
            val h = DoubleArray(n) { cs[it].h }
            val l = DoubleArray(n) { cs[it].l }
            val vsnap = Wt.snapshot(h, l, c, DoubleArray(n) { cs[it].v })
            val e200 = Ind.last(Ind.ema(c, 200))

            for (idea in bar.ideas) {
                val strat = idea.first
                val d = idea.second
                val isBuy = d == "buy"
                val buf = 0.25 * a
                var stop = if (isBuy) price - Tune.STOP_ATR * a else price + Tune.STOP_ATR * a
                if (isBuy) stop = min(stop, lo - buf)
                if (!isBuy) stop = max(stop, hi + buf)
                val risk = abs(price - stop)
                if (risk <= 1e-9) continue
                val tp1 = Tune.tp1(price, isBuy)
                val tp2 = Tune.tp2(price, isBuy)
                val tp3 = Tune.tp3(price, isBuy)
                val rr = abs(tp1 - price) / risk

                val ex = HashMap<String, Int>()
                ex["htf"] = if (htfBias == "up") 1 else if (htfBias == "down") -1 else Wt.NEUTRAL
                ex["patterns"] = if (bullPattern) 1 else if (bearPattern) -1 else Wt.NEUTRAL
                ex["vwap"] = if (vw.isNaN()) Wt.NA else if (price >= vw) 1 else -1
                ex["ema200"] = if (e200.isNaN()) Wt.NA else if (price >= e200) 1 else -1
                ex["dollar"] = when {
                    g.dxy.isNaN() -> Wt.NA
                    g.dxy > 0.4 -> -1
                    g.dxy < -0.4 -> 1
                    else -> Wt.NEUTRAL
                }
                ex["yield"] = when {
                    g.yield10.isNaN() -> Wt.NA
                    g.yield10 > 0.4 -> -1
                    g.yield10 < -0.4 -> 1
                    else -> Wt.NEUTRAL
                }
                ex["silver"] = when {
                    g.silver.isNaN() -> Wt.NA
                    g.silver > 0.5 -> 1
                    g.silver < -0.5 -> -1
                    else -> Wt.NEUTRAL
                }
                ex["session"] = if (g.thin) -1 else 1
                ex["news"] = if (g.newsTitle != null) -1 else 1
                ex["spread"] = Wt.NA
                val wres = Wt.judge(d, vsnap, ex)
                val sc = wres.total

                val bl = ArrayList<String>()
                if (g.thin) bl.add("سيولة آسيا ضعيفة")
                if (g.newsTitle != null) bl.add("قرب خبر قوي: " + g.newsTitle)
                if (sc < minScore) bl.add("الجودة " + sc + " أقل من " + minScore)
                if (age > 30) bl.add("بيانات متأخرة")

                out.add(Sig.Cand(tf, d, price, stop, tp1, tp2, tp3, rr, sc, bl.isEmpty(), bl,
                    strat, idea.third, strat,
                    eta(abs(tp1 - price), a, tfMinutes(tf)),
                    eta(abs(tp2 - price), a, tfMinutes(tf)),
                    eta(abs(tp3 - price), a, tfMinutes(tf)),
                    strat,
                    factorsFor = wres.forIt, factorsAgainst = wres.against,
                    missing = wres.missing, forSum = wres.forSum, againstSum = wres.againstSum,
                    avail = wres.avail, forCount = wres.forCount,
                    againstCount = wres.againstCount))
            }
        }

        val best = ArrayList<Sig.Cand>()
        val seen = HashSet<String>()
        out.sortByDescending { it.score }
        for (cand in out) {
            val key = cand.tf + "|" + cand.dir + "|" + cand.structure
            if (!seen.contains(key)) {
                seen.add(key)
                best.add(cand)
            }
        }
        return best
    }
}
'''

s = rd('Ext.kt')
s = once(s,
         '        if (out.isEmpty()) out.add("مفيش نموذج هندسي مكتمل على 5m دلوقتي")',
         '        out.addAll(Pat3.patterns(cs, atr))\n        if (out.isEmpty()) out.add("مفيش نموذج هندسي مكتمل على 5m دلوقتي")',
         'patterns hook')
s = once(s,
         '        sb.append(Ind2.card(c5, c15, c1h))',
         '        sb.append(Ind2.card(c5, c15, c1h))\n        sb.append(Ind3.card(c5, c15, c1h))',
         'diag hook')
marker = '    fun strategies(tfs: List<Pair<String, List<C>>>, spot: Double?, minScore: Int): List<Sig.Cand> {'
if marker not in s:
    raise SystemExit('missing: strategies marker')
head = s.split(marker)[0]
wr('Ext.kt', head + TAIL)

# ---------- Set3.kt: the ribbon check read the first EMA value, which is always NaN ----------
s3 = rd('Set3.kt')
s3 = once(s3,
          '        if (!e8.isNaN() && !e21s[0].isNaN() && !e50.isNaN() && !e200.isNaN()) {\n            val e21 = Ind.last(e21s)',
          '        val e21r = Ind.last(e21s)\n        if (!e8.isNaN() && !e21r.isNaN() && !e50.isNaN() && !e200.isNaN()) {\n            val e21 = e21r',
          'ribbon guard')
s3 = once(s3, 'اتكسf مرتين', 'اتكسر مرتين', 'sweep typo')
wr('Set3.kt', s3)

# ---------- version ----------
b = os.path.join(ROOT, 'app', 'build.gradle.kts')
with io.open(b, encoding='utf-8') as f:
    g = f.read()
g = once(g, 'versionCode = 37', 'versionCode = 38', 'versionCode')
g = once(g, 'versionName = "11.1"', 'versionName = "13.0"', 'versionName')
with io.open(b, 'w', encoding='utf-8') as f:
    f.write(g)

print('13.0 patch applied: Ext.kt tail replaced, Pat3/Ind3/Set3 wired, Set3 fixed, version 13.0 (38)')
