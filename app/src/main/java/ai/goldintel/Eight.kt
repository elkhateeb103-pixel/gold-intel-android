package ai.goldintel

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import java.io.File
import java.io.FileNotFoundException
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs

/**
 * 8.0 additions. Every number here is computed from the candles the app already loaded, from a
 * stored record or from the device clock: no extra paid source, no invented value, and no
 * existing card or threshold is changed.
 */
object Eight {

    const val AUTHORITY = "ai.goldintel.files"

    private const val BAND_DXY = 0.4
    private const val BAND_TNX = 0.4
    private const val BAND_SILVER = 0.5

    fun utcHour(now: Long): Int {
        val c = Calendar.getInstance(TimeZone.getTimeZone("UTC"))
        c.timeInMillis = now
        return c.get(Calendar.HOUR_OF_DAY)
    }

    /** Item 9: 21:00-01:59 UTC is thin. Candidates still show; notifications stop. */
    fun thinHour(now: Long): Boolean {
        val h = utcHour(now)
        return h >= 21 || h < 2
    }

    fun thinLine(): String =
        "سيولة ضعيفة 21:00-01:59 UTC · التنبيهات متوقفة لحد 02:00 UTC والمرشحين لسه ظاهرين"

    // ------------------------- item 1: frame conflict -------------------------

    fun frameBias(c1h: List<C>): String =
        if (c1h.size > 60) Sig.view("1h", c1h).bias else "range"

    private fun biasAr(b: String): String = when (b) {
        "up" -> "صاعد"
        "down" -> "هابط"
        else -> "جانبي"
    }

    private fun dirAr(d: String): String = if (d == "buy") "شراء" else "بيع"

    /** A 5m candidate against the 1h bias is flagged on screen and never notified. */
    fun frameBlocked(cd: Sig.Cand, bias: String): Boolean {
        if (cd.tf != "5m") return false
        if (bias == "up" && cd.dir == "sell") return true
        if (bias == "down" && cd.dir == "buy") return true
        return false
    }

    fun frameLine(list: List<Sig.Cand>, bias: String): String {
        var buys = 0
        var sells = 0
        for (cd in list) {
            if (cd.tf != "5m") continue
            if (cd.dir == "buy") buys = buys + 1 else sells = sells + 1
        }
        if (buys == 0 && sells == 0) {
            return "تعارض فريمات: مفيش مرشحين 5m دلوقتي · 1h " + biasAr(bias)
        }
        val side = when {
            buys > 0 && sells > 0 -> "شراء وبيع"
            buys > 0 -> "شراء"
            else -> "بيع"
        }
        var clash = false
        if (bias == "up" && sells > 0) clash = true
        if (bias == "down" && buys > 0) clash = true
        if (!clash) return "الفريمات متوافقة: 5m " + side + " · 1h " + biasAr(bias)
        return "تعارض فريمات: 5m " + side + " · 1h " + biasAr(bias) +
            " · المرشح المعاكس مش هينبه"
    }

    // ------------------------- item 2: nearest key level -------------------------

    private class Swings(val highs: List<Double>, val lows: List<Double>)

