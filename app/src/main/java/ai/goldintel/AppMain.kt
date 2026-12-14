package ai.goldintel

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Paint
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

data class C(val t: Long, val o: Double, val h: Double, val l: Double, val c: Double, val v: Double)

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
        val lpl = (stopD + Tune.SLIP_USD) * OZ_PER_LOT
        val raw = risk / lpl
        val lots = floor(raw / 0.01) * 0.01
        if (lots < MIN_LOT) {
            val need = MIN_LOT * lpl
            return R(false, 0.0, eq, risk, lpl,
                "المخاطرة أقل من 0.01 لوت: تحتاج " + fmt(need) + " دولار على الأقل")
        }
        val capped = min(lots, MAX_LOT)
        return R(true, capped, eq, risk, lpl, "")
    }
}

fun fmt(v: Double): String = String.format(Locale.US, "%.2f", v)

object Sig {

    data class V(val tf: String, val bias: String, val rsi: Double, val adx: Double, val atr: Double)

    data class Cand(val tf: String, val dir: String, val entry: Double, val stop: Double,
                    val tp1: Double, val tp2: Double, val tp3: Double, val rr: Double,
                    val score: Int, val ok: Boolean, val blockers: List<String>,
                    val structure: String, val pd: String, val bos: String,
                    val eta1: String = "", val eta2: String = "", val eta3: String = "")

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

    private fun swings(h: DoubleArray, l: DoubleArray): Pair<MutableList<Int>, MutableList<Int>> {
        val hi = ArrayList<Int>()
        val lo = ArrayList<Int>()
        val n = h.size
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
        return Pair(hi, lo)
    }

    fun scan(tfs: List<Pair<String, List<C>>>, spot: Double?, minScore: Int): List<Cand> {
        val out = ArrayList<Cand>()
        var htf = "range"
        for (p in tfs) {
            if (p.first == "1h" && p.second.size > 60) htf = view("1h", p.second).bias
        }

        for (p in tfs) {
            val tf = p.first
            val cs = p.second
            if (cs.size < 60) continue
            val n = cs.size
            val c = DoubleArray(n) { cs[it].c }
            val h = DoubleArray(n) { cs[it].h }
            val l = DoubleArray(n) { cs[it].l }
            val a = Ind.last(Ind.atr(h, l, c, 14))
            if (a.isNaN() || a <= 0) continue
            val age = (System.currentTimeMillis() - cs[n - 1].t) / 60000.0
            if (age > 90) continue
            val price = if (spot != null && tf == "5m") spot else c[n - 1]
            val sw = swings(h, l)
            val hi = sw.first
            val lo = sw.second

            var structure = "range"
            if (hi.size >= 2 && lo.size >= 2) {
                val h1 = h[hi[hi.size - 1]]
                val h0 = h[hi[hi.size - 2]]
                val l1 = l[lo[lo.size - 1]]
                val l0 = l[lo[lo.size - 2]]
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
            if (hi.isNotEmpty()) {
                val idx = hi[hi.size - 1]
                var q = idx + 1
                while (q < n) {
                    if (c[q] > h[idx]) {
                        bos = "up"
                        break
                    }
                    q = q + 1
                }
            }
            if (bos.isEmpty() && lo.isNotEmpty()) {
                val idx = lo[lo.size - 1]
                var q = idx + 1
                while (q < n) {
                    if (c[q] < l[idx]) {
                        bos = "down"
                        break
                    }
                    q = q + 1
                }
            }

            val hist = Ind.macdHist(c)
            val adxv = Ind.adx(h, l, c, 14)

            for (d in listOf("buy", "sell")) {
                val isBuy = d == "buy"
                val buf = 0.25 * a
                var stop = if (isBuy) price - Tune.STOP_ATR * a else price + Tune.STOP_ATR * a
                if (isBuy && lo.isNotEmpty()) stop = min(l[lo[lo.size - 1]] - buf, price - Tune.STOP_ATR * a)
                if (!isBuy && hi.isNotEmpty()) stop = max(h[hi[hi.size - 1]] + buf, price + Tune.STOP_ATR * a)
                val risk = abs(price - stop)
                if (risk <= 1e-9) continue

                val tp1 = Tune.tp1(price, isBuy)
                val tp2 = Tune.tp2(price, isBuy)
                val tp3 = Tune.tp3(price, isBuy)
                val rr = abs(tp1 - price) / risk

                var sc = 0
                sc = sc + when {
                    htf == "up" && isBuy -> 15
                    htf == "down" && !isBuy -> 15
                    htf == "range" -> 5
                    else -> 0
                }
                val structOk = (isBuy && structure == "up") || (!isBuy && structure == "down")
                sc = sc + if (structOk) 20 else 6
                val bosOk = (isBuy && bos == "up") || (!isBuy && bos == "down")
                sc = sc + if (bosOk) 12 else 4
                sc = sc + if ((isBuy && hist > 0) || (!isBuy && hist < 0)) 15 else 4
                sc = sc + if (!adxv.isNaN() && adxv >= 22) 12 else 5
                val pdOk = (isBuy && pd == "discount") || (!isBuy && pd == "premium")
                sc = sc + if (pdOk) 10 else 2
                sc = sc + if (rr >= 1.5) 10 else if (rr >= 1.0) 6 else 1
                sc = sc + if (age < 20) 5 else 1
                if (sc > 100) sc = 100

                val bl = ArrayList<String>()
                if (sc < minScore) bl.add("الجودة " + sc + " أقل من " + minScore)
                if (age > 30) bl.add("بيانات متأخرة")

                out.add(Cand(tf, d, price, stop, tp1, tp2, tp3, rr, sc,
                    bl.isEmpty(), bl, structure, pd, bos,
                    Ext.eta(abs(tp1 - price), a, Ext.tfMinutes(tf)),
                    Ext.eta(abs(tp2 - price), a, Ext.tfMinutes(tf)),
                    Ext.eta(abs(tp3 - price), a, Ext.tfMinutes(tf))))
            }
        }
        out.sortByDescending { it.score }
        return out
    }
}

class ChartView(ctx: Activity) : View(ctx) {

