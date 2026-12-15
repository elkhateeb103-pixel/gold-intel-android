package ai.goldintel

import kotlin.math.abs

/**
 * 11.0: the geometry the chart draws. Every value here is read from the candles on screen with
 * the same 3-bar pivot rule and the same pattern conditions the text analysis already uses, so
 * what is drawn on the candles matches what the cards say. Nothing here scores, filters or
 * predicts: it only turns the swings and the formations into lines and labels.
 */
object Anno {

    /** One swing point from the 3-bar rule: index in the candles shown, its price, high or low. */
    data class Swing(val i: Int, val price: Double, val high: Boolean)

    /** A segment in chart space: a candle index and a price at each end. */
    data class Seg(val x1: Int, val p1: Double, val x2: Int, val p2: Double)

    /** One detected formation: its boundary lines and the short name printed by them. */
    data class Shape(val name: String, val segs: List<Seg>, val labelX: Int, val labelPrice: Double)

    /** The most recent break of structure: the candle that closed past the swing. */
    data class Bos(val i: Int, val price: Double, val up: Boolean)

    data class Marks(
        val highs: List<Swing>,
        val lows: List<Swing>,
        val resist: Double,
        val support: Double,
        val trend: String,
        val trendHighs: Seg?,
        val trendLows: Seg?,
        val shapes: List<Shape>,
        val bos: Bos?
    )

    private const val LEFT = 3
    private const val KEEP = 6

    fun build(cs: List<C>): Marks {
        val n = cs.size
        if (n < 12) {
            return Marks(emptyList(), emptyList(), Double.NaN, Double.NaN, "", null, null,
                emptyList(), null)
        }
        val all = pivots(cs, LEFT)
        val highs = ArrayList<Swing>()
        val lows = ArrayList<Swing>()
        for (s in all) {
            if (s.high) highs.add(s) else lows.add(s)
        }
        val hi6 = tail(highs)
        val lo6 = tail(lows)
        val last = cs[n - 1].c
        val xr = n - 1

        var resist = Double.NaN
        var gap = Double.MAX_VALUE
        for (s in hi6) {
            if (s.price > last && s.price - last < gap) {
                gap = s.price - last
                resist = s.price
            }
        }
        var support = Double.NaN
        gap = Double.MAX_VALUE
        for (s in lo6) {
            if (s.price < last && last - s.price < gap) {
                gap = last - s.price
                support = s.price
            }
        }

        var trend = ""
        var trendHighs: Seg? = null
        var trendLows: Seg? = null
        if (highs.size >= 2 && lows.size >= 2) {
            val h1 = highs[highs.size - 2]
            val h2 = highs[highs.size - 1]
            val l1 = lows[lows.size - 2]
            val l2 = lows[lows.size - 1]
            if (h2.i > h1.i && l2.i > l1.i) {
                val dh = h2.price - h1.price
                val dl = l2.price - l1.price
                if (dh > 0.0 && dl > 0.0) trend = "up"
                if (dh < 0.0 && dl < 0.0) trend = "down"
                if (trend.isNotEmpty()) {
                    trendHighs = Seg(h1.i, h1.price, xr, extend(h1, h2, xr))
                    trendLows = Seg(l1.i, l1.price, xr, extend(l1, l2, xr))
                }
            }
        }

        val a = atrOf(cs)
        val shapes = if (a.isNaN() || a <= 0.0) ArrayList<Shape>() else formations(cs, highs, lows, a)

        var bos: Bos? = null
        if (highs.isNotEmpty()) {
            val idx = highs[highs.size - 1].i
            var q = idx + 1
            while (q < n) {
                if (cs[q].c > cs[idx].h) {
                    bos = Bos(q, cs[idx].h, true)
                    break
                }
                q = q + 1
            }
        }
        if (bos == null && lows.isNotEmpty()) {
            val idx = lows[lows.size - 1].i
            var q = idx + 1
            while (q < n) {
                if (cs[q].c < cs[idx].l) {
                    bos = Bos(q, cs[idx].l, false)
                    break
                }
                q = q + 1
            }
        }

        return Marks(hi6, lo6, resist, support, trend, trendHighs, trendLows, shapes, bos)
    }

    private fun tail(src: List<Swing>): List<Swing> {
        if (src.size <= KEEP) return ArrayList(src)
        return ArrayList(src.subList(src.size - KEEP, src.size))
    }

    /** The same 3-bar pivot rule the text analysis uses: a bar higher than the three on each side. */
    private fun pivots(cs: List<C>, left: Int): List<Swing> {
        val out = ArrayList<Swing>()
        val n = cs.size
        var k = left
        while (k < n - left) {
            var hh = true
            var ll = true
            var j = k - left
            while (j <= k + left) {
                if (j != k) {
                    if (cs[j].h >= cs[k].h) hh = false
                    if (cs[j].l <= cs[k].l) ll = false
                }
                j = j + 1
            }
            if (hh) out.add(Swing(k, cs[k].h, true))
            if (ll) out.add(Swing(k, cs[k].l, false))
            k = k + 1
        }
        return out
    }

