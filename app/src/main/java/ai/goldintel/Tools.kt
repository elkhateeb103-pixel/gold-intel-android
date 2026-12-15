package ai.goldintel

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
