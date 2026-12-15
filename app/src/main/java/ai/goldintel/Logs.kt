package ai.goldintel

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.min

/** One accepted signal, stored so its real outcome can be judged from later candles only. */
data class SigRec(
    val id: String,
    val createdAt: Long,
    val tf: String,
    val dir: String,
    val strategy: String,
    val entry: Double,
    val stop: Double,
    val tp1: Double,
    val tp2: Double,
    val tp3: Double,
    val score: Int,
    var state: String,
    var entryTouched: Boolean,
    // 15.0: the zones this signal was issued with. A record stored before them has none
    // and keeps the single-price rule it was created under.
    val entryLo: Double = Double.NaN,
    val entryHi: Double = Double.NaN,
    val tp1Lo: Double = Double.NaN,
    val tp1Hi: Double = Double.NaN,
    val tp2Lo: Double = Double.NaN,
    val tp2Hi: Double = Double.NaN,
    val tp3Lo: Double = Double.NaN,
    val tp3Hi: Double = Double.NaN
)

/** One rejected candidate, kept with the reasons it was rejected. */
data class RejRec(
    val id: String,
    val at: Long,
    val tf: String,
    val dir: String,
    val strategy: String,
    val score: Int,
    val reason: String
)

/**
 * Signal tracking, per-strategy performance and the rejected log.
 *
 * Every number on the screen is computed from stored records and from the candles the app
 * already fetched: no extra network call, no estimate, no invented outcome. A signal with no
 * candle after its creation stays pending. A single bar that touches both the stop and a target
 * counts as a loss, because bar data has no order inside the bar.
 */
object Logs {

    const val PENDING = "pending"
    const val NO_ENTRY = "entry_not_reached"

    private const val PREFS = "gold_intel_log"
    private const val K_SIG = "signals"
    private const val K_REJ = "rejected"
    private const val CAP = 100
    private const val SHOW = 10

    private fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun isDecided(s: String): Boolean =
        s == "tp1" || s == "tp2" || s == "tp3" || s == "stop"

    private fun isHit(s: String): Boolean = s == "tp1" || s == "tp2" || s == "tp3"

    // ------------------------- storage -------------------------

    private fun loadSignals(c: Context): MutableList<SigRec> {
        val out = ArrayList<SigRec>()
        val raw = prefs(c).getString(K_SIG, "") ?: ""
        if (raw.isEmpty()) return out
        try {
            val arr = JSONArray(raw)
            var i = 0
            while (i < arr.length()) {
                val o = arr.optJSONObject(i)
                if (o != null) {
                    out.add(SigRec(
                        o.optString("id", ""),
                        o.optLong("createdAt", 0L),
                        o.optString("tf", ""),
                        o.optString("dir", ""),
                        o.optString("strategy", ""),
                        o.optDouble("entry", 0.0),
                        o.optDouble("stop", 0.0),
                        o.optDouble("tp1", 0.0),
                        o.optDouble("tp2", 0.0),
                        o.optDouble("tp3", 0.0),
                        o.optInt("score", 0),
                        o.optString("state", PENDING),
                        o.optBoolean("entryTouched", false),
                        o.optDouble("entryLo", Double.NaN),
                        o.optDouble("entryHi", Double.NaN),
                        o.optDouble("tp1Lo", Double.NaN),
                        o.optDouble("tp1Hi", Double.NaN),
                        o.optDouble("tp2Lo", Double.NaN),
                        o.optDouble("tp2Hi", Double.NaN),
                        o.optDouble("tp3Lo", Double.NaN),
                        o.optDouble("tp3Hi", Double.NaN)
                    ))
                }
                i = i + 1
            }
        } catch (e: Exception) {
            return ArrayList()
        }
        return out
    }

    private fun saveSignals(c: Context, list: List<SigRec>) {
        val arr = JSONArray()
        for (s in list) {
            val o = JSONObject()
            o.put("id", s.id)
            o.put("createdAt", s.createdAt)
            o.put("tf", s.tf)
            o.put("dir", s.dir)
            o.put("strategy", s.strategy)
            o.put("entry", s.entry)
            o.put("stop", s.stop)
            o.put("tp1", s.tp1)
            o.put("tp2", s.tp2)
            o.put("tp3", s.tp3)
            o.put("score", s.score)
            o.put("state", s.state)
            o.put("entryTouched", s.entryTouched)
            o.put("entryLo", s.entryLo)
            o.put("entryHi", s.entryHi)
            o.put("tp1Lo", s.tp1Lo)
            o.put("tp1Hi", s.tp1Hi)
            o.put("tp2Lo", s.tp2Lo)
            o.put("tp2Hi", s.tp2Hi)
            o.put("tp3Lo", s.tp3Lo)
            o.put("tp3Hi", s.tp3Hi)
            arr.put(o)
        }
        prefs(c).edit().putString(K_SIG, arr.toString()).apply()
    }

