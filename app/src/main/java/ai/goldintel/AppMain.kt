package ai.goldintel

import android.app.Activity
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

data class C(val t: Long, val o: Double, val h: Double, val l: Double, val c: Double)

object Net {

    fun get(u: String): String {
        val k = URL(u).openConnection() as HttpURLConnection
        k.connectTimeout = 15000
        k.readTimeout = 15000
        k.setRequestProperty("User-Agent", "GoldIntel")
        try {
            val code = k.responseCode
            if (code < 200 || code > 299) throw RuntimeException("HTTP " + code)
            return k.inputStream.bufferedReader().use { it.readText() }
        } finally {
            k.disconnect()
        }
    }

    fun candles(tf: String, rng: String): List<C> {
        val iv = if (tf == "1h") "60m" else if (tf == "15m") "15m" else "5m"
        val url = "https://query2.finance.yahoo.com/v8/finance/chart/GC=F?interval=" + iv + "&range=" + rng
        val j = JSONObject(get(url))
        val r = j.getJSONObject("chart").getJSONArray("result").getJSONObject(0)
        val ts = r.getJSONArray("timestamp")
        val q = r.getJSONObject("indicators").getJSONArray("quote").getJSONObject(0)
        val o = q.getJSONArray("open")
        val h = q.getJSONArray("high")
        val l = q.getJSONArray("low")
        val c = q.getJSONArray("close")
        val out = ArrayList<C>()
        var i = 0
        while (i < ts.length()) {
            if (!o.isNull(i) && !h.isNull(i) && !l.isNull(i) && !c.isNull(i)) {
                out.add(C(ts.getLong(i) * 1000L, o.getDouble(i), h.getDouble(i), l.getDouble(i), c.getDouble(i)))
            }
            i = i + 1
        }
        return out
    }

    fun spot(): Double? {
        return try {
            JSONObject(get("https://api.gold-api.com/price/XAU")).getDouble("price")
        } catch (e: Exception) {
            null
        }
    }
}

object Ind {

    fun ema(x: DoubleArray, p: Int): DoubleArray {
        val out = DoubleArray(x.size) { Double.NaN }
        if (x.size < p) return out
        var s = 0.0
        for (i in 0 until p) s = s + x[i]
        out[p - 1] = s / p
        val k = 2.0 / (p + 1.0)
        for (i in p until x.size) out[i] = x[i] * k + out[i - 1] * (1 - k)
        return out
    }

    fun wilder(x: DoubleArray, p: Int): DoubleArray {
        val out = DoubleArray(x.size) { Double.NaN }
        if (x.size < p) return out
        var s = 0.0
        for (i in 0 until p) s = s + x[i]
        out[p - 1] = s / p
        for (i in p until x.size) out[i] = out[i - 1] + (x[i] - out[i - 1]) / p
        return out
    }

    fun rsi(c: DoubleArray, p: Int): DoubleArray {
        val out = DoubleArray(c.size) { Double.NaN }
        if (c.size < p + 2) return out
        val g = DoubleArray(c.size - 1)
        val l = DoubleArray(c.size - 1)
        for (i in 1 until c.size) {
            val d = c[i] - c[i - 1]
            if (d > 0) g[i - 1] = d else l[i - 1] = -d
        }
        val ag = wilder(g, p)
        val al = wilder(l, p)
        for (i in 1 until c.size) {
            val a = ag[i - 1]
            val b = al[i - 1]
            if (!a.isNaN() && !b.isNaN()) {
                out[i] = if (b == 0.0) 100.0 else 100.0 - 100.0 / (1.0 + a / b)
            }
        }
        return out
    }

    fun tr(h: DoubleArray, l: DoubleArray, c: DoubleArray): DoubleArray {
        val out = DoubleArray(h.size) { Double.NaN }
        if (h.isEmpty()) return out
        out[0] = h[0] - l[0]
        for (i in 1 until h.size) {
            out[i] = max(h[i] - l[i], max(abs(h[i] - c[i - 1]), abs(l[i] - c[i - 1])))
        }
        return out
    }

    fun atr(h: DoubleArray, l: DoubleArray, c: DoubleArray, p: Int): DoubleArray {
        return wilder(tr(h, l, c), p)
    }

