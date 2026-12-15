# 16.1 patch: the signals page builds its cards from the same design system.
#
# 16.0 moved every card of the main screen onto Th.card()/Th.sectionHeader()/Th.kvRow(). The
# signals page still built its own surface by hand: a hand-tuned fill, padding and margin, and
# its five numbers in one prose blob. This puts it on the same helpers, with the numbers in
# key-value rows (label on the right, value pinned left, tabular mono), keeps every value it
# showed, and leaves the page's own logic alone.
#
# Every anchor must match exactly once; if one does not, the script stops before building.
import io
import sys

SIG = "app/src/main/java/ai/goldintel/SigPage.kt"
GRADLE = "app/build.gradle.kts"
RELEASE = "RELEASE-16.1.md"


def die(msg):
    sys.exit("PATCH FAILED: " + msg)


def read(p):
    return io.open(p, encoding="utf-8").read()


def write(p, t):
    io.open(p, "w", encoding="utf-8").write(t)


def rep(t, old, new, n=1):
    c = t.count(old)
    if c != n:
        die("expected %d match, found %d for: %s" % (n, c, old[:70]))
    return t.replace(old, new)


def span(t, a, b, new):
    if t.count(a) != 1:
        die("start anchor not unique: " + a[:70])
    if t.count(b) != 1:
        die("end anchor not unique: " + b[:70])
    i = t.index(a)
    j = t.index(b, i)
    return t[:i] + new + t[j:]


RELEASE_TEXT = """# Gold Intel 16.1 — كروت صفحة التوصيات على نفس النظام

النسخة 16.1 · versionCode جديد.

## الجديد

- كارت التوصية في صفحة التوصيات بقى من نفس هيلبرات النظام: نفس السطح والإطار 1px والاستدارة
  16 والحشو 16 والفرق 12 بين الكروت زي باقي الصفحة.
- كارت التوصية المقبولة بقى بإطار متوهج أخضر بدل تعبئة ثابتة، والمرفوضة على السطح العادي.
- العنوان بحجم العنوان الفرعي، وحالة التوصية كتعليق، والأرقام الخمسة (الدخول · الوقف ·
  الأهداف التلاتة) في صفوف مفتاح وقيمة: التسمية يمين والقيمة شمال بخط مونو.
- سطر «مع التوصية … ضدها …» والاحتمال والجلسة والتوقيت زي ما هما بنفس القيم.

## اللي ما اتغيرش

ترتيب التوصيات وفلترتها والاحتمالات وسطر الفريمات الناقصة، والتحديث كل 20 ثانية، والتيك كل
3 ثواني، والإشعارات، والشارت، وكل الأرقام.
"""


def patch_sig():
    t = read(SIG)

    # the missing-timeframe note: same caption helper as the rest of the app
    t = rep(t, """            val t = Th.text(host, miss, 10.5f, Th.MU)
""", """            val t = Th.caption(host, miss, Th.Ts.CAPTION, Th.TEXT_SECONDARY)
""")

    # the card surface
    t = span(t, "        val v = LinearLayout(host)", "        val title = Th.text(host",
             """        val v = Th.card(host)
        v.layoutDirection = LinearLayout.LAYOUT_DIRECTION_RTL
        if (c.ok) v.background = Th.glow(host, Th.UP)

""")

    # the title and the state
    t = span(t, "        val title = Th.text(host", "        val body = StringBuilder()",
             """        val title = Th.label(host, side(c.dir) + " " + c.tf + " · الجودة " + c.score + "/100",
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

""")

    # the five numbers: one key-value row each, the same five values
    t = span(t, """        body.append("منطقة الدخول ")""", """        body.append("مع التوصية ")""",
             """        v.addView(Th.kvRow(host, "دخول", Zn.line(c.entryLo, c.entryHi, c.entry),
            Th.TEXT_PRIMARY))
        v.addView(Th.kvRow(host, "وقف", fmt(c.stop), Th.DN,
            fmt(Math.abs(c.entry - c.stop)) + " نقطة"))
        v.addView(Th.kvRow(host, "هدف 1", Zn.line(c.tp1Lo, c.tp1Hi, c.tp1), Th.ACCENT))
        v.addView(Th.kvRow(host, "هدف 2", Zn.line(c.tp2Lo, c.tp2Hi, c.tp2), Th.ACCENT))
        v.addView(Th.kvRow(host, "هدف 3", Zn.line(c.tp3Lo, c.tp3Hi, c.tp3), Th.ACCENT))
""")

    # the rest of the card: the same line, in the type scale
    t = rep(t, """        val t = Th.text(host, body.toString(), 11.5f, Th.TX)
""", """        val t = Th.caption(host, body.toString(), Th.Ts.LABEL, Th.TEXT_PRIMARY)
""")

    write(SIG, t)


def patch_gradle():
    g = read(GRADLE)
    g = rep(g, "versionCode = 45", "versionCode = 46")
    g = rep(g, 'versionName = "16.0"', 'versionName = "16.1"')
    write(GRADLE, g)


def verify():
    a = read(SIG)
    for probe in ("val v = Th.card(host)", "Th.glow(host, Th.UP)", "Th.label(host, side(c.dir)",
                  "Th.caption(host, state, Th.Ts.CAPTION", "Th.kvRow(host, \"دخول\"",
                  "Th.kvRow(host, \"هدف 3\"", "val body = StringBuilder()",
                  "Th.caption(host, body.toString(), Th.Ts.LABEL, Th.TEXT_PRIMARY)"):
        if probe not in a:
            die("SigPage missing: " + probe)
    for gone in ("val v = LinearLayout(host)", "Th.round(if (c.ok)",
                 """body.append("منطقة الدخول ")"""):
        if gone in a:
            die("SigPage still holds: " + gone)
    if a.count("Th.card(host)") != 1:
        die("the signal card was not converted once")
    if "versionCode = 46" not in read(GRADLE) or 'versionName = "16.1"' not in read(GRADLE):
        die("Gradle version was not bumped")
    print("verify: every marker is in place")


patch_sig()
patch_gradle()
write(RELEASE, RELEASE_TEXT)
print("release notes: written")
verify()
print("done")
