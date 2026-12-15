# 15.1 patch: the signals page, a fourth tab that shows every candidate as its own card.
#
# One card per candidate: direction, timeframe, score, entry zone, stop, the three target zones,
# the agreeing and opposing factor counts, the historical probability with its sample size, the
# session and news status, and the moment it was issued. Accepted cards come first, then the
# score descending, and a duplicate of the same direction and timeframe keeps only the strongest.
# A header line says how many were found and how many were filtered out.
#
# Every anchor must match exactly once; if one does not, the script stops before building.
import io
import re
import sys

APP = "app/src/main/java/ai/goldintel/AppMain.kt"
FEED = "app/src/main/java/ai/goldintel/Feed.kt"
PROB = "app/src/main/java/ai/goldintel/Prob.kt"
PAGE = "app/src/main/java/ai/goldintel/SigPage.kt"
GRADLE = "app/build.gradle.kts"
RELEASE = "RELEASE-15.1.md"

RELEASE_TEXT = """# Gold Intel 15.1 — صفحة التوصيات

النسخة 15.1 · versionCode جديد.

## الجديد

- تاب رابع «التوصيات»: كارت لكل مرشح، قايم بذاته: الاتجاه والفريم والجودة، منطقة الدخول، الوقف،
  مناطق الأهداف التلاتة، عدد العوامل المؤيدة والمعارضة، الاحتمال التاريخي مع حجم العينة،
  حالة الجلسة والأخبار، ووقت صدور التوصية.
- الترتيب: المقبول الأول، وبعد كده الأعلى جودة، والمكرر من نفس الاتجاه ونفس الفريم بيتشال
  ويفضل الأقوى منه.
- سطر في أول الصفحة بيقول كام مرشح اتلقى، وكام اتقصى (مرفوض + مكرر)، وكام بيتعرض.
- الفريمات اللي تاريخها مش كفاية بتظهر بصراحة «بيانات غير كافية لهذا الفريم»، وفريم الدقيقة
  مكتوب جنبه إنه متاح مع جسر MT5 بس.

## اللي ما اتغيرش

كل الكروت والمؤشرات والاستراتيجيات والحدود والأوزان، وMIN_SCORE، والأهداف، ومضاعف الوقف،
والتحديث كل 20 ثانية والتيك كل 3 ثواني.
"""


def die(msg):
    sys.exit("PATCH FAILED: " + msg)


def read(p):
    with io.open(p, encoding="utf-8") as f:
        return f.read()


def write(p, s):
    with io.open(p, "w", encoding="utf-8", newline="\n") as f:
        f.write(s)


def sub(src, old, new, tag):
    n = src.count(old)
    if n == 0:
        if new in src:
            print("  " + tag + ": already applied")
            return src
        die(tag + ": anchor not found")
    if n != 1:
        die(tag + ": expected 1 match, found " + str(n))
    print("  " + tag + ": patched")
    return src.replace(old, new, 1)


PAGE_KT = """package ai.goldintel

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
        sb.append("\\nبيتعرض ").append(shown.size).append(" من ").append(ordered.size)
        sb.append(" · المقبول الأول وبعدين الأعلى جودة")
        head.text = sb.toString()

        box.removeAllViews()
        for (c in shown) box.addView(card(host, c, probs[key(c)], news, at))

        var miss = ""
        for (tf in listOf("5m", "15m", "1h")) {
            val n = feed.series(tf).size
            if (n < 60) {
                if (miss.isNotEmpty()) miss = miss + " · "
                miss = miss + tf + ": بيانات غير كافية لهذا الفريم"
            }
        }
        if (!feed.bridge) {
            if (miss.isNotEmpty()) miss = miss + " · "
            miss = miss + "1m: بيانات غير كافية لهذا الفريم - متاح مع جسر MT5 بس"
        }
        if (miss.isNotEmpty()) {
            val t = Th.text(host, miss, 10.5f, Th.MU)
            t.setPadding(0, Th.dp(host, 6), 0, 0)
            box.addView(t)
        }
    }

    private fun card(host: Activity, c: Sig.Cand, prob: String?,
                     news: List<News.Event>, at: Long): LinearLayout {
        val v = LinearLayout(host)
        v.orientation = LinearLayout.VERTICAL
        v.layoutDirection = LinearLayout.LAYOUT_DIRECTION_RTL
        v.background = Th.round(if (c.ok) 0xFF0E2A20.toInt() else 0xFF191E24.toInt(),
            Th.CARD_EDGE, 16, host)
        v.setPadding(Th.dp(host, 14), Th.dp(host, 12), Th.dp(host, 14), Th.dp(host, 12))
        val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT)
        lp.topMargin = Th.dp(host, 8)
        v.layoutParams = lp

        val title = Th.text(host, side(c.dir) + " " + c.tf + " · الجودة " + c.score + "/100",
            14f, if (c.dir == "buy") Th.UP else Th.DN, true)
        v.addView(title)

        val state = if (c.ok) "مقبولة" else if (c.blockers.isEmpty()) {
            "مرفوضة · الجودة أقل من " + Tune.MIN_SCORE
        } else {
            "مرفوضة · " + c.blockers.joinToString(" · ")
        }
        val sub = Th.text(host, state, 10.5f, if (c.ok) Th.MU else Th.ACC)
        sub.setPadding(0, Th.dp(host, 4), 0, 0)
        v.addView(sub)

        val body = StringBuilder()
        body.append("منطقة الدخول ").append(Zn.line(c.entryLo, c.entryHi, c.entry)).append("\\n")
        body.append("وقف ").append(fmt(c.stop)).append(" · ")
        body.append(fmt(Math.abs(c.entry - c.stop))).append(" نقطة\\n")
        body.append("هدف 1 ").append(Zn.line(c.tp1Lo, c.tp1Hi, c.tp1)).append("\\n")
        body.append("هدف 2 ").append(Zn.line(c.tp2Lo, c.tp2Hi, c.tp2)).append("\\n")
        body.append("هدف 3 ").append(Zn.line(c.tp3Lo, c.tp3Hi, c.tp3)).append("\\n")
        body.append("مع التوصية ").append(c.forCount).append(" عامل (+").append(c.forSum).append(")")
        body.append(" · ضدها ").append(c.againstCount).append(" (-").append(c.againstSum).append(")\\n")
        body.append(if (prob == null || prob.isEmpty()) "الاحتمال: لا يوجد تاريخ كافٍ" else prob)
        body.append("\\nالجلسة: ").append(session(at))
        body.append(" · ").append(newsLine(news, at)).append("\\n")
        body.append("صدرت ").append(clock(at)).append(" · ").append(c.tf)
        body.append(" · ").append(if (c.strategy.isBlank()) c.structure else c.strategy)
        val t = Th.text(host, body.toString(), 11.5f, Th.TX)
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
"""