    private fun loadRejected(c: Context): MutableList<RejRec> {
        val out = ArrayList<RejRec>()
        val raw = prefs(c).getString(K_REJ, "") ?: ""
        if (raw.isEmpty()) return out
        try {
            val arr = JSONArray(raw)
            var i = 0
            while (i < arr.length()) {
                val o = arr.optJSONObject(i)
                if (o != null) {
                    out.add(RejRec(
                        o.optString("id", ""),
                        o.optLong("at", 0L),
                        o.optString("tf", ""),
                        o.optString("dir", ""),
                        o.optString("strategy", ""),
                        o.optInt("score", 0),
                        o.optString("reason", "")
                    ))
                }
                i = i + 1
            }
        } catch (e: Exception) {
            return ArrayList()
        }
        return out
    }

    private fun saveRejected(c: Context, list: List<RejRec>) {
        val arr = JSONArray()
        for (r in list) {
            val o = JSONObject()
            o.put("id", r.id)
            o.put("at", r.at)
            o.put("tf", r.tf)
            o.put("dir", r.dir)
            o.put("strategy", r.strategy)
            o.put("score", r.score)
            o.put("reason", r.reason)
            arr.put(o)
        }
        prefs(c).edit().putString(K_REJ, arr.toString()).apply()
    }

    // ------------------------- outcome from candles -------------------------

    /**
     * Walks the candles that came after the signal was created and returns its real state.
     * Order inside one bar is unknown, so a bar touching the stop and a target at once is a loss.
     * With no later candle the signal stays pending: nothing is assumed.
     */
    private fun decide(s: SigRec, cs: List<C>): Pair<String, Boolean> {
        val buy = s.dir == "buy"
        var touched = false
        var seen = false
        var state = ""
        // 15.0: the entry is filled when a bar trades anywhere inside its zone, and a
        // target is reached on the inner edge of its zone, the side price gets to first.
        val zoned = !s.entryLo.isNaN() && !s.entryHi.isNaN()
        val g1 = Zn.inner(Zn.B(s.tp1Lo, s.tp1Hi), buy, s.tp1)
        val g2 = Zn.inner(Zn.B(s.tp2Lo, s.tp2Hi), buy, s.tp2)
        val g3 = Zn.inner(Zn.B(s.tp3Lo, s.tp3Hi), buy, s.tp3)
        for (k in cs) {
            if (k.t <= s.createdAt) continue
            seen = true
            if (s.entry > 0) {
                if (zoned) {
                    if (k.h >= s.entryLo && k.l <= s.entryHi) touched = true
                } else {
                    if (buy && k.l <= s.entry) touched = true
                    if (!buy && k.h >= s.entry) touched = true
                }
            }
            val hitStop = if (buy) k.l <= s.stop else k.h >= s.stop
            if (hitStop) {
                state = "stop"
                break
            }
            var tgt = ""
            if (buy) {
                if (s.tp3 > 0 && k.h >= g3) tgt = "tp3"
                else if (s.tp2 > 0 && k.h >= g2) tgt = "tp2"
                else if (s.tp1 > 0 && k.h >= g1) tgt = "tp1"
            } else {
                if (s.tp3 > 0 && k.l <= g3) tgt = "tp3"
                else if (s.tp2 > 0 && k.l <= g2) tgt = "tp2"
                else if (s.tp1 > 0 && k.l <= g1) tgt = "tp1"
            }
            if (tgt.isNotEmpty()) {
                state = tgt
                break
            }
        }
        if (state.isNotEmpty()) return Pair(state, touched)
        if (!seen) return Pair(PENDING, false)
        if (touched) return Pair(PENDING, true)
        return Pair(NO_ENTRY, false)
    }

