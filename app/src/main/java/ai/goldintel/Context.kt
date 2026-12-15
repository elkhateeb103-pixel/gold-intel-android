package ai.goldintel

/** Dollar, US 10-year yield and silver, as context for gold. Real series, same
 *  provider as the candles, and only used when both sides load. */
object Ctx {

    data class Trend(val name: String, val last: Double, val pctChange: Double, val dir: String,
                     val symbol: String = "")

    private fun trendOf(symbol: String, name: String): Trend? {
        return try {
            val cs = Net.candlesFor(symbol, "1d", "1mo")
            if (cs.size < 6) return null
            val last = cs[cs.size - 1].c
            val base = cs[cs.size - 6].c
            if (base == 0.0) return null
            val pct = (last - base) / base * 100.0
            val dir = when {
                pct > 0.4 -> "صاعد"
                pct < -0.4 -> "هابط"
                else -> "جانبي"
            }
            Trend(name, last, pct, dir, symbol)
        } catch (e: Exception) {
            null
        }
    }

    /** The dollar and the yield only: what the context card shows. */
    fun read(): List<Trend> = readFull().filter { it.symbol != "SI=F" }

    /** The dollar, the yield and silver: the same daily series the guards already read,
     *  kept together so the correlation line costs no extra call. */
    fun readFull(): List<Trend> {
        val out = ArrayList<Trend>()
        val dxy = trendOf("DX-Y.NYB", "الدولار DXY")
        if (dxy != null) out.add(dxy)
        val tnx = trendOf("^TNX", "عائد 10 سنوات")
        if (tnx != null) out.add(tnx)
        val si = trendOf("SI=F", "الفضة SI=F")
        if (si != null) out.add(si)
        return out
    }

    fun text(list: List<Trend>): String {
        if (list.isEmpty()) return "السياق: بيانات الدولار والعائد غير متاحة الآن"
        val sb = StringBuilder("السياق: ")
        for (t in list) {
            sb.append(t.name).append(" ").append(t.dir)
            sb.append(" (").append(String.format(java.util.Locale.US, "%.2f", t.pctChange)).append("%)\n")
        }
        sb.append("قاعدة: دولار صاعد أو عائد صاعد = ضغط على الذهب، والعكس")
        return sb.toString()
    }
}
