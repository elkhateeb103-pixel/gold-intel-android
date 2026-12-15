package ai.goldintel

import android.Manifest
import android.app.Activity
import android.content.res.ColorStateList
import com.google.android.material.bottomnavigation.BottomNavigationView
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.chip.Chip
import com.google.android.material.snackbar.Snackbar
import com.google.android.material.navigation.NavigationBarView
import android.content.ClipData
import android.content.Context
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.View.MeasureSpec
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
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
                // A series with no losses and no gains at all is flat, not overbought:
                // the ratio is undefined there, so it reads 50 instead of a false 100.
                out[i] = if (b == 0.0) {
                    if (a == 0.0) 50.0 else 100.0
                } else {
                    100.0 - 100.0 / (1.0 + a / b)
                }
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
                    val eta1: String = "", val eta2: String = "", val eta3: String = "",
                    val strategy: String = "",
                    val factorsFor: List<String> = emptyList(),
                    val factorsAgainst: List<String> = emptyList(),
                    val missing: List<String> = emptyList(),
                    val forSum: Int = 0, val againstSum: Int = 0,
                    val avail: Int = 0, val forCount: Int = 0, val againstCount: Int = 0,
                    val entryLo: Double = Double.NaN, val entryHi: Double = Double.NaN,
                    val tp1Lo: Double = Double.NaN, val tp1Hi: Double = Double.NaN,
                    val tp2Lo: Double = Double.NaN, val tp2Hi: Double = Double.NaN,
                    val tp3Lo: Double = Double.NaN, val tp3Hi: Double = Double.NaN)

    fun view(tf: String, cs: List<C>): V {
        val n = cs.size
        if (n < 2) return V(tf, "range", Double.NaN, Double.NaN, Double.NaN)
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
            // 15.2: a 4h or daily bar is not stale for being hours old, so the window
            // follows the timeframe instead of a flat 90 minutes.
            val maxAge = if (Ext.tfMinutes(tf) > 30) 3.0 * Ext.tfMinutes(tf) else 90.0
            if (age > maxAge) continue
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
            // 15.0: one structure read per timeframe, used by both directions.
            val zlv = Zn.levels(cs, price)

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

            val vsnap = Wt.snapshot(h, l, c, DoubleArray(n) { cs[it].v })
            val vw = Ext.vwap(cs)
            val e200 = Ind.last(Ind.ema(c, 200))
            val vpats = Ext.patterns(cs, a)
            var patFlag = 0
            if (vpats.any { it.contains("قاع مزدوج") || it.contains("رأس وكتفين") || it.contains("مثلث صاعد") }) patFlag = 1
            if (vpats.any { it.contains("قمة مزدوجة") || it.contains("مثلث هابط") }) patFlag = -1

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

                val ex = HashMap<String, Int>()
                ex["htf"] = if (htf == "up") 1 else if (htf == "down") -1 else Wt.NEUTRAL
                ex["patterns"] = if (patFlag > 0) 1 else if (patFlag < 0) -1 else Wt.NEUTRAL
                ex["vwap"] = if (vw.isNaN()) Wt.NA else if (price >= vw) 1 else -1
                ex["ema200"] = if (e200.isNaN()) Wt.NA else if (price >= e200) 1 else -1
                val wres = Wt.judge(d, vsnap, ex)
                val sc = wres.total

                val bl = ArrayList<String>()
                if (sc < minScore) bl.add("الجودة " + sc + " أقل من " + minScore)
                if (age > 30) bl.add("بيانات متأخرة")

                out.add(Cand(tf, d, price, stop, tp1, tp2, tp3, rr, sc,
                    bl.isEmpty(), bl, structure, pd, bos,
                    Ext.eta(abs(tp1 - price), a, Ext.tfMinutes(tf)),
                    Ext.eta(abs(tp2 - price), a, Ext.tfMinutes(tf)),
                    Ext.eta(abs(tp3 - price), a, Ext.tfMinutes(tf)),
                    "بنية السوق",
                    factorsFor = wres.forIt, factorsAgainst = wres.against,
                    missing = wres.missing, forSum = wres.forSum, againstSum = wres.againstSum,
                    avail = wres.avail, forCount = wres.forCount,
                    againstCount = wres.againstCount,
                    entryLo = Zn.band(price, a, zlv.above, zlv.below).lo,
                    entryHi = Zn.band(price, a, zlv.above, zlv.below).hi,
                    tp1Lo = Zn.target(tp1, a).lo, tp1Hi = Zn.target(tp1, a).hi,
                    tp2Lo = Zn.target(tp2, a).lo, tp2Hi = Zn.target(tp2, a).hi,
                    tp3Lo = Zn.target(tp3, a).lo, tp3Hi = Zn.target(tp3, a).hi))
            }
        }
        out.sortByDescending { it.score }
        return out
    }
}

class ChartView(ctx: Activity) : View(ctx) {

    private var data: List<C> = ArrayList()
    private var sEntry: Double? = null
    private var sStop: Double? = null
    private var sTp1: Double? = null
    private var sTp2: Double? = null
    private var sTp3: Double? = null
    private var sDir = ""
    private var sScore = -1
    private var ann: Anno.Marks? = null
    private var annFor: List<C>? = null

    /** 15.3: the timeframe on screen, the tool in hand, and the oscillator pane. */
    private var tf = "5m"
    private var tool = Tools.HLINE
    private var osc = "RSI"
    private var draws: MutableList<Draw> = ArrayList()
    private var preview: Draw? = null
    private var holding = false
    private var downX = 0f
    private var downY = 0f

    /** The price pane keeps this share of the height; volume and the oscillator take the rest. */
    private val priceFrac = 0.56f
    private val volFrac = 0.20f

    private val dens = resources.displayMetrics.density
    private val ui = Handler(Looper.getMainLooper())

