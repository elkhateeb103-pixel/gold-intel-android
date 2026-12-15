# 11.0 patch: the analysis draws itself on the chart.
# Swing points with their prices, the nearest support and resistance, the two trendlines, the
# boundaries of every detected formation with its short name, the last break of structure, and a
# chip on the entry line with the direction and the score - all behind one toggle that is
# remembered across restarts.
# The workflow applies this, builds the APK, commits the patched sources and publishes it.
# Every anchor must match exactly once; if one does not, the script stops before building.
import io
import sys

APP = "app/src/main/java/ai/goldintel/AppMain.kt"
GRADLE = "app/build.gradle.kts"

CHART_HEAD = "class ChartView(ctx: Activity) : View(ctx) {"
CHART_TAIL = "/** Chips that flow onto as many lines as they need; nothing is cut. */"

NEW_CHART = r'''class ChartView(ctx: Activity) : View(ctx) {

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

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (data.size < 2) return
        val w = width.toFloat()
        val hh = height.toFloat()
        if (w <= 0f || hh <= 0f) return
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
        if (a != null) {
            drawBounds(canvas, w, hh, lo, span, slot, a)
            drawLevels(canvas, w, hh, lo, span, a)
            drawTrend(canvas, w, hh, lo, span, slot, a)
            drawSwings(canvas, w, hh, lo, span, slot, a)
            drawBos(canvas, w, hh, lo, span, slot, a)
        }
        level(canvas, w, hh, lo, span, sEntry, Th.ACC, "E")
        level(canvas, w, hh, lo, span, sStop, Th.DN, "SL")
        level(canvas, w, hh, lo, span, sTp1, Th.UP, "TP1")
        level(canvas, w, hh, lo, span, sTp2, Th.UP, "TP2")
        level(canvas, w, hh, lo, span, sTp3, Th.UP, "TP3")
        if (a != null) drawChip(canvas, w, hh, lo, span)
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

    private fun level(canvas: Canvas, w: Float, hgt: Float, lo: Double, span: Double,
                      v: Double?, color: Int, name: String) {
        if (v == null || v.isNaN()) return
        val y = (hgt * (1.0 - (v - lo) / span)).toFloat()
        if (y < 0f || y > hgt) return
        dash.color = color
        canvas.drawLine(0f, y, w, y, dash)
        tag.color = color
        canvas.drawText(name + " " + fmt(v), 4f * dens, y - 3f * dens, tag)
    }

    private fun yv(price: Double, lo: Double, span: Double, hgt: Float): Float {
        return (hgt * (1.0 - (price - lo) / span)).toFloat()
    }

    companion object {
        const val K_ANALYSIS = "chart_analysis_on"
    }
}'''

CHART_BUTTON = (
    "        pc.addView(chart, clp)\n"
    "        chartToggle = Th.action(this, \"إظهار التحليل على الشارت\")\n"
    "        chartToggle.setOnClickListener {\n"
    "            chart.showAnalysis = !chart.showAnalysis\n"
    "            paintChartToggle()\n"
    "        }\n"
    "        pc.addView(chartToggle)\n"
    "        paintChartToggle()\n"
)

TOGGLE_FUN = (
    "    /** The toggle reads its own state: accent while the layers are on, muted while they are off. */\n"
    "    private fun paintChartToggle() {\n"
    "        chartToggle.setTextColor(if (chart.showAnalysis) Th.ACC else Th.MU)\n"
    "    }\n"
    "\n"
)


def die(msg):
    sys.exit("PATCH FAILED: " + msg)


def read(p):
    with io.open(p, encoding="utf-8") as f:
        return f.read()


def write(p, s):
    with io.open(p, "w", encoding="utf-8", newline="\n") as f:
        f.write(s)


def one(src, old, new, tag):
    n = src.count(old)
    if n != 1:
        die(tag + ": expected 1 match, found " + str(n))
    return src.replace(old, new)


src = read(APP)
if "K_ANALYSIS" in src:
    print("AppMain: already applied")
else:
    if CHART_HEAD not in src:
        die("ChartView head not found")
    if CHART_TAIL not in src:
        die("ChartView tail marker not found")
    start = src.index(CHART_HEAD)
    end = src.index(CHART_TAIL)
    if end <= start:
        die("ChartView markers out of order")
    src = src[:start] + NEW_CHART + "\n\n" + src[end:]
    src = one(src, "import android.content.ClipData\n",
              "import android.content.ClipData\nimport android.content.Context\n", "import")
    src = one(src, "    private lateinit var chart: ChartView\n",
              "    private lateinit var chart: ChartView\n    private lateinit var chartToggle: Button\n",
              "field")
    src = one(src, "        pc.addView(chart, clp)\n", CHART_BUTTON, "button")
    src = one(src, "    private fun refresh() {\n",
              TOGGLE_FUN + "    private fun refresh() {\n", "toggle")
    src = one(src, "chart.setSignal(c.entry, c.stop, c.tp1, c.tp2, c.tp3)",
              "chart.setSignal(c.entry, c.stop, c.tp1, c.tp2, c.tp3, c.dir, c.score)", "signal")
    write(APP, src)
    print("AppMain: chart annotated, toggle wired")

g = read(GRADLE)
if 'versionName = "11.0"' in g:
    print("Gradle: already applied")
else:
    g = one(g, "versionCode = 34", "versionCode = 35", "Gradle/code")
    g = one(g, 'versionName = "10.0"', 'versionName = "11.0"', "Gradle/name")
    write(GRADLE, g)
    print("Gradle: bumped to 11.0 (35)")

print("done")
