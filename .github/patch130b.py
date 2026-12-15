# 13.0: show the historical frequency and the forecast under the best candidate, and put the
# same lines into the copied report. Computed on the refresh thread, never on the UI thread.
import io
import os

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SRC = os.path.join(ROOT, 'app', 'src', 'main', 'java', 'ai', 'goldintel')


def rd(name):
    with io.open(os.path.join(SRC, name), encoding='utf-8') as f:
        return f.read()


def wr(name, s):
    with io.open(os.path.join(SRC, name), 'w', encoding='utf-8') as f:
        f.write(s)


def once(s, old, new, what):
    if old not in s:
        raise SystemExit('missing: ' + what)
    return s.replace(old, new, 1)


s = rd('AppMain.kt')

s = once(
    s,
    '                val guarded = Gd.apply(f, all)\n                val diag = Ext.diag(f.c5, f.c15, f.c1h)',
    '                val guarded = Gd.apply(f, all)\n'
    '                var probLine = ""\n'
    '                try {\n'
    '                    var pick: Sig.Cand? = null\n'
    '                    var pi = 0\n'
    '                    while (pi < guarded.size) {\n'
    '                        if (guarded[pi].ok) {\n'
    '                            pick = guarded[pi]\n'
    '                            break\n'
    '                        }\n'
    '                        pi = pi + 1\n'
    '                    }\n'
    '                    if (pick == null && guarded.isNotEmpty()) pick = guarded[0]\n'
    '                    if (pick != null) probLine = Prob.text(pick, f.c5, f.c15, f.c1h)\n'
    '                } catch (e: Exception) {\n'
    '                    probLine = "الاحتمال التاريخي: غير متاح (" + (e.message ?: "خطأ") + ")"\n'
    '                }\n'
    '                val diag = Ext.diag(f.c5, f.c15, f.c1h)',
    'refresh prob')

s = once(s,
         '                    show(guarded, f, diag, bt, bt15, ctx, news)',
         '                    show(guarded, f, diag, bt, bt15, ctx, news, probLine)',
         'show call')

s = once(s,
         '    private fun show(list: List<Sig.Cand>, feed: Feed, diag: String, bt: Bt.Stats, bt15: Bt.Stats,\n'
         '                     ctx: List<Ctx.Trend>, news: List<News.Event>) {',
         '    private fun show(list: List<Sig.Cand>, feed: Feed, diag: String, bt: Bt.Stats, bt15: Bt.Stats,\n'
         '                     ctx: List<Ctx.Trend>, news: List<News.Event>, probLine: String) {',
         'show signature')

s = once(s,
         '            var sub = candidateText(c) + Wt.breakdown(c)\n',
         '            var sub = candidateText(c) + Wt.breakdown(c)\n'
         '            if (probLine.isNotEmpty()) sub = sub + "\\n" + probLine\n',
         'candidate sub')

s = once(s,
         '        logRefresh(use, c5, c15, c1h, blockedByNews == null)\n',
         '        logRefresh(use, c5, c15, c1h, blockedByNews == null)\n'
         '        if (probLine.isNotEmpty()) report = report + "\\n\\n" + probLine\n',
         'report append')

wr('AppMain.kt', s)
print('13.0 patch B applied: probability lines under the best candidate and in the report')