    fun update(c: Context, byTf: Map<String, List<C>>): MutableList<SigRec> {
        val all = loadSignals(c)
        var changed = false
        for (s in all) {
            if (isDecided(s.state)) continue
            val cs = byTf[s.tf]
            if (cs == null || cs.isEmpty()) continue
            val d = decide(s, cs)
            if (d.first != s.state || d.second != s.entryTouched) {
                s.state = d.first
                s.entryTouched = d.second
                changed = true
            }
        }
        if (changed) saveSignals(c, all)
        return all
    }

    /** Every stored signal, oldest first: the weekly and session summaries read this. */
    fun all(c: Context): List<SigRec> = loadSignals(c)

    /** Stored counts for the settings card: signals first, then rejected candidates. */
    fun counts(c: Context): Pair<Int, Int> = Pair(loadSignals(c).size, loadRejected(c).size)

    // ------------------------- recording -------------------------

    /**
     * Stores the candidates of this refresh. Accepted ones only when the screen can show them
     * as accepted (no news blackout), plus every rejected one with its reasons. One record per
     * strategy, timeframe and direction inside each candle period, so a 20-second refresh does
     * not fill the log with the same candidate.
     */
    fun record(c: Context, list: List<Sig.Cand>, accepted: Boolean) {
        if (!accepted) return
        val now = System.currentTimeMillis()
        val sigs = loadSignals(c)
        val rej = loadRejected(c)
        val sigIds = HashSet<String>()
        for (s in sigs) sigIds.add(s.id)
        val rejIds = HashSet<String>()
        for (r in rej) rejIds.add(r.id)
        for (cd in list) {
            val strat = if (cd.strategy.isBlank()) "بدون استراتيجية" else cd.strategy
            val span = Ext.tfMinutes(cd.tf) * 60000L
            val bucket = now / span
            if (cd.ok) {
                val id = "S|" + cd.tf + "|" + cd.dir + "|" + strat + "|" + bucket
                if (sigIds.contains(id)) continue
                sigIds.add(id)
                sigs.add(SigRec(id, now, cd.tf, cd.dir, strat, cd.entry, cd.stop,
                    cd.tp1, cd.tp2, cd.tp3, cd.score, PENDING, false,
                    cd.entryLo, cd.entryHi, cd.tp1Lo, cd.tp1Hi,
                    cd.tp2Lo, cd.tp2Hi, cd.tp3Lo, cd.tp3Hi))
            } else {
                val id = "R|" + cd.tf + "|" + cd.dir + "|" + strat + "|" + bucket
                if (rejIds.contains(id)) continue
                rejIds.add(id)
                var reason = cd.blockers.joinToString(" · ")
                if (reason.isBlank()) reason = "بدون سبب مسجل"
                rej.add(RejRec(id, now, cd.tf, cd.dir, strat, cd.score, reason))
            }
        }
        while (sigs.size > CAP) sigs.removeAt(0)
        while (rej.size > CAP) rej.removeAt(0)
        saveSignals(c, sigs)
        saveRejected(c, rej)
    }

    // ------------------------- text -------------------------

    private fun statusLabel(s: String): String = when (s) {
        "tp1" -> "TP1 ✓"
        "tp2" -> "TP2 ✓"
        "tp3" -> "TP3 ✓"
        "stop" -> "وقف ✗"
        NO_ENTRY -> "الدخول مش وصل"
        else -> "مفتوحة"
    }

    private fun pct(a: Int, b: Int): String {
        if (b <= 0) return "غير متاح"
        return String.format(Locale.US, "%.0f", 100.0 * a / b) + "%"
    }

    private fun side(d: String): String = if (d == "buy") "شراء" else "بيع"

