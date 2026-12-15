package ai.goldintel

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * 13.1 history: long series for backtesting and calibration, fetched once, cached in the app's
 * own files dir, and reported for exactly what they are: how many candles, from which date to
 * which date, which source answered, and when it was last refreshed.
 *
 * Nothing here fills a gap, interpolates or invents a bar. A source that fails leaves the cached
 * series exactly as it was and puts the real reason in the note. A series shorter than the
 * timeframe needs is printed as «بيانات غير كافية لهذا الفريم» instead of being used anyway.
 *
 * Sources, all free and with no key:
 *   daily   Stooq CSV for XAUUSD first, then Yahoo GC=F daily (20y)
 *   hourly  Yahoo GC=F 60m over 730d
 *   15m     Yahoo GC=F 15m over 60d
 *   5m      Yahoo GC=F 5m over 5d
 */
object Hist {

    const val PREF = "gold_intel_hist"
    private const val DIR = "hist"

    val TFS = arrayListOf("5m", "15m", "1h", "1d")

    private val memo = HashMap<String, List<C>>()
    private val lock = Any()

    fun label(tf: String): String = when (tf) {
        "5m" -> "5 دقايق"
        "15m" -> "15 دقيقة"
        "1h" -> "ساعة"
        else -> "يومي"
    }

    private fun dir(c: Context): File {
        val d = File(c.filesDir, DIR)
        if (!d.exists()) d.mkdirs()
        return d
    }

    private fun file(c: Context, tf: String): File = File(dir(c), "g" + tf + ".csv")

    private fun prefs(c: Context) = c.getSharedPreferences(PREF, Context.MODE_PRIVATE)

    private fun day(t: Long): String {
        if (t <= 0L) return "—"
        val f = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        f.timeZone = TimeZone.getDefault()
        return f.format(Date(t))
    }

    private fun stamp(t: Long): String {
        if (t <= 0L) return "—"
        val f = SimpleDateFormat("dd/MM HH:mm", Locale.US)
        f.timeZone = TimeZone.getDefault()
        return f.format(Date(t))
    }

    // ------------------------- cache on disk -------------------------

    private fun save(c: Context, tf: String, list: List<C>, src: String, note: String) {
        try {
            val sb = StringBuilder()
            var i = 0
            while (i < list.size) {
                val k = list[i]
                sb.append(k.t).append(',').append(k.o).append(',').append(k.h).append(',')
                sb.append(k.l).append(',').append(k.c).append(',').append(k.v).append('\n')
                i = i + 1
            }
            file(c, tf).writeText(sb.toString(), Charsets.UTF_8)
            val p = prefs(c).edit()
            p.putInt(tf + "_n", list.size)
            p.putLong(tf + "_from", if (list.isEmpty()) 0L else list[0].t)
            p.putLong(tf + "_to", if (list.isEmpty()) 0L else list[list.size - 1].t)
            p.putString(tf + "_src", src)
            p.putString(tf + "_note", note)
            p.putLong(tf + "_at", System.currentTimeMillis())
            p.apply()
        } catch (e: Exception) {
            val p = prefs(c).edit()
            p.putString(tf + "_note", "الحفظ على الملف فشل: " + (e.message ?: ""))
            p.apply()
        }
    }

    /** The cached series for one timeframe, straight from the disk file. Empty when there is none. */
    fun cached(c: Context, tf: String): List<C> {
        val have = synchronized(lock) { memo[tf] }
        if (have != null) return have
        val out = ArrayList<C>()
        try {
            val f = file(c, tf)
            if (f.exists()) {
                val lines = f.readLines()
                var i = 0
                while (i < lines.size) {
                    val p = lines[i].split(',')
                    i = i + 1
                    if (p.size < 6) continue
                    val t = p[0].toLongOrNull() ?: continue
                    val o = p[1].toDoubleOrNull() ?: continue
                    val h = p[2].toDoubleOrNull() ?: continue
                    val l = p[3].toDoubleOrNull() ?: continue
                    val cl = p[4].toDoubleOrNull() ?: continue
                    val v = p[5].toDoubleOrNull() ?: 0.0
                    out.add(C(t, o, h, l, cl, v))
                }
            }
        } catch (e: Exception) {
            out.clear()
        }
        synchronized(lock) { memo[tf] = out }
        return out
    }