    fun adx(h: DoubleArray, l: DoubleArray, c: DoubleArray, p: Int): Double {
        val n = h.size
        if (n < p * 3) return Double.NaN
        val pd = DoubleArray(n)
        val md = DoubleArray(n)
        for (i in 1 until n) {
            val up = h[i] - h[i - 1]
            val dn = l[i - 1] - l[i]
            if (up > dn && up > 0) pd[i] = up
            if (dn > up && dn > 0) md[i] = dn
        }
        val t = wilder(tr(h, l, c), p)
        val a = wilder(pd, p)
        val b = wilder(md, p)
        val dx = ArrayList<Double>()
        for (i in 0 until n) {
            if (t[i] > 0 && !a[i].isNaN() && !b[i].isNaN()) {
                val plus = 100.0 * a[i] / t[i]
                val minus = 100.0 * b[i] / t[i]
                val sum = plus + minus
                if (sum > 0) dx.add(100.0 * abs(plus - minus) / sum)
            }
        }
        if (dx.size < p) return Double.NaN
        return wilder(dx.toDoubleArray(), p).last()
    }

    fun macdHist(c: DoubleArray): Double {
        if (c.size < 40) return Double.NaN
        val f = ema(c, 12)
        val s = ema(c, 26)
        val d = ArrayList<Double>()
        for (i in 0 until c.size) {
            if (!f[i].isNaN() && !s[i].isNaN()) d.add(f[i] - s[i])
        }
        if (d.size < 12) return Double.NaN
        val arr = d.toDoubleArray()
        val sig = ema(arr, 9).last()
        if (sig.isNaN()) return Double.NaN
        return arr.last() - sig
    }

    fun last(a: DoubleArray): Double {
        if (a.isEmpty()) return Double.NaN
        return a[a.size - 1]
    }
}

object Risk {

    const val OZ_PER_LOT = 1.0
    const val MIN_LOT = 0.01
    const val MAX_LOT = 200.0
    const val CENT = 100.0

    data class R(val ok: Boolean, val lots: Double, val equity: Double, val risk: Double,
                 val lossPerLot: Double, val msg: String)

    fun size(balanceUsc: Double, pct: Double, stopD: Double): R {
        if (balanceUsc <= 0 || pct <= 0 || stopD <= 0) {
            return R(false, 0.0, 0.0, 0.0, 0.0, "أدخل رصيد ووقف صحيحين")
        }
        val eq = balanceUsc / CENT
        val risk = eq * pct / 100.0
        val lpl = (stopD + 0.05) * OZ_PER_LOT
        val raw = risk / lpl
        val lots = floor(raw / 0.01) * 0.01
        if (lots < MIN_LOT) {
            val need = MIN_LOT * lpl
            return R(false, 0.0, eq, risk, lpl, "المخاطرة أقل من الحد الأدنى 0.01 لوت: تحتاج " + fmt(need) + " دولار على الأقل")
        }
        val capped = min(lots, MAX_LOT)
        return R(true, capped, eq, risk, lpl, "")
    }
}

fun fmt(v: Double): String = String.format(Locale.US, "%.2f", v)

object Sig {

    data class V(val tf: String, val bias: String, val rsi: Double, val adx: Double, val atr: Double)

    data class Out(val dec: String, val price: Double, val entry: Double, val stop: Double,
                   val t1: Double, val t2: Double, val t3: Double, val rr: Double,
                   val score: Int, val blockers: List<String>, val reasons: List<String>,
                   val structure: String, val pd: String, val bos: String, val views: List<V>)

    fun view(tf: String, cs: List<C>): V {
        val n = cs.size
        val c = DoubleArray(n) { cs[it].c }
        val h = DoubleArray(n) { cs[it].h }
        val l = DoubleArray(n) { cs[it].l }
        val e20 = Ind.last(Ind.ema(c, 20))
        val e50 = Ind.last(Ind.ema(c, 50))
        val r = Ind.last(Ind.rsi(c, 14))
        val a = Ind.adx(h, l, c, 14)
        val t = Ind.last(Ind.atr(h, l, c, 14))
        val last = c[n - 1]
        var bias = "range"
        if (!e20.isNaN() && !e50.isNaN()) {
            if (last > e20 && e20 > e50) bias = "up"
            if (last < e20 && e20 < e50) bias = "down"
        }
        return V(tf, bias, r, a, t)
    }

