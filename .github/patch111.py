# 11.1 patch: the reasons behind the score reach the card.
#
# The score itself is untouched: same weight table, same sums, same thresholds, same targets.
# What changes: every candidate carries the lists, sums and counts that produced its score, the
# card prints the strongest five each way with the two sums and what could not be computed and the
# arithmetic that turned them into the score, and the analysis card is built one line per view so
# no line of it can be dropped.
#
# Every anchor below must match exactly once. If one does not, the script stops before the build.
import io
import sys

APP = "app/src/main/java/ai/goldintel/"


def patch(name, pairs):
    path = name if name.endswith((".kts", ".md")) else APP + name
    s = io.open(path, encoding="utf-8").read()
    for old, new in pairs:
        n = s.count(old)
        if n != 1:
            print("ANCHOR FAILED in " + path + ": matches " + str(n))
            print(old[:200])
            sys.exit(1)
        s = s.replace(old, new)
    io.open(path, "w", encoding="utf-8").write(s)
    print("patched " + path)


# ---------------------------------------------------------------- Weight.kt
WEIGHT_OLD_BREAKDOWN = r'''    /** The breakdown under the best candidate: top five with it, top five against, what is missing. */
    fun breakdown(c: Sig.Cand): String {
        val sb = StringBuilder()
        sb.append("\nمع التوصية: ")
        var i = 0
        if (c.factorsFor.isEmpty()) sb.append("مفيش عامل مؤيد مسجل")
        while (i < c.factorsFor.size && i < 5) {
            if (i > 0) sb.append(" · ")
            sb.append(c.factorsFor[i])
            i = i + 1
        }
        sb.append("\nضد التوصية: ")
        i = 0
        if (c.factorsAgainst.isEmpty()) sb.append("مفيش عامل معارض مسجل")
        while (i < c.factorsAgainst.size && i < 5) {
            if (i > 0) sb.append(" · ")
            sb.append(c.factorsAgainst[i])
            i = i + 1
        }
        if (c.missing.isNotEmpty()) {
            sb.append("\nغير متاح: ")
            i = 0
            while (i < c.missing.size && i < 5) {
                if (i > 0) sb.append(" · ")
                sb.append(c.missing[i])
                i = i + 1
            }
        }
        return sb.toString()
    }'''

WEIGHT_NEW_BREAKDOWN = r'''    /**
     * The breakdown under the best candidate: the strongest five factors with the idea and the
     * strongest five against it, each with its weight and the value that triggered it, then how
     * many factors each side has and their sums, what could not be computed, and the arithmetic
     * that turned those sums into the score. Every number here is one judge() produced for this
     * same candidate, so the card can never contradict its own score, and a side is never called
     * empty when its sum proves otherwise.
     */
    fun breakdown(c: Sig.Cand): String {
        val sb = StringBuilder()
        sb.append("\nمع التوصية")
        if (c.forSum > 0) {
            sb.append(" (+").append(c.forSum).append(" · ").append(c.forCount)
            sb.append(if (c.forCount == 1) " عامل)" else " عوامل)")
        }
        sb.append(": ")
        if (c.factorsFor.isEmpty()) {
            if (c.forSum > 0) sb.append("اتحسبت بس مش مسجلة")
            else if (c.avail > 0) sb.append("مفيش عامل مؤيد - كل المتاح معارض")
            else sb.append("مفيش بيانات كافية")
        } else {
            var i = 0
            while (i < c.factorsFor.size && i < 5) {
                if (i > 0) sb.append(" · ")
                sb.append(c.factorsFor[i])
                i = i + 1
            }
            if (c.forCount > 5) sb.append(" · وكمان ").append(c.forCount - 5).append(" عوامل")
        }
        sb.append("\nضد التوصية")
        if (c.againstSum > 0) {
            sb.append(" (-").append(c.againstSum).append(" · ").append(c.againstCount)
            sb.append(if (c.againstCount == 1) " عامل)" else " عوامل)")
        }
        sb.append(": ")
        if (c.factorsAgainst.isEmpty()) {
            if (c.againstSum > 0) sb.append("اتحسبت بس مش مسجلة")
            else if (c.avail > 0) sb.append("مفيش عامل معارض - كل المتاح مؤيد")
            else sb.append("مفيش بيانات كافية")
        } else {
            var i = 0
            while (i < c.factorsAgainst.size && i < 5) {
                if (i > 0) sb.append(" · ")
                sb.append(c.factorsAgainst[i])
                i = i + 1
            }
            if (c.againstCount > 5) sb.append(" · وكمان ").append(c.againstCount - 5).append(" عوامل")
        }
        if (c.missing.isNotEmpty()) {
            sb.append("\nغير متاح (").append(c.missing.size).append("): ")
            var i = 0
            while (i < c.missing.size) {
                if (i > 0) sb.append(" · ")
                sb.append(c.missing[i])
                i = i + 1
            }
        }
        if (c.avail > 0) {
            val raw = 50.0 + 50.0 * (c.forSum - c.againstSum).toDouble() / c.avail.toDouble()
            val calc = StringBuilder()
            calc.append("50 + 50 × (").append(c.forSum).append(" - ").append(c.againstSum)
            calc.append(") ÷ ").append(c.avail).append(" = ").append(c.score).append("/100")
            if (raw > 100.0 || raw < 0.0) {
                calc.append(" · الحد ").append(if (raw > 100.0) 100 else 0)
            }
            sb.append("\nالحساب من الأوزان المتاحة: \u202A").append(calc).append("\u202C")
        }
        return sb.toString()
    }'''

