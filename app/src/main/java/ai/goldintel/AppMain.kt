package ai.goldintel

import android.Manifest
import android.app.Activity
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
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.ViewConfiguration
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
                    val eta1: String = "", val eta2: String = "", val eta3: String = "",
                    val strategy: String = "",
                    val factorsFor: List<String> = emptyList(),
                    val factorsAgainst: List<String> = emptyList(),
                    val missing: List<String> = emptyList(),
                    val forSum: Int = 0, val againstSum: Int = 0)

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
                    missing = wres.missing, forSum = wres.forSum, againstSum = wres.againstSum))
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

    private val dens = resources.displayMetrics.density

    // 12.0 geometry: the plot stops short of the price scale on the right and of the time axis
    // at the bottom. One function - yv - turns a price into a y, and the candles, the signal
    // lines, the annotation lines and every label all go through it, so a line can never sit
    // anywhere but its own price.
    private val axisW = 56f * dens
    private val timeH = 18f * dens

    private var i0 = 0
    private var i1 = 1
    private var slotW = 0f
    private var plotR = 0f
    private var plotB = 0f
    private var useLo = 0.0
    private var useHi = 1.0
    private var useSpan = 1.0
    private var niceP: List<Double> = ArrayList()

    // fit: the whole loaded series is on screen. Otherwise visCount candles ending at lastIdx.
    private var fit = true
    private var visCount = 0
    private var lastIdx = 0

    private var touchX = -1f
    private var touchY = -1f
    private var crossing = false
    private var dragging = false
    private var downX = 0f
    private var downY = 0f
    private var panFrom = 0
    private var dragStartX = 0f
    private val slop = ViewConfiguration.get(ctx).scaledTouchSlop
    private val pincher = ScaleGestureDetector(ctx, PinchWatcher())
    private var hold: Runnable? = null
    private val ui = Handler(Looper.getMainLooper())

    private val up = Paint().apply { color = Th.UP; isAntiAlias = true; strokeWidth = 1.2f * dens }
    private val dn = Paint().apply { color = Th.DN; isAntiAlias = true; strokeWidth = 1.2f * dens }
    private val grid = Paint().apply { color = 0xFF161D26.toInt(); strokeWidth = 1f }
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
    private val axisP = Paint().apply {
        isAntiAlias = true
        textSize = 9f * dens
        typeface = Typeface.MONOSPACE
    }
    private val frame = Paint().apply {
        isAntiAlias = true
        style = Paint.Style.STROKE
        strokeWidth = 1f
        color = 0xFF1E2833.toInt()
    }
    private val cross = Paint().apply {
        isAntiAlias = true
        style = Paint.Style.STROKE
        strokeWidth = 1f * dens
        color = 0xFF5B6B7E.toInt()
        pathEffect = DashPathEffect(floatArrayOf(3f * dens, 4f * dens), 0f)
    }
    private val fill = Paint().apply {
        isAntiAlias = true
        textSize = 9.5f * dens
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
        val was = data.size
        data = if (c.size > 300) c.subList(c.size - 300, c.size) else c
        ann = null
        annFor = null
        if (fit || visCount <= 0) {
            visCount = data.size
            lastIdx = data.size - 1
        } else {
            lastIdx = lastIdx + (data.size - was)
            if (lastIdx > data.size - 1) lastIdx = data.size - 1
            if (visCount > data.size) visCount = data.size
            if (lastIdx < visCount - 1) lastIdx = visCount - 1
        }
        invalidate()
    }

    /** 12.0: back to the whole series, with the newest candle at the right edge. */
    fun backToLatest() {
        fit = true
        visCount = data.size
        lastIdx = data.size - 1
        crossing = false
        dragging = false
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

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (data.size < 2) return
        val w = width.toFloat()
        val hh = height.toFloat()
        if (w <= 0f || hh <= 0f) return
        plotR = w - axisW
        plotB = hh - timeH
        if (plotR < 40f * dens || plotB < 40f * dens) return
        if (fit || visCount <= 0) {
            visCount = data.size
            lastIdx = data.size - 1
        }
        if (visCount > data.size) visCount = data.size
        if (visCount < 2) visCount = 2
        if (lastIdx > data.size - 1) lastIdx = data.size - 1
        if (lastIdx < visCount - 1) lastIdx = visCount - 1
        i0 = lastIdx - visCount + 1
        if (i0 < 0) i0 = 0
        i1 = lastIdx
        slotW = plotR / (i1 - i0 + 1).toFloat()
        if (slotW <= 0f) return
        range()
        drawGrid(canvas)
        drawCandles(canvas)
        val a = layers()
        if (a != null) {
            drawBounds(canvas, plotR, a)
            drawLevels(canvas, plotR, a)
            drawTrend(canvas, a)
            drawSwings(canvas, plotR, a)
            drawBos(canvas, plotR, a)
        }
        drawSignals(canvas)
        if (a != null) drawChip(canvas, plotR)
        drawAxes(canvas, w, hh)
        if (crossing) drawCross(canvas, w)
    }

    /** The vertical range: the visible candles, every signal level, and the nearest levels of
     *  the analysis, with 8% padding. Nothing drawn can fall outside it. */
    private fun range() {
        var hi = data[i0].h
        var lo = data[i0].l
        var k = i0
        while (k <= i1) {
            if (data[k].h > hi) hi = data[k].h
            if (data[k].l < lo) lo = data[k].l
            k = k + 1
        }
        val levels = listOf(sEntry, sStop, sTp1, sTp2, sTp3)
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
        if (hi - lo <= 0.0) {
            hi = hi + 1.0
            lo = lo - 1.0
        }
        val pad = (hi - lo) * 0.08
        useHi = hi + pad
        useLo = lo - pad
        useSpan = if (useHi - useLo <= 0.0) 1.0 else useHi - useLo
    }

    /** One price to one y. The candles, the signal lines, the annotation lines and the labels
     *  all come through here, so they cannot disagree. */
    private fun yv(price: Double): Float = (plotB * (1.0 - (price - useLo) / useSpan)).toFloat()

    private fun px(i: Int): Float = (i - i0) * slotW + slotW / 2f

    private fun niceStep(raw: Double): Double {
        if (raw <= 0.0 || raw.isNaN()) return 1.0
        val p = Math.pow(10.0, floor(Math.log10(raw)))
        val n = raw / p
        val m = if (n <= 1.0) 1.0 else if (n <= 2.0) 2.0 else if (n <= 2.5) 2.5
        else if (n <= 5.0) 5.0 else 10.0
        return m * p
    }

    private fun niceLevels(): List<Double> {
        val step = niceStep(useSpan / 4.0)
        val out = ArrayList<Double>()
        var v = floor(useLo / step) * step
        var guard = 0
        while (v <= useHi + step * 0.0001 && guard < 14) {
            if (v >= useLo - step * 0.0001) out.add(v)
            v = v + step
            guard = guard + 1
        }
        if (out.size > 6) return out.subList(0, 6)
        return out
    }

    private fun priceText(v: Double, step: Double): String =
        if (step >= 1.0) String.format(Locale.US, "%.0f", v)
        else String.format(Locale.US, "%.2f", v)

    private fun drawGrid(canvas: Canvas) {
        niceP = niceLevels()
        for (v in niceP) {
            val y = yv(v)
            if (y < 0f || y > plotB) continue
            canvas.drawLine(0f, y, plotR, y, grid)
        }
        for (idx in tickIdx()) {
            val x = px(idx)
            if (x < 0f || x > plotR) continue
            canvas.drawLine(x, 0f, x, plotB, grid)
        }
        canvas.drawLine(plotR, 0f, plotR, plotB, frame)
        canvas.drawLine(0f, plotB, plotR, plotB, frame)
    }

    /** Four evenly spaced candles for the time axis, never the same index twice. */
    private fun tickIdx(): List<Int> {
        val out = ArrayList<Int>()
        val n = i1 - i0 + 1
        if (n < 2) {
            out.add(i1)
            return out
        }
        var k = 0
        while (k < 4) {
            var idx = i0 + Math.round(k * (n - 1) / 3.0).toInt()
            if (idx < i0) idx = i0
            if (idx > i1) idx = i1
            if (out.isEmpty() || out[out.size - 1] != idx) out.add(idx)
            k = k + 1
        }
        return out
    }

    private fun drawCandles(canvas: Canvas) {
        val body = max(1f, min(slotW * 0.68f, slotW - 1f))
        var k = i0
        while (k <= i1) {
            val c = data[k]
            val cx = px(k)
            val p = if (c.c >= c.o) up else dn
            canvas.drawLine(cx, yv(c.h), cx, yv(c.l), p)
            val top = yv(max(c.o, c.c))
            val bot = yv(min(c.o, c.c))
            val b0 = if (bot - top < 1f) top + 1f else bot
            canvas.drawRect(cx - body / 2f, top, cx + body / 2f, b0, p)
            k = k + 1
        }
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

    private fun drawLevels(canvas: Canvas, w: Float, a: Anno.Marks) {
        if (!a.resist.isNaN()) srRow(canvas, w, yv(a.resist), Th.DN,
            "\u0645\u0642\u0627\u0648\u0645\u0629 " + fmt(a.resist))
        if (!a.support.isNaN()) srRow(canvas, w, yv(a.support), Th.UP,
            "\u062f\u0639\u0645 " + fmt(a.support))
    }

    private fun srRow(canvas: Canvas, w: Float, y: Float, color: Int, label: String) {
        if (y < 0f || y > plotB) return
        sr.color = color
        canvas.drawLine(0f, y, w, y, sr)
        small.color = color
        val tw = small.measureText(label)
        var tx = w - tw - 3f * dens
        if (tx < 2f * dens) tx = 2f * dens
        canvas.drawText(label, tx, ty(y - 3f * dens), small)
    }

    private fun drawTrend(canvas: Canvas, a: Anno.Marks) {
        solid.color = Th.ACC
        seg(canvas, a.trendHighs, solid)
        seg(canvas, a.trendLows, solid)
    }

    private fun drawBounds(canvas: Canvas, w: Float, a: Anno.Marks) {
        bound.color = Th.MU
        var drawn = 0
        for (sh in a.shapes) {
            if (drawn >= 6) break
            var near = false
            for (s in sh.segs) {
                val y1 = yv(s.p1)
                val y2 = yv(s.p2)
                if ((y1 > -40f && y1 < plotB + 40f) || (y2 > -40f && y2 < plotB + 40f)) near = true
                seg(canvas, s, bound)
            }
            if (!near) continue
            small.color = Th.TX
            val tw = small.measureText(sh.name)
            var tx = px(sh.labelX)
            if (tx + tw > w - 3f * dens) tx = w - tw - 3f * dens
            if (tx < 2f * dens) tx = 2f * dens
            canvas.drawText(sh.name, tx, ty(yv(sh.labelPrice) + 10f * dens), small)
            drawn = drawn + 1
        }
    }

    private fun drawSwings(canvas: Canvas, w: Float, a: Anno.Marks) {
        for (s in a.highs) {
            val x = px(s.i)
            val y = yv(s.price)
            if (y < -20f || y > plotB + 20f) continue
            mark.color = Th.DN
            tri(canvas, x, y - 2f * dens, true)
            label(canvas, w, fmt(s.price), x, y - 6f * dens, Th.DN)
        }
        for (s in a.lows) {
            val x = px(s.i)
            val y = yv(s.price)
            if (y < -20f || y > plotB + 20f) continue
            mark.color = Th.UP
            tri(canvas, x, y + 2f * dens, false)
            label(canvas, w, fmt(s.price), x, y + 6f * dens + small.textSize, Th.UP)
        }
    }

    private fun drawBos(canvas: Canvas, w: Float, a: Anno.Marks) {
        val b = a.bos ?: return
        val y = yv(b.price)
        if (y < -20f || y > plotB + 20f) return
        solid.color = Th.ACC
        canvas.drawLine(px(max(0, b.i - 3)), y, px(b.i), y, solid)
        label(canvas, w, "BOS " + fmt(b.price), px(b.i), y - 4f * dens, Th.ACC)
    }

    /** Entry, stop and the three targets: a dashed line across the plot, its label on the left,
     *  and never a label sitting on top of another one. */
    private fun drawSignals(canvas: Canvas) {
        val used = ArrayList<Float>()
        sig(canvas, sEntry, Th.ACC, "E", used)
        sig(canvas, sStop, Th.DN, "SL", used)
        sig(canvas, sTp1, Th.UP, "TP1", used)
        sig(canvas, sTp2, Th.UP, "TP2", used)
        sig(canvas, sTp3, Th.UP, "TP3", used)
    }

    private fun sig(canvas: Canvas, v: Double?, color: Int, name: String, used: MutableList<Float>) {
        if (v == null || v.isNaN()) return
        val y = yv(v)
        if (y < 0f || y > plotB) return
        dash.color = color
        canvas.drawLine(0f, y, plotR, y, dash)
        var ly = max(y, 13f * dens)
        for (u in used) if (abs(u - ly) < 12f * dens) ly = u + 12f * dens
        if (ly > plotB - 2f * dens) ly = y
        val t = name + " " + fmt(v)
        val tw = tag.measureText(t)
        fill.color = 0xD90B1016.toInt()
        canvas.drawRoundRect(2f * dens, ly - 12f * dens, 8f * dens + tw, ly - 1f * dens,
            3f * dens, 3f * dens, fill)
        tag.color = color
        canvas.drawText(t, 4f * dens, ly - 4f * dens, tag)
        used.add(ly)
    }

    /** The chosen direction and score, written in a filled chip on the entry line. */
    private fun drawChip(canvas: Canvas, w: Float) {
        val e = sEntry ?: return
        if (e.isNaN()) return
        val y = yv(e)
        if (y < 0f || y > plotB) return
        val who = if (sDir == "buy") "\u0634\u0631\u0627\u0621"
        else if (sDir == "sell") "\u0628\u064a\u0639" else "\u062f\u062e\u0648\u0644"
        val t = if (sScore >= 0) who + " " + sScore else who
        chip.textSize = 9f * dens
        chip.typeface = Typeface.MONOSPACE
        val tw = chip.measureText(t)
        val padX = 5f * dens
        val bh = 13f * dens
        val right = w - 3f * dens
        val left = right - tw - padX * 2f
        var top = y + 3f * dens
        if (top + bh > plotB - 1f * dens) top = y - bh - 3f * dens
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

    private fun label(canvas: Canvas, w: Float, t: String, x: Float, y: Float, color: Int) {
        small.color = color
        val tw = small.measureText(t)
        var tx = x - tw / 2f
        if (tx < 2f * dens) tx = 2f * dens
        if (tx + tw > w - 3f * dens) tx = w - tw - 3f * dens
        canvas.drawText(t, tx, ty(y), small)
    }

    private fun seg(canvas: Canvas, s: Anno.Seg?, p: Paint) {
        if (s == null) return
        canvas.drawLine(px(s.x1), yv(s.p1), px(s.x2), yv(s.p2), p)
    }

    /** Keeps a label inside the plot and off its very top and bottom edges. */
    private fun ty(y: Float): Float {
        val topEdge = small.textSize + 1f * dens
        val botEdge = plotB - 2f * dens
        if (y < topEdge) return topEdge
        if (y > botEdge) return botEdge
        return y
    }

    /** The price scale on the right, its round levels, the last price in its coloured tag,
     *  and the time axis under the plot. */
    private fun drawAxes(canvas: Canvas, w: Float, hh: Float) {
        val step = niceStep(useSpan / 4.0)
        var lastY = -200f
        axisP.color = Th.MU
        for (v in niceP) {
            val y = yv(v)
            if (y < 0f || y > plotB) continue
            if (abs(y - lastY) < 11f * dens) continue
            canvas.drawText(priceText(v, step), plotR + 5f * dens, y + 3f * dens, axisP)
            lastY = y
        }
        if (data.isNotEmpty()) {
            val lc = data[lastIdx]
            val yRaw = yv(lc.c)
            if (yRaw >= 0f && yRaw <= plotB) {
                val bh = 15f * dens
                var top = yRaw - bh / 2f
                if (top < 0f) top = 0f
                if (top + bh > plotB) top = plotB - bh
                fill.color = if (lc.c >= lc.o) Th.UP else Th.DN
                canvas.drawRoundRect(plotR + 1f * dens, top, w - 1f * dens, top + bh,
                    3f * dens, 3f * dens, fill)
                fill.color = 0xFF0B1016.toInt()
                canvas.drawText(fmt(lc.c), plotR + 4f * dens, top + bh - 4f * dens, fill)
            }
        }
        val hm = SimpleDateFormat("HH:mm", Locale.US)
        val dm = SimpleDateFormat("dd/MM HH:mm", Locale.US)
        val day = SimpleDateFormat("yyyyMMdd", Locale.US)
        val first = day.format(Date(data[i0].t))
        var lastX = -400f
        for (idx in tickIdx()) {
            val x = px(idx)
            val d = Date(data[idx].t)
            val lab = if (day.format(d) == first) hm.format(d) else dm.format(d)
            if (lastX > -200f && x - lastX < 44f * dens && idx != i1) continue
            axisP.color = Th.MU
            val tw = axisP.measureText(lab)
            var lx = x - tw / 2f
            if (lx < 1f * dens) lx = 1f * dens
            if (lx + tw > w - 1f * dens) lx = w - tw - 1f * dens
            canvas.drawText(lab, lx, hh - 5f * dens, axisP)
            lastX = x
        }
    }

    /** Touch and hold: the price and the time of the candle under the finger. */
    private fun drawCross(canvas: Canvas, w: Float) {
        if (touchX < 0f || touchY < 0f) return
        if (touchX > plotR || touchY > plotB) return
        canvas.drawLine(touchX, 0f, touchX, plotB, cross)
        canvas.drawLine(0f, touchY, plotR, touchY, cross)
        fill.color = Th.TX
        canvas.drawCircle(touchX, touchY, 2.5f * dens, fill)
        val price = useLo + (1.0 - (touchY / plotB).toDouble()) * useSpan
        val bh = 15f * dens
        var top = touchY - bh / 2f
        if (top < 0f) top = 0f
        if (top + bh > plotB) top = plotB - bh
        fill.color = 0xFF243040.toInt()
        canvas.drawRoundRect(plotR + 1f * dens, top, w - 1f * dens, top + bh,
            3f * dens, 3f * dens, fill)
        fill.color = Th.TX
        canvas.drawText(fmt(price), plotR + 4f * dens, top + bh - 4f * dens, fill)
        var idx = i0 + (touchX / slotW).toInt()
        if (idx < i0) idx = i0
        if (idx > i1) idx = i1
        val t = SimpleDateFormat("dd/MM HH:mm", Locale.US).format(Date(data[idx].t))
        val tw = axisP.measureText(t)
        var left = touchX - tw / 2f - 4f * dens
        if (left < 0f) left = 0f
        if (left + tw + 8f * dens > w) left = w - tw - 8f * dens
        fill.color = 0xFF243040.toInt()
        canvas.drawRoundRect(left, plotB + 1f * dens, left + tw + 8f * dens,
            plotB + timeH - 1f * dens, 3f * dens, 3f * dens, fill)
        fill.color = Th.TX
        canvas.drawText(t, left + 4f * dens, plotB + timeH - 5f * dens, fill)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (data.size < 2) return false
        pincher.onTouchEvent(e)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(false)
                touchX = e.x
                touchY = e.y
                downX = e.x
                downY = e.y
                dragStartX = e.x
                panFrom = lastIdx
                dragging = false
                crossing = false
                scheduleHold()
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                cancelHold()
                crossing = false
                dragging = true
                dragStartX = e.x
                panFrom = lastIdx
                parent?.requestDisallowInterceptTouchEvent(true)
            }
            MotionEvent.ACTION_MOVE -> {
                if (pincher.isInProgress) {
                    cancelHold()
                    invalidate()
                } else if (crossing) {
                    touchX = e.x
                    touchY = e.y
                    invalidate()
                } else {
                    val dx = e.x - downX
                    val dy = e.y - downY
                    if (!dragging && abs(dx) > slop && abs(dx) > abs(dy)) {
                        dragging = true
                        cancelHold()
                        parent?.requestDisallowInterceptTouchEvent(true)
                    }
                    if (dragging) {
                        if (slotW > 0f) {
                            val shift = Math.round((dragStartX - e.x) / slotW)
                            var target = panFrom + shift
                            if (target > data.size - 1) target = data.size - 1
                            if (target < visCount - 1) target = visCount - 1
                            if (target != lastIdx) {
                                lastIdx = target
                                fit = visCount >= data.size
                                invalidate()
                            }
                        }
                    }
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                cancelHold()
                crossing = false
                dragging = false
                parent?.requestDisallowInterceptTouchEvent(false)
                invalidate()
            }
        }
        return true
    }

    private fun scheduleHold() {
        cancelHold()
        val r = Runnable {
            crossing = true
            touchX = downX
            touchY = downY
            invalidate()
        }
        hold = r
        ui.postDelayed(r, 300)
    }

    private fun cancelHold() {
        val r = hold
        if (r != null) ui.removeCallbacks(r)
        hold = null
    }

    /** Pinch: more or fewer candles on screen, with the candle under the fingers staying put. */
    private inner class PinchWatcher : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(detector: ScaleGestureDetector): Boolean {
            if (data.size < 8) return false
            val before = visCount
            setCount((visCount / detector.scaleFactor).toInt(), detector.focusX)
            return visCount != before
        }
    }

    private fun setCount(next: Int, focusX: Float) {
        val limit = max(8, data.size)
        var n = next
        if (n < 8) n = 8
        if (n > limit) n = limit
        if (n == visCount) return
        if (slotW <= 0f) {
            visCount = n
            lastIdx = data.size - 1
            fit = visCount >= data.size
            invalidate()
            return
        }
        var anchor = i0 + (focusX / slotW).toInt()
        if (anchor < 0) anchor = 0
        if (anchor > data.size - 1) anchor = data.size - 1
        visCount = n
        val slotNew = plotR / visCount.toFloat()
        var newI0 = anchor - (focusX / slotNew).toInt()
        var newRight = newI0 + visCount - 1
        if (newRight > data.size - 1) {
            newRight = data.size - 1
            newI0 = newRight - visCount + 1
        }
        if (newI0 < 0) {
            newI0 = 0
            newRight = visCount - 1
        }
        lastIdx = newRight
        fit = visCount >= data.size
        invalidate()
    }

    companion object {
        const val K_ANALYSIS = "chart_analysis_on"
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

class MainActivity : Activity() {

    private lateinit var status: TextView
    private lateinit var priceT: TextView
    private lateinit var priceAgeT: TextView
    private lateinit var srcT: TextView
    private lateinit var spreadT: TextView
    private lateinit var staleT: TextView
    private lateinit var topCard: LinearLayout
    private lateinit var topT: TextView
    private lateinit var topSub: TextView
    private lateinit var autoT: TextView
    private lateinit var listT: TextView
    private lateinit var tfT: TextView
    private lateinit var diagBox: FlowRow
    private lateinit var btT: TextView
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
    private lateinit var trackT: TextView
    private lateinit var rejT: TextView
    private lateinit var techT: TextView
    private lateinit var perfT: TextView
    private lateinit var fileT: TextView
    private lateinit var storeT: TextView

    private var report = ""
    private var lastCsv = ""
    private var bridgeAcc: Bacc? = null
    private var lastCands: List<Sig.Cand>? = null
    private var snapFeed: Feed? = null
    private var snapNews: List<News.Event> = emptyList()
    private var snapAt = 0L

    private val tabs = ArrayList<TextView>()
    private val groups = ArrayList<ArrayList<View>>()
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

    private fun head(caption: String): LinearLayout {
        val body = LinearLayout(this)
        body.orientation = LinearLayout.VERTICAL
        body.background = Th.round(Th.CARD, Th.CARD_EDGE, 18, this)
        body.setPadding(Th.dp(this, 16), Th.dp(this, 14), Th.dp(this, 16), Th.dp(this, 14))
        val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT)
        lp.topMargin = Th.dp(this, 10)
        body.layoutParams = lp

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

    private fun chip(text: String, color: Int): TextView {
        val t = TextView(this)
        t.text = text
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
        t.setTextColor(color)
        t.setLineSpacing(0f, 1.1f)
        t.setPadding(Th.dp(this, 10), Th.dp(this, 5), Th.dp(this, 10), Th.dp(this, 5))
        t.background = Th.round(0xFF151D26.toInt(), color, 12, this)
        return t
    }

    private fun tab(label: String): TextView {
        val t = TextView(this)
        t.text = label
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
        t.gravity = Gravity.CENTER
        t.setPadding(0, Th.dp(this, 11), 0, Th.dp(this, 11))
        val lp = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        lp.leftMargin = Th.dp(this, 4)
        lp.rightMargin = Th.dp(this, 4)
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

    private fun select(i: Int) {
        if (i < 0 || i >= groups.size || i == active) return
        active = i
        content.removeAllViews()
        for (v in groups[i]) content.addView(v)
        var k = 0
        while (k < tabs.size) {
            val on = k == i
            tabs[k].setTextColor(if (on) 0xFF12161B.toInt() else Th.MU)
            tabs[k].background = if (on) Th.round(Th.ACC, 0, 14, this)
            else Th.round(0xFF12161B.toInt(), Th.CARD_EDGE, 14, this)
            k = k + 1
        }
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
        outer.setBackgroundColor(Th.BG)
        outer.setPadding(Th.dp(this, 14), Th.dp(this, 26), Th.dp(this, 14), 0)

        outer.addView(Th.text(this, "Gold Intelligence", 20f, Th.TX, true))
        // The three targets are pinned left-to-right, so RTL does not reverse them on screen.
        val targets = "\u202A" + Tune.TP1_LABEL + " · " + Tune.TP2_LABEL + " · " +
            Tune.TP3_LABEL + "\u202C"
        val sub = Th.text(this, "XAUUSD · حساب سنت · أهداف " + targets, 11.5f, Th.MU)
        sub.setPadding(0, Th.dp(this, 6), 0, 0)
        outer.addView(sub)
        status = Th.text(this, "بيتم التحميل…", 10.5f, Th.MU)
        status.setPadding(0, Th.dp(this, 6), 0, 0)
        outer.addView(status)

        scroll = ScrollView(this)
        scroll.setBackgroundColor(Th.BG)
        scroll.layoutDirection = View.LAYOUT_DIRECTION_RTL
        content = LinearLayout(this)
        content.orientation = LinearLayout.VERTICAL
        content.setPadding(0, 0, 0, Th.dp(this, 12))
        scroll.addView(content)
        val svlp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        svlp.topMargin = Th.dp(this, 8)
        outer.addView(scroll, svlp)

        val pc = head("السعر اللحظي")
        priceT = Th.text(this, "—", 33f, Th.TX, true)
        priceT.setTypeface(Typeface.MONOSPACE, Typeface.BOLD)
        priceT.setPadding(0, Th.dp(this, 6), 0, 0)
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
        chart = ChartView(this)
        val clp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Th.dp(this, 232))
        clp.topMargin = Th.dp(this, 10)
        pc.addView(chart, clp)
        chartToggle = Th.action(this, "إظهار التحليل على الشارت")
        chartToggle.setOnClickListener {
            chart.showAnalysis = !chart.showAnalysis
            paintChartToggle()
        }
        pc.addView(chartToggle)
        val chartBack = Th.action(this, "\u0622\u062e\u0631 \u0634\u0645\u0639\u0629")
        chartBack.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, Th.dp(this, 40))
        chartBack.setOnClickListener { chart.backToLatest() }
        pc.addView(chartBack)
        paintChartToggle()

        topCard = head("أفضل توصية")
        topT = Th.text(this, "…", 21f, Th.ACC, true)
        topT.setPadding(0, Th.dp(this, 6), 0, 0)
        topCard.addView(topT)
        topSub = Th.text(this, "—", 12.5f, Th.TX)
        topSub.setTypeface(Typeface.MONOSPACE)
        topSub.setPadding(0, Th.dp(this, 8), 0, 0)
        topCard.addView(topSub)

        val autoCard = head("تحليل آلي - من القيم المحسوبة")
        autoT = Th.text(this, "—", 12f, Th.TX)
        autoT.setPadding(0, Th.dp(this, 8), 0, 0)
        autoCard.addView(autoT)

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

        addGroup(pc, topCard, autoCard, nc, cc, foot)
        addGroup(lc, bc, fc, dg, tech, tc, jc, copyBtn, foot)
        addGroup(brc, rc, testBtn, bgBtn, btn, foot)

        val bar = LinearLayout(this)
        bar.orientation = LinearLayout.HORIZONTAL
        bar.setPadding(0, Th.dp(this, 6), 0, Th.dp(this, 10))
        val names = arrayListOf("نظرة", "تحليل", "مخاطرة")
        var i = 0
        while (i < names.size) {
            val t = tab(names[i])
            tabs.add(t)
            bar.addView(t)
            i = i + 1
        }
        outer.addView(bar)

        select(0)
        return outer
    }

    /** The toggle reads its own state: accent while the layers are on, muted while they are off. */
    private fun paintChartToggle() {
        chartToggle.setTextColor(if (chart.showAnalysis) Th.ACC else Th.MU)
    }

    private fun refresh() {
        btn.isEnabled = false
        btn.text = "بيحدّث…"
        refreshing = true
        Thread {
            try {
                val f = Fd.load(this)
                val acc = if (f.bridge) Br.account(this) else null
                val tfs = listOf(Pair("5m", f.c5), Pair("15m", f.c15), Pair("1h", f.c1h))
                val all = ArrayList<Sig.Cand>()
                all.addAll(Sig.scan(tfs, f.price, Tune.MIN_SCORE))
                all.addAll(Ext.strategies(tfs, f.price, Tune.MIN_SCORE))
                all.sortByDescending { it.score }
                val guarded = Gd.apply(f, all)
                val diag = Ext.diag(f.c5, f.c15, f.c1h)
                val bt = Bt.run(f.c5)
                val bt15 = Bt.run(f.c15)
                val ctx = Ctx.readFull()
                val news = News.load()
                ui.post {
                    bridgeAcc = acc
                    show(guarded, f, diag, bt, bt15, ctx, news)
                }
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
                     ctx: List<Ctx.Trend>, news: List<News.Event>) {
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
        newsT.text = News.text(news, nowMs)
        autoT.text = Auto.text(feed, news, nowMs, use)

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
            topCard.background = Th.round(0xFF2A2410.toInt(), Th.CARD_EDGE, 18, this)
            topT.setTextSize(TypedValue.COMPLEX_UNIT_SP, 32f)
            topT.text = "لا تداول"
            topT.setTextColor(Th.ACC)
            topSub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
            topSub.text = "نافذة خبر قوي: " + blockedByNews.title + " - " + News.whenText(blockedByNews.at) +
                "\nالمنع تلقائي قبل/بعد الخبر بـ45 دقيقة"
            chart.setSignal(null, null, null, null, null)
        } else if (use.isEmpty()) {
            topCard.background = Th.round(0xFF2A2410.toInt(), Th.CARD_EDGE, 18, this)
            topT.setTextSize(TypedValue.COMPLEX_UNIT_SP, 32f)
            topT.text = "لا تداول"
            topT.setTextColor(Th.ACC)
            topSub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
            topSub.text = "مفيش مرشحين على الشموع الحالية"
            chart.setSignal(null, null, null, null, null)
        } else {
            // The best candidate is always on the card. When it is refused, the reasons sit under
            // it as one line; a late source adds its own warning line instead of taking over.
            val c = ok ?: use[0]
            topCard.background = Th.round(
                if (c.dir == "buy") 0xFF0E2A20.toInt() else 0xFF2A1216.toInt(),
                Th.CARD_EDGE, 18, this)
            topT.setTextSize(TypedValue.COMPLEX_UNIT_SP, 21f)
            topT.text = (if (c.dir == "buy") "شراء " else "بيع ") + c.tf + " · " + c.structure
            topT.setTextColor(if (c.dir == "buy") Th.UP else Th.DN)
            topSub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            var sub = candidateText(c) + Wt.breakdown(c)
            if (!c.ok) {
                sub = sub + "\nمش مقبولة: " +
                    (if (c.blockers.isEmpty()) "الجودة " + c.score + "/100"
                    else c.blockers.joinToString(" · "))
            }
            if (stale) sub = sub + "\nبيانات متأخرة: التحليل على آخر شمعة متاحة"
            topSub.text = sub
            stopE.setText(fmt(abs(c.entry - c.stop)))
            calcRun()
            chart.setSignal(c.entry, c.stop, c.tp1, c.tp2, c.tp3, c.dir, c.score)
        }

        val sb = StringBuilder()
        var i = 0
        while (i < use.size && i < 10) {
            val cd = use[i]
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
        chart.setData(c5)
        logRefresh(use, c5, c15, c1h, blockedByNews == null)
        btn.isEnabled = true
        btn.text = "تحديث الآن"
        refreshing = false
    }

    /** A run of Latin and numbers pinned left-to-right, so RTL does not reverse it. */
    private fun ltr(s: String): String = "\u202A" + s + "\u202C"

    /** Entry, stop and the three targets, each target line kept in TP1, TP2, TP3 order. */
    private fun candidateText(c: Sig.Cand): String {
        val sb = StringBuilder()
        sb.append("دخول ").append(fmt(c.entry)).append(" · وقف ").append(fmt(c.stop))
        sb.append(" (").append(fmt(abs(c.entry - c.stop))).append(" نقطة)\n")
        sb.append(ltr("TP1 " + fmt(c.tp1) + " (" + Tune.TP1_LABEL + ")"))
        sb.append(" في ").append(c.eta1).append("\n")
        sb.append(ltr("TP2 " + fmt(c.tp2) + " (" + Tune.TP2_LABEL + ")"))
        sb.append(" في ").append(c.eta2).append("\n")
        sb.append(ltr("TP3 " + fmt(c.tp3) + " (" + Tune.TP3_LABEL + ")"))
        sb.append(" في ").append(c.eta3).append("\n")
        sb.append("عائد/مخاطرة ").append(fmt(c.rr)).append(" · الجودة ").append(c.score).append("/100")
        return sb.toString()
    }

    private fun logRefresh(list: List<Sig.Cand>, c5: List<C>, c15: List<C>, c1h: List<C>,
                           accepted: Boolean) {
        try {
            val byTf = HashMap<String, List<C>>()
            byTf["5m"] = c5
            byTf["15m"] = c15
            byTf["1h"] = c1h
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
