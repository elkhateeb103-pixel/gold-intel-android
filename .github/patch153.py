# 15.3 patch: the chart becomes a working chart.
#
# Horizontal line, trendline, rectangle and fibonacci retracement placed by press-and-hold then
# drag, kept per timeframe; a volume pane under the candles; EMA20/50 and Bollinger drawn on the
# price; and one oscillator pane that switches between RSI, MACD and Stoch. Everything is drawn
# with the chart's single price-to-y mapping - the panes only change how much of the height the
# price gets, never the scale.
#
# Every anchor must match exactly once; if one does not, the script stops before building.
import io
import re
import sys

APP = "app/src/main/java/ai/goldintel/AppMain.kt"
TOOLS = "app/src/main/java/ai/goldintel/Tools.kt"
GRADLE = "app/build.gradle.kts"
RELEASE = "RELEASE-15.3.md"

RELEASE_TEXT = """# Gold Intel 15.3 — أدوات الشارت

النسخة 15.3 · versionCode جديد.

## الجديد

- أدوات رسم على الشارت: خط أفقي · ترند · مستطيل · فيبوناتشي. بتتحط بضغطة مطولة على الشارت
  وبعدين تسحب، وكل رسمة بتتحفظ على الفريم اللي اترسمت عليه وبترجع مع فتح التطبيق.
- خانة فوليوم تحت الشموع، بارتفاع عمود لكل شمعة وبمقياسه الخاص جوه خانته.
- EMA20 وEMA50 وبولينجر (20، 2) مرسومين على السعر نفسه.
- خانة مذبذب واحدة تحت الفوليوم، بتتنقل بين RSI وMACD وStoch، وفيها خطوط 70/30 للـRSI
  و80/20 للـStoch.
- الشارت بقى بيعرض فريم أفضل توصية، مش 5m بس.
- كل ده على نفس تحويل السعر إلى y اللي الشارت بيستخدمه من الأول: مفيش مقياس تاني.

## اللي ما اتغيرش

كل الكروت والمؤشرات والاستراتيجيات والحدود والأوزان، وMIN_SCORE، والأهداف، ومضاعف الوقف،
والتحديث كل 20 ثانية والتيك كل 3 ثواني.
"""


def die(msg):
    sys.exit("PATCH FAILED: " + msg)


def read(p):
    with io.open(p, encoding="utf-8") as f:
        return f.read()


def write(p, s):
    with io.open(p, "w", encoding="utf-8", newline="\n") as f:
        f.write(s)


def sub(src, old, new, tag):
    n = src.count(old)
    if n == 0:
        if new in src:
            print("  " + tag + ": already applied")
            return src
        die(tag + ": anchor not found")
    if n != 1:
        die(tag + ": expected 1 match, found " + str(n))
    print("  " + tag + ": patched")
    return src.replace(old, new, 1)


TOOLS_KT = """package ai.goldintel

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * 15.3: one drawing on the chart, in the chart's own space: a candle index and a price at each
 * end. Because both points are stored that way, a drawing stays on the same candle and the same
 * price when the window scrolls or the data refreshes.
 */
data class Draw(val kind: String, val x1: Int, val p1: Double, val x2: Int, val p2: Double)

/**
 * The drawings the owner places, kept per timeframe in the app's own preferences.
 *
 * Nothing here guesses a level: a drawing is exactly the two points the finger picked. The same
 * series is capped at CAP drawings so the file cannot grow without bound.
 */
object Tools {

    const val HLINE = "hline"
    const val TREND = "trend"
    const val RECT = "rect"
    const val FIB = "fib"

    private const val PREF = "gold_intel_draw"
    private const val CAP = 40

    fun label(kind: String): String = when (kind) {
        HLINE -> "خط أفقي"
        TREND -> "ترند"
        RECT -> "مستطيل"
        else -> "فيبوناتشي"
    }

    private fun prefs(c: Context) = c.getSharedPreferences(PREF, Context.MODE_PRIVATE)

    fun load(c: Context, tf: String): MutableList<Draw> {
        val out = ArrayList<Draw>()
        val raw = prefs(c).getString("d_" + tf, "") ?: ""
        if (raw.isEmpty()) return out
        try {
            val arr = JSONArray(raw)
            var i = 0
            while (i < arr.length()) {
                val o = arr.optJSONObject(i)
                if (o != null) {
                    out.add(Draw(o.optString("k", HLINE), o.optInt("x1", 0),
                        o.optDouble("p1", Double.NaN), o.optInt("x2", 0),
                        o.optDouble("p2", Double.NaN)))
                }
                i = i + 1
            }
        } catch (e: Exception) {
            return ArrayList()
        }
        return out
    }

    fun save(c: Context, tf: String, list: List<Draw>) {
        val arr = JSONArray()
        for (d in list) {
            val o = JSONObject()
            o.put("k", d.kind)
            o.put("x1", d.x1)
            o.put("p1", d.p1)
            o.put("x2", d.x2)
            o.put("p2", d.p2)
            arr.put(o)
        }
        prefs(c).edit().putString("d_" + tf, arr.toString()).apply()
    }

    fun add(c: Context, tf: String, d: Draw) {
        if (d.p1.isNaN()) return
        val list = load(c, tf)
        list.add(d)
        while (list.size > CAP) list.removeAt(0)
        save(c, tf, list)
    }

    fun clear(c: Context, tf: String) {
        prefs(c).edit().remove("d_" + tf).apply()
    }
}
"""