    private val up = Paint().apply { color = Th.UP; isAntiAlias = true }
    private val dn = Paint().apply { color = Th.DN; isAntiAlias = true }
    private val grid = Paint().apply { color = 0xFF1A222B.toInt(); strokeWidth = 1f }
    private val dash = Paint().apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.4f * dens
        pathEffect = DashPathEffect(floatArrayOf(7f * dens, 6f * dens), 0f)
        isAntiAlias = true
    }
    private val tag = Paint().apply {
        isAntiAlias = true
        textSize = 9.5f * dens
        typeface = Typeface.MONOSPACE
    }
    private val small = Paint().apply {
        isAntiAlias = true
        textSize = 8.5f * dens
        typeface = Typeface.MONOSPACE
    }
    private val mark = Paint().apply {
        isAntiAlias = true
        style = Paint.Style.STROKE
        strokeWidth = 1.2f * dens
    }
    private val sr = Paint().apply {
        isAntiAlias = true
        style = Paint.Style.STROKE
        strokeWidth = 1.2f * dens
        pathEffect = DashPathEffect(floatArrayOf(9f * dens, 7f * dens), 0f)
    }
    private val solid = Paint().apply {
        isAntiAlias = true
        style = Paint.Style.STROKE
        strokeWidth = 1.3f * dens
    }
    private val bound = Paint().apply {
        isAntiAlias = true
        style = Paint.Style.STROKE
        strokeWidth = 1.1f * dens
        pathEffect = DashPathEffect(floatArrayOf(4f * dens, 4f * dens), 0f)
    }
    private val chip = Paint().apply { isAntiAlias = true }
    private val bandFill = Paint().apply {
        isAntiAlias = true
        style = Paint.Style.FILL
    }
    private val barFill = Paint().apply {
        isAntiAlias = true
        style = Paint.Style.FILL
    }
    private val ema20Paint = Paint().apply {
        isAntiAlias = true
        style = Paint.Style.STROKE
        strokeWidth = 1.1f * dens
        color = 0xFF4FA3FF.toInt()
    }
    private val ema50Paint = Paint().apply {
        isAntiAlias = true
        style = Paint.Style.STROKE
        strokeWidth = 1.1f * dens
        color = 0xFFB07CFF.toInt()
    }
    private val bbPaint = Paint().apply {
        isAntiAlias = true
        style = Paint.Style.STROKE
        strokeWidth = 1f * dens
        color = 0xFF5A6673.toInt()
    }
    private val oscPaint = Paint().apply {
        isAntiAlias = true
        style = Paint.Style.STROKE
        strokeWidth = 1.2f * dens
        color = Th.ACC
    }
    private val toolPaint = Paint().apply {
        isAntiAlias = true
        style = Paint.Style.STROKE
        strokeWidth = 1.4f * dens
    }

    private var sEntryLo = Double.NaN
    private var sEntryHi = Double.NaN
    private var sTp1Lo = Double.NaN
    private var sTp1Hi = Double.NaN
    private var sTp2Lo = Double.NaN
    private var sTp2Hi = Double.NaN
    private var sTp3Lo = Double.NaN
    private var sTp3Hi = Double.NaN

    init {
        draws = Tools.load(context, tf)
    }

    /** 11.0: every annotation layer on or off, and the choice is kept across restarts. */
    var showAnalysis: Boolean = readOn()
        set(v) {
            field = v
            ann = null
            annFor = null
            context.getSharedPreferences(Br.PREF, Context.MODE_PRIVATE).edit()
                .putBoolean(K_ANALYSIS, v).apply()
            invalidate()
        }

    private fun readOn(): Boolean {
        return context.getSharedPreferences(Br.PREF, Context.MODE_PRIVATE)
            .getBoolean(K_ANALYSIS, true)
    }

    fun setData(c: List<C>) {
        data = if (c.size > 120) c.subList(c.size - 120, c.size) else c
        ann = null
        annFor = null
        invalidate()
    }

    /** Entry / stop / targets of the current best candidate, with its direction and its score. */
    fun setSignal(entry: Double?, stop: Double?, tp1: Double?, tp2: Double?, tp3: Double?,
                  dir: String = "", score: Int = -1) {
        sEntry = entry
        sStop = stop
        sTp1 = tp1
        sTp2 = tp2
        sTp3 = tp3
        sDir = dir
        sScore = score
        invalidate()
    }

    /** 15.0: the zones of the same candidate, drawn as shaded bands over the candles. */
    fun setZones(entryLo: Double?, entryHi: Double?, tp1Lo: Double?, tp1Hi: Double?,
                 tp2Lo: Double?, tp2Hi: Double?, tp3Lo: Double?, tp3Hi: Double?) {
        sEntryLo = entryLo ?: Double.NaN
        sEntryHi = entryHi ?: Double.NaN
        sTp1Lo = tp1Lo ?: Double.NaN
        sTp1Hi = tp1Hi ?: Double.NaN
        sTp2Lo = tp2Lo ?: Double.NaN
        sTp2Hi = tp2Hi ?: Double.NaN
        sTp3Lo = tp3Lo ?: Double.NaN
        sTp3Hi = tp3Hi ?: Double.NaN
        invalidate()
    }

    /** 15.3: the timeframe whose drawings are shown, and which the new ones are saved under. */
    fun setTf(v: String) {
        if (v == tf) return
        tf = v
        draws = Tools.load(context, tf)
        preview = null
        invalidate()
    }

    fun setTool(kind: String) {
        tool = kind
    }

    fun setOsc(name: String) {
        osc = name
        invalidate()
    }

    fun toolOn(): String = tool

    fun oscOn(): String = osc

    fun clearDrawings() {
        Tools.clear(context, tf)
        draws = Tools.load(context, tf)
        preview = null
        invalidate()
    }

    private val holdRun = Runnable {
        if (data.size >= 2) {
            val p = pointOf(downX, downY)
            if (!p.second.isNaN()) {
                holding = true
                preview = Draw(tool, p.first, p.second, p.first, p.second)
                invalidate()
            }
        }
    }

    override fun onTouchEvent(e: android.view.MotionEvent): Boolean {
        when (e.actionMasked) {
            android.view.MotionEvent.ACTION_DOWN -> {
                downX = e.x
                downY = e.y
                holding = false
                preview = null
                ui.removeCallbacks(holdRun)
                ui.postDelayed(holdRun, 420)
                return true
            }
            android.view.MotionEvent.ACTION_MOVE -> {
                if (holding) {
                    val p = pointOf(e.x, e.y)
                    val st = preview
                    if (st != null && !p.second.isNaN()) {
                        preview = Draw(st.kind, st.x1, st.p1, p.first, p.second)
                        invalidate()
                    }
                } else if (Math.abs(e.x - downX) > 16f * dens ||
                    Math.abs(e.y - downY) > 16f * dens) {
                    ui.removeCallbacks(holdRun)
                }
                return true
            }
            android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL -> {
                ui.removeCallbacks(holdRun)
                val st = preview
                if (holding && st != null) {
                    val end = if (e.actionMasked == android.view.MotionEvent.ACTION_UP)
                        pointOf(e.x, e.y) else Pair(st.x2, st.p2)
                    val done = if (st.kind == Tools.HLINE) {
                        Draw(st.kind, st.x1, st.p1, st.x1, st.p1)
                    } else if (end.second.isNaN() || end.first == st.x1 && end.second == st.p1) {
                        null
                    } else {
                        Draw(st.kind, st.x1, st.p1, end.first, end.second)
                    }
                    if (done != null) {
                        Tools.add(context, tf, done)
                        draws = Tools.load(context, tf)
                    }
                }
                holding = false
                preview = null
                invalidate()
                return true
            }
        }
        return true
    }

    /** The candle index and the price under a finger, on the same mapping the drawing uses. */
    private fun pointOf(x: Float, y: Float): Pair<Int, Double> {
        val w = width.toFloat()
        val hgt = height.toFloat()
        if (w <= 0f || hgt <= 0f || data.size < 2) return Pair(0, Double.NaN)
        val priceH = hgt * priceFrac
        val b = box()
        val slot = w / data.size
        var idx = (x / slot).toInt()
        if (idx < 0) idx = 0
        if (idx > data.size - 1) idx = data.size - 1
        var yy = y
        if (yy < 0f) yy = 0f
        if (yy > priceH) yy = priceH
        return Pair(idx, priceFor(yy, b.lo, b.span, priceH))
    }

    private class Box(val lo: Double, val span: Double)

    private fun box(): Box {
        var hi = data[0].h
        var lo = data[0].l
        var k = 1
        while (k < data.size) {
            if (data[k].h > hi) hi = data[k].h
            if (data[k].l < lo) lo = data[k].l
            k = k + 1
        }
        val levels = listOf<Double?>(sEntry, sStop, sTp1, sTp2, sTp3)
        for (lv in levels) {
            if (lv != null && !lv.isNaN()) {
                if (lv > hi) hi = lv
                if (lv < lo) lo = lv
            }
        }
        val a = layers()
        if (a != null) {
            if (!a.resist.isNaN() && a.resist > hi) hi = a.resist
            if (!a.support.isNaN() && a.support < lo) lo = a.support
        }
        val pad = (hi - lo) * 0.08
        hi = hi + pad
        lo = lo - pad
        return Box(lo, if (hi - lo <= 0.0) 1.0 else hi - lo)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val hgt = height.toFloat()
        if (w <= 0f || hgt <= 0f) return
        val priceH = hgt * priceFrac
        val volH = hgt * volFrac
        val oscTop = priceH + volH
        val oscH = hgt - oscTop
        canvas.drawLine(0f, priceH, w, priceH, grid)
        canvas.drawLine(0f, oscTop, w, oscTop, grid)
        if (data.size < 2) {
            small.color = Th.MU
            canvas.drawText("بيانات غير كافية لهذا الفريم", 6f * dens, hgt / 2f, small)
            return
        }
        var g = 1
        while (g < 4) {
            canvas.drawLine(0f, priceH * g / 4f, w, priceH * g / 4f, grid)
            g = g + 1
        }
        val b = box()
        val lo = b.lo
        val span = b.span
        val slot = w / data.size
        val bw = slot * 0.62f
        val a = layers()

        overlay(canvas, w, priceH, lo, span, slot)

        var x = 0
        while (x < data.size) {
            val c = data[x]
            val cx = slot * x + slot / 2f
            val p = if (c.c >= c.o) up else dn
            canvas.drawLine(cx, yv(c.h, lo, span, priceH), cx, yv(c.l, lo, span, priceH), p)
            val top = yv(max(c.o, c.c), lo, span, priceH)
            val bot = yv(min(c.o, c.c), lo, span, priceH)
            canvas.drawRect(cx - bw / 2f, top, cx + bw / 2f, if (bot - top < 1f) top + 1f else bot, p)
            x = x + 1
        }
        if (a != null) {
            drawBounds(canvas, w, priceH, lo, span, slot, a)
            drawLevels(canvas, w, priceH, lo, span, a)
            drawTrend(canvas, w, priceH, lo, span, slot, a)
            drawSwings(canvas, w, priceH, lo, span, slot, a)
            drawBos(canvas, w, priceH, lo, span, slot, a)
        }
        // 15.3: the entry and every target are bands; the stop stays one decisive line.
        zone(canvas, w, priceH, lo, span, sEntryLo, sEntryHi, sEntry, Th.ACC, "دخول")
        level(canvas, w, priceH, lo, span, sStop, Th.DN, "SL")
        zone(canvas, w, priceH, lo, span, sTp1Lo, sTp1Hi, sTp1, Th.UP, "هدف 1")
        zone(canvas, w, priceH, lo, span, sTp2Lo, sTp2Hi, sTp2, Th.UP, "هدف 2")
        zone(canvas, w, priceH, lo, span, sTp3Lo, sTp3Hi, sTp3, Th.UP, "هدف 3")
        if (a != null) drawChip(canvas, w, priceH, lo, span)
        drawTools(canvas, w, priceH, lo, span, slot)
        volume(canvas, w, priceH, volH)
        oscillator(canvas, w, oscTop, oscH)
        small.color = Th.MU
        canvas.drawText(tf + " · " + Tools.label(tool), 4f * dens, 10f * dens, small)
    }

    /** The annotations for the candles on screen, rebuilt only when the candles change. */
    private fun layers(): Anno.Marks? {
        if (!showAnalysis) return null
        val cached = ann
        if (cached != null && annFor === data) return cached
        val built = Anno.build(data)
        ann = built
        annFor = data
        return built
    }

    // ------------------------- overlays -------------------------

    /** EMA20, EMA50 and Bollinger(20,2) on the price, on the chart's own mapping. */
    private fun overlay(canvas: Canvas, w: Float, priceH: Float, lo: Double, span: Double,
                        slot: Float) {
        val n = data.size
        if (n < 20) return
        val c = DoubleArray(n) { data[it].c }
        poly(canvas, Ind.ema(c, 20), n, slot, lo, span, priceH, ema20Paint)
        poly(canvas, Ind.ema(c, 50), n, slot, lo, span, priceH, ema50Paint)
        val mid = DoubleArray(n) { Double.NaN }
        val upper = DoubleArray(n) { Double.NaN }
        val lower = DoubleArray(n) { Double.NaN }
        var i = 19
        while (i < n) {
            var s = 0.0
            var j = i - 19
            while (j <= i) {
                s = s + c[j]
                j = j + 1
            }
            val m = s / 20.0
            var sq = 0.0
            j = i - 19
            while (j <= i) {
                sq = sq + (c[j] - m) * (c[j] - m)
                j = j + 1
            }
            val sd = Math.sqrt(sq / 20.0)
            mid[i] = m
            upper[i] = m + 2 * sd
            lower[i] = m - 2 * sd
            i = i + 1
        }
        poly(canvas, upper, n, slot, lo, span, priceH, bbPaint)
        poly(canvas, mid, n, slot, lo, span, priceH, bbPaint)
        poly(canvas, lower, n, slot, lo, span, priceH, bbPaint)
    }

    private fun poly(canvas: Canvas, s: DoubleArray, n: Int, slot: Float, lo: Double,
                     span: Double, priceH: Float, p: Paint) {
        var px0 = -1f
        var py0 = 0f
        var prev = -1
        var i = 0
        while (i < n && i < s.size) {
            val v = s[i]
            if (!v.isNaN() && !v.isInfinite()) {
                // A gap in the series breaks the line instead of drawing across it.
                if (prev < 0 || i != prev + 1) px0 = -1f
                val x = slot * i + slot / 2f
                val y = yFor(v, lo, span, priceH)
                if (px0 >= 0f) canvas.drawLine(px0, py0, x, y, p)
                px0 = x
                py0 = y
                prev = i
            }
            i = i + 1
        }
    }

    // ------------------------- volume and oscillator panes -------------------------

    private fun volume(canvas: Canvas, w: Float, top: Float, h: Float) {
        if (data.isEmpty() || h <= 0f) return
        var mx = 0.0
        for (k in data) if (k.v > mx) mx = k.v
        small.color = Th.MU
        canvas.drawText("الفوليوم", 4f * dens, top + 10f * dens, small)
        if (mx <= 0.0) {
            canvas.drawText("الفوليوم غير متاح لهذا الفريم", 4f * dens, top + h / 2f, small)
            return
        }
        canvas.drawText(fmtVol(mx), 4f * dens, top + 20f * dens, small)
        val slot = w / data.size
        val bw = slot * 0.62f
        var i = 0
        while (i < data.size) {
            val k = data[i]
            val cx = slot * i + slot / 2f
            val bh = (k.v / mx * (h - 22f * dens)).toFloat()
            barFill.color = if (k.c >= k.o) Th.UP else Th.DN
            barFill.alpha = 130
            canvas.drawRect(cx - bw / 2f, top + h - bh, cx + bw / 2f, top + h - 1f * dens, barFill)
            i = i + 1
        }
        barFill.alpha = 255
    }

    private fun fmtVol(v: Double): String {
        if (v >= 1000000.0) return String.format(java.util.Locale.US, "%.1fM", v / 1000000.0)
        if (v >= 1000.0) return String.format(java.util.Locale.US, "%.0fK", v / 1000.0)
        return String.format(java.util.Locale.US, "%.0f", v)
    }

    private fun oscillator(canvas: Canvas, w: Float, top: Float, h: Float) {
        if (h <= 6f || data.size < 20) return
        val n = data.size
        val c = DoubleArray(n) { data[it].c }
        val hh = DoubleArray(n) { data[it].h }
        val ll = DoubleArray(n) { data[it].l }
        val slot = w / n
        small.color = Th.MU
        val name = if (osc == "MACD") "MACD 12,26,9" else if (osc == "Stoch") "Stoch 14" else "RSI 14"
        canvas.drawText(name, 4f * dens, top + 9f * dens, small)
        if (osc == "MACD") {
            val hist = macdHist(c)
            var mx = 1e-9
            var i = 0
            while (i < hist.size) {
                val av = Math.abs(hist[i])
                if (!av.isNaN() && av > mx) mx = av
                i = i + 1
            }
            val zero = top + h / 2f
            canvas.drawLine(0f, zero, w, zero, grid)
            drawSeries(canvas, hist, n, slot, top, h) { v ->
                top + h / 2f - (v / mx * (h / 2f - 3f * dens)).toFloat()
            }
            return
        }
        if (osc == "Stoch") {
            guide(canvas, w, top, h, 80.0)
            guide(canvas, w, top, h, 20.0)
            drawSeries(canvas, stochSeries(c, hh, ll, 14), n, slot, top, h) { v ->
                top + (h - h * (v / 100.0)).toFloat()
            }
            return
        }
        guide(canvas, w, top, h, 70.0)
        guide(canvas, w, top, h, 30.0)
        drawSeries(canvas, Ind.rsi(c, 14), n, slot, top, h) { v ->
            top + (h - h * (v / 100.0)).toFloat()
        }
    }

    private fun guide(canvas: Canvas, w: Float, top: Float, h: Float, level: Double) {
        val y = top + (h - h * (level / 100.0)).toFloat()
        canvas.drawLine(0f, y, w, y, grid)
        small.color = Th.MU
        canvas.drawText(level.toInt().toString(), w - 20f * dens, y - 2f * dens, small)
    }

    private fun drawSeries(canvas: Canvas, s: DoubleArray, n: Int, slot: Float, top: Float,
                           h: Float, at: (Double) -> Float) {
        var px0 = -1f
        var py0 = 0f
        var i = 0
        while (i < n && i < s.size) {
            val v = s[i]
            if (!v.isNaN() && !v.isInfinite()) {
                val x = slot * i + slot / 2f
                val y = at(v)
                if (px0 >= 0f) canvas.drawLine(px0, py0, x, y, oscPaint)
                px0 = x
                py0 = y
            } else {
                px0 = -1f
            }
            i = i + 1
        }
    }

    private fun stochSeries(c: DoubleArray, h: DoubleArray, l: DoubleArray, p: Int): DoubleArray {
        val out = DoubleArray(c.size) { Double.NaN }
        if (c.size < p) return out
        var i = p - 1
        while (i < c.size) {
            var hh = h[i]
            var ll = l[i]
            var j = i - p + 1
            while (j <= i) {
                if (h[j] > hh) hh = h[j]
                if (l[j] < ll) ll = l[j]
                j = j + 1
            }
            val rng = hh - ll
            out[i] = if (rng == 0.0) 50.0 else (c[i] - ll) / rng * 100.0
            i = i + 1
        }
        return out
    }

    private fun macdHist(c: DoubleArray): DoubleArray {
        val out = DoubleArray(c.size) { Double.NaN }
        if (c.size < 40) return out
        val f = Ind.ema(c, 12)
        val s = Ind.ema(c, 26)
        val d = DoubleArray(c.size) { Double.NaN }
        var start = -1
        var i = 0
        while (i < c.size) {
            if (!f[i].isNaN() && !s[i].isNaN()) {
                d[i] = f[i] - s[i]
                if (start < 0) start = i
            }
            i = i + 1
        }
        if (start < 0 || c.size - start < 12) return out
        var sig = d[start]
        val k = 2.0 / 10.0
        i = start
        while (i < c.size) {
            sig = d[i] * k + sig * (1 - k)
            out[i] = d[i] - sig
            i = i + 1
        }
        return out
    }

    // ------------------------- drawings -------------------------

    private fun drawTools(canvas: Canvas, w: Float, priceH: Float, lo: Double, span: Double,
                          slot: Float) {
        for (d in draws) paintDraw(canvas, w, priceH, lo, span, slot, d)
        val pv = preview
        if (pv != null) paintDraw(canvas, w, priceH, lo, span, slot, pv)
    }

    private fun paintDraw(canvas: Canvas, w: Float, priceH: Float, lo: Double, span: Double,
                          slot: Float, d: Draw) {
        if (d.p1.isNaN()) return
        val x1 = slot * d.x1 + slot / 2f
        val x2 = slot * d.x2 + slot / 2f
        val y1 = yv(d.p1, lo, span, priceH)
        val p2 = if (d.p2.isNaN()) d.p1 else d.p2
        val y2 = yv(p2, lo, span, priceH)
        toolPaint.color = Th.ACC
        when (d.kind) {
            Tools.HLINE -> {
                canvas.drawLine(0f, y1, w, y1, toolPaint)
                tag.color = Th.ACC
                canvas.drawText(fmt(d.p1), 4f * dens, ty(y1 - 3f * dens, priceH), tag)
            }
            Tools.TREND -> {
                canvas.drawLine(x1, y1, x2, y2, toolPaint)
                tag.color = Th.ACC
                canvas.drawText(fmt(p2), x2 + 3f * dens, ty(y2 - 3f * dens, priceH), tag)
            }
            Tools.RECT -> {
                val left = min(x1, x2)
                val right = max(x1, x2)
                val top = min(y1, y2)
                val bottom = max(y1, y2)
                bandFill.color = (Th.ACC and 0x00FFFFFF) or 0x22000000
                canvas.drawRect(left, top, right, bottom, bandFill)
                toolPaint.style = Paint.Style.STROKE
                canvas.drawRect(left, top, right, bottom, toolPaint)
                tag.color = Th.ACC
                canvas.drawText(fmt(d.p1) + " – " + fmt(p2), left + 2f * dens,
                    ty(top - 3f * dens, priceH), tag)
            }
            else -> {
                // Fibonacci between the two prices, drawn across the span of the drag.
                val hi = max(d.p1, p2)
                val loP = min(d.p1, p2)
                val r = hi - loP
                val levels = doubleArrayOf(0.0, 0.236, 0.382, 0.5, 0.618, 0.786, 1.0)
                var i = 0
                while (i < levels.size) {
                    val price = hi - levels[i] * r
                    val y = yv(price, lo, span, priceH)
                    canvas.drawLine(min(x1, x2), y, max(x1, x2), y, toolPaint)
                    tag.color = Th.ACC
                    val pct = Math.round(levels[i] * 100).toInt()
                    canvas.drawText(pct.toString() + "% " + fmt(price), min(x1, x2) + 2f * dens,
                        ty(y - 2f * dens, priceH), tag)
                    i = i + 1
                }
            }
        }
    }

    // ------------------------- the analysed layers (11.0) -------------------------

    private fun drawLevels(canvas: Canvas, w: Float, hgt: Float, lo: Double, span: Double,
                           a: Anno.Marks) {
        if (!a.resist.isNaN()) srRow(canvas, w, hgt, yv(a.resist, lo, span, hgt), Th.DN,
            "مقاومة " + fmt(a.resist))
        if (!a.support.isNaN()) srRow(canvas, w, hgt, yv(a.support, lo, span, hgt), Th.UP,
            "دعم " + fmt(a.support))
    }

    private fun srRow(canvas: Canvas, w: Float, hgt: Float, y: Float, color: Int, label: String) {
        if (y < 0f || y > hgt) return
        sr.color = color
        canvas.drawLine(0f, y, w, y, sr)
        small.color = color
        val tw = small.measureText(label)
        var tx = w - tw - 3f * dens
        if (tx < 2f * dens) tx = 2f * dens
        canvas.drawText(label, tx, ty(y - 3f * dens, hgt), small)
    }

    private fun drawTrend(canvas: Canvas, w: Float, hgt: Float, lo: Double, span: Double,
                          slot: Float, a: Anno.Marks) {
        solid.color = Th.ACC
        seg(canvas, hgt, lo, span, slot, a.trendHighs, solid)
        seg(canvas, hgt, lo, span, slot, a.trendLows, solid)
    }

    private fun drawBounds(canvas: Canvas, w: Float, hgt: Float, lo: Double, span: Double,
                           slot: Float, a: Anno.Marks) {
        bound.color = Th.MU
        var drawn = 0
        for (sh in a.shapes) {
            if (drawn >= 6) break
            var near = false
            for (s in sh.segs) {
                val y1 = yv(s.p1, lo, span, hgt)
                val y2 = yv(s.p2, lo, span, hgt)
                if ((y1 > -40f && y1 < hgt + 40f) || (y2 > -40f && y2 < hgt + 40f)) near = true
                seg(canvas, hgt, lo, span, slot, s, bound)
            }
            if (!near) continue
            small.color = Th.TX
            val tw = small.measureText(sh.name)
            var tx = px(sh.labelX, slot)
            if (tx + tw > w - 3f * dens) tx = w - tw - 3f * dens
            if (tx < 2f * dens) tx = 2f * dens
            canvas.drawText(sh.name, tx, ty(yv(sh.labelPrice, lo, span, hgt) + 10f * dens, hgt), small)
            drawn = drawn + 1
        }
    }

    private fun drawSwings(canvas: Canvas, w: Float, hgt: Float, lo: Double, span: Double,
                           slot: Float, a: Anno.Marks) {
        for (s in a.highs) {
            val x = px(s.i, slot)
            val y = yv(s.price, lo, span, hgt)
            if (y < -20f || y > hgt + 20f) continue
            mark.color = Th.DN
            tri(canvas, x, y - 2f * dens, true)
            label(canvas, w, hgt, fmt(s.price), x, y - 6f * dens, Th.DN)
        }
        for (s in a.lows) {
            val x = px(s.i, slot)
            val y = yv(s.price, lo, span, hgt)
            if (y < -20f || y > hgt + 20f) continue
            mark.color = Th.UP
            tri(canvas, x, y + 2f * dens, false)
            label(canvas, w, hgt, fmt(s.price), x, y + 6f * dens + small.textSize, Th.UP)
        }
    }

    private fun drawBos(canvas: Canvas, w: Float, hgt: Float, lo: Double, span: Double,
                        slot: Float, a: Anno.Marks) {
        val b = a.bos ?: return
        val y = yv(b.price, lo, span, hgt)
        if (y < -20f || y > hgt + 20f) return
        solid.color = Th.ACC
        canvas.drawLine(px(max(0, b.i - 3), slot), y, px(b.i, slot), y, solid)
        label(canvas, w, hgt, "BOS " + fmt(b.price), px(b.i, slot), y - 4f * dens, Th.ACC)
    }

    /** The chosen direction and score, written in a filled chip on the entry line. */
    private fun drawChip(canvas: Canvas, w: Float, hgt: Float, lo: Double, span: Double) {
        val e = sEntry ?: return
        if (e.isNaN()) return
        val y = yv(e, lo, span, hgt)
        if (y < 0f || y > hgt) return
        val who = if (sDir == "buy") "شراء" else if (sDir == "sell") "بيع" else "دخول"
        val t = if (sScore >= 0) who + " " + sScore else who
        chip.textSize = 9f * dens
        chip.typeface = Typeface.MONOSPACE
        val tw = chip.measureText(t)
        val padX = 5f * dens
        val bh = 13f * dens
        val right = w - 3f * dens
        val left = right - tw - padX * 2f
        var top = y + 3f * dens
        if (top + bh > hgt - 1f * dens) top = y - bh - 3f * dens
        if (top < 1f * dens) top = 1f * dens
        chip.color = if (sDir == "sell") Th.DN else Th.UP
        canvas.drawRoundRect(left, top, right, top + bh, 3f * dens, 3f * dens, chip)
        chip.color = 0xFF0B1016.toInt()
        canvas.drawText(t, left + padX, top + bh - 4f * dens, chip)
    }

    private fun tri(canvas: Canvas, x: Float, apex: Float, high: Boolean) {
        val r = 3.2f * dens
        val d = 5f * dens
        if (high) {
            canvas.drawLine(x, apex, x - r, apex - d, mark)
            canvas.drawLine(x, apex, x + r, apex - d, mark)
            canvas.drawLine(x - r, apex - d, x + r, apex - d, mark)
        } else {
            canvas.drawLine(x, apex, x - r, apex + d, mark)
            canvas.drawLine(x, apex, x + r, apex + d, mark)
            canvas.drawLine(x - r, apex + d, x + r, apex + d, mark)
        }
    }

    private fun label(canvas: Canvas, w: Float, hgt: Float, t: String, x: Float, y: Float,
                      color: Int) {
        small.color = color
        val tw = small.measureText(t)
        var tx = x - tw / 2f
        if (tx < 2f * dens) tx = 2f * dens
        if (tx + tw > w - 3f * dens) tx = w - tw - 3f * dens
        canvas.drawText(t, tx, ty(y, hgt), small)
    }

    private fun seg(canvas: Canvas, hgt: Float, lo: Double, span: Double, slot: Float,
                    s: Anno.Seg?, p: Paint) {
        if (s == null) return
        canvas.drawLine(px(s.x1, slot), yv(s.p1, lo, span, hgt),
            px(s.x2, slot), yv(s.p2, lo, span, hgt), p)
    }

    private fun px(i: Int, slot: Float): Float = slot * i + slot / 2f

    /** Keeps a label inside the box and off the very top and bottom edges. */
    private fun ty(y: Float, hgt: Float): Float {
        val topEdge = small.textSize + 1f * dens
        val botEdge = hgt - 2f * dens
        if (y < topEdge) return topEdge
        if (y > botEdge) return botEdge
        return y
    }

    /**
     * 15.0: one zone as a shaded band on the same price-to-y mapping as everything else,
     * with a hairline at the midpoint number. A candidate stored before the zones has no
     * band and falls back to the single dashed line it always had.
     */
    private fun zone(canvas: Canvas, w: Float, hgt: Float, lo: Double, span: Double,
                     zLo: Double, zHi: Double, mid: Double?, color: Int, name: String) {
        if (mid == null || mid.isNaN()) return
        if (zLo.isNaN() || zHi.isNaN() || !(zHi > zLo)) {
            level(canvas, w, hgt, lo, span, mid, color, name)
            return
        }
        val yTop = yv(zHi, lo, span, hgt)
        val yBot = yv(zLo, lo, span, hgt)
        bandFill.color = (color and 0x00FFFFFF) or 0x33000000
        canvas.drawRect(0f, yTop, w, yBot, bandFill)
        val ym = yv(mid, lo, span, hgt)
        dash.color = color
        canvas.drawLine(0f, ym, w, ym, dash)
        tag.color = color
        canvas.drawText(name + " " + fmt(zLo) + " – " + fmt(zHi), 4f * dens,
            ty(ym - 3f * dens, hgt), tag)
    }

    private fun level(canvas: Canvas, w: Float, hgt: Float, lo: Double, span: Double,
                      v: Double?, color: Int, name: String) {
        if (v == null || v.isNaN()) return
        val y = yv(v, lo, span, hgt)
        if (y < 0f || y > hgt) return
        dash.color = color
        canvas.drawLine(0f, y, w, y, dash)
        tag.color = color
        canvas.drawText(name + " " + fmt(v), 4f * dens, y - 3f * dens, tag)
    }

    private fun yv(price: Double, lo: Double, span: Double, hgt: Float): Float =
        yFor(price, lo, span, hgt)

    companion object {
        const val K_ANALYSIS = "chart_analysis_on"

        /** The one price-to-y mapping: the drawing and the self-test both use it. */
        fun yFor(price: Double, lo: Double, span: Double, hgt: Float): Float =
            (hgt * (1.0 - (price - lo) / span)).toFloat()

        /** The same mapping read backwards: the price a y on the chart stands for. */
        fun priceFor(y: Float, lo: Double, span: Double, hgt: Float): Double =
            lo + (1.0 - y.toDouble() / hgt.toDouble()) * span
    }
}