    fun run(c5: List<C>, c15: List<C>, c1h: List<C>, spot: Double?, minScore: Int): Out {
        val bl = ArrayList<String>()
        val rs = ArrayList<String>()
        val views = listOf(view("5m", c5), view("15m", c15), view("1h", c1h))

        if (c5.size < 60) bl.add("بيانات 5m أقل من 60 شمعة")
        val ageMin = (System.currentTimeMillis() - c5[c5.size - 1].t) / 60000.0
        if (ageMin > 30) bl.add("بيانات متأخرة: عمر آخر شمعة " + ageMin.toInt() + " دقيقة")

        val w = doubleArrayOf(0.35, 0.30, 0.35)
        var num = 0.0
        var den = 0.0
        var i = 0
        while (i < 3) {
            den = den + w[i]
            if (views[i].bias == "up") num = num + w[i]
            if (views[i].bias == "down") num = num - w[i]
            i = i + 1
        }
        val net = if (den > 0) num / den else 0.0
        if (views[2].bias != "range" && views[0].bias != "range" && views[2].bias != views[0].bias) {
            bl.add("تعارض بين 1h " + views[2].bias + " و5m " + views[0].bias)
        }

        val n = c5.size
        val c = DoubleArray(n) { c5[it].c }
        val h = DoubleArray(n) { c5[it].h }
        val l = DoubleArray(n) { c5[it].l }
        val a5 = Ind.last(Ind.atr(h, l, c, 14))
        val price = if (spot != null) spot else c[n - 1]

        val hiIdx = ArrayList<Int>()
        val loIdx = ArrayList<Int>()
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
            if (isHi) hiIdx.add(k)
            if (isLo) loIdx.add(k)
            k = k + 1
        }

        var structure = "range"
        if (hiIdx.size >= 2 && loIdx.size >= 2) {
            val h1 = h[hiIdx[hiIdx.size - 1]]
            val h0 = h[hiIdx[hiIdx.size - 2]]
            val l1 = l[loIdx[loIdx.size - 1]]
            val l0 = l[loIdx[loIdx.size - 2]]
            if (h1 > h0 && l1 > l0) structure = "up"
            if (h1 < h0 && l1 < l0) structure = "down"
        }

        var rHigh = h[n - 60]
        var rLow = l[n - 60]
        var m = n - 60
        while (m < n) {
            if (h[m] > rHigh) rHigh = h[m]
            if (l[m] < rLow) rLow = l[m]
            m = m + 1
        }
        val pd = if (price > (rHigh + rLow) / 2) "premium" else "discount"

        var bos = ""
        if (hiIdx.isNotEmpty()) {
            val idx = hiIdx[hiIdx.size - 1]
            var q = idx + 1
            while (q < n) {
                if (c[q] > h[idx]) {
                    bos = "BOS صاعد فوق " + fmt(h[idx])
                    break
                }
                q = q + 1
            }
        }
        if (bos.isEmpty() && loIdx.isNotEmpty()) {
            val idx = loIdx[loIdx.size - 1]
            var q = idx + 1
            while (q < n) {
                if (c[q] < l[idx]) {
                    bos = "BOS هابط تحت " + fmt(l[idx])
                    break
                }
                q = q + 1
            }
        }