    private fun swingsOf(cs: List<C>): Swings {
        val highs = ArrayList<Double>()
        val lows = ArrayList<Double>()
        val n = cs.size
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
            if (isHi) highs.add(cs[k].h)
            if (isLo) lows.add(cs[k].l)
            k = k + 1
        }
        return Swings(highs, lows)
    }

    fun levelsText(c5: List<C>, price: Double, atr: Double): String {
        if (c5.size < 20) return "أقرب مستوى: شموع 5m مش كفاية"
        if (atr.isNaN() || atr <= 0.0) return "أقرب مستوى: ATR غير متاح دلوقتي"
        val sw = swingsOf(c5)
        var above = Double.NaN
        for (h in sw.highs) if (h > price && (above.isNaN() || h < above)) above = h
        var below = Double.NaN
        for (l in sw.lows) if (l < price && (below.isNaN() || l > below)) below = l
        val sb = StringBuilder("أقرب مستوى من قمم وقيعان 5m:")
        if (above.isNaN()) {
            sb.append("\nمفيش قمة فوق السعر في الشموع المحمّلة")
        } else {
            val d = above - price
            sb.append("\nمقاومة ").append(fmt(above))
            sb.append(" · تبعد ").append(fmt(d)).append("$ · ")
            sb.append(String.format(Locale.US, "%.2f", d / atr)).append(" ATR")
        }
        if (below.isNaN()) {
            sb.append("\nمفيش قاع تحت السعر في الشموع المحمّلة")
        } else {
            val d = price - below
            sb.append("\nدعم ").append(fmt(below))
            sb.append(" · يبعد ").append(fmt(d)).append("$ · ")
            sb.append(String.format(Locale.US, "%.2f", d / atr)).append(" ATR")
        }
        return sb.toString()
    }

    // ------------------------- item 3: Asian range -------------------------

    fun asianRange(c5: List<C>, price: Double, now: Long): String {
        val dayStart = (now / 86400000L) * 86400000L
        val to = dayStart + 7L * 3600000L
        var hi = Double.NaN
        var lo = Double.NaN
        var n = 0
        for (k in c5) {
            if (k.t < dayStart || k.t >= to) continue
            n = n + 1
            if (hi.isNaN() || k.h > hi) hi = k.h
            if (lo.isNaN() || k.l < lo) lo = k.l
        }
        if (n == 0) return "نطاق آسيا: مفيش شموع 00:00-07:00 UTC النهارده لحد دلوقتي"
        val where = when {
            price > hi -> "فوق النطاق"
            price < lo -> "تحت النطاق"
            else -> "جوه النطاق"
        }
        return "نطاق آسيا 00:00-07:00 UTC: " + fmt(lo) + " - " + fmt(hi) +
            " · " + n + " شمعة · السعر " + where
    }

    // ------------------------- item 4: session countdown -------------------------

    private fun nextAt(zone: String, hour: Int, now: Long): Long {
        val c = Calendar.getInstance(TimeZone.getTimeZone(zone))
        c.timeInMillis = now
        c.set(Calendar.HOUR_OF_DAY, hour)
        c.set(Calendar.MINUTE, 0)
        c.set(Calendar.SECOND, 0)
        c.set(Calendar.MILLISECOND, 0)
        var t = c.timeInMillis
        if (t <= now) {
            c.add(Calendar.DAY_OF_MONTH, 1)
            t = c.timeInMillis
        }
        var guard = 0
        while (guard < 8) {
            val dow = c.get(Calendar.DAY_OF_WEEK)
            if (dow != Calendar.SATURDAY && dow != Calendar.SUNDAY) break
            c.add(Calendar.DAY_OF_MONTH, 1)
            t = c.timeInMillis
            guard = guard + 1
        }
        return t
    }

    private fun span(ms: Long): String {
        val mins = ms / 60000L
        if (mins <= 0L) return "دلوقتي"
        val d = mins / 1440L
        val h = (mins % 1440L) / 60L
        val m = mins % 60L
        val sb = StringBuilder("بعد ")
        if (d > 0L) sb.append(d).append(" يوم ")
        if (h > 0L) sb.append(h).append(" س ")
        sb.append(m).append(" د")
        return sb.toString()
    }

    private fun local(ms: Long): String {
        val f = SimpleDateFormat("HH:mm", Locale.US)
        f.timeZone = TimeZone.getDefault()
        return f.format(Date(ms))
    }

    fun sessionsText(now: Long): String {
        val london = nextAt("Europe/London", 8, now)
        val ny = nextAt("America/New_York", 8, now)
        val close = nextAt("America/New_York", 17, now)
        val sb = StringBuilder("الجلسات بتوقيت القاهرة من ساعة الجهاز:")
        sb.append("\nلندن تفتح ").append(local(london)).append(" · ").append(span(london - now))
        sb.append("\nنيويورك تفتح ").append(local(ny)).append(" · ").append(span(ny - now))
        sb.append("\nإغلاق اليوم ").append(local(close)).append(" · ").append(span(close - now))
        return sb.toString()
    }

    // ------------------------- item 5: correlation -------------------------

    private fun pctAr(p: Double): String {
        val word = if (p > 0) "صاعد " else if (p < 0) "هابط " else ""
        return word + String.format(Locale.US, "%.2f", abs(p)) + "%"
    }

    private fun verdict(symbol: String, pct: Double, buy: Boolean): String {
        if (pct.isNaN()) return "غير متاح"
        when (symbol) {
            "DX-Y.NYB", "^TNX" -> {
                val band = if (symbol == "^TNX") BAND_TNX else BAND_DXY
                if (pct >= band) return if (buy) "يخالف" else "يوافق"
                if (pct <= -band) return if (buy) "يوافق" else "يخالف"
                return "محايد"
            }
            "SI=F" -> {
                if (pct >= BAND_SILVER) return if (buy) "يوافق" else "يخالف"
                if (pct <= -BAND_SILVER) return if (buy) "يخالف" else "يوافق"
                return "محايد"
            }
        }
        return "غير متاح"
    }

    fun corrText(trends: List<Ctx.Trend>, pick: Sig.Cand?): String {
        if (trends.isEmpty()) return "ارتباط المرشح: بيانات الدولار والعائد والفضة غير متاحة الآن"
        if (pick == null) return "ارتباط المرشح: مفيش مرشح محفوظ تحسب عليه"
        val buy = pick.dir == "buy"
        val sb = StringBuilder("ارتباط المرشح (" + dirAr(pick.dir) + " " + pick.tf + "):")
        for (t in trends) {
            sb.append("\n").append(t.name).append(" ").append(pctAr(t.pctChange))
            sb.append(" → ").append(verdict(t.symbol, t.pctChange, buy))
        }
        return sb.toString()
    }

    // ------------------------- items 1-5 as one card -------------------------

    fun techText(list: List<Sig.Cand>, c5: List<C>, c1h: List<C>, price: Double,
                 trends: List<Ctx.Trend>, now: Long): String {
        val atr = Gd.atrOf(c5)
        val bias = frameBias(c1h)
        var pick: Sig.Cand? = null
        for (cd in list) {
            if (cd.ok) {
                pick = cd
                break
            }
        }
        if (pick == null && list.isNotEmpty()) pick = list[0]
        val sb = StringBuilder()
        sb.append(frameLine(list, bias))
        sb.append("\n\n").append(levelsText(c5, price, atr))
        sb.append("\n\n").append(asianRange(c5, price, now))
        sb.append("\n\n").append(sessionsText(now))
        sb.append("\n\n").append(corrText(trends, pick))
        return sb.toString()
    }

    // ------------------------- items 6 and 7: performance -------------------------

    private fun isHit(s: SigRec): Boolean =
        s.state == "tp1" || s.state == "tp2" || s.state == "tp3"

    private fun weekStart(now: Long): Long {
        val c = Calendar.getInstance()
        c.timeInMillis = now
        c.set(Calendar.HOUR_OF_DAY, 0)
        c.set(Calendar.MINUTE, 0)
        c.set(Calendar.SECOND, 0)
        c.set(Calendar.MILLISECOND, 0)
        var back = c.get(Calendar.DAY_OF_WEEK) - Calendar.MONDAY
        if (back < 0) back = 6
        c.add(Calendar.DAY_OF_MONTH, -back)
        return c.timeInMillis
    }

    private class Tally {
        var n = 0
        var hits = 0
        var stops = 0
        var open = 0
    }

    private fun add(t: Tally, s: SigRec) {
        t.n = t.n + 1
        if (isHit(s)) t.hits = t.hits + 1
        else if (s.state == "stop") t.stops = t.stops + 1
        else t.open = t.open + 1
    }

    private fun rateText(t: Tally): String {
        if (t.n == 0) return "مفيش إشارات"
        val decided = t.hits + t.stops
        val sb = StringBuilder()
        sb.append(t.n).append(" إشارة · TP1 ").append(t.hits)
        sb.append(" · وقف ").append(t.stops)
        sb.append(" · مفتوحة ").append(t.open)
        sb.append(" · نسبة ")
        if (decided < 3) {
            sb.append("عينة صغيرة (").append(decided).append(" محسومة)")
        } else {
            sb.append(String.format(Locale.US, "%.0f", 100.0 * t.hits / decided))
            sb.append("% من ").append(decided)
        }
        return sb.toString()
    }

    private fun sessionOf(at: Long): Int {
        val h = utcHour(at)
        if (h < 7) return 0
        if (h < 13) return 1
        return 2
    }

    fun perfText(sigs: List<SigRec>, now: Long): String {
        val ws = weekStart(now)
        val week = Tally()
        val asia = Tally()
        val london = Tally()
        val ny = Tally()
        for (s in sigs) {
            if (s.createdAt < ws) continue
            add(week, s)
            val k = sessionOf(s.createdAt)
            if (k == 0) add(asia, s)
            else if (k == 1) add(london, s)
            else add(ny, s)
        }
        val sb = StringBuilder()
        sb.append("الأسبوع من الاثنين 00:00 · ").append(rateText(week))
        sb.append("\nآسيا 00-07 UTC: ").append(rateText(asia))
        sb.append("\nلندن 07-13 UTC: ").append(rateText(london))
        sb.append("\nنيويورك 13-24 UTC: ").append(rateText(ny))
        sb.append("\nنسبة الإصابة = TP1 أو أعلى ÷ (TP1 + وقف) · العينة مكتوبة معاها")
        return sb.toString()
    }

    // ------------------------- item 8: CSV export and share -------------------------

    private fun cell(v: String): String {
        if (v.indexOf(',') < 0 && v.indexOf('"') < 0 && v.indexOf('\n') < 0) return v
        return "\"" + v.replace("\"", "\"\"") + "\""
    }

    fun csvText(sigs: List<SigRec>): String {
        val f = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
        val sb = StringBuilder("time,tf,dir,strategy,entry,stop,tp1,tp2,tp3,score,outcome\n")
        for (s in sigs) {
            sb.append(f.format(Date(s.createdAt))).append(',')
            sb.append(cell(s.tf)).append(',').append(cell(s.dir)).append(',')
            sb.append(cell(s.strategy)).append(',')
            sb.append(fmt(s.entry)).append(',').append(fmt(s.stop)).append(',')
            sb.append(fmt(s.tp1)).append(',').append(fmt(s.tp2)).append(',')
            sb.append(fmt(s.tp3)).append(',').append(s.score).append(',')
            sb.append(cell(s.state)).append('\n')
        }
        return sb.toString()
    }

    /** Writes the tracked signals into the app's own external files dir and returns the path. */
    fun writeCsv(c: Context): String? {
        return try {
            val dir = c.getExternalFilesDir(null)
            if (dir == null) {
                null
            } else {
                val stamp = SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date())
                val f = File(dir, "gold-intel-signals-" + stamp + ".csv")
                f.writeText(csvText(Logs.all(c)), Charsets.UTF_8)
                f.absolutePath
            }
        } catch (e: Exception) {
            null
        }
    }

    fun exists(path: String): Boolean = File(path).exists()

    fun uriFor(path: String): Uri =
        Uri.parse("content://" + AUTHORITY + "/" + Uri.encode(File(path).name))

    fun share(c: Context, path: String, chooser: String) {
        val i = Intent(Intent.ACTION_SEND)
        i.type = "text/csv"
        i.putExtra(Intent.EXTRA_STREAM, uriFor(path))
        i.putExtra(Intent.EXTRA_SUBJECT, "Gold Intel signals")
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        c.startActivity(Intent.createChooser(i, chooser))
    }

    // ------------------------- item 10: what is stored -------------------------

    fun settingsText(c: Context): String {
        val base = Br.base(c)
        val counts = Logs.counts(c)
        val bprefs = c.getSharedPreferences(Br.PREF, Context.MODE_PRIVATE)
        val notify = c.getSharedPreferences("gold_intel_notify", Context.MODE_PRIVATE)
        val log = c.getSharedPreferences("gold_intel_log", Context.MODE_PRIVATE)
        val keys = bprefs.all.size + notify.all.size + log.all.size
        val sb = StringBuilder()
        sb.append("المحفوظ في SharedPreferences وبيتقرا تاني مع فتح التطبيق:")
        sb.append("\nعنوان الجسر: ").append(if (base.isEmpty()) "فاضي" else base)
        sb.append(" · سبريد مخزّن ").append(Br.spreads(c).size).append(" قيمة")
        sb.append("\nتبريد التنبيه ").append(notify.all.size).append(" مفتاح")
        sb.append(" · إشارات ").append(counts.first)
        sb.append(" · مرفوض ").append(counts.second)
        sb.append(" · إجمالي المفاتيح ").append(keys)
        sb.append("\nالعتبات في الكود: جودة ").append(Tune.MIN_SCORE)
        sb.append(" · وقف ").append(Tune.STOP_ATR).append(" ATR")
        sb.append(" · TP ").append(Tune.TP1_LABEL).append(" / ").append(Tune.TP2_LABEL)
        sb.append(" / ").append(Tune.TP3_LABEL)
        sb.append(" · تنبيه من ").append(Notifier.MIN_ALERT_SCORE)
        return sb.toString()
    }
}