/** Chips that flow onto as many lines as they need; nothing is cut. */
class FlowRow(ctx: Activity) : ViewGroup(ctx) {

    private val gap = Th.dp(ctx, 6)

    override fun generateDefaultLayoutParams(): ViewGroup.LayoutParams =
        ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        val wSize = MeasureSpec.getSize(widthSpec)
        val avail = max(0, wSize - paddingLeft - paddingRight)
        var x = 0
        var rowH = 0
        var total = paddingTop + paddingBottom
        var i = 0
        while (i < childCount) {
            val ch = getChildAt(i)
            if (ch.visibility != View.GONE) {
                measureChild(ch, MeasureSpec.makeMeasureSpec(avail, MeasureSpec.AT_MOST),
                    MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
                val cw = ch.measuredWidth
                val chh = ch.measuredHeight
                if (x > 0 && x + gap + cw > avail) {
                    total = total + rowH + gap
                    x = 0
                    rowH = 0
                }
                if (x > 0) x = x + gap
                x = x + cw
                if (chh > rowH) rowH = chh
            }
            i = i + 1
        }
        total = total + rowH
        var outH = total
        val mode = MeasureSpec.getMode(heightSpec)
        if (mode == MeasureSpec.EXACTLY) outH = MeasureSpec.getSize(heightSpec)
        if (mode == MeasureSpec.AT_MOST) outH = min(total, MeasureSpec.getSize(heightSpec))
        setMeasuredDimension(wSize, outH)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val avail = r - l - paddingLeft - paddingRight
        val rtl = layoutDirection == View.LAYOUT_DIRECTION_RTL
        val rows = ArrayList<ArrayList<View>>()
        var cur = ArrayList<View>()
        var used = 0
        var i = 0
        while (i < childCount) {
            val ch = getChildAt(i)
            if (ch.visibility != View.GONE) {
                val cw = ch.measuredWidth
                if (cur.isNotEmpty() && used + gap + cw > avail) {
                    rows.add(cur)
                    cur = ArrayList()
                    used = 0
                }
                if (cur.isNotEmpty()) used = used + gap
                used = used + cw
                cur.add(ch)
            }
            i = i + 1
        }
        if (cur.isNotEmpty()) rows.add(cur)
        var y = paddingTop
        for (row in rows) {
            var rowH = 0
            for (ch in row) if (ch.measuredHeight > rowH) rowH = ch.measuredHeight
            var x = if (rtl) paddingLeft + avail else paddingLeft
            for (ch in row) {
                val cw = ch.measuredWidth
                if (rtl) {
                    x = x - cw
                    ch.layout(x, y, x + cw, y + ch.measuredHeight)
                    x = x - gap
                } else {
                    ch.layout(x, y, x + cw, y + ch.measuredHeight)
                    x = x + cw + gap
                }
            }
            y = y + rowH + gap
        }
    }
}