    /** The longer of the cached series and the candles the app just loaded. */
    fun deep(c: Context, tf: String, live: List<C>): List<C> {
        val h = cached(c, tf)
        if (h.size > live.size) return h
        return live
    }

    fun count(c: Context, tf: String): Int = prefs(c).getInt(tf + "_n", 0)

    // ------------------------- when to fetch -------------------------

    /** True when at least one series has never been fetched or is more than 20 hours old. */
    fun due(c: Context): Boolean {
        var i = 0
        while (i < TFS.size) {
            val tf = TFS[i]
            val at = prefs(c).getLong(tf + "_at", 0L)
            val n = prefs(c).getInt(tf + "_n", 0)
            if (n <= 0 || at <= 0L) return true
            if (System.currentTimeMillis() - at > 20L * 3600L * 1000L) return true
            i = i + 1
        }
        return false
    }

    /**
     * Fetches every series that is due (or all of them when force), writes it to the disk cache
     * and refreshes the notes. Runs on a background thread: it never touches a view.
     */
    fun sync(c: Context, force: Boolean) {
        var i = 0
        while (i < TFS.size) {
            val tf = TFS[i]
            i = i + 1
            if (!force && !dueOne(c, tf)) continue
            try {
                val r = fetch(tf)
                if (r.list.size < 60) {
                    throw RuntimeException("السلسلة رجعت " + r.list.size + " شمعة بس")
                }
                save(c, tf, r.list, r.src, r.note)
            } catch (e: Exception) {
                val m = e.message ?: "فشل غير معروف"
                val kept = prefs(c).getInt(tf + "_n", 0)
                val p = prefs(c).edit()
                var note = "آخر محاولة فشلت: " + m
                if (kept > 0) note = note + " · المحفوظ القديم " + kept + " شمعة فضل زي ما هو"
                p.putString(tf + "_note", note)
                p.apply()
            }
        }
        synchronized(lock) {
            memo.clear()
        }
    }

    private fun dueOne(c: Context, tf: String): Boolean {
        val at = prefs(c).getLong(tf + "_at", 0L)
        val n = prefs(c).getInt(tf + "_n", 0)
        if (n <= 0 || at <= 0L) return true
        return System.currentTimeMillis() - at > 20L * 3600L * 1000L
    }

    // ------------------------- fetching -------------------------

    private class Res(val list: List<C>, val src: String, val note: String)

    private fun fetch(tf: String): Res {
        if (tf == "1d") {
            var why = ""
            try {
                val s = stooq()
                if (s.size >= 250) return Res(s, "Stooq XAUUSD", "")
                why = "Stooq رجع " + s.size + " صف"
            } catch (e: Exception) {
                why = "Stooq: " + (e.message ?: "فشل")
            }
            val y = yahoo("1d", "20y")
            return Res(y, "Yahoo GC=F", "البديل بعد " + why)
        }
        if (tf == "1h") return Res(yahoo("60m", "730d"), "Yahoo GC=F", "")
        if (tf == "15m") return Res(yahoo("15m", "60d"), "Yahoo GC=F", "")
        return Res(yahoo("5m", "5d"), "Yahoo GC=F", "")
    }

    /** Stooq's keyless daily CSV. Validated before it is used: header, count, numeric rows. */
    private fun stooq(): List<C> {
        val txt = Net.get("https://stooq.com/q/d/l/?s=xauusd&i=d")
        if (txt.trim().isEmpty()) throw RuntimeException("رد فاضي")
        val rows = txt.trim().split('\n')
        if (rows.size < 2) throw RuntimeException("رد فاضي")
        val head = rows[0]
        if (!head.contains("Date") && !head.contains("date")) {
            throw RuntimeException("مش CSV فيه عمود Date")
        }
        if (!head.contains("Close") && !head.contains("close")) {
            throw RuntimeException("مش CSV فيه عمود Close")
        }
        val f = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        f.timeZone = TimeZone.getTimeZone("UTC")
        val out = ArrayList<C>()
        var i = 1
        while (i < rows.size) {
            val p = rows[i].trim().split(',')
            i = i + 1
            if (p.size < 5) continue
            var at = 0L
            try {
                at = f.parse(p[0]).time
            } catch (e: Exception) {
                continue
            }
            if (at <= 0L) continue
            val o = p[1].toDoubleOrNull() ?: continue
            val h = p[2].toDoubleOrNull() ?: continue
            val l = p[3].toDoubleOrNull() ?: continue
            val cl = p[4].toDoubleOrNull() ?: continue
            if (cl < 100.0 || cl > 20000.0) continue
            if (h < l) continue
            out.add(C(at, o, h, l, cl, 0.0))
        }
        if (out.isEmpty()) throw RuntimeException("مفيش صفوف صالحة")
        out.sortBy { it.t }
        return out
    }