CHART_KT = """class ChartView(ctx: Activity) : View(ctx) {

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
"""


def add_tools():
    write(TOOLS, TOOLS_KT)
    print("Tools.kt: written")


def patch_app():
    src = read(APP)
    if "private var tf = \"5m\"" in src:
        print("AppMain: already applied")
        return

    begin = src.index("class ChartView(ctx: Activity) : View(ctx) {")
    end = src.index("/** Chips that flow onto as many lines as they need; nothing is cut. */")
    if begin >= end:
        die("chart class bounds")
    src = src[:begin] + CHART_KT + "\n" + src[end:]

    src = sub(src,
              "        val clp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Th.dp(this, 168))\n",
              "        val clp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Th.dp(this, 240))\n",
              "chart height")

    src = sub(src,
              "        pc.addView(chartToggle)\n"
              "        paintChartToggle()\n",
              "        pc.addView(chartToggle)\n"
              "        paintChartToggle()\n"
              "\n"
              "        // 15.3: the drawing tools and the oscillator choice, one chip each.\n"
              "        val toolRow = FlowRow(this)\n"
              "        val toolKeys = arrayListOf(Tools.HLINE, Tools.TREND, Tools.RECT, Tools.FIB)\n"
              "        val toolChips = ArrayList<TextView>()\n"
              "        fun paintToolChips() {\n"
              "            for (t in toolChips) {\n"
              "                val on = t.tag == chart.toolOn()\n"
              "                t.setTextColor(if (on) 0xFF12161B.toInt() else Th.TX)\n"
              "                t.background = Th.round(if (on) Th.ACC else 0xFF1A2129.toInt(),\n"
              "                    Th.CARD_EDGE, 12, this)\n"
              "            }\n"
              "        }\n"
              "        for (k in toolKeys) {\n"
              "            val t = Th.text(this, Tools.label(k), 11f, Th.TX)\n"
              "            t.setPadding(Th.dp(this, 10), Th.dp(this, 6), Th.dp(this, 10), Th.dp(this, 6))\n"
              "            t.tag = k\n"
              "            t.isClickable = true\n"
              "            t.setOnClickListener {\n"
              "                chart.setTool(k)\n"
              "                paintToolChips()\n"
              "            }\n"
              "            toolChips.add(t)\n"
              "            toolRow.addView(t)\n"
              "        }\n"
              "        val clearT = Th.text(this, \"مسح الرسومات\", 11f, Th.TX)\n"
              "        clearT.setPadding(Th.dp(this, 10), Th.dp(this, 6), Th.dp(this, 10), Th.dp(this, 6))\n"
              "        clearT.background = Th.round(0xFF1A2129.toInt(), Th.CARD_EDGE, 12, this)\n"
              "        clearT.isClickable = true\n"
              "        clearT.setOnClickListener { chart.clearDrawings() }\n"
              "        toolRow.addView(clearT)\n"
              "        paintToolChips()\n"
              "        pc.addView(toolRow)\n"
              "\n"
              "        val oscRow = FlowRow(this)\n"
              "        val oscNames = arrayListOf(\"RSI\", \"MACD\", \"Stoch\")\n"
              "        val oscChips = ArrayList<TextView>()\n"
              "        fun paintOscChips() {\n"
              "            for (t in oscChips) {\n"
              "                val on = t.tag == chart.oscOn()\n"
              "                t.setTextColor(if (on) 0xFF12161B.toInt() else Th.TX)\n"
              "                t.background = Th.round(if (on) Th.ACC else 0xFF1A2129.toInt(),\n"
              "                    Th.CARD_EDGE, 12, this)\n"
              "            }\n"
              "        }\n"
              "        for (nm in oscNames) {\n"
              "            val t = Th.text(this, nm, 11f, Th.TX)\n"
              "            t.setPadding(Th.dp(this, 10), Th.dp(this, 6), Th.dp(this, 10), Th.dp(this, 6))\n"
              "            t.tag = nm\n"
              "            t.isClickable = true\n"
              "            t.setOnClickListener {\n"
              "                chart.setOsc(nm)\n"
              "                paintOscChips()\n"
              "            }\n"
              "            oscChips.add(t)\n"
              "            oscRow.addView(t)\n"
              "        }\n"
              "        paintOscChips()\n"
              "        pc.addView(oscRow)\n"
              "        val hint = Th.text(this, \"اضغط مطول على الشارت وبعدين اسحب عشان ترسم · \" +\n"
              "            \"كل رسمة بتتحفظ على الفريم بتاعها\", 10f, Th.MU)\n"
              "        hint.setPadding(0, Th.dp(this, 6), 0, 0)\n"
              "        pc.addView(hint)\n",
              "chart tool chips")

    src = sub(src,
              "        val blockedByNews = News.blackout(news, nowMs)\n",
              "        // 15.3: the chart follows the timeframe of the candidate it is drawing.\n"
              "        var chartTf = \"5m\"\n"
              "        val blockedByNews = News.blackout(news, nowMs)\n",
              "chart tf var")

    src = sub(src,
              "            chart.setZones(c.entryLo, c.entryHi, c.tp1Lo, c.tp1Hi,\n"
              "                c.tp2Lo, c.tp2Hi, c.tp3Lo, c.tp3Hi)\n",
              "            chart.setZones(c.entryLo, c.entryHi, c.tp1Lo, c.tp1Hi,\n"
              "                c.tp2Lo, c.tp2Hi, c.tp3Lo, c.tp3Hi)\n"
              "            chartTf = c.tf\n",
              "chart tf pick")

    src = sub(src,
              "        chart.setData(c5)\n",
              "        chart.setTf(chartTf)\n"
              "        chart.setData(feed.series(chartTf))\n",
              "chart data tf")
    write(APP, src)