        if (bl.isEmpty()) {
            val dir = if (net > 0.2) "up" else if (net < -0.2) "down" else "range"
            if (dir == "range") bl.add("لا اتجاه واضح: صافي الفريمات " + fmt(net))
            if (dir == "up" && pd == "premium") bl.add("شراء في premium بدون تصحيح")
            if (dir == "down" && pd == "discount") bl.add("بيع في discount بدون تصحيح")
            if (dir != "range" && (a5.isNaN() || a5 <= 0)) bl.add("ATR غير متاح")
            if (bl.isEmpty()) {
                val entry = price
                val buf = 0.25 * a5
                var stop = entry - 1.2 * a5
                if (dir == "up") {
                    if (loIdx.isNotEmpty()) stop = min(l[loIdx[loIdx.size - 1]] - buf, entry - 1.2 * a5)
                } else {
                    stop = entry + 1.2 * a5
                    if (hiIdx.isNotEmpty()) stop = max(h[hiIdx[hiIdx.size - 1]] + buf, entry + 1.2 * a5)
                }
                val riskPts = abs(entry - stop)
                if (riskPts <= 0) {
                    bl.add("مسافة الوقف صفر")
                } else {
                    val cand = ArrayList<Double>()
                    var z = 0
                    while (z < hiIdx.size) {
                        if (dir == "up" && h[hiIdx[z]] > entry) cand.add(h[hiIdx[z]])
                        z = z + 1
                    }
                    z = 0
                    while (z < loIdx.size) {
                        if (dir == "down" && l[loIdx[z]] < entry) cand.add(l[loIdx[z]])
                        z = z + 1
                    }
                    cand.sort()
                    val mins = doubleArrayOf(2.0, 3.0, 4.0)
                    val tps = DoubleArray(3)
                    var prev = 0.0
                    var u = 0
                    while (u < 3) {
                        val edge = if (dir == "up") entry + mins[u] * riskPts else entry - mins[u] * riskPts
                        var pick = edge
                        var v = 0
                        while (v < cand.size) {
                            val pv = cand[v]
                            if (dir == "up" && pv >= edge) { pick = pv; break }
                            if (dir == "down" && pv <= edge) { pick = pv; break }
                            v = v + 1
                        }
                        if (u > 0) {
                            if (dir == "up" && pick <= prev) pick = prev + 0.5 * riskPts
                            if (dir == "down" && pick >= prev) pick = prev - 0.5 * riskPts
                        }
                        tps[u] = pick
                        prev = pick
                        u = u + 1
                    }
                    val rr = abs(tps[0] - entry) / riskPts
                    val hist = Ind.macdHist(c)
                    val adx5 = Ind.adx(h, l, c, 14)
                    var score = 0
                    score = score + if (abs(net) >= 0.6) 15 else if (abs(net) >= 0.4) 10 else 5
                    score = score + if ((dir == "up" && structure == "up") || (dir == "down" && structure == "down")) 20 else 5
                    score = score + if (bos.isEmpty()) 4 else 12
                    score = score + if ((dir == "up" && hist > 0) || (dir == "down" && hist < 0)) 15 else 4
                    score = score + if (!adx5.isNaN() && adx5 >= 22) 12 else 5
                    score = score + 6
                    score = score + if (rr >= 2.5) 10 else if (rr >= 2.0) 6 else 0
                    score = score + if (ageMin < 10) 5 else 2
                    rs.add("انحياز الفريمات " + fmt(net))
                    if (structure != "range") rs.add("البنية " + structure)
                    if (bos.isNotEmpty()) rs.add(bos)
                    if (!hist.isNaN()) rs.add(if (hist > 0) "MACD صاعد" else "MACD هابط")
                    if (!adx5.isNaN()) rs.add("ADX " + fmt(adx5))
                    if (rr < 2.0) bl.add("عائد/مخاطرة " + fmt(rr) + " أقل من 2")
                    if (score < minScore) bl.add("جودة الإشارة " + score + " أقل من " + minScore)
                    if (bl.isEmpty()) {
                        return Out(if (dir == "up") "BUY" else "SELL", price, entry, stop,
                            tps[0], tps[1], tps[2], rr, score, bl, rs, structure, pd, bos, views)
                    }
                }
            }
        }
        return Out("NO_TRADE", price, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0, bl, rs, structure, pd, bos, views)
    }
}

class ChartView(ctx: Activity) : View(ctx) {

    private var data: List<C> = ArrayList()
    private val up = Paint().apply { color = Color.parseColor("#16c784"); isAntiAlias = true }
    private val dn = Paint().apply { color = Color.parseColor("#ea3943"); isAntiAlias = true }
    private val grid = Paint().apply { color = Color.parseColor("#1f262d"); strokeWidth = 1f }

    fun setData(c: List<C>) {
        data = if (c.size > 120) c.subList(c.size - 120, c.size) else c
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (data.size < 2) return
        val w = width.toFloat()
        val hh = height.toFloat()
        var i = 1
        while (i < 4) {
            canvas.drawLine(0f, hh * i / 4f, w, hh * i / 4f, grid)
            i = i + 1
        }
        var hi = data[0].h
        var lo = data[0].l
        var k = 1
        while (k < data.size) {
            if (data[k].h > hi) hi = data[k].h
            if (data[k].l < lo) lo = data[k].l
            k = k + 1
        }
        val pad = (hi - lo) * 0.08
        hi = hi + pad
        lo = lo - pad
        val span = if (hi - lo <= 0.0) 1.0 else hi - lo
        val slot = w / data.size
        val bw = slot * 0.62f
        var x = 0
        while (x < data.size) {
            val c = data[x]
            val cx = slot * x + slot / 2f
            val p = if (c.c >= c.o) up else dn
            canvas.drawLine(cx, yv(c.h, lo, span, hh), cx, yv(c.l, lo, span, hh), p)
            val top = yv(max(c.o, c.c), lo, span, hh)
            val bot = yv(min(c.o, c.c), lo, span, hh)
            canvas.drawRect(cx - bw / 2f, top, cx + bw / 2f, if (bot - top < 1f) top + 1f else bot, p)
            x = x + 1
        }
    }