patch("Weight.kt", [
    (
        r'''    data class Out(val total: Int, val forSum: Int, val againstSum: Int,
                   val forIt: List<String>, val against: List<String>, val missing: List<String>)''',
        r'''    data class Out(val total: Int, val forSum: Int, val againstSum: Int, val avail: Int,
                   val forCount: Int, val againstCount: Int,
                   val forIt: List<String>, val against: List<String>, val missing: List<String>)'''
    ),
    (
        r'''        val missing = ArrayList<String>()
        var i = 0''',
        r'''        val missing = ArrayList<String>()
        var forCount = 0
        var againstCount = 0
        var i = 0'''
    ),
    (
        r'''                if (agree) forSum = forSum + r.weight else againstSum = againstSum + r.weight''',
        r'''                if (agree) {
                    forSum = forSum + r.weight
                    forCount = forCount + 1
                } else {
                    againstSum = againstSum + r.weight
                    againstCount = againstCount + 1
                }'''
    ),
    (
        r'''        return Out(total, forSum, againstSum, forIt, against, missing)''',
        r'''        return Out(total, forSum, againstSum, avail, forCount, againstCount,
            forIt, against, missing)'''
    ),
    (WEIGHT_OLD_BREAKDOWN, WEIGHT_NEW_BREAKDOWN),
])

# ---------------------------------------------------------------- Auto.kt
patch("Auto.kt", [
    (
        r'''        if (best.factorsFor.isEmpty()) {
            sb.append(" · مفيش عامل مؤيد مسجل")''',
        r'''        if (best.factorsFor.isEmpty()) {
            sb.append(if (best.forSum > 0) " · العوامل محسوبة بس مش مسجلة"
            else if (best.avail > 0) " · مفيش عامل مؤيد - كل المتاح معارض"
            else " · مفيش بيانات كافية")'''
    ),
    (
        r'''        if (f.c5.size < 60 || f.c15.size < 60 || f.c1h.size < 60) {
            return "بيانات غير كافية: التحليل الآلي محتاج 60 شمعة على كل فريم"
        }''',
        r'''        if (f.c5.isEmpty() || f.c15.isEmpty() || f.c1h.isEmpty()) {
            return "مفيش شموع محمّلة على كل الفريمات: التحليل الآلي مش ممكن"
        }'''
    ),
    (
        r'''        if (real.isEmpty()) {
            sb.append("النماذج النشطة على 5m: مفيش نموذج هندسي مكتمل")
        } else {''',
        r'''        if (f.c5.size < 60 || atr5.isNaN() || atr5 <= 0.0) {
            sb.append("النماذج النشطة على 5m: غير متاح · محتاج 60 شمعة وATR محسوب")
        } else if (real.isEmpty()) {
            sb.append("النماذج النشطة على 5m: مفيش نموذج هندسي مكتمل")
        } else {'''
    ),
])

# ---------------------------------------------------------------- Feed.kt (the real cause)
patch("Feed.kt", [
    (
        r'''            out.add(Sig.Cand(
                tf = cd.tf, dir = cd.dir, entry = cd.entry, stop = cd.stop,
                tp1 = cd.tp1, tp2 = cd.tp2, tp3 = cd.tp3, rr = cd.rr,
                score = cd.score, ok = ok, blockers = bl,
                structure = cd.structure, pd = cd.pd, bos = cd.bos,
                eta1 = cd.eta1, eta2 = cd.eta2, eta3 = cd.eta3, strategy = cd.strategy
            ))''',
        r'''            // Every field the candidate came in with is carried through: this guard only adds a
            // blocker and recomputes ok. Drop one here and the score keeps its value while the
            // reasons behind it disappear from the card.
            out.add(Sig.Cand(
                tf = cd.tf, dir = cd.dir, entry = cd.entry, stop = cd.stop,
                tp1 = cd.tp1, tp2 = cd.tp2, tp3 = cd.tp3, rr = cd.rr,
                score = cd.score, ok = ok, blockers = bl,
                structure = cd.structure, pd = cd.pd, bos = cd.bos,
                eta1 = cd.eta1, eta2 = cd.eta2, eta3 = cd.eta3, strategy = cd.strategy,
                factorsFor = cd.factorsFor, factorsAgainst = cd.factorsAgainst,
                missing = cd.missing, forSum = cd.forSum, againstSum = cd.againstSum,
                avail = cd.avail, forCount = cd.forCount, againstCount = cd.againstCount
            ))'''
    ),
])

