# 10.0 patch: one weight table for the whole score, the breakdown under the best candidate,
# and a conclusion line at the end of the automated-analysis card.
# The workflow applies this, builds the APK, commits the patched sources and publishes it.
# Every anchor must match exactly once; if one does not, the script stops before building.
import io
import os
import sys

APP = "app/src/main/java/ai/goldintel/AppMain.kt"
EXT = "app/src/main/java/ai/goldintel/Ext.kt"
AUTO = "app/src/main/java/ai/goldintel/Auto.kt"
GRADLE = "app/build.gradle.kts"
ONLY = os.environ.get("ONLY", "")


def die(msg):
    sys.exit("PATCH FAILED: " + msg)


def read(p):
    with io.open(p, encoding="utf-8") as f:
        return f.read()


def write(p, s):
    with io.open(p, "w", encoding="utf-8", newline="\n") as f:
        f.write(s)


def split_lines(s):
    s = s.replace("\r\n", "\n").replace("\r", "\n")
    return s.split("\n")


def replace_one(lines, eq, new_lines, tag):
    hits = [i for i, ln in enumerate(lines) if ln.strip() == eq]
    if len(hits) != 1:
        die(tag + ": expected one line, found " + str(len(hits)) + " for: " + eq)
    i = hits[0]
    return lines[:i] + new_lines + lines[i + 1:]


def insert_after(lines, eq, new_lines, tag):
    hits = [i for i, ln in enumerate(lines) if ln.strip() == eq]
    if len(hits) != 1:
        die(tag + ": expected one line, found " + str(len(hits)) + " for: " + eq)
    i = hits[0]
    return lines[:i + 1] + new_lines + lines[i + 1:]


def block_replace(lines, start_eq, end_eq, new_lines, tag):
    si = -1
    ei = -1
    for i, ln in enumerate(lines):
        t = ln.strip()
        if si < 0:
            if t == start_eq:
                si = i
        elif t == end_eq:
            ei = i
            break
    if si < 0:
        die(tag + ": start line not found: " + start_eq)
    if ei < 0:
        die(tag + ": end line not found: " + end_eq)
    return lines[:si] + new_lines + lines[ei + 1:]


# ---------------------------------------------------------------- AppMain.kt
CAND_FIELDS = [
    '                    val strategy: String = "",',
    '                    val factorsFor: List<String> = emptyList(),',
    '                    val factorsAgainst: List<String> = emptyList(),',
    '                    val missing: List<String> = emptyList(),',
    '                    val forSum: Int = 0, val againstSum: Int = 0)',
]

SIG_PREP = [
    '',
    '            val vsnap = Wt.snapshot(h, l, c, DoubleArray(n) { cs[it].v })',
    '            val vw = Ext.vwap(cs)',
    '            val e200 = Ind.last(Ind.ema(c, 200))',
    '            val vpats = Ext.patterns(cs, a)',
    '            var patFlag = 0',
    '            if (vpats.any { it.contains("قاع مزدوج") || it.contains("رأس وكتفين") || it.contains("مثلث صاعد") }) patFlag = 1',
    '            if (vpats.any { it.contains("قمة مزدوجة") || it.contains("مثلث هابط") }) patFlag = -1',
]

SIG_SCORE = [
    '                val ex = HashMap<String, Int>()',
    '                ex["htf"] = if (htf == "up") 1 else if (htf == "down") -1 else Wt.NEUTRAL',
    '                ex["patterns"] = if (patFlag > 0) 1 else if (patFlag < 0) -1 else Wt.NEUTRAL',
    '                ex["vwap"] = if (vw.isNaN()) Wt.NA else if (price >= vw) 1 else -1',
    '                ex["ema200"] = if (e200.isNaN()) Wt.NA else if (price >= e200) 1 else -1',
    '                val wres = Wt.judge(d, vsnap, ex)',
    '                val sc = wres.total',
    '',
    '                val bl = ArrayList<String>()',
    '                if (sc < minScore) bl.add("الجودة " + sc + " أقل من " + minScore)',
    '                if (age > 30) bl.add("بيانات متأخرة")',
    '',
    '                out.add(Cand(tf, d, price, stop, tp1, tp2, tp3, rr, sc,',
    '                    bl.isEmpty(), bl, structure, pd, bos,',
    '                    Ext.eta(abs(tp1 - price), a, Ext.tfMinutes(tf)),',
    '                    Ext.eta(abs(tp2 - price), a, Ext.tfMinutes(tf)),',
    '                    Ext.eta(abs(tp3 - price), a, Ext.tfMinutes(tf)),',
    '                    "بنية السوق",',
    '                    factorsFor = wres.forIt, factorsAgainst = wres.against,',
    '                    missing = wres.missing, forSum = wres.forSum, againstSum = wres.againstSum))',
]

