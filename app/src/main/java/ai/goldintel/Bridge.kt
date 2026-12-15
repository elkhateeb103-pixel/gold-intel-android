package ai.goldintel

import android.content.Context
import org.json.JSONObject
import java.util.ArrayList
import java.util.Locale

/** One live tick from the owner's own MT5 terminal. */
data class Btick(val bid: Double, val ask: Double, val spread: Double, val time: Long)

/** Account figures from the bridge, in the account's own currency. */
data class Bacc(val currency: String, val balance: Double, val equity: Double, val marginFree: Double)

/**
 * The bridge the owner runs on the PC next to MetaTrader 5 (bridge/mt5_bridge.py).
 * The app reads /health, /tick, /candles and /account from it. Every number that reaches the
 * screen comes from the bridge, from the public feed or from what the owner typed: nothing is
 * estimated here, and a missing answer stays missing.
 */
object Br {

    const val PREF = "gold_intel_bridge"
    const val K_URL = "url"
    const val K_SPREADS = "spreads"
    const val SYMBOL = "XAUUSDc"

    /** The spread guard compares the current spread with the average of the last 60. */
    const val SPREAD_WINDOW = 60
    const val SPREAD_MULT = 2.0

    /** "192.168.1.20:8787" and "http://host:8787/" both become "http://host:8787". */
    fun norm(input: String): String {
        var s = input.trim()
        if (s.isEmpty()) return ""
        if (!s.startsWith("http://") && !s.startsWith("https://")) s = "http://" + s
        while (s.length > 1 && s.endsWith("/")) s = s.substring(0, s.length - 1)
        return s
    }

    fun base(ctx: Context): String {
        val p = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        return norm(p.getString(K_URL, "") ?: "")
    }

    fun save(ctx: Context, input: String) {
        val v = norm(input)
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putString(K_URL, v).apply()
    }

    private fun call(ctx: Context, path: String): JSONObject {
        val b = base(ctx)
        if (b.isEmpty()) throw RuntimeException("مفيش عنوان محفوظ للجسر")
        return JSONObject(Net.get(b + path))
    }

    /** One line, the way /health answers it. */
    fun health(ctx: Context): String {
        val j = call(ctx, "/health")
        val sb = StringBuilder()
        sb.append(if (j.optBoolean("ok", false)) "الجسر شغال" else "الجسر رد بخطأ")
        val term = j.optString("terminal", "")
        if (term.isNotEmpty()) sb.append(" · ").append(term)
        sb.append(" · ").append(if (j.optBoolean("connected", false)) "متصل" else "غير متصل")
        val cur = j.optString("currency", "")
        if (cur.isNotEmpty()) sb.append(" · ").append(cur)
        val srv = j.optString("server", "")
        if (srv.isNotEmpty()) sb.append(" · ").append(srv)
        return sb.toString()
    }

    fun tick(ctx: Context): Btick {
        val j = call(ctx, "/tick?symbol=" + SYMBOL)
        if (!j.optBoolean("ok", false)) {
            throw RuntimeException("الجسر: " + j.optString("error", "تيك مرفوض"))
        }
        val bid = j.optDouble("bid", Double.NaN)
        val ask = j.optDouble("ask", Double.NaN)
        if (bid.isNaN() || bid <= 0.0) throw RuntimeException("الجسر رجع تيك ناقص")
        var sp = ask - bid
        if (!j.isNull("spread")) sp = j.optDouble("spread", sp)
        return Btick(bid, ask, sp, j.optLong("time", System.currentTimeMillis()))
    }

    fun candles(ctx: Context, tf: String, count: Int): List<C> {
        val j = call(ctx, "/candles?symbol=" + SYMBOL + "&tf=" + tf + "&count=" + count)
        if (!j.optBoolean("ok", false)) {
            throw RuntimeException("الجسر: " + j.optString("error", "شموع مرفوضة"))
        }
        val arr = j.optJSONArray("bars")
        if (arr == null) throw RuntimeException("الجسر رجع بدون شموع")
        val out = ArrayList<C>()
        var i = 0
        while (i < arr.length()) {
            val o = arr.optJSONObject(i)
            if (o != null) {
                out.add(C(o.optLong("t", 0L), o.optDouble("o", 0.0), o.optDouble("h", 0.0),
                    o.optDouble("l", 0.0), o.optDouble("c", 0.0), o.optDouble("v", 0.0)))
            }
            i = i + 1
        }
        if (out.isEmpty()) throw RuntimeException("الجسر رجع صفر شموع")
        return out
    }

    /** Null when the bridge does not answer /account: the card then works as it did before. */
    fun account(ctx: Context): Bacc? {
        return try {
            val j = call(ctx, "/account")
            if (!j.optBoolean("ok", false)) {
                null
            } else {
                val bal = j.optDouble("balance", Double.NaN)
                if (bal.isNaN()) null
                else Bacc(j.optString("currency", ""), bal,
                    j.optDouble("equity", bal), j.optDouble("margin_free", bal))
            }
        } catch (e: Exception) {
            null
        }
    }

    // ---- spread history: the last 60 spreads, kept across restarts ----

    fun spreads(ctx: Context): ArrayList<Double> {
        val out = ArrayList<Double>()
        val raw = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getString(K_SPREADS, "") ?: ""
        if (raw.isEmpty()) return out
        for (p in raw.split(",")) {
            val v = p.trim().toDoubleOrNull()
            if (v != null && v > 0.0) out.add(v)
        }
        return out
    }

    fun avg(ctx: Context): Double {
        val h = spreads(ctx)
        if (h.isEmpty()) return Double.NaN
        var s = 0.0
        for (v in h) s = s + v
        return s / h.size
    }

    fun push(ctx: Context, v: Double) {
        if (v.isNaN() || v <= 0.0) return
        val h = spreads(ctx)
        h.add(v)
        while (h.size > SPREAD_WINDOW) h.removeAt(0)
        val sb = StringBuilder()
        var i = 0
        while (i < h.size) {
            if (i > 0) sb.append(",")
            sb.append(String.format(Locale.US, "%.3f", h[i]))
            i = i + 1
        }
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putString(K_SPREADS, sb.toString()).apply()
    }
}