    private var data: List<C> = ArrayList()
    private val up = Paint().apply { color = Th.UP; isAntiAlias = true }
    private val dn = Paint().apply { color = Th.DN; isAntiAlias = true }
    private val grid = Paint().apply { color = 0xFF1A222B.toInt(); strokeWidth = 1f }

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

    private lateinit var status: TextView
    private lateinit var priceT: TextView
    private lateinit var priceAgeT: TextView
    private lateinit var topT: TextView
    private lateinit var topSub: TextView
    private lateinit var listT: TextView
    private lateinit var tfT: TextView
    private lateinit var diagT: TextView
    private lateinit var btT: TextView
    private lateinit var ctxT: TextView
    private lateinit var newsT: TextView
    private lateinit var riskT: TextView
    private lateinit var balE: EditText
    private lateinit var pctE: EditText
    private lateinit var stopE: EditText
    private lateinit var chart: ChartView
    private lateinit var btn: Button
    private lateinit var bgBtn: Button
    private lateinit var testBtn: Button

    private val ui = Handler(Looper.getMainLooper())
    private val tick = Handler(Looper.getMainLooper())
    private var ticking = false
    private var refreshing = false
    private var lastPx: Double? = null
    private var lastPxAt = 0L

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        window.decorView.layoutDirection = View.LAYOUT_DIRECTION_RTL
        Notifier.setup(this)
        askNotifications()
        setContentView(build())
        refresh()
        ui.postDelayed(object : Runnable {
            override fun run() {
                refresh()
                ui.postDelayed(this, 20000)
            }
        }, 20000)
        tick.postDelayed(object : Runnable {
            override fun run() {
                fastTick()
                tick.postDelayed(this, 3000)
            }
        }, 3000)
    }