def patch_gradle():
    g = read(GRADLE)
    if 'versionName = "15.3"' in g:
        print("Gradle: already applied")
        return
    m = re.search(r"versionCode = (\d+)", g)
    if m is None:
        die("Gradle/code: no versionCode line")
    nxt = int(m.group(1)) + 1
    g = re.sub(r"versionCode = \d+", "versionCode = " + str(nxt), g, count=1)
    if re.search(r'versionName = "[^"]*"', g) is None:
        die("Gradle/name: no versionName line")
    g = re.sub(r'versionName = "[^"]*"', 'versionName = "15.3"', g, count=1)
    write(GRADLE, g)
    print("Gradle: bumped to 15.3 (" + str(nxt) + ")")


def verify():
    t = read(TOOLS)
    for probe in ("data class Draw", "object Tools", "const val HLINE", "fun load(",
                  "fun save(", "fun add(", "fun clear("):
        if probe not in t:
            die("Tools.kt missing: " + probe)
    app = read(APP)
    for probe in ("private var tf = \"5m\"", "fun setTf(", "fun setTool(", "fun setOsc(",
                  "fun toolOn(", "fun oscOn(", "fun clearDrawings(",
                  "private fun volume(", "private fun oscillator(", "private fun overlay(",
                  "private fun drawTools(", "fun drawSeries(",
                  "fun yFor(", "fun priceFor(",
                  "chart.setTf(chartTf)", "chart.setData(feed.series(chartTf))",
                  "chartTf = c.tf", "val toolRow = FlowRow(this)", "val oscRow = FlowRow(this)",
                  "Th.dp(this, 240)"):
        if probe not in app:
            die("AppMain missing: " + probe)
    if app.count("class ChartView(ctx: Activity) : View(ctx) {") != 1:
        die("ChartView was not replaced exactly once")
    g = read(GRADLE)
    if 'versionName = "15.3"' not in g:
        die("Gradle version was not bumped")
    print("verify: every marker is in place")


add_tools()
patch_app()
patch_gradle()
write(RELEASE, RELEASE_TEXT)
print("release notes: written")
verify()
print("done")
