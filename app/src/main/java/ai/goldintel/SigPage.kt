package ai.goldintel

import android.app.Activity
import android.widget.LinearLayout
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 15.1: the signals page.
 *
 * One self-contained card per candidate, built only from the numbers the refresh already
 * computed: no new source, no new formula and no invented value. The card carries the direction,
 * the timeframe, the score, the entry zone, the stop, the three target zones, how many factors
 * agreed and how many opposed, the historical probability with the size of its sample, the
 * session and news state, and when the candidate was issued.
 *
 * The order is the one the owner asked for: an accepted candidate before a rejected one, then
 * the score descending, and a duplicate of the same direction and timeframe keeps only the
 * strongest of the two. The header line says how many were found and how many were filtered out,
 * so a short page never looks like a quiet market.
 */
object SigPage {

    /** How many cards the page draws. The five strongest are always in there when they exist. */
    const val MAX_CARDS = 12

    /** The identity of a candidate: the same key the probability is cached under. */
    fun key(c: Sig.Cand): String {
        val name = if (c.strategy.isBlank()) c.structure else c.strategy
        return c.tf + "|" + c.dir + "|" + name
    }

    private fun side(dir: String): String = if (dir == "buy") "شراء" else "بيع"

    /** Accepted first, then by score, with one card per direction and timeframe. */
    fun ordered(list: List<Sig.Cand>): List<Sig.Cand> {
        val out = ArrayList<Sig.Cand>()
        val seen = HashSet<String>()
        val sorted = ArrayList<Sig.Cand>(list)
        sorted.sortWith(compareByDescending<Sig.Cand> { if (it.ok) 1 else 0 }
            .thenByDescending { it.score })
        for (c in sorted) {
            val k = c.tf + "|" + c.dir
            if (!seen.contains(k)) {
                seen.add(k)
                out.add(c)
            }
        }
        return out
    }

    fun fill(host: Activity, head: TextView, box: LinearLayout, list: List<Sig.Cand>,
             probs: Map<String, String>, news: List<News.Event>, at: Long, feed: Feed) {
        val ordered = ordered(list)
        var accepted = 0
        for (c in list) if (c.ok) accepted = accepted + 1
        val rejected = list.size - accepted
        val dup = list.size - ordered.size
        val shown = if (ordered.size > MAX_CARDS) ordered.subList(0, MAX_CARDS) else ordered
        val sb = StringBuilder()
        sb.append("المرشحين ").append(list.size)
        sb.append(" · مقبول ").append(accepted)
        sb.append(" · مرفوض ").append(rejected)
        sb.append(" · مكرر اتشال ").append(dup)
        sb.append("\nبيتعرض ").append(shown.size).append(" من ").append(ordered.size)
        sb.append(" · المقبول الأول وبعدين الأعلى جودة")
        head.text = sb.toString()

        box.removeAllViews()
        for (c in shown) box.addView(card(host, c, probs[key(c)], news, at))

        // 15.2: every timeframe the app reads is named here when its own history is too
        // short to produce an idea, and the minute frame says why it is missing.
        var miss = ""
        for (tf in Tf.LIST) {
            val n = feed.series(tf).size
            if (n < 60) {
                if (miss.isNotEmpty()) miss = miss + " · "
                miss = miss + tf + ": بيانات غير كافية لهذا الفريم"
                if (tf == "1m" && !feed.bridge) miss = miss + " (متاح مع جسر MT5 بس)"
            }
        }
        if (miss.isNotEmpty()) {
            val t = Th.caption(host, miss, Th.Ts.CAPTION, Th.TEXT_SECONDARY)
            t.setPadding(0, Th.dp(host, 6), 0, 0)
            box.addView(t)
        }
    }

    private fun card(host: Activity, c: Sig.Cand, prob: String?,
                     news: List<News.Event>, at: Long): LinearLayout {
        val v = Th.card(host)
        v.layoutDirection = LinearLayout.LAYOUT_DIRECTION_RTL
        if (c.ok) v.background = Th.glow(host, Th.UP)

        val title = Th.label(host, side(c.dir) + " " + c.tf + " · الجودة " + c.score + "/100",
            Th.Ts.HEADLINE, if (c.dir == "buy") Th.UP else Th.DN, true)
        v.addView(title)

        val state = if (c.ok) "مقبولة" else if (c.blockers.isEmpty()) {
            "مرفوضة · الجودة أقل من " + Tune.MIN_SCORE
        } else {
            "مرفوضة · " + c.blockers.joinToString(" · ")
        }
        val sub = Th.caption(host, state, Th.Ts.CAPTION,
            if (c.ok) Th.TEXT_SECONDARY else Th.ACCENT)
        sub.setPadding(0, Th.dp(host, Th.Sp.XS), 0, 0)
        v.addView(sub)

        val body = StringBuilder()
        v.addView(Th.kvRow(host, "دخول", Zn.line(c.entryLo, c.entryHi, c.entry),
            Th.TEXT_PRIMARY))
        v.addView(Th.kvRow(host, "وقف", fmt(c.stop), Th.DN,
            fmt(Math.abs(c.entry - c.stop)) + " نقطة"))
        v.addView(Th.kvRow(host, "هدف 1", Zn.line(c.tp1Lo, c.tp1Hi, c.tp1), Th.ACCENT))
        v.addView(Th.kvRow(host, "هدف 2", Zn.line(c.tp2Lo, c.tp2Hi, c.tp2), Th.ACCENT))
        v.addView(Th.kvRow(host, "هدف 3", Zn.line(c.tp3Lo, c.tp3Hi, c.tp3), Th.ACCENT))
        body.append("مع التوصية ").append(c.forCount).append(" عامل (+").append(c.forSum).append(")")
        body.append(" · ضدها ").append(c.againstCount).append(" (-").append(c.againstSum).append(")\n")
        body.append(if (prob == null || prob.isEmpty()) "الاحتمال: لا يوجد تاريخ كافٍ" else prob)
        body.append("\nالجلسة: ").append(session(at))
        body.append(" · ").append(newsLine(news, at)).append("\n")
        body.append("صدرت ").append(clock(at)).append(" · ").append(c.tf)
        body.append(" · ").append(if (c.strategy.isBlank()) c.structure else c.strategy)
        val t = Th.caption(host, body.toString(), Th.Ts.LABEL, Th.TEXT_PRIMARY)
        t.setPadding(0, Th.dp(host, 6), 0, 0)
        v.addView(t)
        return v
    }

    private fun session(now: Long): String {
        val h = Eight.utcHour(now)
        val name = if (h < 7) "آسيا" else if (h < 13) "لندن" else "نيويورك"
        return name + (if (Eight.thinHour(now)) " · سيولة ضعيفة" else " · سيولة عادية")
    }

    private fun newsLine(news: List<News.Event>, now: Long): String {
        if (news.isEmpty()) return "الأخبار: التقويم مش متاح"
        val b = News.blackout(news, now)
        if (b == null) return "الأخبار: مفيش نافذة منع"
        return "الأخبار: نافذة منع حول " + b.title
    }

    private fun clock(at: Long): String {
        if (at <= 0L) return "—"
        val f = SimpleDateFormat("HH:mm", Locale.US)
        return f.format(Date(at))
    }
}