    /** The price of the straight line through two swings, read at candle x. */
    private fun extend(a: Swing, b: Swing, x: Int): Double {
        if (b.i == a.i) return b.price
        val slope = (b.price - a.price) / (b.i - a.i).toDouble()
        return a.price + slope * (x - a.i)
    }

    private fun atrOf(cs: List<C>): Double {
        val n = cs.size
        val h = DoubleArray(n) { cs[it].h }
        val l = DoubleArray(n) { cs[it].l }
        val c = DoubleArray(n) { cs[it].c }
        return Ind.last(Ind.atr(h, l, c, 14))
    }

    /**
     * The boundaries of every formation the text analysis can name, from its own swing pivots and
     * its own tolerances. Each shape carries the lines to draw and where its short name sits.
     */
    private fun formations(cs: List<C>, highs: List<Swing>, lows: List<Swing>, a: Double): List<Shape> {
        val out = ArrayList<Shape>()
        val n = cs.size
        val xr = n - 1
        val tol = 0.25 * a
        val flat = 0.15 * a

        if (highs.size >= 2) {
            val p = highs[highs.size - 2]
            val q = highs[highs.size - 1]
            if (abs(p.price - q.price) <= tol && q.i - p.i >= 5) {
                var neck = Double.NaN
                for (s in lows) {
                    if (s.i > p.i && s.i < q.i && (neck.isNaN() || s.price < neck)) neck = s.price
                }
                if (!neck.isNaN()) {
                    val top = (p.price + q.price) / 2.0
                    val segs = ArrayList<Seg>()
                    segs.add(Seg(p.i, top, xr, top))
                    segs.add(Seg(q.i, neck, xr, neck))
                    out.add(Shape("قمة مزدوجة", segs, q.i, top))
                }
            }
        }
        if (lows.size >= 2) {
            val p = lows[lows.size - 2]
            val q = lows[lows.size - 1]
            if (abs(p.price - q.price) <= tol && q.i - p.i >= 5) {
                var neck = Double.NaN
                for (s in highs) {
                    if (s.i > p.i && s.i < q.i && (neck.isNaN() || s.price > neck)) neck = s.price
                }
                if (!neck.isNaN()) {
                    val bot = (p.price + q.price) / 2.0
                    val segs = ArrayList<Seg>()
                    segs.add(Seg(p.i, bot, xr, bot))
                    segs.add(Seg(q.i, neck, xr, neck))
                    out.add(Shape("قاع مزدوج", segs, q.i, bot))
                }
            }
        }

        if (highs.size >= 3) {
            val l = highs[highs.size - 3]
            val m = highs[highs.size - 2]
            val r = highs[highs.size - 1]
            var between = 0
            var neck = Double.NaN
            for (s in lows) {
                if (s.i > l.i && s.i < r.i) {
                    between = between + 1
                    if (neck.isNaN() || s.price < neck) neck = s.price
                }
            }
            if (m.price > l.price && m.price > r.price && abs(l.price - r.price) <= 1.5 * tol &&
                between >= 2 && !neck.isNaN()) {
                val segs = ArrayList<Seg>()
                segs.add(Seg(l.i, l.price, m.i, m.price))
                segs.add(Seg(m.i, m.price, r.i, r.price))
                segs.add(Seg(l.i, neck, xr, neck))
                out.add(Shape("رأس وكتفين", segs, r.i, neck))
            }
        }

        if (highs.size >= 2 && lows.size >= 2) {
            val h1 = highs[highs.size - 2]
            val h2 = highs[highs.size - 1]
            val l1 = lows[lows.size - 2]
            val l2 = lows[lows.size - 1]
            if (h2.i > h1.i && l2.i > l1.i) {
                val dh = (h2.price - h1.price) / (h2.i - h1.i).toDouble()
                val dl = (l2.price - l1.price) / (l2.i - l1.i).toDouble()
                var name = ""
                if (h2.price < h1.price && l2.price > l1.price) name = "مثلث متقارب"
                else if (abs(h2.price - h1.price) <= tol && l2.price > l1.price) name = "مثلث صاعد"
                else if (abs(l2.price - l1.price) <= tol && h2.price < h1.price) name = "مثلث هابط"
                else if (dh > 0.0 && dl > 0.0 && abs(dh - dl) <= flat) name = "قناة صاعدة"
                else if (dh < 0.0 && dl < 0.0 && abs(dh - dl) <= flat) name = "قناة هابطة"
                else if (dh > 0.0 && dl > 0.0 && dl - dh > flat) name = "وتد صاعد"
                else if (dh < 0.0 && dl < 0.0 && dl - dh > flat) name = "وتد هابط"
                if (name.isNotEmpty()) {
                    val segs = ArrayList<Seg>()
                    segs.add(Seg(h1.i, h1.price, xr, extend(h1, h2, xr)))
                    segs.add(Seg(l1.i, l1.price, xr, extend(l1, l2, xr)))
                    out.add(Shape(name, segs, xr, h2.price))
                }
            }
        }

        if (highs.size >= 3) {
            val a1 = highs[highs.size - 3]
            val a2 = highs[highs.size - 2]
            val a3 = highs[highs.size - 1]
            if (abs(a1.price - a2.price) <= tol && abs(a2.price - a3.price) <= tol &&
                a3.i - a1.i >= 8) {
                var neck = Double.NaN
                for (s in lows) {
                    if (s.i > a1.i && s.i < a3.i && (neck.isNaN() || s.price < neck)) neck = s.price
                }
                if (!neck.isNaN()) {
                    val top = (a1.price + a2.price + a3.price) / 3.0
                    val segs = ArrayList<Seg>()
                    segs.add(Seg(a1.i, top, xr, top))
                    segs.add(Seg(a1.i, neck, xr, neck))
                    out.add(Shape("قمة ثلاثية", segs, a3.i, top))
                }
            }
        }
        if (lows.size >= 3) {
            val a1 = lows[lows.size - 3]
            val a2 = lows[lows.size - 2]
            val a3 = lows[lows.size - 1]
            if (abs(a1.price - a2.price) <= tol && abs(a2.price - a3.price) <= tol &&
                a3.i - a1.i >= 8) {
                var neck = Double.NaN
                for (s in highs) {
                    if (s.i > a1.i && s.i < a3.i && (neck.isNaN() || s.price > neck)) neck = s.price
                }
                if (!neck.isNaN()) {
                    val bot = (a1.price + a2.price + a3.price) / 3.0
                    val segs = ArrayList<Seg>()
                    segs.add(Seg(a1.i, bot, xr, bot))
                    segs.add(Seg(a1.i, neck, xr, neck))
                    out.add(Shape("قاع ثلاثي", segs, a3.i, bot))
                }
            }
        }

        if (n >= 40) {
            var boxHi = cs[n - 31].h
            var boxLo = cs[n - 31].l
            var k = n - 31
            while (k < n - 1) {
                if (cs[k].h > boxHi) boxHi = cs[k].h
                if (cs[k].l < boxLo) boxLo = cs[k].l
                k = k + 1
            }
            if (boxHi - boxLo <= 3.0 * a && boxHi - boxLo >= 0.8 * a) {
                val segs = ArrayList<Seg>()
                segs.add(Seg(n - 31, boxHi, xr, boxHi))
                segs.add(Seg(n - 31, boxLo, xr, boxLo))
                out.add(Shape("نطاق أفقي", segs, xr, boxHi))
            }
        }

        if (n >= 24) {
            val move = cs[n - 6].c - cs[n - 16].c
            var cHi = cs[n - 5].h
            var cLo = cs[n - 5].l
            var k = n - 5
            while (k < n) {
                if (cs[k].h > cHi) cHi = cs[k].h
                if (cs[k].l < cLo) cLo = cs[k].l
                k = k + 1
            }
            if (abs(move) >= 2.5 * a && cHi - cLo <= 1.2 * a) {
                val segs = ArrayList<Seg>()
                segs.add(Seg(n - 5, cHi, xr, cHi))
                segs.add(Seg(n - 5, cLo, xr, cLo))
                out.add(Shape(if (move > 0) "علم صاعد" else "علم هابط", segs, xr, cHi))
            }
            var pHi = cs[n - 3].h
            var pLo = cs[n - 3].l
            k = n - 3
            while (k < n) {
                if (cs[k].h > pHi) pHi = cs[k].h
                if (cs[k].l < pLo) pLo = cs[k].l
                k = k + 1
            }
            var pHi2 = cs[n - 8].h
            var pLo2 = cs[n - 8].l
            k = n - 8
            while (k < n - 3) {
                if (cs[k].h > pHi2) pHi2 = cs[k].h
                if (cs[k].l < pLo2) pLo2 = cs[k].l
                k = k + 1
            }
            if (abs(move) >= 2.0 * a && (pHi - pLo) < 0.75 * (pHi2 - pLo2)) {
                val segs = ArrayList<Seg>()
                segs.add(Seg(n - 3, pHi, xr, pHi))
                segs.add(Seg(n - 3, pLo, xr, pLo))
                out.add(Shape("علم مثلث", segs, xr, pHi))
            }
        }

        return out
    }
}