class MainActivity : AppCompatActivity() {

    private lateinit var status: TextView
    private lateinit var priceT: TextView
    private lateinit var priceAgeT: TextView
    private lateinit var srcT: TextView
    private lateinit var spreadT: TextView
    private lateinit var staleT: TextView
    private lateinit var topCard: MCard
    private lateinit var topT: TextView
    private lateinit var topSub: TextView
    private lateinit var autoCard: MCard
    private lateinit var listT: TextView
    private lateinit var tfT: TextView
    private lateinit var diagBox: FlowRow
    private lateinit var btT: TextView
    private lateinit var histT: TextView
    private lateinit var calT: TextView
    private lateinit var ctxT: TextView
    private lateinit var newsT: TextView
    private lateinit var riskT: TextView
    private lateinit var acctT: TextView
    private lateinit var bridgeT: TextView
    private lateinit var bridgeE: EditText
    private lateinit var balE: EditText
    private lateinit var pctE: EditText
    private lateinit var stopE: EditText
    private lateinit var chart: ChartView
    private lateinit var chartToggle: Button
    private lateinit var btn: Button
    private lateinit var bgBtn: Button
    private lateinit var testBtn: Button
    private lateinit var content: LinearLayout
    private lateinit var scroll: ScrollView
    private lateinit var swipe: SwipeRefreshLayout
    private lateinit var trackT: TextView
    private lateinit var rejT: TextView
    private lateinit var techT: TextView
    private lateinit var perfT: TextView
    private lateinit var fileT: TextView
    private lateinit var storeT: TextView
    private lateinit var selfT: TextView
    private lateinit var sigHead: TextView
    private lateinit var sigBox: LinearLayout

    private lateinit var barPrice: TextView
    private lateinit var srcDot: View
    private lateinit var topKv: LinearLayout

    private var report = ""
    private var histLoading = false
    private var lastCsv = ""
    private var bridgeAcc: Bacc? = null
    private var lastCands: List<Sig.Cand>? = null
    private var snapFeed: Feed? = null
    private var snapNews: List<News.Event> = emptyList()
    private var snapAt = 0L
    private var srcBridge = false
    private var srcStale = false
    private var dotCol = Int.MIN_VALUE

    private val tabs = ArrayList<TextView>()
    private val groups = ArrayList<ArrayList<View>>()
    private var navBar: BottomNavigationView? = null
    private var active = -1
    private var flashSeq = 0
    private val flashUp = 0x5516C784
    private val flashDown = 0x55EA3943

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

