package ai.goldintel

import org.json.JSONArray
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

/** Economic calendar from a free public feed (no key). Only the events that
 *  matter for gold are kept: high impact, USD or all-currency. Nothing is
 *  invented; when the feed is unreachable the app says so. */
object News {

    private const val URL = "https://nfs.faireconomy.media/ff_calendar_thisweek.json"

    data class Event(val title: String, val country: String, val at: Long,
                     val impact: String, val forecast: String, val previous: String)

    private fun parseTs(raw: String): Long? {
        return try {
            val core = raw.substring(0, 19)
            val fmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US)
            fmt.timeZone = TimeZone.getTimeZone("UTC")
            val base = fmt.parse(core)?.time ?: return null
            var offsetMin = 0
            val tail = raw.substring(19)
            if (tail.length >= 6) {
                val sign = if (tail[0] == '-') -1 else 1
                val hh = tail.substring(1, 3).toIntOrNull() ?: 0
                val mm = tail.substring(4, 6).toIntOrNull() ?: 0
                offsetMin = sign * (hh * 60 + mm)
            }
            base - offsetMin * 60000L
        } catch (e: Exception) {
            null
        }
    }

    fun load(): List<Event> {
        val out = ArrayList<Event>()
        try {
            val arr = JSONArray(Net.get(URL))
            var i = 0
            while (i < arr.length()) {
                val o = arr.getJSONObject(i)
                val impact = o.optString("impact", "")
                val country = o.optString("country", "")
                if (impact == "High" && (country == "USD" || country == "All")) {
                    val ts = parseTs(o.optString("date", ""))
                    if (ts != null) {
                        out.add(Event(o.optString("title", ""), country, ts, impact,
                            o.optString("forecast", ""), o.optString("previous", "")))
                    }
                }
                i = i + 1
            }
        } catch (e: Exception) {
            return out
        }
        out.sortBy { it.at }
        return out
    }

    /** The event whose window we are inside right now, if any. */
    fun blackout(events: List<Event>, now: Long, minutes: Int = 45): Event? {
        for (e in events) {
            val diff = e.at - now
            if (diff <= minutes * 60000L && diff >= -minutes * 60000L) return e
        }
        return null
    }

    fun next(events: List<Event>, now: Long, count: Int = 4): List<Event> =
        events.filter { it.at >= now - 15 * 60000L }.take(count)

    fun whenText(atMs: Long): String {
        val f = SimpleDateFormat("dd/MM HH:mm", Locale.US)
        f.timeZone = TimeZone.getTimeZone("Africa/Cairo")
        return f.format(java.util.Date(atMs))
    }

    fun text(events: List<Event>, now: Long): String {
        if (events.isEmpty()) return "تقويم الأخبار مش متاح دلوقتي"
        val b = blackout(events, now)
        val sb = StringBuilder()
        if (b != null) {
            sb.append("⛔ نافذة أخبار: ").append(b.title).append(" - ")
            sb.append(whenText(b.at)).append(" (بتوقيت القاهرة)\n")
            sb.append("ممنوع إصدار توصية قبل/بعد الخبر بـ 45 دقيقة\n\n")
        }
        sb.append("أخبار مؤثرة قادمة (بتوقيت القاهرة):\n")
        val list = next(events, now)
        if (list.isEmpty()) sb.append("مفيش أخبار قوية باقي الأسبوع")
        for (e in list) {
            sb.append("• ").append(whenText(e.at)).append("  ").append(e.title)
            sb.append("  (توقع ").append(if (e.forecast.isEmpty()) "—" else e.forecast)
            sb.append(" / سابق ").append(if (e.previous.isEmpty()) "—" else e.previous).append(")\n")
        }
        return sb.toString()
    }
}