/**
 * Serves the exported CSV to the share sheet: read-only, one app-private folder, no dependency.
 * The androidx FileProvider needs an extra library this project does not carry, so this keeps the
 * same content:// contract with the framework alone.
 */
class ExportProvider : ContentProvider() {

    private fun fileFor(uri: Uri): File? {
        val ctx = context
        if (ctx == null) return null
        val name = uri.lastPathSegment
        if (name == null || name.isEmpty()) return null
        if (name.contains("/") || name.contains("..")) return null
        val d = ctx.getExternalFilesDir(null)
        if (d == null) return null
        return File(d, name)
    }

    override fun onCreate(): Boolean = true

    override fun getType(uri: Uri): String = "text/csv"

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        val f = fileFor(uri)
        if (f == null || !f.exists()) throw FileNotFoundException("مفيش ملف بالاسم ده")
        if (!mode.startsWith("r")) throw FileNotFoundException("قراءة فقط")
        return ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?,
                       selectionArgs: Array<out String>?, sortOrder: String?): Cursor? {
        val f = fileFor(uri)
        if (f == null || !f.exists()) return null
        val cols: Array<String> = if (projection == null || projection.isEmpty()) {
            arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
        } else {
            Array(projection.size) { projection[it] }
        }
        val row = arrayOfNulls<Any>(cols.size)
        var i = 0
        for (col in cols) {
            when (col) {
                OpenableColumns.DISPLAY_NAME -> row[i] = f.name
                OpenableColumns.SIZE -> row[i] = f.length()
                else -> row[i] = null
            }
            i = i + 1
        }
        val m = MatrixCursor(cols, 1)
        m.addRow(row)
        return m
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0

    override fun update(uri: Uri, values: ContentValues?, selection: String?,
                        selectionArgs: Array<out String>?): Int = 0
}