    private fun yv(price: Double, lo: Double, span: Double, hgt: Float): Float {
        return (hgt * (1.0 - (price - lo) / span)).toFloat()
    }
}

class MainActivity : Activity() {

    private val bg = Color.parseColor("#0b0e11")
    private val pn = Color.parseColor("#12161b")
    private val tx = Color.parseColor("#e8edf2")
    private val mu = Color.parseColor("#8b97a3")
    private val gr = Color.parseColor("#16c784")
    private val rd = Color.parseColor("#ea3943")
    private val am = Color.parseColor("#f0b90b")

    private lateinit var status: TextView
    private lateinit var priceT: TextView
    private lateinit var decT: TextView
    private lateinit var lvlT: TextView
    private lateinit var tfT: TextView
    private lateinit var blkT: TextView
    private lateinit var riskT: TextView
    private lateinit var balE: EditText
    private lateinit var pctE: EditText
    private lateinit var stopE: EditText
    private lateinit var chart: ChartView
    private lateinit var btn: Button

    private val ui = Handler(Looper.getMainLooper())
    private var last: Sig.Out? = null

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        window.decorView.layoutDirection = View.LAYOUT_DIRECTION_RTL
        setContentView(build())
        refresh()
        ui.postDelayed(object : Runnable {
            override fun run() {
                refresh()
                ui.postDelayed(this, 60000)
            }
        }, 60000)
    }

    private fun dp(v: Int): Int {
        return (v * resources.displayMetrics.density).toInt()
    }

    private fun lbl(t: String, sz: Float, cl: Int): TextView {
        val v = TextView(this)
        v.text = t
        v.textSize = sz
        v.setTextColor(cl)
        v.setPadding(0, dp(4), 0, dp(4))
        return v
    }

    private fun box(title: String): LinearLayout {
        val b = LinearLayout(this)
        b.orientation = LinearLayout.VERTICAL
        b.setBackgroundColor(pn)
        b.setPadding(dp(14), dp(12), dp(14), dp(12))
        b.addView(lbl(title, 11f, mu))
        val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT)
        lp.topMargin = dp(10)
        b.layoutParams = lp
        return b
    }

    private fun build(): View {
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setBackgroundColor(bg)
        root.setPadding(dp(12), dp(24), dp(12), dp(24))

        root.addView(lbl("Gold Intelligence AI", 20f, tx))
        root.addView(lbl("XAUUSD - حساب سنت XAUUSDc - فريم 5 دقائق", 12f, mu))
        status = lbl("بيتم التحميل", 11f, mu)
        root.addView(status)

        val pc = box("السعر")
        priceT = lbl("—", 30f, tx)
        pc.addView(priceT)
        chart = ChartView(this)
        pc.addView(chart, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(200)))
        root.addView(pc)

        val dc = box("القرار")
        decT = lbl("…", 24f, am)
        dc.addView(decT)
        lvlT = lbl("—", 14f, tx)
        dc.addView(lvlT)
        root.addView(dc)

        val tc = box("الفريمات")
        tfT = lbl("—", 13f, tx)
        tc.addView(tfT)
        root.addView(tc)

        val bc = box("الموانع والأسباب")
        blkT = lbl("—", 12.5f, tx)
        bc.addView(blkT)
        root.addView(bc)

        val rc = box("حاسبة المخاطرة USC")
        balE = EditText(this)
        balE.hint = "الرصيد مثال 50000"
        balE.inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        balE.setTextColor(tx)
        rc.addView(balE)
        pctE = EditText(this)
        pctE.setText("2")
        pctE.inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        pctE.setTextColor(tx)
        rc.addView(pctE)
        stopE = EditText(this)
        stopE.setText("3")
        stopE.inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        stopE.setTextColor(tx)
        rc.addView(stopE)
        val calc = Button(this)
        calc.text = "احسب اللوت"
        calc.setOnClickListener { calcRun() }
        rc.addView(calc)
        riskT = lbl("1 لوت سنت = 1 أونصة - 0.01 لوت = سنت لكل دولار - بدون عمولة", 12f, mu)
        rc.addView(riskT)
        root.addView(rc)

        btn = Button(this)
        btn.text = "تحديث"
        btn.setOnClickListener { refresh() }
        root.addView(btn)

        root.addView(lbl("لا ينفّذ صفقات - الشموع GC=F فيوتشر مش سبوت الوسيط", 10.5f, mu))

        val sv = ScrollView(this)
        sv.setBackgroundColor(bg)
        sv.addView(root)
        return sv
    }

    private fun refresh() {
        btn.isEnabled = false
        btn.text = "بيحدّث"
        Thread {
            try {
                val c5 = Net.candles("5m", "5d")
                val c15 = Net.candles("15m", "1mo")
                val c1h = Net.candles("1h", "2y")
                val sp = Net.spot()
                val out = Sig.run(c5, c15, c1h, sp, 70)
                ui.post { show(out, c5) }
            } catch (e: Exception) {
                val m = if (e.message == null) "خطأ" else e.message
                ui.post {
                    status.text = "فشل الجلب: " + m
                    status.setTextColor(am)
                    btn.isEnabled = true
                    btn.text = "تحديث"
                }
            }
        }.start()
    }

    private fun show(o: Sig.Out, c5: List<C>) {
        last = o
        val f = SimpleDateFormat("HH:mm", Locale.US)
        priceT.text = fmt(o.price)
        status.text = "شموع GC=F - " + c5.size + " شمعة - آخر إغلاق " + f.format(Date(c5[c5.size - 1].t))
        status.setTextColor(mu)

        if (o.dec == "BUY") {
            decT.text = "شراء"
            decT.setTextColor(gr)
        } else if (o.dec == "SELL") {
            decT.text = "بيع"
            decT.setTextColor(rd)
        } else {
            decT.text = "لا تداول"
            decT.setTextColor(am)
        }

        if (o.dec == "NO_TRADE") {
            lvlT.text = "الجودة " + o.score + "/100"
        } else {
            lvlT.text = "دخول " + fmt(o.entry) + " - وقف " + fmt(o.stop) + " (" + fmt(abs(o.entry - o.stop)) + " نقطة)\n" +
                "TP1 " + fmt(o.t1) + "  TP2 " + fmt(o.t2) + "  TP3 " + fmt(o.t3) + "\n" +
                "عائد/مخاطرة " + fmt(o.rr) + " - جودة " + o.score + "/100"
        }

        val sb = StringBuilder()
        var i = 0
        while (i < o.views.size) {
            val v = o.views[i]
            sb.append(v.tf).append(": ").append(v.bias)
            sb.append(" - RSI ").append(if (v.rsi.isNaN()) "—" else fmt(v.rsi))
            sb.append(" - ADX ").append(if (v.adx.isNaN()) "—" else fmt(v.adx))
            sb.append(" - ATR ").append(if (v.atr.isNaN()) "—" else fmt(v.atr))
            sb.append("\n")
            i = i + 1
        }
        sb.append("بنية 5m: ").append(o.structure).append(" - السعر ").append(o.pd)
        if (o.bos.isNotEmpty()) sb.append("\n").append(o.bos)
        tfT.text = sb.toString()

        val bb = StringBuilder()
        i = 0
        while (i < o.blockers.size) {
            bb.append("- ").append(o.blockers[i]).append("\n")
            i = i + 1
        }
        i = 0
        while (i < o.reasons.size) {
            bb.append("* ").append(o.reasons[i]).append("\n")
            i = i + 1
        }
        blkT.text = if (bb.isEmpty()) "—" else bb.toString()

        chart.setData(c5)
        btn.isEnabled = true
        btn.text = "تحديث"
        calcRun()
    }

    private fun calcRun() {
        val bal = balE.text.toString().toDoubleOrNull()
        val pct = pctE.text.toString().toDoubleOrNull()
        val stop = stopE.text.toString().toDoubleOrNull()
        if (bal == null || pct == null || stop == null) {
            riskT.text = "اكتب الرصيد والنسبة والوقف"
            riskT.setTextColor(mu)
            return
        }
        val r = Risk.size(bal, pct, stop)
        if (r.ok) {
            riskT.setTextColor(gr)
            riskT.text = "الرصيد " + fmt(r.equity) + "$ - المخاطرة " + fmt(r.risk) + "$\n" +
                "اللوت " + fmt(r.lots) + " - خسارة/لوت " + fmt(r.lossPerLot) + "$\n" +
                "الخسارة عند الوقف " + fmt(r.lots * r.lossPerLot) + "$"
        } else {
            riskT.setTextColor(am)
            riskT.text = r.msg
        }
    }
}