    fun trackText(sigs: List<SigRec>): String {
        if (sigs.isEmpty()) {
            return "مفيش إشارات محفوظة بعد · التطبيق بيسجل أول إشارة مقبولة تلقائيًا"
        }
        val f = SimpleDateFormat("HH:mm", Locale.US)
        val sb = StringBuilder()
        sb.append("آخر ").append(min(SHOW, sigs.size)).append(" إشارة من ").append(sigs.size)
        sb.append(" · الأحدث فوق")
        var i = sigs.size - 1
        var k = 0
        while (i >= 0 && k < SHOW) {
            val s = sigs[i]
            sb.append("\n")
            sb.append(f.format(Date(s.createdAt))).append(" · ").append(s.tf)
            sb.append(" · ").append(side(s.dir))
            sb.append(" · دخول ").append(Zn.compact(s.entryLo, s.entryHi, s.entry))
            sb.append(" · ").append(statusLabel(s.state))
            i = i - 1
            k = k + 1
        }
        var entered = 0
        var hits = 0
        var stops = 0
        var decided = 0
        for (s in sigs) {
            if (s.entryTouched) entered = entered + 1
            if (isHit(s.state)) {
                hits = hits + 1
                decided = decided + 1
            }
            if (s.state == "stop") {
                stops = stops + 1
                decided = decided + 1
            }
        }
        sb.append("\n\nالملخص · العينة ").append(sigs.size).append(" إشارة")
        sb.append(" · لمس الدخول ").append(entered)
        sb.append(" · حققت TP1 ").append(hits)
        sb.append(" · ضرب الوقف ").append(stops)
        sb.append(" · محسومة ").append(decided)
        return sb.toString()
    }

    fun stratText(sigs: List<SigRec>): String {
        val names = ArrayList<String>()
        for (s in sigs) if (!names.contains(s.strategy)) names.add(s.strategy)
        if (names.isEmpty()) return "مفيش بيانات محسومة بعد"
        val sb = StringBuilder()
        sb.append("استراتيجية · محسومة · TP1 · وقف · نسبة")
        var small = 0
        for (nm in names) {
            var dec = 0
            var hits = 0
            var st = 0
            for (s in sigs) {
                if (s.strategy != nm) continue
                if (isHit(s.state)) {
                    dec = dec + 1
                    hits = hits + 1
                }
                if (s.state == "stop") {
                    dec = dec + 1
                    st = st + 1
                }
            }
            sb.append("\n").append(nm).append(" · ").append(dec)
            if (dec < 3) {
                sb.append(" · عينة صغيرة")
                small = small + 1
            } else {
                sb.append(" · ").append(hits).append(" · ").append(st)
                sb.append(" · ").append(pct(hits, dec))
            }
        }
        if (small > 0) sb.append("\nعينة صغيرة معناها أقل من 3 إشارات محسومة: مفيش نسبة")
        return sb.toString()
    }

    fun rejectText(rej: List<RejRec>): String {
        if (rej.isEmpty()) return "مفيش مرشحين مرفوضين محفوظين بعد"
        val f = SimpleDateFormat("HH:mm", Locale.US)
        val sb = StringBuilder()
        sb.append("آخر ").append(min(SHOW, rej.size)).append(" مرفوض من ").append(rej.size)
        sb.append(" · الأحدث فوق")
        var i = rej.size - 1
        var k = 0
        while (i >= 0 && k < SHOW) {
            val r = rej[i]
            sb.append("\n")
            sb.append(f.format(Date(r.at))).append(" · ").append(r.tf)
            sb.append(" · ").append(side(r.dir))
            sb.append(" · ").append(r.strategy)
            sb.append(" · ").append(r.score).append("/100")
            sb.append(" · ").append(r.reason)
            i = i - 1
            k = k + 1
        }
        val counts = LinkedHashMap<String, Int>()
        for (r in rej) {
            for (part in r.reason.split(" · ")) {
                val t = part.trim()
                if (t.isEmpty()) continue
                val cur = counts[t]
                if (cur == null) counts[t] = 1 else counts[t] = cur + 1
            }
        }
        var top = ""
        var topN = 0
        for ((key, v) in counts) {
            if (v > topN) {
                top = key
                topN = v
            }
        }
        sb.append("\n\nالإجمالي ").append(rej.size).append(" مرفوض")
        if (top.isEmpty()) {
            sb.append(" · السبب الأكثر تكرارًا غير متاح")
        } else {
            sb.append(" · أكثر سبب: ").append(top).append(" (").append(topN).append(")")
        }
        return sb.toString()
    }

    /** Records this refresh, updates every open outcome, and returns the three card texts. */
    fun refresh(c: Context, list: List<Sig.Cand>, byTf: Map<String, List<C>>, accepted: Boolean): Triple<String, String, String> {
        record(c, list, accepted)
        val sigs = update(c, byTf)
        val rej = loadRejected(c)
        return Triple(trackText(sigs), stratText(sigs), rejectText(rej))
    }
}
