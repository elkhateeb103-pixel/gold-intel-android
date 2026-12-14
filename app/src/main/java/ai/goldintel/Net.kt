package ai.goldintel

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** Market data. Every failure is reported as a readable reason; nothing is
 *  filled in or guessed when the source refuses. */
object Net {

    private const val UA = "Mozilla/5.0 (Linux; Android 13; SM-G991B) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"
    private val HOSTS = listOf("https://query2.finance.yahoo.com", "https://query1.finance.yahoo.com")

    private fun once(url: String): String {
        val k = URL(url).openConnection() as HttpURLConnection
        k.instanceFollowRedirects = true
        k.connectTimeout = 20000
        k.readTimeout = 20000
        k.setRequestProperty("User-Agent", UA)
        k.setRequestProperty("Accept", "application/json,text/plain,*/*")
        k.setRequestProperty("Accept-Language", "en-US,en;q=0.9")
        try {
            val code = k.responseCode
            if (code < 200 || code > 299) {
                var body = ""
                try {
                    val es = k.errorStream
                    if (es != null) body = es.bufferedReader().use { it.readText() }
                } catch (e: Exception) {
                    body = ""
                }
                if (body.length > 120) body = body.substring(0, 120)
                throw RuntimeException("HTTP " + code + " " + body)
            }
            return k.inputStream.bufferedReader().use { it.readText() }
        } finally {
            k.disconnect()
        }
    }

    fun get(url: String): String {
        var last = "فشل غير معروف"
        var i = 0
        while (i < 2) {
            try {
                return once(url)
            } catch (e: Exception) {
                last = e.message ?: "فشل غير معروف"
                try {
                    Thread.sleep(800)
                } catch (x: InterruptedException) {
                    x.printStackTrace()
                }
            }
            i = i + 1
        }
        throw RuntimeException(last)
    }

    private fun parse(json: String): List<C> {
        val j = JSONObject(json)
        val chart = j.optJSONObject("chart")
        if (chart == null) throw RuntimeException("رد غير متوقع من المصدر")
        val rawErr = chart.opt("error")
        if (rawErr != null && rawErr.toString() != "null") {
            throw RuntimeException("المصدر رفض الطلب: " + rawErr.toString())
        }
        val results = chart.optJSONArray("result")
        if (results == null || results.length() == 0) throw RuntimeException("المصدر رجع بدون بيانات")
        val r = results.getJSONObject(0)
        val ts = r.getJSONArray("timestamp")
        val q = r.getJSONObject("indicators").getJSONArray("quote").getJSONObject(0)
        val o = q.getJSONArray("open")
        val h = q.getJSONArray("high")
        val l = q.getJSONArray("low")
        val c = q.getJSONArray("close")
        val vol = q.optJSONArray("volume")
        val out = ArrayList<C>()
        var i = 0
        while (i < ts.length()) {
            if (!o.isNull(i) && !h.isNull(i) && !l.isNull(i) && !c.isNull(i)) {
                var v = 0.0
                if (vol != null && !vol.isNull(i)) v = vol.getDouble(i)
                out.add(C(ts.getLong(i) * 1000L, o.getDouble(i), h.getDouble(i), l.getDouble(i), c.getDouble(i), v))
            }
            i = i + 1
        }
        return out
    }

    fun candles(tf: String, rng: String): List<C> {
        val iv = if (tf == "1h") "60m" else tf
        val path = "/v8/finance/chart/GC=F?interval=" + iv + "&range=" + rng
        var last = "فشل غير معروف"
        for (h in HOSTS) {
            try {
                val list = parse(get(h + path))
                if (list.isEmpty()) throw RuntimeException("المصدر رجع صفر شموع")
                return list
            } catch (e: Exception) {
                last = e.message ?: "فشل"
            }
        }
        throw RuntimeException(last)
    }

    fun spot(): Double? {
        return try {
            JSONObject(get("https://api.gold-api.com/price/XAU")).getDouble("price")
        } catch (e: Exception) {
            null
        }
    }

    fun test(): String {
        val sb = StringBuilder()
        val s = spot()
        if (s == null) sb.append("سبوت: فشل") else sb.append("سبوت: " + fmt(s) + " ✓")
        sb.append("\n")
        try {
            val c = candles("5m", "5d")
            sb.append("شموع 5m: " + c.size + " شمعة ✓ آخر " + fmt(c[c.size - 1].c))
        } catch (e: Exception) {
            sb.append("شموع 5m: فشل - " + (e.message ?: ""))
        }
        return sb.toString()
    }
}