    /** A free-text field: the bridge address is host:port or a full http address, not a number. */
    private fun fieldText(hint: String, value: String): EditText {
        val e = EditText(this)
        e.hint = hint
        e.setText(value)
        e.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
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

    /** One card, one look: surface, padding, gap and header all come from the design system. */
    private fun head(caption: String): MCard {
        val body = Th.card(this)
        body.addView(Th.sectionHeader(this, caption))
        return body
    }

    private fun chip(text: String, color: Int): TextView = Th.pill(this, text, color, false)

    /** A real Material Chip for the two rows the user taps: pill shape, ripple, checked paint. */
    private fun chipView(label: String): Chip {
        val c = Chip(this)
        c.text = label
        c.isCheckable = false
        c.isClickable = true
        c.chipStrokeWidth = 0f
        c.setTextSize(TypedValue.COMPLEX_UNIT_SP, Th.Ts.LABEL)
        c.setTextColor(Th.TX)
        return c
    }

    private fun paintChip(t: TextView, on: Boolean) {
        if (t is Chip) {
            t.chipBackgroundColor = ColorStateList.valueOf(if (on) Th.ACC else 0xFF1A2129.toInt())
        } else {
            t.background = Th.round(if (on) Th.ACC else 0xFF1A2129.toInt(), Th.CARD_EDGE, 12, this)
        }
        t.setTextColor(if (on) 0xFF12161B.toInt() else Th.TX)
    }

    private fun tab(label: String): TextView {
        val t = Th.navTab(this, label, false)
        val lp = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        lp.leftMargin = Th.dp(this, Th.Sp.XS)
        lp.rightMargin = Th.dp(this, Th.Sp.XS)
        t.layoutParams = lp
        t.isClickable = true
        t.setOnClickListener { select(tabs.indexOf(t)) }
        return t
    }

    private fun addGroup(vararg v: View) {
        val g = ArrayList<View>()
        for (x in v) g.add(x)
        groups.add(g)
    }

    /** Switching a tab: the new page cross-fades in, its cards rise one after the other. */
    private fun select(i: Int) {
        if (i < 0 || i >= groups.size || i == active) return
        active = i
        content.removeAllViews()
        for (v in groups[i]) content.addView(v)
        val bar = navBar
        if (bar != null && bar.selectedItemId != i + 1) bar.selectedItemId = i + 1
        Th.fadeIn(content, 150L)
        Th.revealAll(content, 8, 170L, 12L)
        scroll.scrollTo(0, 0)
    }

    private fun flash(fill: Int) {
        flashSeq = flashSeq + 1
        val mine = flashSeq
        priceT.background = Th.round(fill, 0, 10, this)
        ui.postDelayed({
            if (mine == flashSeq) priceT.background = null
        }, 250)
    }

    private fun build(): View {
        val outer = LinearLayout(this)
        outer.orientation = LinearLayout.VERTICAL
        outer.background = Th.pageBg(this)
        outer.setPadding(Th.dp(this, Th.Sp.L), Th.dp(this, Th.Sp.XL), Th.dp(this, Th.Sp.L), 0)

        // The thin app bar: the app name, the live price, and one dot for where that price came from.
        val toolbar = com.google.android.material.appbar.MaterialToolbar(this)
        toolbar.setBackgroundColor(0)
        val appBar = LinearLayout(this)
        appBar.orientation = LinearLayout.HORIZONTAL
        appBar.gravity = Gravity.CENTER_VERTICAL
        srcDot = View(this)
        val dotLp = LinearLayout.LayoutParams(Th.dp(this, 9), Th.dp(this, 9))
        dotLp.leftMargin = Th.dp(this, 1)
        dotLp.rightMargin = Th.dp(this, 1)
        srcDot.background = Th.dot(this, Th.MUTED)
        appBar.addView(srcDot, dotLp)
        val nameT = Th.label(this, "Gold Intelligence", Th.Ts.APPBAR, Th.TEXT_PRIMARY, true)
        nameT.setPadding(Th.dp(this, Th.Sp.S), 0, 0, 0)
        appBar.addView(nameT)
        appBar.addView(View(this), LinearLayout.LayoutParams(0, Th.dp(this, 1), 1f))
        barPrice = Th.number(this, "—", Th.Ts.NUM_M, Th.TEXT_PRIMARY, true)
        appBar.addView(barPrice)
        toolbar.addView(appBar)
        outer.addView(toolbar)

        // The three targets are pinned left-to-right, so RTL does not reverse them on screen.
        val targets = "\u202A" + Tune.TP1_LABEL + " · " + Tune.TP2_LABEL + " · " +
            Tune.TP3_LABEL + "\u202C"
        val sub = Th.caption(this, "XAUUSD · حساب سنت · أهداف " + targets,
            Th.Ts.LABEL, Th.TEXT_SECONDARY)
        sub.setPadding(0, Th.dp(this, Th.Sp.XS), 0, 0)
        outer.addView(sub)
        status = Th.caption(this, "بيتم التحميل…", Th.Ts.CAPTION, Th.TEXT_SECONDARY)
        status.setPadding(0, Th.dp(this, Th.Sp.XS), 0, 0)
        outer.addView(status)

        scroll = ScrollView(this)
        scroll.setBackgroundColor(0)
        scroll.layoutDirection = View.LAYOUT_DIRECTION_RTL
        content = LinearLayout(this)
        content.orientation = LinearLayout.VERTICAL
        content.setPadding(0, 0, 0, Th.dp(this, 12))
        scroll.addView(content)
        val svlp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        svlp.topMargin = Th.dp(this, 8)
        swipe = SwipeRefreshLayout(this)
        swipe.setOnRefreshListener { refresh() }
        swipe.setColorSchemeColors(Th.ACCENT, Th.UP, Th.DN)
        swipe.setProgressBackgroundColorSchemeColor(Th.SURFACE_ELEV)
        swipe.addView(scroll)
        outer.addView(swipe, svlp)

        val pc = head("السعر اللحظي")
        priceT = Th.number(this, "—", Th.Ts.NUM_XL, Th.TEXT_PRIMARY, true)
        priceT.setPadding(0, Th.dp(this, Th.Sp.S), 0, 0)
        pc.addView(priceT)
        priceAgeT = Th.text(this, "تحديث السعر: —", 10.5f, Th.MU)
        priceAgeT.setPadding(0, Th.dp(this, 4), 0, 0)
        pc.addView(priceAgeT)
        srcT = Th.text(this, "المصدر: بيانات عامة", 10.5f, Th.MU)
        srcT.setPadding(0, Th.dp(this, 4), 0, 0)
        pc.addView(srcT)
        spreadT = Th.text(this, "فحص السبريد غير متاح: مفيش جسر MT5", 10.5f, Th.MU)
        spreadT.setPadding(0, Th.dp(this, 2), 0, 0)
        pc.addView(spreadT)
        staleT = Th.text(this, "", 10.5f, Th.MU)
        staleT.setPadding(0, Th.dp(this, 4), 0, 0)
        pc.addView(staleT)
        val chartCard = head("الشارت")
        chart = ChartView(this)
        val clp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Th.dp(this, 240))
        clp.topMargin = Th.dp(this, 10)
        chartCard.addView(chart, clp)
        chartToggle = Th.action(this, "إظهار التحليل على الشارت")
        chartToggle.setOnClickListener {
            chart.showAnalysis = !chart.showAnalysis
            paintChartToggle()
        }
        chartCard.addView(chartToggle)
        paintChartToggle()

        // 15.3: the drawing tools and the oscillator choice, one chip each.
        val toolRow = FlowRow(this)
        val toolKeys = arrayListOf(Tools.HLINE, Tools.TREND, Tools.RECT, Tools.FIB)
        val toolChips = ArrayList<TextView>()
        fun paintToolChips() {
            for (t in toolChips) paintChip(t, t.tag == chart.toolOn())
        }
        for (k in toolKeys) {
            val t = chipView(Tools.label(k))
            t.tag = k
            t.isClickable = true
            t.setOnClickListener {
                chart.setTool(k)
                paintToolChips()
            }
            toolChips.add(t)
            toolRow.addView(t)
        }
        val clearT = Th.text(this, "مسح الرسومات", 11f, Th.TX)
        clearT.setPadding(Th.dp(this, 10), Th.dp(this, 6), Th.dp(this, 10), Th.dp(this, 6))
        clearT.background = Th.round(0xFF1A2129.toInt(), Th.CARD_EDGE, 12, this)
        clearT.isClickable = true
        clearT.setOnClickListener { chart.clearDrawings() }
        toolRow.addView(clearT)
        paintToolChips()
        chartCard.addView(toolRow)

        val oscRow = FlowRow(this)
        val oscNames = arrayListOf("RSI", "MACD", "Stoch")
        val oscChips = ArrayList<TextView>()
        fun paintOscChips() {
            for (t in oscChips) paintChip(t, t.tag == chart.oscOn())
        }
        for (nm in oscNames) {
            val t = chipView(nm)
            t.tag = nm
            t.isClickable = true
            t.setOnClickListener {
                chart.setOsc(nm)
                paintOscChips()
            }
            oscChips.add(t)
            oscRow.addView(t)
        }
        paintOscChips()
        chartCard.addView(oscRow)
        val hint = Th.text(this, "اضغط مطول على الشارت وبعدين اسحب عشان ترسم · " +
            "كل رسمة بتتحفظ على الفريم بتاعها", 10f, Th.MU)
        hint.setPadding(0, Th.dp(this, 6), 0, 0)
        chartCard.addView(hint)

        topCard = head("أفضل توصية")
        topT = Th.text(this, "…", 21f, Th.ACC, true)
        topT.setPadding(0, Th.dp(this, 6), 0, 0)
        topCard.addView(topT)
        topSub = Th.label(this, "—", Th.Ts.BODY, Th.TEXT_PRIMARY)
        topSub.setPadding(0, Th.dp(this, Th.Sp.S), 0, 0)
        topCard.addView(topSub)
        // The best candidate's numbers, one row each: label on the right, value pinned left.
        topKv = LinearLayout(this)
        topKv.orientation = LinearLayout.VERTICAL
        topCard.addView(topKv)

        autoCard = head("تحليل آلي - من القيم المحسوبة")

        val nc = head("الأخبار المؤثرة - توقيت القاهرة")
        newsT = Th.text(this, "—", 11.5f, Th.TX)
        newsT.setPadding(0, Th.dp(this, 8), 0, 0)
        nc.addView(newsT)

        val cc = head("سياق السوق - الدولار والعائد")
        ctxT = Th.text(this, "—", 11.5f, Th.TX)
        ctxT.setPadding(0, Th.dp(this, 8), 0, 0)
        cc.addView(ctxT)

        val lc = head("التوصيات مرتبة")
        listT = Th.text(this, "—", 12f, Th.TX)
        listT.setPadding(0, Th.dp(this, 8), 0, 0)
        lc.addView(listT)

        val bc = head("السجل التاريخي للقاعدة - مش وعد")
        btT = Th.text(this, "—", 11.5f, Th.TX)
        btT.setPadding(0, Th.dp(this, 8), 0, 0)
        bc.addView(btT)
        val hcard = head("البيانات التاريخية")
        histT = Th.text(this, "مفيش بيانات محفوظة بعد · التحميل يبدأ لوحده", 10.5f, Th.TX)
        histT.setPadding(0, Th.dp(this, 8), 0, 0)
        hcard.addView(histT)
        val histB = Th.action(this, "تحديث البيانات")
        histB.setOnClickListener { histGo(true) }
        hcard.addView(histB)

        val ccard = head("المعايرة على التاريخ - فرق السكور والقواعد")
        calT = Th.text(this, "بيتحسب أول مرة مع تحميل التاريخ", 10.5f, Th.TX)
        calT.setPadding(0, Th.dp(this, 8), 0, 0)
        ccard.addView(calT)

        val fc = head("المؤشرات والنماذج - قارنها بـ MT5")
        tfT = Th.text(this, "—", 11.5f, Th.TX)
        tfT.setPadding(0, Th.dp(this, 8), 0, 0)
        fc.addView(tfT)

        val dg = head("الموانع")
        diagBox = FlowRow(this)
        val dlp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        dlp.topMargin = Th.dp(this, 8)
        dg.addView(diagBox, dlp)

        val tech = head("الفريمات والمستويات والجلسات")
        techT = Th.text(this, "—", 11.5f, Th.TX)
        techT.setPadding(0, Th.dp(this, 8), 0, 0)
        tech.addView(techT)

        val tc = head("تتبع التوصيات - من الشموع نفسها")
        trackT = Th.text(this, "—", 11.5f, Th.TX)
        trackT.setPadding(0, Th.dp(this, 8), 0, 0)
        tc.addView(trackT)
        perfT = Th.text(this, "—", 11.5f, Th.TX)
        perfT.setPadding(0, Th.dp(this, 10), 0, 0)
        tc.addView(perfT)
        val expB = Th.action(this, "تصدير CSV")
        expB.setOnClickListener { exportCsv() }
        tc.addView(expB)
        val shareB = Th.action(this, "مشاركة")
        shareB.setOnClickListener { shareCsv() }
        tc.addView(shareB)
        val pallyB = Th.action(this, "شارك مع بولي")
        pallyB.setOnClickListener { shareSnapshot() }
        tc.addView(pallyB)
        fileT = Th.text(this, "الملف يتحفظ في مجلد التطبيق الخارجي", 10.5f, Th.MU)
        fileT.setPadding(0, Th.dp(this, 6), 0, 0)
        tc.addView(fileT)

        val jc = head("سجل المرفوض - الأسباب")
        rejT = Th.text(this, "—", 11.5f, Th.TX)
        rejT.setPadding(0, Th.dp(this, 8), 0, 0)
        jc.addView(rejT)

        val stc = head("فحص ذاتي - على البيانات المحمّلة")
        selfT = Th.text(this, "لسه ما اتشغّلش · بيفحص المؤشرات والحدود والسكور والعوامل " +
            "وترتيب المرشحين والاحتمال والقمم والشارت والسلاسل والإعدادات", 11f, Th.TX)
        selfT.setPadding(0, Th.dp(this, 8), 0, 0)
        stc.addView(selfT)
        val selfB = Th.action(this, "شغّل الفحص الذاتي")
        selfB.setOnClickListener { runSelfTest(selfB) }
        stc.addView(selfB)

        val copyBtn = Th.action(this, "نسخ التقرير")
        copyBtn.setOnClickListener { copyReport() }

        val brc = head("جسر MT5 - السعر والشموع من تيرمنال الكمبيوتر")
        bridgeE = fieldText("عنوان الجسر مثال 192.168.1.20:8787", Br.base(this))
        brc.addView(bridgeE)
        val saveB = Th.action(this, "حفظ العنوان")
        saveB.setOnClickListener {
            Br.save(this, bridgeE.text.toString())
            bridgeE.setText(Br.base(this))
            bridgeT.setTextColor(Th.MU)
            bridgeT.text = if (Br.base(this).isEmpty())
                "العنوان فاضي · التحليل بيرجع للبيانات العامة"
            else "اتحفظ " + Br.base(this) + " · اضغط اختبار الجسر"
            refresh()
        }
        brc.addView(saveB)
        val bridgeTest = Th.action(this, "اختبار الجسر")
        bridgeTest.setOnClickListener {
            bridgeTest.text = "بيختبر…"
            Thread {
                val line = if (Br.base(this).isEmpty()) {
                    "مفيش عنوان محفوظ للجسر"
                } else {
                    try {
                        Br.health(this)
                    } catch (e: Exception) {
                        "الجسر مش رد: " + (e.message ?: "خطأ")
                    }
                }
                ui.post {
                    bridgeT.setTextColor(Th.ACC)
                    bridgeT.text = line
                    bridgeTest.text = "اختبار الجسر"
                }
            }.start()
        }
        brc.addView(bridgeTest)
        bridgeT = Th.text(this, "الشموع والتيك والحساب من MT5 نفسه · من غير جسر التحليل بيقرا البيانات العامة",
            10.5f, Th.MU)
        bridgeT.setPadding(0, Th.dp(this, 8), 0, 0)
        brc.addView(bridgeT)
        storeT = Th.text(this, "—", 10.5f, Th.MU)
        storeT.setPadding(0, Th.dp(this, 8), 0, 0)
        brc.addView(storeT)

        val rc = head("حاسبة المخاطرة USC")
        acctT = Th.text(this, "حساب الجسر غير متاح: الحاسبة شغالة بالرصيد المكتوب", 10.5f, Th.MU)
        acctT.setPadding(0, Th.dp(this, 6), 0, 0)
        rc.addView(acctT)
        val riskBody = LinearLayout(this)
        riskBody.orientation = LinearLayout.VERTICAL
        val openCalc = Th.action(this, "حاسبة المخاطرة USC")
        openCalc.setOnClickListener { openRiskSheet(riskBody) }
        rc.addView(openCalc)
        balE = field("الرصيد مثال 50000", "")
        riskBody.addView(balE)
        pctE = field("نسبة المخاطرة %", "2")
        riskBody.addView(pctE)
        stopE = field("الوقف بالنقاط", "3")
        riskBody.addView(stopE)
        val calc = Th.action(this, "احسب اللوت", true)
        calc.setOnClickListener { calcRun() }
        riskBody.addView(calc)
        riskT = Th.text(this, "1 لوت سنت = 1 أونصة - بدون عمولة", 11f, Th.MU)
        riskT.setPadding(0, Th.dp(this, 8), 0, 0)
        riskBody.addView(riskT)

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

        bgBtn = Th.action(this, "شغّل المراقبة في الخلفية")
        bgBtn.setOnClickListener {
            try {
                startService(Intent(this, ScanService::class.java))
                bgBtn.text = "المراقبة شغالة - هتوصلك توصية أول ما تظهر"
            } catch (e: Exception) {
                bgBtn.text = "مش قادر أشغل المراقبة"
            }
        }

        btn = Th.action(this, "تحديث الآن", true)
        btn.setOnClickListener { refresh() }

        val foot = Th.text(this, "لا ينفّذ صفقات · الجودة مش نسبة نجاح · شموع 5m/15m/1h", 10f, Th.MU)
        foot.setPadding(0, Th.dp(this, 14), 0, 0)
        foot.layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT)