def add_page():
    write(PAGE, PAGE_KT)
    print("SigPage.kt: written")


def patch_feed():
    src = read(FEED)
    if "fun series(tf: String)" in src:
        print("Feed: already applied")
        return
    src = sub(src,
              "    val spreadBlock: String,\n"
              "    val spreadNote: String\n"
              ")\n",
              "    val spreadBlock: String,\n"
              "    val spreadNote: String\n"
              ") {\n"
              "    /** 15.1: the candles of one timeframe, whatever card is asking for them. */\n"
              "    fun series(tf: String): List<C> = when (tf) {\n"
              "        \"15m\" -> c15\n"
              "        \"1h\" -> c1h\n"
              "        else -> c5\n"
              "    }\n"
              "}\n",
              "feed series")
    write(FEED, src)


def patch_prob():
    src = read(PROB)
    if "fun summary(" in src:
        print("Prob: already applied")
        return
    src = sub(src,
              "    private fun day(ms: Long): String {\n",
              "    /**\n"
              "     * 15.1: one line for the signals page - the rate with the size of the sample beside\n"
              "     * it, never a rate on its own and never a forecast.\n"
              "     */\n"
              "    fun summary(c: Sig.Cand, cs: List<C>, c1h: List<C>): String {\n"
              "        val name = if (c.strategy.isBlank()) c.structure else c.strategy\n"
              "        val s = try {\n"
              "            sample(cs, c1h, c.tf, name, c.dir)\n"
              "        } catch (e: Exception) {\n"
              "            null\n"
              "        }\n"
              "        if (s == null || s.n == 0) return \"الاحتمال: لا يوجد تاريخ كافٍ لهذا الفريم\"\n"
              "        val rate = Math.round(100.0 * s.tp1 / s.n).toInt()\n"
              "        val sb = StringBuilder()\n"
              "        sb.append(\"الاحتمال: TP1 \").append(rate).append(\"% من \").append(s.n)\n"
              "        sb.append(\" حالة مشابهة · TP2 \").append(s.tp2)\n"
              "        sb.append(\" · TP3 \").append(s.tp3).append(\" · وقف \").append(s.stop)\n"
              "        if (s.n < SMALL) sb.append(\" · عينة صغيرة\")\n"
              "        sb.append(\" · \").append(day(s.from)).append(\" إلى \").append(day(s.to))\n"
              "        return sb.toString()\n"
              "    }\n"
              "\n"
              "    private fun day(ms: Long): String {\n",
              "prob summary")
    write(PROB, src)