    private fun askNotifications() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
            }
        }
    }

    private fun sp(v: Float): Float = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_SP, v, resources.displayMetrics)

    private fun field(hint: String, value: String): EditText {
        val e = EditText(this)
        e.hint = hint
        e.setText(value)
        e.inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        e.setTextColor(Th.TX)
        e.textSize = 13f
        e.setBackgroundColor(0xFF0B1016.toInt())
        e.setPadding(Th.dp(this, 12), Th.dp(this, 9), Th.dp(this, 12), Th.dp(this, 9))
        val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT)
        lp.topMargin = Th.dp(this, 8)
        e.layoutParams = lp
        return e
    }

    private fun head(caption: String): LinearLayout {
        val body = LinearLayout(this)
        body.orientation = LinearLayout.VERTICAL
        body.background = Th.round(Th.CARD, Th.CARD_EDGE, 18)
        body.setPadding(Th.dp(this, 16), Th.dp(this, 14), Th.dp(this, 16), Th.dp(this, 14))

        val h = LinearLayout(this)
        h.orientation = LinearLayout.HORIZONTAL
        h.gravity = Gravity.CENTER_VERTICAL
        val bar = View(this)
        bar.setBackgroundColor(Th.ACC)
        h.addView(bar, LinearLayout.LayoutParams(Th.dp(this, 3), Th.dp(this, 14)))
        val cap = Th.text(this, "  " + caption, 11f, Th.MU)
        h.addView(cap)
        body.addView(h)
        return body
    }

    private fun build(): View {
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setBackgroundColor(Th.BG)
        root.setPadding(Th.dp(this, 14), Th.dp(this, 30), Th.dp(this, 14), Th.dp(this, 30))

        root.addView(Th.text(this, "Gold Intelligence", 20f, Th.TX, true))
        val sub = Th.text(this, "XAUUSD · حساب سنت · أهداف " + Tune.TP1_LABEL + " / " +
            Tune.TP2_LABEL + " / " + Tune.TP3_LABEL, 11.5f, Th.MU)
        sub.setPadding(0, Th.dp(this, 6), 0, 0)
        root.addView(sub)
        status = Th.text(this, "بيتم التحميل…", 10.5f, Th.MU)
        status.setPadding(0, Th.dp(this, 6), 0, 0)
        root.addView(status)

        val pc = head("السعر اللحظي")
        priceT = Th.text(this, "—", 33f, Th.TX, true)
        priceT.setPadding(0, Th.dp(this, 6), 0, 0)
        pc.addView(priceT)
        priceAgeT = Th.text(this, "تحديث السعر: —", 10.5f, Th.MU)
        priceAgeT.setPadding(0, Th.dp(this, 4), 0, 0)
        pc.addView(priceAgeT)
        chart = ChartView(this)
        val clp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Th.dp(this, 168))
        clp.topMargin = Th.dp(this, 10)
        pc.addView(chart, clp)
        root.addView(pc)

        val tc0 = head("أفضل توصية")
        topT = Th.text(this, "…", 21f, Th.ACC, true)
        topT.setPadding(0, Th.dp(this, 6), 0, 0)
        tc0.addView(topT)
        topSub = Th.text(this, "—", 12.5f, Th.TX)
        topSub.setPadding(0, Th.dp(this, 8), 0, 0)
        tc0.addView(topSub)
        root.addView(tc0)

        val nc = head("الأخبار المؤثرة - توقيت القاهرة")
        newsT = Th.text(this, "—", 11.5f, Th.TX)
        newsT.setPadding(0, Th.dp(this, 8), 0, 0)
        nc.addView(newsT)
        root.addView(nc)

        val cc = head("سياق السوق - الدولار والعائد")
        ctxT = Th.text(this, "—", 11.5f, Th.TX)
        ctxT.setPadding(0, Th.dp(this, 8), 0, 0)
        cc.addView(ctxT)
        root.addView(cc)

        val lc = head("التوصيات مرتبة")
        listT = Th.text(this, "—", 12f, Th.TX)
        listT.setPadding(0, Th.dp(this, 8), 0, 0)
        lc.addView(listT)
        root.addView(lc)

        val bc = head("السجل التاريخي للقاعدة - مش وعد")
        btT = Th.text(this, "—", 11.5f, Th.TX)
        btT.setPadding(0, Th.dp(this, 8), 0, 0)
        bc.addView(btT)
        root.addView(bc)

        val fc = head("المؤشرات والنماذج - قارنها بـ MT5")
        tfT = Th.text(this, "—", 11.5f, Th.TX)
        tfT.setPadding(0, Th.dp(this, 8), 0, 0)
        fc.addView(tfT)
        root.addView(fc)

        val dg = head("الموانع")
        diagT = Th.text(this, "—", 11f, Th.MU)
        diagT.setPadding(0, Th.dp(this, 8), 0, 0)
        dg.addView(diagT)
        root.addView(dg)

        val rc = head("حاسبة المخاطرة USC")
        balE = field("الرصيد مثال 50000", "")
        rc.addView(balE)
        pctE = field("نسبة المخاطرة %", "2")
        rc.addView(pctE)
        stopE = field("الوقف بالنقاط", "3")
        rc.addView(stopE)
        val calc = Th.action(this, "احسب اللوت", true)
        calc.setOnClickListener { calcRun() }
        rc.addView(calc)
        riskT = Th.text(this, "1 لوت سنت = 1 أونصة - بدون عمولة", 11f, Th.MU)
        riskT.setPadding(0, Th.dp(this, 8), 0, 0)
        rc.addView(riskT)
        root.addView(rc)

        testBtn = Th.action(this, "اختبار الاتصال")
        testBtn.setOnClickListener {
            testBtn.text = "بيختبر…"
            Thread {
                val r = Net.test()
                ui.post {
                    status.text = r
                    status.setTextColor(Th.ACC)
                    testBtn.text = "اختبار الاتصال"
                }
            }.start()
        }
        root.addView(testBtn)

        bgBtn = Th.action(this, "شغّل المراقبة في الخلفية")
        bgBtn.setOnClickListener {
            try {
                startService(Intent(this, ScanService::class.java))
                bgBtn.text = "المراقبة شغالة - هتوصلك توصية أول ما تظهر"
            } catch (e: Exception) {
                bgBtn.text = "مش قادر أشغل المراقبة"
            }
        }
        root.addView(bgBtn)

        btn = Th.action(this, "تحديث الآن", true)
        btn.setOnClickListener { refresh() }
        root.addView(btn)

        val foot = Th.text(this, "لا ينفّذ صفقات · الجودة مش نسبة نجاح · شموع GC=F", 10f, Th.MU)
        foot.setPadding(0, Th.dp(this, 14), 0, 0)
        root.addView(foot)

        val sv = ScrollView(this)
        sv.setBackgroundColor(Th.BG)
        sv.addView(root)
        return sv
    }

    private fun refresh() {
        btn.isEnabled = false
        btn.text = "بيحدّث…"
        refreshing = true
        Thread {
            try {
                val c5 = Net.candles("5m", "5d")
                val c15 = Net.candles("15m", "1mo")
                val c1h = Net.candles("1h", "2y")
                val sp0 = Net.spot()
                val spAt = System.currentTimeMillis()
                val tfs = listOf(Pair("5m", c5), Pair("15m", c15), Pair("1h", c1h))
                val all = ArrayList<Sig.Cand>()
                all.addAll(Sig.scan(tfs, sp0, Tune.MIN_SCORE))
                all.addAll(Ext.strategies(tfs, sp0, Tune.MIN_SCORE))
                all.sortByDescending { it.score }
                val diag = Ext.diag(c5, c15, c1h)
                val bt = Bt.run(c5)
                val bt15 = Bt.run(c15)
                val ctx = Ctx.read()
                val news = News.load()
                ui.post { show(all, c5, sp0, spAt, diag, bt, bt15, ctx, news) }
            } catch (e: Exception) {
                val m = e.message ?: "خطأ"
                ui.post {
                    refreshing = false
                    status.text = "فشل الجلب: " + m + " - اضغط اختبار الاتصال"
                    status.setTextColor(Th.ACC)
                    btn.isEnabled = true
                    btn.text = "تحديث الآن"
                }
            }
        }.start()
    }

    private fun fastTick() {
        if (refreshing || ticking) return
        ticking = true
        Thread {
            val s = try {
                Net.spot()
            } catch (e: Exception) {
                null
            }
            ui.post {
                ticking = false
                val prev = lastPx
                if (s != null) {
                    lastPx = s
                    lastPxAt = System.currentTimeMillis()
                    priceT.text = fmt(s)
                    if (prev != null && s > prev) priceT.setTextColor(Th.UP)
                    else if (prev != null && s < prev) priceT.setTextColor(Th.DN)
                    else priceT.setTextColor(Th.TX)
                    paintQuoteAge(false)
                } else {
                    val keep = lastPx
                    if (keep != null) priceT.text = fmt(keep)
                    priceT.setTextColor(Th.MU)
                    paintQuoteAge(true)
                }
            }
        }.start()
    }

    private fun paintQuoteAge(stale: Boolean) {
        priceAgeT.setTextColor(Th.MU)
        if (lastPxAt <= 0L) {
            priceAgeT.text = "تحديث السعر: —"
            return
        }
        val sec = (System.currentTimeMillis() - lastPxAt) / 1000
        val span = if (sec >= 120) (sec / 60).toString() + " دقيقة" else sec.toString() + " ثانية"
        priceAgeT.text = if (stale) "تحديث السعر: " + span + " · آخر سعر معروف" else "تحديث السعر: " + span
    }

    private fun show(list: List<Sig.Cand>, c5: List<C>, sp0: Double?, spAt: Long, diag: String,
                     bt: Bt.Stats, bt15: Bt.Stats, ctx: List<Ctx.Trend>, news: List<News.Event>) {
        val f = SimpleDateFormat("HH:mm:ss", Locale.US)
        val px = if (sp0 != null) sp0 else c5[c5.size - 1].c
        priceT.text = fmt(px)
        val nowMs = System.currentTimeMillis()
        val ageSec = (nowMs - c5[c5.size - 1].t) / 1000
        val fresh = ageSec < 90
        priceT.setTextColor(if (!fresh) Th.MU else if (c5[c5.size - 1].c >= c5[c5.size - 1].o) Th.UP else Th.DN)
        if (sp0 != null) {
            lastPx = sp0
            lastPxAt = spAt
            paintQuoteAge(false)
        } else {
            lastPx = null
            lastPxAt = 0L
            paintQuoteAge(true)
        }
        status.text = "آخر تحديث " + f.format(Date(nowMs)) + " · عمر آخر شمعة " + ageSec +
            " ثانية · " + c5.size + " شمعة 5m"
        status.setTextColor(Th.MU)

        ctxT.text = Ctx.text(ctx)
        btT.text = Bt.report(bt) + "\n\n===== 15m (شهر) =====\n" + Bt.report(bt15)
        newsT.text = News.text(news, nowMs)

        val blockedByNews = News.blackout(news, nowMs)
        var ok: Sig.Cand? = null
        if (blockedByNews == null) {
            for (cd in list) {
                if (cd.ok) {
                    ok = cd
                    break
                }
            }
        }

        if (blockedByNews != null) {
            topT.text = "لا تداول"
            topT.setTextColor(Th.ACC)
            topSub.text = "نافذة خبر قوي: " + blockedByNews.title + " - " + News.whenText(blockedByNews.at) +
                "\nالمنع تلقائي قبل/بعد الخبر بـ45 دقيقة"
        } else if (ok != null) {
            topT.text = (if (ok.dir == "buy") "شراء " else "بيع ") + ok.tf + " · " + ok.structure
            topT.setTextColor(if (ok.dir == "buy") Th.UP else Th.DN)
            topSub.text = "دخول " + fmt(ok.entry) + " · وقف " + fmt(ok.stop) + " (" +
                fmt(abs(ok.entry - ok.stop)) + " نقطة)\n" +
                "TP1 " + fmt(ok.tp1) + " (" + Tune.TP1_LABEL + ") في " + ok.eta1 + "\n" +
                "TP2 " + fmt(ok.tp2) + " (" + Tune.TP2_LABEL + ") في " + ok.eta2 + "\n" +
                "TP3 " + fmt(ok.tp3) + " (" + Tune.TP3_LABEL + ") في " + ok.eta3 + "\n" +
                "عائد/مخاطرة " + fmt(ok.rr) + " · الجودة " + ok.score + "/100"
            stopE.setText(fmt(abs(ok.entry - ok.stop)))
            calcRun()
        } else {
            topT.text = "لا تداول"
            topT.setTextColor(Th.ACC)
            topSub.text = if (list.isEmpty()) "مفيش مرشحين" else
                "أقوى مرشح " + list[0].score + "/100 ومرفوض: " + list[0].blockers.joinToString(" · ")
        }

        val sb = StringBuilder()
        var i = 0
        while (i < list.size && i < 10) {
            val cd = list[i]
            sb.append(i + 1).append(". ")
            sb.append(if (cd.dir == "buy") "شراء " else "بيع ").append(cd.tf)
            sb.append(" · ").append(cd.structure)
            sb.append(" · ").append(cd.score).append("/100")
            sb.append("\n   دخول ").append(fmt(cd.entry)).append(" · وقف ").append(fmt(cd.stop))
            sb.append("\n   TP1 ").append(fmt(cd.tp1)).append(" في ").append(cd.eta1)
            sb.append(" | TP2 ").append(fmt(cd.tp2)).append(" في ").append(cd.eta2)
            sb.append(" | TP3 ").append(fmt(cd.tp3)).append(" في ").append(cd.eta3)
            sb.append("\n   ")
            if (cd.ok && blockedByNews == null) sb.append("مقبولة")
            else if (blockedByNews != null) sb.append("موقوفة بسبب خبر قوي")
            else sb.append("مرفوضة: ").append(cd.blockers.joinToString(" · "))
            sb.append("\n")
            i = i + 1
        }
        listT.text = if (sb.isEmpty()) "—" else sb.toString()

        tfT.text = diag
        val blk = StringBuilder()
        if (ok == null) {
            var j = 0
            while (j < list.size && j < 4) {
                val c = list[j]
                blk.append(if (c.dir == "buy") "شراء " else "بيع ").append(c.tf).append(": ")
                blk.append(c.blockers.joinToString(" · ")).append("\n")
                j = j + 1
            }
        }
        diagT.text = if (blk.isEmpty()) "مفيش موانع على أقوى مرشح" else blk.toString()
        if (blockedByNews == null) Notifier.maybe(this, list)
        chart.setData(c5)
        btn.isEnabled = true
        btn.text = "تحديث الآن"
        refreshing = false
    }

    private fun calcRun() {
        val bal = balE.text.toString().toDoubleOrNull()
        val pct = pctE.text.toString().toDoubleOrNull()
        val stop = stopE.text.toString().toDoubleOrNull()
        if (bal == null || pct == null || stop == null) {
            riskT.text = "اكتب الرصيد والنسبة والوقف"
            riskT.setTextColor(Th.MU)
            return
        }
        val r = Risk.size(bal, pct, stop)
        if (r.ok) {
            riskT.setTextColor(Th.UP)
            riskT.text = "الرصيد " + fmt(r.equity) + "$ · المخاطرة " + fmt(r.risk) + "$\n" +
                "اللوت " + fmt(r.lots) + " · خسارة/لوت " + fmt(r.lossPerLot) + "$\n" +
                "الخسارة عند الوقف " + fmt(r.lots * r.lossPerLot) + "$"
        } else {
            riskT.setTextColor(Th.ACC)
            riskT.text = r.msg
        }
    }
}