SUB_LINE = [
    '            var sub = candidateText(c) + Wt.breakdown(c)',
]

# ------------------------------------------------------------------- Ext.kt
EXT_PREP = [
    '',
    '            val vsnap = Wt.snapshot(h, l, c, DoubleArray(n) { cs[it].v })',
    '            val e200 = Ind.last(Ind.ema(c, 200))',
]

EXT_SCORE = [
    '                val ex = HashMap<String, Int>()',
    '                ex["htf"] = if (htfBias == "up") 1 else if (htfBias == "down") -1 else Wt.NEUTRAL',
    '                ex["patterns"] = if (bullPattern) 1 else if (bearPattern) -1 else Wt.NEUTRAL',
    '                ex["vwap"] = if (vw.isNaN()) Wt.NA else if (price >= vw) 1 else -1',
    '                ex["ema200"] = if (e200.isNaN()) Wt.NA else if (price >= e200) 1 else -1',
    '                ex["dollar"] = when {',
    '                    g.dxy.isNaN() -> Wt.NA',
    '                    g.dxy > 0.4 -> -1',
    '                    g.dxy < -0.4 -> 1',
    '                    else -> Wt.NEUTRAL',
    '                }',
    '                ex["yield"] = when {',
    '                    g.yield10.isNaN() -> Wt.NA',
    '                    g.yield10 > 0.4 -> -1',
    '                    g.yield10 < -0.4 -> 1',
    '                    else -> Wt.NEUTRAL',
    '                }',
    '                ex["silver"] = when {',
    '                    g.silver.isNaN() -> Wt.NA',
    '                    g.silver > 0.5 -> 1',
    '                    g.silver < -0.5 -> -1',
    '                    else -> Wt.NEUTRAL',
    '                }',
    '                ex["session"] = if (g.thin) -1 else 1',
    '                ex["news"] = if (g.newsTitle != null) -1 else 1',
    '                ex["spread"] = Wt.NA',
    '                val wres = Wt.judge(d, vsnap, ex)',
    '                val sc = wres.total',
    '',
    '                val bl = ArrayList<String>()',
    '                if (g.thin) bl.add("سيولة آسيا ضعيفة")',
    '                if (g.newsTitle != null) bl.add("قرب خبر قوي: " + g.newsTitle)',
    '                if (sc < minScore) bl.add("الجودة " + sc + " أقل من " + minScore)',
    '                if (age > 30) bl.add("بيانات متأخرة")',
    '',
    '                out.add(Sig.Cand(tf, d, price, stop, tp1, tp2, tp3, rr, sc, bl.isEmpty(), bl,',
    '                    strat, idea.third, strat,',
    '                    eta(abs(tp1 - price), a, tfMinutes(tf)),',
    '                    eta(abs(tp2 - price), a, tfMinutes(tf)),',
    '                    eta(abs(tp3 - price), a, tfMinutes(tf)),',
    '                    strat,',
    '                    factorsFor = wres.forIt, factorsAgainst = wres.against,',
    '                    missing = wres.missing, forSum = wres.forSum, againstSum = wres.againstSum))',
]

