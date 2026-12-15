# 16.0 patch: the app's look becomes one design system.
#
# Theme.kt is already the new file in this commit. Here AppMain.kt is rebuilt on top of it:
# every card comes from Th.card(), every header from Th.sectionHeader(), the tabs from Th.navTab(),
# the best card gets a glow border, the numbers sit in key-value rows, and the page, the app bar
# and the motion come from the same tokens. No value that was on screen is dropped.
#
# Every anchor must match exactly once; if one does not, the script stops before building.
import io
import sys

APP = "app/src/main/java/ai/goldintel/AppMain.kt"
GRADLE = "app/build.gradle.kts"
RELEASE = "RELEASE-16.0.md"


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


RELEASE_TEXT = """# Gold Intel 16.0 — نظام تصميم واحد

النسخة 16.0 · versionCode جديد.

## الجديد

- نظام تصميم واحد في Theme.kt: سلّم مسافات (4/8/12/16/24/32)، سلّم خطوط (عنوان · عنوان فرعي ·
  نص · تسمية · تعليق · أرقام مونو)، سلّم استدارة (8 · 16 · 999)، ومجموعة ألوان بأسماء معناها
  واضح مع الاحتفاظ بالذهبي الأساسي. كل كارت بيمر من نفس الهيلبر.
- خلفية الصفحة جرادينت رأسي هادي، والكروت بإطار 1px أفتح من السطح بدل الظلال، واستدارة 16،
  وحشو داخلي 16، وفرق 12 بين الكروت، وكل هيدر بقى بشريطة ذهبية صغيرة والعنوان بحجم أكبر.
- شريط علوي رفيع فيه اسم التطبيق والسعر اللحظي ونقطة صغيرة ملوّنة بتقول مصدر السعر (جسر MT5
  أخضر · بيانات عامة رمادي · بيانات متأخرة برتقالي).
- شريط تنقل سفلي: التاب النشط على حبة ذهبية، وتغيّر التابات بكريس فيد وتكبير قصير.
- حركة: أول ظهور لأي كارت بعد التحديث بيفيد ويطلع 8dp، كروت الصفحة ورا بعضها، والسعر بيفلش
  أخضر أو أحمر 250ms عند التغيير، وكارت أفضل توصية بقى بإطار متوهج بلون الإشارة بدل تعبئة ثابتة.
- أرقام أفضل توصية (الدخول · الوقف · الأهداف التلاتة · العائد/المخاطرة · الجودة) في صفوف
  مفتاح وقيمة: التسمية يمين والقيمة شمال، والأرقام مونو بأحجام أكبر من تسمياتها.
- عزل ثنائي الاتجاه للأرقام داخل السطور العربية، وعائلة خط واحدة للنص العربي بتباعد أسطر ثابت.

## اللي ما اتغيرش

كل الكروت والكروت الفرعية والمؤشرات والاستراتيجيات والأرقام والحدود والأزرار، والتحديث كل
20 ثانية، والتيك كل 3 ثواني، والإشعارات، والشارت وكل أدواته، وحاسبة المخاطرة، والتصدير
والمشاركة والفحص الذاتي. وقيم الأرقام نفسها زي ما هي.
"""


