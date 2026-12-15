package ai.goldintel

/**
 * 15.2: the timeframes, and the two that are built from the ones the app already reads.
 *
 * Nothing here invents a bar. A 4h bar is the open of the first hour in its bucket, the highest
 * high, the lowest low, the close of the last hour and the summed volume; a bucket with no hour
 * in it does not exist. The same rule builds the day from the daily series that is already
 * cached on the device, so neither costs a second source.
 */
object Tf {

    /** Every timeframe the app reads, in the order the page lists them. */
    val LIST = arrayListOf("1m", "5m", "15m", "30m", "1h", "4h", "1d")

    fun label(tf: String): String = when (tf) {
        "1m" -> "دقيقة"
        "5m" -> "5 دقايق"
        "15m" -> "15 دقيقة"
        "30m" -> "30 دقيقة"
        "1h" -> "ساعة"
        "4h" -> "4 ساعات"
        else -> "يومي"
    }

    fun minutes(tf: String): Int = when (tf) {
        "1m" -> 1
        "15m" -> 15
        "30m" -> 30
        "1h" -> 60
        "4h" -> 240
        "1d" -> 1440
        else -> 5
    }

    /** One bar of this timeframe, in milliseconds. */
    fun barMs(tf: String): Long = minutes(tf).toLong() * 60000L

    /** Bars of n times the base timeframe, built only from the base bars themselves. */
    fun resample(cs: List<C>, n: Int): List<C> {
        if (n <= 1 || cs.isEmpty()) return ArrayList(cs)
        val span = 3600000L * n
        val out = ArrayList<C>()
        var i = 0
        while (i < cs.size) {
            val bucket = cs[i].t / span
            var o = cs[i].o
            var h = cs[i].h
            var l = cs[i].l
            var c = cs[i].c
            var v = cs[i].v
            var j = i + 1
            while (j < cs.size && cs[j].t / span == bucket) {
                if (cs[j].h > h) h = cs[j].h
                if (cs[j].l < l) l = cs[j].l
                c = cs[j].c
                v = v + cs[j].v
                j = j + 1
            }
            out.add(C(bucket * span, o, h, l, c, v))
            i = j
        }
        return out
    }
}