# ------------------------------------------------------------------ Auto.kt
AUTO_CONCLUSION = [
    '    /** 10.0: the card ends with one explicit conclusion taken from the same scored candidate. */',
    '    private fun conclusion(news: List<News.Event>, now: Long, cands: List<Sig.Cand>): String {',
    '        val b = News.blackout(news, now)',
    '        if (b != null) return "الخلاصة: لا تداول · نافذة خبر قوي: " + b.title',
    '        if (cands.isEmpty()) return "الخلاصة: لا تداول · مفيش مرشح محسوب على الشموع الحالية"',
    '        var best = cands[0]',
    '        for (cd in cands) if (cd.score > best.score) best = cd',
    '        val sb = StringBuilder()',
    '        sb.append("الخلاصة: ")',
    '        sb.append(if (best.dir == "buy") "شراء" else "بيع")',
    '        sb.append(" على ").append(best.tf)',
    '        sb.append(" · الجودة ").append(best.score).append("/100")',
    '        if (best.factorsFor.isEmpty()) {',
    '            sb.append(" · مفيش عامل مؤيد مسجل")',
    '        } else {',
    '            sb.append(" · أقوى سبب: ").append(best.factorsFor[0])',
    '        }',
    '        if (!best.ok && best.blockers.isNotEmpty()) {',
    '            sb.append(" · مرفوضة: ").append(best.blockers[0])',
    '        }',
    '        if (best.againstSum > 0 && best.againstSum >= best.forSum) {',
    '            sb.append(" · الأدلة متعارضة: ")',
    '            if (best.factorsAgainst.isEmpty()) sb.append("العوامل المعارضة أغلب")',
    '            else sb.append(best.factorsAgainst[0])',
    '        }',
    '        return sb.toString()',
    '    }',
    '',
]

AUTO_SIG = [
    '    fun text(f: Feed, news: List<News.Event>, now: Long, cands: List<Sig.Cand> = emptyList()): String {',
]

AUTO_TAIL = [
    '        sb.append("مبني على القيم المحسوبة داخل التطبيق، مش نموذج لغوي")',
    '        sb.append("\\n").append(conclusion(news, now, cands))',
]

# ------------------------------------------------------------------- apply
if ONLY in ("", "AppMain"):
    src = read(APP)
    if "Wt.judge" in src:
        print("AppMain: already applied")
    else:
        lines = split_lines(src)
        lines = replace_one(lines, 'val strategy: String = "")', CAND_FIELDS, "AppMain/Cand")
        lines = insert_after(lines, "val adxv = Ind.adx(h, l, c, 14)", SIG_PREP, "AppMain/prep")
        lines = block_replace(lines, "var sc = 0", '"بنية السوق"))', SIG_SCORE, "AppMain/score")
        lines = replace_one(lines, "var sub = candidateText(c)", SUB_LINE, "AppMain/sub")
        lines = replace_one(lines, "autoT.text = Auto.text(feed, news, nowMs)",
                            ['        autoT.text = Auto.text(feed, news, nowMs, use)'], "AppMain/auto")
        write(APP, "\n".join(lines))
        print("AppMain: patched")

if ONLY in ("", "Ext"):
    src = read(EXT)
    if "Wt.judge" in src:
        print("Ext: already applied")
    else:
        lines = split_lines(src)
        lines = insert_after(lines, "ideas.addAll(Extra.ideas(cs, a, htfBias))", EXT_PREP, "Ext/prep")
        lines = block_replace(lines, "var sc = 0", "strat))", EXT_SCORE, "Ext/score")
        write(EXT, "\n".join(lines))
        print("Ext: patched")

if ONLY in ("", "Auto"):
    src = read(AUTO)
    if "conclusion(news, now, cands)" in src:
        print("Auto: already applied")
    else:
        lines = split_lines(src)
        lines = replace_one(lines, "fun text(f: Feed, news: List<News.Event>, now: Long): String {",
                            AUTO_CONCLUSION + AUTO_SIG, "Auto/signature")
        lines = replace_one(lines, 'sb.append("مبني على القيم المحسوبة داخل التطبيق، مش نموذج لغوي")',
                            AUTO_TAIL, "Auto/tail")
        write(AUTO, "\n".join(lines))
        print("Auto: patched")

if ONLY in ("", "Gradle"):
    src = read(GRADLE)
    if 'versionName = "10.0"' in src:
        print("Gradle: already applied")
        print("done")
        sys.exit(0)
    lines = split_lines(src)
    lines = replace_one(lines, "versionCode = 33", ["        versionCode = 34"], "Gradle/code")
    lines = replace_one(lines, 'versionName = "9.1"', ['        versionName = "10.0"'], "Gradle/name")
    write(GRADLE, "\n".join(lines))
    print("Gradle: bumped to 10.0 (34)")

print("done")