def patch_app():
    t = read(APP)

    # fields
    t = rep(t, """    private lateinit var sigBox: LinearLayout
""", """    private lateinit var sigBox: LinearLayout

    private lateinit var barPrice: TextView
    private lateinit var srcDot: View
    private lateinit var topKv: LinearLayout
""")
    t = rep(t, """    private var snapAt = 0L
""", """    private var snapAt = 0L
    private var srcBridge = false
    private var srcStale = false
    private var dotCol = Int.MIN_VALUE
""")

    # one card, one header
    t = span(t, "    private fun head(caption: String): LinearLayout {",
             "    private fun chip(", """    /** One card, one look: surface, padding, gap and header all come from the design system. */
    private fun head(caption: String): LinearLayout {
        val body = Th.card(this)
        body.addView(Th.sectionHeader(this, caption))
        return body
    }

""")
    t = span(t, "    private fun chip(", "    private fun tab(",
             """    private fun chip(text: String, color: Int): TextView = Th.pill(this, text, color, false)

""")
    t = span(t, "    private fun tab(", "    private fun addGroup(",
             """    private fun tab(label: String): TextView {
        val t = Th.navTab(this, label, false)
        val lp = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        lp.leftMargin = Th.dp(this, Th.Sp.XS)
        lp.rightMargin = Th.dp(this, Th.Sp.XS)
        t.layoutParams = lp
        t.isClickable = true
        t.setOnClickListener { select(tabs.indexOf(t)) }
        return t
    }

""")
    t = span(t, "    private fun select(i: Int) {", "    private fun flash(fill: Int) {",
             """    /** Switching a tab: the new page cross-fades in, its cards rise one after the other. */
    private fun select(i: Int) {
        if (i < 0 || i >= groups.size || i == active) return
        active = i
        content.removeAllViews()
        for (v in groups[i]) content.addView(v)
        var k = 0
        while (k < tabs.size) {
            val on = k == i
            Th.paintNavTab(tabs[k], on, this)
            if (on) Th.pop(tabs[k])
            k = k + 1
        }
        Th.fadeIn(content, 150L)
        Th.revealAll(content, 8, 170L, 12L)
        scroll.scrollTo(0, 0)
    }

""")

    # the page gradient and the thin app bar
    t = span(t, "        val outer = LinearLayout(this)", "        outer.addView(status)",
             r'''        val outer = LinearLayout(this)
        outer.orientation = LinearLayout.VERTICAL
        outer.background = Th.pageBg(this)
        outer.setPadding(Th.dp(this, Th.Sp.L), Th.dp(this, Th.Sp.XL), Th.dp(this, Th.Sp.L), 0)

        // The thin app bar: the app name, the live price, and one dot for where that price came from.
        val appBar = LinearLayout(this)
        appBar.orientation = LinearLayout.HORIZONTAL
        appBar.gravity = Gravity.CENTER_VERTICAL
        srcDot = View(this)
        val dotLp = LinearLayout.LayoutParams(Th.dp(this, 9), Th.dp(this, 9))
        dotLp.leftMargin = Th.dp(this, 1)
        dotLp.rightMargin = Th.dp(this, 1)
        srcDot.background = Th.dot(this, Th.MUTED)
        appBar.addView(srcDot, dotLp)
        val nameT = Th.label(this, "Gold Intelligence", Th.Ts.APPBAR, Th.TEXT_PRIMARY, true)
        nameT.setPadding(Th.dp(this, Th.Sp.S), 0, 0, 0)
        appBar.addView(nameT)
        appBar.addView(View(this), LinearLayout.LayoutParams(0, Th.dp(this, 1), 1f))
        barPrice = Th.number(this, "—", Th.Ts.NUM_M, Th.TEXT_PRIMARY, true)
        appBar.addView(barPrice)
        outer.addView(appBar)

        // The three targets are pinned left-to-right, so RTL does not reverse them on screen.
        val targets = "\u202A" + Tune.TP1_LABEL + " · " + Tune.TP2_LABEL + " · " +
            Tune.TP3_LABEL + "\u202C"
        val sub = Th.caption(this, "XAUUSD · حساب سنت · أهداف " + targets,
            Th.Ts.LABEL, Th.TEXT_SECONDARY)
        sub.setPadding(0, Th.dp(this, Th.Sp.XS), 0, 0)
        outer.addView(sub)
        status = Th.caption(this, "بيتم التحميل…", Th.Ts.CAPTION, Th.TEXT_SECONDARY)
        status.setPadding(0, Th.dp(this, Th.Sp.XS), 0, 0)
''')

    t = rep(t, """        scroll = ScrollView(this)
        scroll.setBackgroundColor(Th.BG)
""", """        scroll = ScrollView(this)
        scroll.setBackgroundColor(0)
""")

    # the price and the best card
    t = rep(t, """        priceT = Th.text(this, "—", 33f, Th.TX, true)
        priceT.setTypeface(Typeface.MONOSPACE, Typeface.BOLD)
        priceT.setPadding(0, Th.dp(this, 6), 0, 0)
""", """        priceT = Th.number(this, "—", Th.Ts.NUM_XL, Th.TEXT_PRIMARY, true)
        priceT.setPadding(0, Th.dp(this, Th.Sp.S), 0, 0)
""")
    t = rep(t, """        topSub = Th.text(this, "—", 12.5f, Th.TX)
        topSub.setTypeface(Typeface.MONOSPACE)
        topSub.setPadding(0, Th.dp(this, 8), 0, 0)
        topCard.addView(topSub)
""", """        topSub = Th.label(this, "—", Th.Ts.BODY, Th.TEXT_PRIMARY)
        topSub.setPadding(0, Th.dp(this, Th.Sp.S), 0, 0)
        topCard.addView(topSub)
        // The best candidate's numbers, one row each: label on the right, value pinned left.
        topKv = LinearLayout(this)
        topKv.orientation = LinearLayout.VERTICAL
        topCard.addView(topKv)
""")

    # the bottom navigation bar
    t = rep(t, """        val bar = LinearLayout(this)
        bar.orientation = LinearLayout.HORIZONTAL
        bar.setPadding(0, Th.dp(this, 6), 0, Th.dp(this, 10))
""", """        val nav = LinearLayout(this)
        nav.orientation = LinearLayout.VERTICAL
        nav.background = Th.round(Th.SURFACE, 0, 0, this)
        nav.addView(Th.divider(this))
        val bar = LinearLayout(this)
        bar.orientation = LinearLayout.HORIZONTAL
        bar.setPadding(Th.dp(this, Th.Sp.XS), Th.dp(this, Th.Sp.S),
            Th.dp(this, Th.Sp.XS), Th.dp(this, Th.Sp.S))
""")
    t = rep(t, """        outer.addView(bar)

        select(0)""", """        nav.addView(bar)
        outer.addView(nav)

        select(0)""")

    # the source dot and the bar price keep up with every refresh and every tick
    t = rep(t, """        srcT.text = Fd.srcLine(feed)
        srcT.setTextColor(if (feed.bridge && !stale) Th.ACC else Th.MU)
""", """        srcT.text = Fd.srcLine(feed)
        srcT.setTextColor(if (feed.bridge && !stale) Th.ACC else Th.MU)
        srcBridge = feed.bridge && !stale
        srcStale = stale
        paintBar()
""")
    t = rep(t, """                    srcT.setTextColor(if (viaBridge) Th.ACC else Th.MU)
""", """                    srcT.setTextColor(if (viaBridge) Th.ACC else Th.MU)
                    srcBridge = viaBridge
""")
    t = rep(t, """                    paintQuoteAge(true)
                }
""", """                    paintQuoteAge(true)
                }
                paintBar()
""")

    # the best card: a glow border in the signal's own colour, and no stale number rows
    t = rep(t, """            topCard.background = Th.round(0xFF2A2410.toInt(), Th.CARD_EDGE, 18, this)""",
            """            topCard.background = Th.glow(this, Th.ACCENT)""", 2)
    t = rep(t, """            chart.setSignal(null, null, null, null, null)""",
            """            chart.setSignal(null, null, null, null, null)
            topKv.removeAllViews()""", 2)
    t = rep(t, """            topCard.background = Th.round(
                if (c.dir == "buy") 0xFF0E2A20.toInt() else 0xFF2A1216.toInt(),
                Th.CARD_EDGE, 18, this)
""", """            topCard.background = Th.glow(this, if (c.dir == "buy") Th.UP else Th.DN)
""")

    # the numbers move from the prose block into the key-value rows
    t = rep(t, """            var sub = candidateText(c) + Wt.breakdown(c)
""", """            var sub = Wt.breakdown(c).trim()
""")
    t = rep(t, """            if (stale) sub = sub + "\\nبيانات متأخرة: التحليل على آخر شمعة متاحة"
            topSub.text = sub
""", """            if (stale) sub = sub + "\\nبيانات متأخرة: التحليل على آخر شمعة متاحة"
            topSub.text = sub
            fillTopKv(c)
""")

    # the cards appear once per refresh
    t = rep(t, """        btn.isEnabled = true
        btn.text = "تحديث الآن"
        refreshing = false
    }
""", """        btn.isEnabled = true
        btn.text = "تحديث الآن"
        refreshing = false
        // The first time a card appears after a refresh it fades in and rises 8dp.
        Th.revealAll(content, 8, 170L, 18L)
    }
""")

    # the old one-string candidate block gives way to the rows; the values stay
    t = span(t, "    /** A run of Latin and numbers pinned left-to-right",
             "    private fun logRefresh(", "")
    t = rep(t, """    private fun logRefresh(list: List<Sig.Cand>, feed: Feed, accepted: Boolean) {
""", """    /** The best candidate's numbers as key-value rows: every number the card showed, kept. */
    private fun fillTopKv(c: Sig.Cand) {
        topKv.removeAllViews()
        topKv.addView(Th.kvRow(this, "دخول", Zn.line(c.entryLo, c.entryHi, c.entry), Th.TEXT_PRIMARY))
        topKv.addView(Th.kvRow(this, "وقف", fmt(c.stop), Th.DN,
            fmt(abs(c.entry - c.stop)) + " نقطة"))
        topKv.addView(Th.kvRow(this, "هدف 1", Zn.line(c.tp1Lo, c.tp1Hi, c.tp1), Th.ACCENT,
            "TP1 " + Tune.TP1_LABEL + " · " + c.eta1))
        topKv.addView(Th.kvRow(this, "هدف 2", Zn.line(c.tp2Lo, c.tp2Hi, c.tp2), Th.ACCENT,
            "TP2 " + Tune.TP2_LABEL + " · " + c.eta2))
        topKv.addView(Th.kvRow(this, "هدف 3", Zn.line(c.tp3Lo, c.tp3Hi, c.tp3), Th.ACCENT,
            "TP3 " + Tune.TP3_LABEL + " · " + c.eta3))
        topKv.addView(Th.kvRow(this, "عائد/مخاطرة", fmt(c.rr), Th.TEXT_PRIMARY,
            "الجودة " + c.score + "/100"))
    }

    /** The thin app bar mirrors the price on screen and colours the source dot. */
    private fun paintBar() {
        barPrice.text = priceT.text
        barPrice.setTextColor(priceT.currentTextColor)
        val col = if (srcStale) Th.WARN else if (srcBridge) Th.UP else Th.MUTED
        // The dot only repaints when its colour actually changes, so the 3s ticker stays cheap.
        if (col != dotCol) {
            dotCol = col
            srcDot.background = Th.dot(this, col)
        }
    }

    private fun logRefresh(list: List<Sig.Cand>, feed: Feed, accepted: Boolean) {
""")

    write(APP, t)