        val sg = head("التوصيات - صفحة الإشارات")
        sigHead = Th.text(this, "لسه مفيش تحديث كامل · اضغط تحديث الآن", 11f, Th.MU)
        sigHead.setPadding(0, Th.dp(this, 8), 0, 0)
        sg.addView(sigHead)
        sigBox = LinearLayout(this)
        sigBox.orientation = LinearLayout.VERTICAL
        sigBox.layoutDirection = LinearLayout.LAYOUT_DIRECTION_RTL
        sg.addView(sigBox)

        addGroup(pc, topCard, autoCard, nc, cc, foot)
        addGroup(chartCard, foot)
        addGroup(sg, foot)
        addGroup(lc, bc, hcard, ccard, fc, dg, tech, tc, jc, stc, copyBtn, foot)
        addGroup(brc, rc, testBtn, bgBtn, btn, foot)

        val nav = BottomNavigationView(this)
        nav.setBackgroundColor(Th.SURFACE)
        nav.elevation = Th.dp(this, 8).toFloat()
        nav.setItemIconSize(0)
        val titles = arrayListOf("نظرة", "الشارت", "التوصيات", "تحليل", "مخاطرة")
        var i = 0
        while (i < titles.size) {
            nav.menu.add(0, i + 1, i, titles[i])
            i = i + 1
        }
        nav.setLabelVisibilityMode(NavigationBarView.LABEL_VISIBILITY_LABELED)
        nav.setItemTextColor(ColorStateList(
            arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
            intArrayOf(Th.ACCENT, Th.TEXT_SECONDARY)))
        nav.setOnItemSelectedListener { item ->
            select(item.itemId - 1)
            true
        }
        navBar = nav
        outer.addView(nav)

