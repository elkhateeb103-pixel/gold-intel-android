package ai.goldintel

/**
 * 15.0: the zones a candidate is traded from.
 *
 * A level on its own is a number nobody can fill. Every candidate now carries an entry zone and
 * one zone per target, while the stop stays a single decisive price. The width comes from the
 * candle's own ATR, never from a fixed cosmetic number: HALF_ATR of the ATR on each side of the
 * computed level. The entry zone is clipped to the nearest swing on each side, so the band sits
 * on real structure instead of hanging in the middle of nowhere.
 *
 * The midpoint is always the number the engines computed. Nothing here changes a target, a stop,
 * the score or the 0.2/0.5/1% spacing: it only says where around that number the trade lives.
 */
object Zn {

    /** Half the width of a zone, in ATR. One constant for the entry and for every target. */
    const val HALF_ATR = 0.15

    data class B(val lo: Double, val hi: Double) {
        val ok: Boolean get() = !lo.isNaN() && !hi.isNaN() && hi > lo
        val mid: Double get() = (lo + hi) / 2.0
    }

    fun none(): B = B(Double.NaN, Double.NaN)

    /** The nearest swing high above the price and swing low below it, on the same 3-bar rule. */
    data class Lv(val above: Double, val below: Double)

    fun levels(cs: List<C>, price: Double): Lv {
        var above = Double.NaN
        var below = Double.NaN
        val n = cs.size
        if (n < 12 || price.isNaN()) return Lv(above, below)
        var k = 3
        while (k < n - 3) {
            var isHi = true
            var isLo = true
            var j = k - 3
            while (j <= k + 3) {
                if (j != k) {
                    if (cs[j].h >= cs[k].h) isHi = false
                    if (cs[j].l <= cs[k].l) isLo = false
                }
                j = j + 1
            }
            if (isHi && cs[k].h > price && (above.isNaN() || cs[k].h < above)) above = cs[k].h
            if (isLo && cs[k].l < price && (below.isNaN() || cs[k].l > below)) below = cs[k].l
            k = k + 1
        }
        return Lv(above, below)
    }

    /** A band of HALF_ATR on each side of the level, clipped to the nearest structure each side. */
    fun band(level: Double, atr: Double, above: Double, below: Double): B {
        if (level.isNaN() || atr.isNaN() || atr <= 0.0) return none()
        val w = HALF_ATR * atr
        var hi = level + w
        var lo = level - w
        if (!above.isNaN() && above > level && above < hi) hi = above
        if (!below.isNaN() && below < level && below > lo) lo = below
        if (!(hi > lo)) return none()
        return B(lo, hi)
    }

    /** A target zone: the same width rule on both sides, so its inner edge is a fixed price. */
    fun target(level: Double, atr: Double): B {
        if (level.isNaN() || atr.isNaN() || atr <= 0.0) return none()
        val w = HALF_ATR * atr
        return B(level - w, level + w)
    }

    /** The edge of a target zone price reaches first: the low for a buy, the high for a sell. */
    fun inner(b: B, buy: Boolean, fallback: Double): Double {
        if (!b.ok) return fallback
        return if (buy) b.lo else b.hi
    }

    /** «3718.40 – 3722.00 · الوسط 3720.20», or the single number when there is no band. */
    fun line(lo: Double, hi: Double, mid: Double): String {
        if (lo.isNaN() || hi.isNaN() || !(hi > lo)) return fmt(mid)
        return fmt(lo) + " – " + fmt(hi) + " · الوسط " + fmt(mid)
    }

    /** The same band without the word, for a list where one line carries three of them. */
    fun compact(lo: Double, hi: Double, mid: Double): String {
        if (lo.isNaN() || hi.isNaN() || !(hi > lo)) return fmt(mid)
        return fmt(lo) + " – " + fmt(hi)
    }
}