def patch_gradle():
    g = read(GRADLE)
    g = rep(g, "versionCode = 44", "versionCode = 45")
    g = rep(g, 'versionName = "15.3"', 'versionName = "16.0"')
    write(GRADLE, g)


def verify():
    a = read(APP)
    for probe in ("Th.card(this)", "Th.sectionHeader(this, caption)", "Th.navTab(this, label, false)",
                  "Th.paintNavTab(tabs[k], on, this)", "Th.pageBg(this)", "Th.divider(this)",
                  "Th.glow(this, if (c.dir == \"buy\") Th.UP else Th.DN)", "fillTopKv(c)",
                  "private fun fillTopKv(c: Sig.Cand)", "private fun paintBar()",
                  "Th.revealAll(content, 8, 170L, 18L)", "Th.kvRow(this, \"دخول\"",
                  "private lateinit var topKv: LinearLayout", "Th.Ts.APPBAR",
                  "srcBridge = feed.bridge && !stale", "paintBar()"):
        if probe not in a:
            die("AppMain missing: " + probe)
    for gone in ("private fun candidateText", "private fun ltr(", "Th.round(0xFF2A2410.toInt()",
                 "priceT.setTypeface(Typeface.MONOSPACE, Typeface.BOLD)"):
        if gone in a:
            die("AppMain still holds: " + gone)
    if a.count("private fun head(caption: String): LinearLayout {") != 1:
        die("head() was not replaced once")
    if "versionCode = 45" not in read(GRADLE) or 'versionName = "16.0"' not in read(GRADLE):
        die("Gradle version was not bumped")
    print("verify: every marker is in place")


patch_app()
patch_gradle()
write(RELEASE, RELEASE_TEXT)
print("release notes: written")
verify()
print("done")