        select(0)
        histGo(false)
        return outer
    }

    /** The history is fetched and calibrated off the UI thread; only these two cards repaint. */
    private fun histGo(force: Boolean) {
        if (histLoading) return
        if (!force && !Hist.due(this) && Cal.ready()) return
        histLoading = true
        if (this::histT.isInitialized) histT.text = Hist.card(this) + "\nبيحدّث…"
        Thread {
            try {
                Hist.sync(this, force)
            } catch (e: Exception) {
                e.printStackTrace()
            }
            try {
                Cal.warm(this)
            } catch (e: Exception) {
                e.printStackTrace()
            }
            ui.post {
                histLoading = false
                if (this::histT.isInitialized) histT.text = Hist.card(this)
                if (this::calT.isInitialized) calT.text = Cal.card(this)
            }
        }.start()
    }

    /** The toggle reads its own state: accent while the layers are on, muted while they are off. */
    private fun paintChartToggle() {
        chartToggle.setTextColor(if (chart.showAnalysis) Th.ACC else Th.MU)
    }

    private fun refresh() {
        btn.isEnabled = false
        btn.text = "بيحدّث…"
        refreshing = true
        if (this::swipe.isInitialized) swipe.isRefreshing = true
        histGo(false)
        Thread {
            try {
                val f = Fd.load(this)
                val acc = if (f.bridge) Br.account(this) else null
                // 15.2: every timeframe the app can read, each with its own ideas, its own
                // probability sample and its own targets. A series shorter than the 60 bars
                // an idea needs is left out here and named on the signals page.
                val tfs = ArrayList<Pair<String, List<C>>>()
                for (tf in Tf.LIST) {
                    val cs = f.series(tf)
                    if (cs.size >= 60) tfs.add(Pair(tf, cs))
                }
                val all = ArrayList<Sig.Cand>()
                all.addAll(Sig.scan(tfs, f.price, Tune.MIN_SCORE))
                all.addAll(Ext.strategies(tfs, f.price, Tune.MIN_SCORE))
                all.sortByDescending { it.score }
                val guarded = Gd.apply(f, all)
                var probLine = ""
                try {
                    var pick: Sig.Cand? = null
                    var pi = 0
                    while (pi < guarded.size) {
                        if (guarded[pi].ok) {
                            pick = guarded[pi]
                            break
                        }
                        pi = pi + 1
                    }
                    if (pick == null && guarded.isNotEmpty()) pick = guarded[0]
                    if (pick != null) probLine = Prob.text(pick, f.c5, f.c15, f.c1h)
                } catch (e: Exception) {
                    probLine = "الاحتمال التاريخي: غير متاح (" + (e.message ?: "خطأ") + ")"
                }
                // 15.1: the probability each card shows, computed once per candidate here
                // on this thread, not on the UI thread while the page is being built.
                val probs = HashMap<String, String>()
                var pi = 0
                while (pi < guarded.size && pi < 8) {
                    val c = guarded[pi]
                    pi = pi + 1
                    val k = SigPage.key(c)
                    if (probs.containsKey(k)) continue
                    probs.put(k, try {
                        Prob.summary(c, f.series(c.tf), f.c1h)
                    } catch (e: Exception) {
                        "الاحتمال: غير متاح"
                    })
                }
                val diag = Ext.diag(f.c5, f.c15, f.c1h)
                val bt = Bt.run(Hist.deep(this, "5m", f.c5))
                val bt15 = Bt.run(Hist.deep(this, "15m", f.c15))
                val ctx = Ctx.readFull()
                val news = News.load()
                ui.post {
                    bridgeAcc = acc
                    show(guarded, f, diag, bt, bt15, ctx, news, probLine, probs)
                }
            } catch (e: Exception) {
                val m = e.message ?: "خطأ"
                ui.post {
                    refreshing = false
                    if (this::swipe.isInitialized) swipe.isRefreshing = false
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
            var got: Double? = null
            var byBridge = false
            if (Br.base(this).isNotEmpty()) {
                try {
                    got = Br.tick(this).bid
                    byBridge = true
                } catch (e: Exception) {
                    got = null
                }
            }
            if (got == null) {
                got = try {
                    Net.spot()
                } catch (e: Exception) {
                    null
                }
            }
            val s = got
            val viaBridge = byBridge
            ui.post {
                ticking = false
                val prev = lastPx
                if (s != null) {
                    notePrice(s, System.currentTimeMillis())
                    priceT.text = fmt(s)
                    srcT.text = if (viaBridge) "المصدر: جسر MT5" else "المصدر: بيانات عامة"
                    srcT.setTextColor(if (viaBridge) Th.ACC else Th.MU)
                    srcBridge = viaBridge
                    if (prev != null && s > prev) {
                        priceT.setTextColor(Th.UP)
                        flash(flashUp)
                    } else if (prev != null && s < prev) {
                        priceT.setTextColor(Th.DN)
                        flash(flashDown)
                    } else {
                        priceT.setTextColor(Th.TX)
                    }
                    paintQuoteAge(false)
                } else {
                    val keep = lastPx
                    if (keep != null) priceT.text = fmt(keep)
                    priceT.setTextColor(Th.MU)
                    paintQuoteAge(true)
                }
                paintBar()
            }
        }.start()
    }

    /** The quote age counts from the moment this value actually arrived. The same number coming
     *  back on the next poll is not a new update, so the age keeps climbing until the price moves. */
    private fun notePrice(v: Double, at: Long) {
        val prev = lastPx
        if (prev == null || v != prev) {
            lastPx = v
            lastPxAt = if (at > 0L) at else System.currentTimeMillis()
        }
    }

    /** Seconds since the price on screen was received, counted up on every tick. */
    private fun paintQuoteAge(noNew: Boolean) {
        priceAgeT.setTextColor(Th.MU)
        if (lastPxAt <= 0L) {
            priceAgeT.text = "تحديث السعر: —"
            return
        }
        var sec = (System.currentTimeMillis() - lastPxAt) / 1000
        if (sec < 0L) sec = 0L
        priceAgeT.text = "تحديث السعر: " + sec + " ثانية" +
            (if (noNew) " · آخر سعر معروف" else "")
    }

    private fun show(list: List<Sig.Cand>, feed: Feed, diag: String, bt: Bt.Stats, bt15: Bt.Stats,
                     ctx: List<Ctx.Trend>, news: List<News.Event>, probLine: String,
                     probs: HashMap<String, String>) {
        val f = SimpleDateFormat("HH:mm:ss", Locale.US)
        val c5 = feed.c5
        val c15 = feed.c15
        val c1h = feed.c1h
        val stale = feed.stale
        // The engines always work from the newest candles available: a late source is shown as a
        // warning line, never used to hide the analysis or the best candidate.
        val use = list
        lastCands = list

        val px = feed.price ?: c5[c5.size - 1].c
        priceT.text = fmt(px)
        priceT.setTextColor(if (stale) Th.MU
        else if (c5[c5.size - 1].c >= c5[c5.size - 1].o) Th.UP else Th.DN)
        val fp = feed.price
        if (fp != null) {
            notePrice(fp, feed.priceAt)
        } else if (lastPxAt <= 0L) {
            // No live quote yet: the newest candle's own time is the only honest clock there is.
            notePrice(c5[c5.size - 1].c, c5[c5.size - 1].t)
        }
        paintQuoteAge(fp == null)
        srcT.text = Fd.srcLine(feed)
        srcT.setTextColor(if (feed.bridge && !stale) Th.ACC else Th.MU)
        srcBridge = feed.bridge && !stale
        srcStale = stale
        paintBar()
        spreadT.text = Fd.spreadLine(feed)
        spreadT.setTextColor(if (feed.spreadBlock.isNotEmpty()) Th.ACC else Th.MU)
        if (stale) {
            staleT.setTextColor(Th.ACC)
            staleT.text = "بيانات متأخرة: " + feed.staleWhy + " · آخر شمعة عمرها " +
                feed.lateMin + " دقيقة · التنبيهات موقوفة لحد ما ترجع"
        } else if (feed.lateMin > 0) {
            staleT.setTextColor(Th.MU)
            staleT.text = "تأخير المصدر: آخر شمعة 5m عمرها " + feed.lateMin +
                " دقيقة · التحليل شغال على آخر الشموع"
        } else {
            staleT.text = ""
        }
        val nowMs = System.currentTimeMillis()
        val ageSec = (nowMs - c5[c5.size - 1].t) / 1000
        status.text = "آخر تحديث " + f.format(Date(nowMs)) + " · عمر آخر شمعة " +
            String.format(Locale.US, "%.1f", ageSec / 60.0) + " دقيقة · " + c5.size + " شمعة 5m"
        status.setTextColor(Th.MU)
        snapFeed = feed
        snapNews = news
        snapAt = nowMs

        ctxT.text = Ctx.text(ctx.filter { it.symbol != "SI=F" })
        techT.text = Eight.techText(use, c5, c1h, px, ctx, nowMs)
        perfT.text = Eight.perfText(Logs.all(this), nowMs)
        storeT.text = Eight.settingsText(this)
        btT.text = Bt.report(bt) + "\n\n===== 15m (شهر) =====\n" + Bt.report(bt15)
        histT.text = Hist.card(this)
        calT.text = Cal.card(this)
        newsT.text = News.text(news, nowMs)
        fillAuto(Auto.text(feed, news, nowMs, use))
        SigPage.fill(this, sigHead, sigBox, use, probs, news, nowMs, feed)

        val acc = bridgeAcc
        if (acc != null) {
            val factor = if (acc.currency.equals("USC", true)) 100.0 else 1.0
            acctT.setTextColor(Th.TX)
            acctT.text = "من الجسر (" + (if (acc.currency.isBlank()) "عملة الحساب" else acc.currency) +
                "): الرصيد " + fmt(acc.balance / factor) + "$ · الإكويتي " + fmt(acc.equity / factor) +
                "$ · الهامش الحر " + fmt(acc.marginFree / factor) + "$"
        } else {
            acctT.setTextColor(Th.MU)
            acctT.text = "حساب الجسر غير متاح: الحاسبة شغالة بالرصيد المكتوب"
        }

        // 15.3: the chart follows the timeframe of the candidate it is drawing.
        var chartTf = "5m"
        val blockedByNews = News.blackout(news, nowMs)
        var ok: Sig.Cand? = null
        if (blockedByNews == null) {
            for (cd in use) {
                if (cd.ok) {
                    ok = cd
                    break
                }
            }
        }

        if (blockedByNews != null) {
            topCard.glow(Th.ACCENT)
            topT.setTextSize(TypedValue.COMPLEX_UNIT_SP, 32f)
            topT.text = "لا تداول"
            topT.setTextColor(Th.ACC)
            topSub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
            topSub.text = "نافذة خبر قوي: " + blockedByNews.title + " - " + News.whenText(blockedByNews.at) +
                "\nالمنع تلقائي قبل/بعد الخبر بـ45 دقيقة"
            chart.setSignal(null, null, null, null, null)
            topKv.removeAllViews()
        } else if (use.isEmpty()) {
            topCard.glow(Th.ACCENT)
            topT.setTextSize(TypedValue.COMPLEX_UNIT_SP, 32f)
            topT.text = "لا تداول"
            topT.setTextColor(Th.ACC)
            topSub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
            topSub.text = "مفيش مرشحين على الشموع الحالية"
            chart.setSignal(null, null, null, null, null)
            topKv.removeAllViews()
        } else {
            // The best candidate is always on the card. When it is refused, the reasons sit under
            // it as one line; a late source adds its own warning line instead of taking over.
            val c = ok ?: use[0]
            topCard.glow(if (c.dir == "buy") Th.UP else Th.DN)
            topT.setTextSize(TypedValue.COMPLEX_UNIT_SP, 21f)
            topT.text = (if (c.dir == "buy") "شراء " else "بيع ") + c.tf + " · " + c.structure
            topT.setTextColor(if (c.dir == "buy") Th.UP else Th.DN)
            topSub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            var sub = Wt.breakdown(c).trim()
            if (probLine.isNotEmpty()) sub = sub + "\n" + probLine
            if (!c.ok) {
                sub = sub + "\nمش مقبولة: " +
                    (if (c.blockers.isEmpty()) "الجودة " + c.score + "/100"
                    else c.blockers.joinToString(" · "))
            }
            if (stale) sub = sub + "\nبيانات متأخرة: التحليل على آخر شمعة متاحة"
            topSub.text = sub
            fillTopKv(c)
            stopE.setText(fmt(abs(c.entry - c.stop)))
            calcRun()
            chart.setSignal(c.entry, c.stop, c.tp1, c.tp2, c.tp3, c.dir, c.score)
            chart.setZones(c.entryLo, c.entryHi, c.tp1Lo, c.tp1Hi,
                c.tp2Lo, c.tp2Hi, c.tp3Lo, c.tp3Hi)
            chartTf = c.tf
        }

        val sb = StringBuilder()
        var i = 0
        while (i < use.size && i < 10) {
            val cd = use[i]
            sb.append(i + 1).append(". ")
            sb.append(if (cd.dir == "buy") "شراء " else "بيع ").append(cd.tf)
            sb.append(" · ").append(cd.structure)
            sb.append(" · ").append(cd.score).append("/100")
            sb.append("\n   دخول ")
                .append(Zn.compact(cd.entryLo, cd.entryHi, cd.entry))
            sb.append(" · وقف ").append(fmt(cd.stop))
            sb.append("\n   هدف 1 ")
                .append(Zn.compact(cd.tp1Lo, cd.tp1Hi, cd.tp1))
            sb.append(" في ").append(cd.eta1)
            sb.append(" | هدف 2 ")
                .append(Zn.compact(cd.tp2Lo, cd.tp2Hi, cd.tp2))
            sb.append(" في ").append(cd.eta2)
            sb.append(" | هدف 3 ")
                .append(Zn.compact(cd.tp3Lo, cd.tp3Hi, cd.tp3))
            sb.append(" في ").append(cd.eta3)
            sb.append("\n   ")
            if (cd.ok && blockedByNews == null) sb.append("مقبولة")
            else if (blockedByNews != null) sb.append("موقوفة بسبب خبر قوي")
            else sb.append("مرفوضة: ").append(cd.blockers.joinToString(" · "))
            sb.append("\n")
            i = i + 1
        }
        listT.text = if (sb.isEmpty()) "—" else sb.toString()

        tfT.text = diag

        diagBox.removeAllViews()
        if (feed.spreadBlock.isNotEmpty()) diagBox.addView(chip(feed.spreadBlock, Th.ACC))
        if (feed.spreadNote.isNotEmpty()) diagBox.addView(chip(feed.spreadNote, Th.MU))
        if (ok == null) {
            var j = 0
            while (j < use.size && j < 4) {
                val c = use[j]
                val hdr = (if (c.dir == "buy") "شراء " else "بيع ") + c.tf + " · " +
                    c.score + "/100"
                val body = c.blockers.joinToString(" · ")
                diagBox.addView(chip(if (body.isEmpty()) hdr else hdr + " · " + body, Th.ACC))
                j = j + 1
            }
        }
        if (Eight.thinHour(nowMs)) diagBox.addView(chip(Eight.thinLine(), Th.ACC))
        if (diagBox.childCount == 0) {
            diagBox.addView(chip("مفيش موانع على أقوى مرشح", Th.MU))
        }

        // Only a source that has really stopped silences a notification; a late one still alerts.
        // A 5m candidate that fights the 1h bias never alerts, and neither does a thin 21-02 UTC hour.
        if (!stale && blockedByNews == null) {
            val bias = Eight.frameBias(c1h)
            val safe = ArrayList<Sig.Cand>()
            for (cd in use) if (!Eight.frameBlocked(cd, bias)) safe.add(cd)
            Notifier.maybe(this, safe)
        }
        chart.setTf(chartTf)
        chart.setData(feed.series(chartTf))
        logRefresh(use, feed, blockedByNews == null)
        if (probLine.isNotEmpty()) report = report + "\n\n" + probLine
        btn.isEnabled = true
        btn.text = "تحديث الآن"
        refreshing = false
        if (this::swipe.isInitialized) swipe.isRefreshing = false
        // The first time a card appears after a refresh it fades in and rises 8dp.
        Th.revealAll(content, 8, 170L, 18L)
    }

    /**
     * The analysis card, built one view per line: every line the analysis produces gets its own
     * row, so the card can never show one line and lose the rest, and a line that says «غير متاح»
     * stays where it is instead of taking the card with it. Same 12sp and colour as before.
     */
    private fun fillAuto(t: String) {
        val cbody = autoCard.content
        if (cbody.childCount > 1) cbody.removeViews(1, cbody.childCount - 1)
        val parts = t.split("\n")
        var i = 0
        while (i < parts.size) {
            val line = parts[i]
            if (line.trim().isNotEmpty()) {
                val v = Th.text(this, line, 12f, Th.TX)
                v.setPadding(0, Th.dp(this, if (i == 0) 8 else 2), 0, 0)
                cbody.addView(v)
            }
            i = i + 1
        }
    }

    /** The best candidate's numbers as key-value rows: every number the card showed, kept. */
    private fun fillTopKv(c: Sig.Cand) {
        topKv.removeAllViews()
        topKv.addView(Th.kvRow(this, "دخول", Zn.line(c.entryLo, c.entryHi, c.entry), Th.TEXT_PRIMARY))
        topKv.addView(Th.kvRow(this, "وقف", fmt(c.stop), Th.DN,
            fmt(abs(c.entry - c.stop)) + " نقطة"))
        topKv.addView(Th.kvRow(this, "هدف 1", Zn.line(c.tp1Lo, c.tp1Hi, c.tp1), Th.ACCENT,
            "TP1 " + Tune.TP1_LABEL + " · " + c.eta1))
        topKv.addView(Th.kvRow(this, "هدف 2", Zn.line(c.tp2Lo, c.tp2Hi, c.tp2), Th.ACCENT,
            "TP2 " + Tune.TP2_LABEL + " · " + c.eta2))
        topKv.addView(Th.kvRow(this, "هدف 3", Zn.line(c.tp3Lo, c.tp3Hi, c.tp3), Th.ACCENT,
            "TP3 " + Tune.TP3_LABEL + " · " + c.eta3))
        topKv.addView(Th.kvRow(this, "عائد/مخاطرة", fmt(c.rr), Th.TEXT_PRIMARY,
            "الجودة " + c.score + "/100"))
    }

    /** The thin app bar mirrors the price on screen and colours the source dot. */
    private fun paintBar() {
        barPrice.text = priceT.text
        barPrice.setTextColor(priceT.currentTextColor)
        val col = if (srcStale) Th.WARN else if (srcBridge) Th.UP else Th.MUTED
        // The dot only repaints when its colour actually changes, so the 3s ticker stays cheap.
        if (col != dotCol) {
            dotCol = col
            srcDot.background = Th.dot(this, col)
        }
    }

    private fun logRefresh(list: List<Sig.Cand>, feed: Feed, accepted: Boolean) {
        try {
            // 15.2: the tracking walks whatever timeframe a stored signal belongs to.
            val byTf = HashMap<String, List<C>>()
            for (tf in Tf.LIST) {
                val cs = feed.series(tf)
                if (cs.size >= 60) byTf[tf] = cs
            }
            val t = Logs.refresh(this, list, byTf, accepted)
            trackT.text = t.first + "\n\n" + t.second
            rejT.text = t.third
            report = "===== تتبع التوصيات =====\n" + t.first +
                "\n\n===== أداء الاستراتيجيات =====\n" + t.second +
                "\n\n===== سجل المرفوض =====\n" + t.third
        } catch (e: Exception) {
            trackT.text = "تعذر بناء التتبع: " + (e.message ?: "خطأ")
            rejT.text = "تعذر بناء سجل المرفوض"
        }
    }

    /** A Material snackbar for the save and export confirmations. */
    private fun note(msg: String) {
        try {
            if (msg.isBlank()) return
            Snackbar.make(window.decorView, msg, Snackbar.LENGTH_LONG).show()
        } catch (e: Exception) {
        }
    }

    private fun exportCsv() {
        val path = Eight.writeCsv(this)
        if (path == null) {
            fileT.setTextColor(Th.ACC)
            fileT.text = "التصدير فشل: مجلد الملفات الخارجي مش متاح"
            return
        }
        lastCsv = path
        fileT.setTextColor(Th.UP)
        fileT.text = "الملف: " + path
        status.text = "اتصدّر " + Logs.all(this).size + " إشارة إلى " + path
        note(fileT.text.toString())
    }

    private fun shareCsv() {
        val path = if (lastCsv.isNotEmpty() && Eight.exists(lastCsv)) lastCsv
        else Eight.writeCsv(this)
        if (path == null) {
            fileT.setTextColor(Th.ACC)
            fileT.text = "المشاركة مش ممكنة: مفيش ملف"
            return
        }
        lastCsv = path
        fileT.setTextColor(Th.TX)
        fileT.text = "الملف: " + path
        try {
            Eight.share(this, path, "مشاركة ملف الإشارات")
        } catch (e: Exception) {
            fileT.setTextColor(Th.ACC)
            fileT.text = "المشاركة فشلت: " + (e.message ?: "خطأ")
        }
        note(fileT.text.toString())
    }

    /** One tap: the snapshot of the last refresh goes to the Android share sheet, never straight to an app. */
    private fun shareSnapshot() {
        val f = snapFeed
        if (f == null) {
            status.text = "لسه مفيش تحليل كامل - استنى أول تحديث وبعدين ابعت اللقطة"
            return
        }
        val body = try {
            Snap.text(lastCands ?: emptyList(), f, snapNews, snapAt)
        } catch (e: Exception) {
            fileT.setTextColor(Th.ACC)
            fileT.text = "بناء اللقطة فشل: " + (e.message ?: "خطأ")
            return
        }
        if (!Snap.share(this, body)) {
            fileT.setTextColor(Th.ACC)
            fileT.text = "مفيش تطبيق يشارك نص عادي على الجهاز"
            return
        }
        fileT.setTextColor(Th.TX)
        fileT.text = "اللقطة " + body.length + " حرف · اختار تيليجرام وابعت لبولي"
        status.text = "اتفتح شيت المشاركة - اختار التطبيق"
        note(status.text.toString())
    }

    /** The self-test runs off the UI thread on the data already on screen, then copies
     *  itself: the report is in the card and on the clipboard, ready to paste. */
    private fun runSelfTest(b: Button) {
        val f = snapFeed
        if (f == null) {
            selfT.setTextColor(Th.ACC)
            selfT.text = "مفيش بيانات محمّلة لسه · اضغط تحديث الآن وبعدين شغّل الفحص"
            return
        }
        val cands = lastCands ?: emptyList()
        b.isEnabled = false
        b.text = "بيفحص…"
        selfT.setTextColor(Th.TX)
        selfT.text = "بيفحص…"
        Thread {
            val out = try {
                SelfTest.run(this, f, cands)
            } catch (e: Exception) {
                "FAIL · الفحص وقع: " + (e.message ?: "خطأ")
            }
            ui.post {
                selfT.setTextColor(if (out.contains("FAIL")) Th.ACC else Th.TX)
                selfT.text = out
                b.isEnabled = true
                b.text = "شغّل الفحص الذاتي"
                try {
                    val cm = getSystemService(ClipboardManager::class.java)
                    if (cm == null) {
                        status.text = "الحافظة مش متاحة · التقرير في الكارت"
                    } else {
                        cm.setPrimaryClip(ClipData.newPlainText("gold-intel-selftest", out))
                        status.text = "الفحص الذاتي اتنسخ للحافظة"
                    }
                } catch (e: Exception) {
                    status.text = "نسخ الفحص فشل: " + (e.message ?: "خطأ")
                }
            }
        }.start()
    }

    private fun copyReport() {
        val txt = if (report.isBlank()) {
            "مفيش تقرير لسه - استنى أول تحديث كامل للبيانات"
        } else report
        try {
            val cm = getSystemService(ClipboardManager::class.java)
            if (cm == null) {
                status.text = "الحافظة مش متاحة على الجهاز"
                return
            }
            cm.setPrimaryClip(ClipData.newPlainText("gold-intel", txt))
            status.text = "التقرير اتنسخ - الصقه في أي مكان"
        } catch (e: Exception) {
            status.text = "نسخ التقرير فشل: " + (e.message ?: "خطأ")
        }
        note(status.text.toString())
    }

    /** The risk inputs, in a Material bottom sheet: the same fields, the same numbers. */
    private fun openRiskSheet(body: LinearLayout) {
        val parent = body.parent
        if (parent is ViewGroup) parent.removeView(body)
        val sheet = BottomSheetDialog(this)
        val host = LinearLayout(this)
        host.orientation = LinearLayout.VERTICAL
        host.setBackgroundColor(Th.SURFACE)
        host.setPadding(Th.dp(this, Th.Sp.L), Th.dp(this, Th.Sp.M),
            Th.dp(this, Th.Sp.L), Th.dp(this, Th.Sp.L))
        host.addView(Th.sectionHeader(this, "حاسبة المخاطرة USC"))
        host.addView(body)
        sheet.setContentView(host)
        sheet.show()
    }

    private fun calcRun() {
        val pct = pctE.text.toString().toDoubleOrNull()
        val stop = stopE.text.toString().toDoubleOrNull()
        val typed = balE.text.toString().toDoubleOrNull()
        val acc = bridgeAcc
        if (pct == null || stop == null) {
            riskT.text = "اكتب النسبة والوقف"
            riskT.setTextColor(Th.MU)
            return
        }
        if (acc == null && typed == null) {
            riskT.text = "اكتب الرصيد والنسبة والوقف"
            riskT.setTextColor(Th.MU)
            return
        }
        // The bridge reports the account in its own currency; a cent account reports cents.
        val factor = if (acc != null && acc.currency.equals("USC", true)) 100.0 else 1.0
        val balUsc = if (acc != null) acc.balance / factor * 100.0 else (typed ?: 0.0)
        val r = Risk.size(balUsc, pct, stop)
        if (!r.ok) {
            riskT.setTextColor(Th.ACC)
            riskT.text = r.msg
            return
        }
        if (acc == null) {
            riskT.setTextColor(Th.UP)
            riskT.text = "الرصيد " + fmt(r.equity) + "$ · المخاطرة " + fmt(r.risk) + "$\n" +
                "اللوت " + fmt(r.lots) + " · خسارة/لوت " + fmt(r.lossPerLot) + "$\n" +
                "الخسارة عند الوقف " + fmt(r.lots * r.lossPerLot) + "$"
            return
        }
        val eq = acc.equity / factor
        val free = acc.marginFree / factor
        val loss = r.lots * r.lossPerLot
        val freeAfter = free - loss
        val sb = StringBuilder()
        sb.append("من الجسر (").append(if (acc.currency.isBlank()) "عملة الحساب" else acc.currency).append(")\n")
        sb.append("الرصيد ").append(fmt(acc.balance / factor)).append("$ · الإكويتي ").append(fmt(eq))
        sb.append("$ · الهامش الحر ").append(fmt(free)).append("$\n")
        sb.append("المخاطرة ").append(fmt(r.risk)).append("$ · اللوت ").append(fmt(r.lots))
        sb.append(" · خسارة/لوت ").append(fmt(r.lossPerLot)).append("$\n")
        sb.append("الخسارة عند الوقف ").append(fmt(loss)).append("$ · الهامش الحر بعد الصفقة ")
        sb.append(fmt(freeAfter)).append("$")
        if (freeAfter < 0.3 * eq) {
            sb.append("\nتحذير: الهامش الحر بعد الصفقة أقل من 30% من الإكويتي")
            riskT.setTextColor(Th.ACC)
        } else {
            riskT.setTextColor(Th.UP)
        }
        riskT.text = sb.toString()
    }
}