    private fun yahoo(iv: String, rng: String): List<C> {
        var last = "فشل غير معروف"
        val hosts = arrayListOf("https://query1.finance.yahoo.com", "https://query2.finance.yahoo.com")
        var h = 0
        while (h < hosts.size) {
            try {
                val url = hosts[h] + "/v8/finance/chart/GC=F?interval=" + iv + "&range=" + rng
                val list = parse(Net.get(url))
                if (list.size < 60) throw RuntimeException("ردد " + list.size + " شمعة بس")
                return list
            } catch (e: Exception) {
                last = e.message ?: "فشل"
            }
            h = h + 1
        }
        throw RuntimeException(last)
    }

    private fun parse(json: String): List<C> {
        val j = JSONObject(json)
        val ch = j.optJSONObject("chart") ?: throw RuntimeException("رد غير متوقع من المصدر")
        val err = ch.opt("error")
        if (err != null && err.toString() != "null") {
            throw RuntimeException("المصدر رفض الطلب: " + err.toString())
        }
        val res = ch.optJSONArray("result") ?: throw RuntimeException("المصدر رجع بدون بيانات")
        if (res.length() == 0) throw RuntimeException("المصدر رجع بدون بيانات")
        val r = res.getJSONObject(0)
        val ts = r.optJSONArray("timestamp") ?: throw RuntimeException("مفيش تواريخ")
        val quote = r.getJSONObject("indicators").getJSONArray("quote").getJSONObject(0)
        val o = quote.optJSONArray("open") ?: throw RuntimeException("مفيش افتتاح")
        val hh = quote.optJSONArray("high") ?: throw RuntimeException("مفيش قمة")
        val ll = quote.optJSONArray("low") ?: throw RuntimeException("مفيش قاع")
        val cc = quote.optJSONArray("close") ?: throw RuntimeException("مفيش إغلاق")
        val vv = quote.optJSONArray("volume")
        val out = ArrayList<C>()
        var i = 0
        while (i < ts.length()) {
            if (i < o.length() && i < hh.length() && i < ll.length() && i < cc.length() &&
                !o.isNull(i) && !hh.isNull(i) && !ll.isNull(i) && !cc.isNull(i)) {
                var v = 0.0
                if (vv != null && i < vv.length() && !vv.isNull(i)) v = vv.getDouble(i)
                out.add(C(ts.getLong(i) * 1000L, o.getDouble(i), hh.getDouble(i),
                    ll.getDouble(i), cc.getDouble(i), v))
            }
            i = i + 1
        }
        return out
    }

    // ------------------------- the card -------------------------

    fun card(c: Context): String {
        val p = prefs(c)
        val sb = StringBuilder()
        var i = 0
        while (i < TFS.size) {
            val tf = TFS[i]
            i = i + 1
            val n = p.getInt(tf + "_n", 0)
            sb.append(label(tf)).append(": ")
            if (n <= 0) {
                sb.append("لسه مفيش سلسلة محفوظة")
            } else {
                sb.append(n).append(" شمعة")
                sb.append(" · من ").append(day(p.getLong(tf + "_from", 0L)))
                sb.append(" لـ ").append(day(p.getLong(tf + "_to", 0L)))
                sb.append(" · ").append(p.getString(tf + "_src", "—"))
            }
            sb.append("\n   آخر تحديث ").append(stamp(p.getLong(tf + "_at", 0L)))
            val note = p.getString(tf + "_note", "")
            if (note != null && note.isNotEmpty()) sb.append(" · ").append(note)
            if (n > 0 && n < 200) sb.append("\n   بيانات غير كافية لهذا الفريم")
            sb.append("\n")
        }
        sb.append("التحديث التلقائي مرة كل ٢٤ ساعة · الشموع محفوظة في ملفات التطبيق · مفيش تعبئة فراغات ولا استقراء")
        return sb.toString()
    }
}