def patch_app():
    src = read(APP)
    if "sigBox" in src:
        print("AppMain: already applied")
        return

    src = sub(src,
              "    private lateinit var selfT: TextView\n",
              "    private lateinit var selfT: TextView\n"
              "    private lateinit var sigHead: TextView\n"
              "    private lateinit var sigBox: LinearLayout\n",
              "signals fields")

    src = sub(src,
              "        addGroup(pc, topCard, autoCard, nc, cc, foot)\n",
              "        val sg = head(\"التوصيات - صفحة الإشارات\")\n"
              "        sigHead = Th.text(this, \"لسه مفيش تحديث كامل · اضغط تحديث الآن\", 11f, Th.MU)\n"
              "        sigHead.setPadding(0, Th.dp(this, 8), 0, 0)\n"
              "        sg.addView(sigHead)\n"
              "        sigBox = LinearLayout(this)\n"
              "        sigBox.orientation = LinearLayout.VERTICAL\n"
              "        sigBox.layoutDirection = LinearLayout.LAYOUT_DIRECTION_RTL\n"
              "        sg.addView(sigBox)\n"
              "\n"
              "        addGroup(pc, topCard, autoCard, nc, cc, foot)\n",
              "signals card")

    src = sub(src,
              "        addGroup(brc, rc, testBtn, bgBtn, btn, foot)\n",
              "        addGroup(brc, rc, testBtn, bgBtn, btn, foot)\n"
              "        addGroup(sg, foot)\n",
              "signals group")

    src = sub(src,
              "        val names = arrayListOf(\"نظرة\", \"تحليل\", \"مخاطرة\")\n",
              "        val names = arrayListOf(\"نظرة\", \"تحليل\", \"مخاطرة\", \"التوصيات\")\n",
              "signals tab")

    src = sub(src,
              "                val diag = Ext.diag(f.c5, f.c15, f.c1h)\n",
              "                // 15.1: the probability each card shows, computed once per candidate here\n"
              "                // on this thread, not on the UI thread while the page is being built.\n"
              "                val probs = HashMap<String, String>()\n"
              "                var pi = 0\n"
              "                while (pi < guarded.size && pi < 8) {\n"
              "                    val c = guarded[pi]\n"
              "                    pi = pi + 1\n"
              "                    val k = SigPage.key(c)\n"
              "                    if (probs.containsKey(k)) continue\n"
              "                    probs.put(k, try {\n"
              "                        Prob.summary(c, f.series(c.tf), f.c1h)\n"
              "                    } catch (e: Exception) {\n"
              "                        \"الاحتمال: غير متاح\"\n"
              "                    })\n"
              "                }\n"
              "                val diag = Ext.diag(f.c5, f.c15, f.c1h)\n",
              "probs map")

    src = sub(src,
              "                    show(guarded, f, diag, bt, bt15, ctx, news, probLine)\n",
              "                    show(guarded, f, diag, bt, bt15, ctx, news, probLine, probs)\n",
              "show call")

    src = sub(src,
              "    private fun show(list: List<Sig.Cand>, feed: Feed, diag: String, bt: Bt.Stats, bt15: Bt.Stats,\n"
              "                     ctx: List<Ctx.Trend>, news: List<News.Event>, probLine: String) {\n",
              "    private fun show(list: List<Sig.Cand>, feed: Feed, diag: String, bt: Bt.Stats, bt15: Bt.Stats,\n"
              "                     ctx: List<Ctx.Trend>, news: List<News.Event>, probLine: String,\n"
              "                     probs: HashMap<String, String>) {\n",
              "show signature")

    src = sub(src,
              "        fillAuto(Auto.text(feed, news, nowMs, use))\n",
              "        fillAuto(Auto.text(feed, news, nowMs, use))\n"
              "        SigPage.fill(this, sigHead, sigBox, use, probs, news, nowMs, feed)\n",
              "show fill")
    write(APP, src)


def patch_gradle():
    g = read(GRADLE)
    if 'versionName = "15.1"' in g:
        print("Gradle: already applied")
        return
    m = re.search(r"versionCode = (\d+)", g)
    if m is None:
        die("Gradle/code: no versionCode line")
    nxt = int(m.group(1)) + 1
    g = re.sub(r"versionCode = \d+", "versionCode = " + str(nxt), g, count=1)
    if re.search(r'versionName = "[^"]*"', g) is None:
        die("Gradle/name: no versionName line")
    g = re.sub(r'versionName = "[^"]*"', 'versionName = "15.1"', g, count=1)
    write(GRADLE, g)
    print("Gradle: bumped to 15.1 (" + str(nxt) + ")")


def verify():
    page = read(PAGE)
    for probe in ("object SigPage", "fun key(", "fun ordered(", "fun fill(",
                  "MAX_CARDS", "المرشحين ", "منطقة الدخول "):
        if probe not in page:
            die("SigPage.kt missing: " + probe)
    if "fun series(tf: String)" not in read(FEED):
        die("Feed: series is not there")
    if "fun summary(" not in read(PROB):
        die("Prob: summary is not there")
    app = read(APP)
    for probe in ("private lateinit var sigBox: LinearLayout",
                  "SigPage.fill(this, sigHead, sigBox, use, probs, news, nowMs, feed)",
                  "val probs = HashMap<String, String>()",
                  "show(guarded, f, diag, bt, bt15, ctx, news, probLine, probs)",
                  "probs: HashMap<String, String>) {",
                  "addGroup(sg, foot)",
                  "\"التوصيات\""):
        if probe not in app:
            die("AppMain missing: " + probe)
    g = read(GRADLE)
    if 'versionName = "15.1"' not in g:
        die("Gradle version was not bumped")
    print("verify: every marker is in place")


add_page()
patch_feed()
patch_prob()
patch_app()
patch_gradle()
write(RELEASE, RELEASE_TEXT)
print("release notes: written")
verify()
print("done")