# ---------------------------------------------------------------- Ext.kt
patch("Ext.kt", [
    (
        r'''                    missing = wres.missing, forSum = wres.forSum, againstSum = wres.againstSum))''',
        r'''                    missing = wres.missing, forSum = wres.forSum, againstSum = wres.againstSum,
                    avail = wres.avail, forCount = wres.forCount,
                    againstCount = wres.againstCount))'''
    ),
])

# ---------------------------------------------------------------- AppMain.kt
patch("AppMain.kt", [
    (
        r'''                    val forSum: Int = 0, val againstSum: Int = 0)''',
        r'''                    val forSum: Int = 0, val againstSum: Int = 0,
                    val avail: Int = 0, val forCount: Int = 0, val againstCount: Int = 0)'''
    ),
    (
        r'''                    missing = wres.missing, forSum = wres.forSum, againstSum = wres.againstSum))''',
        r'''                    missing = wres.missing, forSum = wres.forSum, againstSum = wres.againstSum,
                    avail = wres.avail, forCount = wres.forCount,
                    againstCount = wres.againstCount))'''
    ),
    (
        r'''    private lateinit var autoT: TextView''',
        r'''    private lateinit var autoCard: LinearLayout'''
    ),
    (
        r'''        val autoCard = head("تحليل آلي - من القيم المحسوبة")
        autoT = Th.text(this, "—", 12f, Th.TX)
        autoT.setPadding(0, Th.dp(this, 8), 0, 0)
        autoCard.addView(autoT)''',
        r'''        autoCard = head("تحليل آلي - من القيم المحسوبة")'''
    ),
    (
        r'''        autoT.text = Auto.text(feed, news, nowMs, use)''',
        r'''        fillAuto(Auto.text(feed, news, nowMs, use))'''
    ),
    (
        r'''    /** A run of Latin and numbers pinned left-to-right, so RTL does not reverse it. */''',
        r'''    /**
     * The analysis card, built one view per line: the text keeps every paragraph it produces, so
     * the card can never show a first line and lose the rest. Same 12sp and colour as before.
     */
    private fun fillAuto(t: String) {
        if (autoCard.childCount > 1) autoCard.removeViews(1, autoCard.childCount - 1)
        val parts = t.split("\n")
        var i = 0
        while (i < parts.size) {
            val line = parts[i]
            if (line.trim().isNotEmpty()) {
                val v = Th.text(this, line, 12f, Th.TX)
                v.setPadding(0, Th.dp(this, if (i == 0) 8 else 2), 0, 0)
                autoCard.addView(v)
            }
            i = i + 1
        }
    }

    /** A run of Latin and numbers pinned left-to-right, so RTL does not reverse it. */'''
    ),
])

# ---------------------------------------------------------------- version
patch("app/build.gradle.kts", [
    (r'''        versionCode = 35
        versionName = "11.0"''',
     r'''        versionCode = 36
        versionName = "11.1"'''),
])

# ---------------------------------------------------------------- CHANGELOG.md
CHANGELOG_11_1 = r'''## 11.1 (versionCode 36) - تفصيل الجودة بقى يوصل للشاشة

الجودة نفسها ما اتلمستش: نفس جدول الأوزان ونفس الحساب ونفس العتبات. اللي اتصلح إن
الأسباب اللي عملت الرقم بقت بتظهر تحته فعلًا.

- السبب الحقيقي: `Gd.apply` في `Feed.kt` كان بيبني نسخة جديدة من كل مرشح عشان يضيف
  الموانع، وكان بينقل السعر والهدف والجودة وبيسيب قوائم العوامل وفواصلها ورا. فالكارت
  كان بيقول «مفيش عامل مؤيد مسجل» جنب جودة 89. دلوقتي بينقل كل الحقول.
- التفصيل تحت أفضل توصية بقى: أقوى 5 عوامل مؤيدة وأقوى 5 معارضة، كل واحد بوزنه
  والقيمة اللي حرّكته، مع مجموع كل جهة وعدد عواملها، وسطر «غير متاح» بكل مكوّن
  ما اتحسبش، وسطر «الحساب» بالمعادلة اللي طلعت منه الجودة.
- لو جهة فاضية فعلًا الكارت يقول السبب الحقيقي (كل المتاح معارض، أو مفيش بيانات
  كافية) بدل «مفيش عامل مسجل».
- كارت «تحليل آلي» بقى بيتبني سطر سطر، وكل سطوره بتظهر حتى لو فريم فيه شموع أقل من
  60 (بيتكتب «غير متاح» جنب السطر الناقص بدل ما الكارت كله يتلغي).
- اللي ما اتلمسش: الشارت وتعليقاته، المؤشرات، النماذج، الأوزان، العتبات، الأهداف،
  تحديث 20 ثانية، تيكر 3 ثواني، والإشعارات.

'''

patch("CHANGELOG.md", [
    (r'''## 11.0 (versionCode 35)''', CHANGELOG_11_1 + r'''## 11.0 (versionCode 35)'''),
])

print("11.1 patch applied")
