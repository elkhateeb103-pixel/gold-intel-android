# One-shot patch for 9.1: adds the share-with-Pally button to the analysis tab.
# The workflow applies this, builds the APK, commits and publishes it.
# Safe to run twice: when the button is already there it changes nothing.

import io
import sys

APP = "app/src/main/java/ai/goldintel/AppMain.kt"

with io.open(APP, encoding="utf-8") as f:
    src = f.read()

if "shareSnapshot()" in src:
    print("already applied")
    sys.exit(0)


def once(old, new):
    global src
    if src.count(old) != 1:
        sys.exit("anchor not found exactly once: " + repr(old[:60]))
    src = src.replace(old, new)


METHOD = (
    "    /** One tap: the snapshot of the last refresh goes to the Android share sheet, never straight to an app. */\n"
    "    private fun shareSnapshot() {\n"
    "        val f = snapFeed\n"
    "        if (f == null) {\n"
    "            status.text = \"لسه مفيش تحليل كامل - استنى أول تحديث وبعدين ابعت اللقطة\"\n"
    "            return\n"
    "        }\n"
    "        val body = try {\n"
    "            Snap.text(lastCands ?: emptyList(), f, snapNews, snapAt)\n"
    "        } catch (e: Exception) {\n"
    "            fileT.setTextColor(Th.ACC)\n"
    "            fileT.text = \"بناء اللقطة فشل: \" + (e.message ?: \"خطأ\")\n"
    "            return\n"
    "        }\n"
    "        if (!Snap.share(this, body)) {\n"
    "            fileT.setTextColor(Th.ACC)\n"
    "            fileT.text = \"مفيش تطبيق يشارك نص عادي على الجهاز\"\n"
    "            return\n"
    "        }\n"
    "        fileT.setTextColor(Th.TX)\n"
    "        fileT.text = \"اللقطة \" + body.length + \" حرف · اختار تيليجرام وابعت لبولي\"\n"
    "        status.text = \"اتفتح شيت المشاركة - اختار التطبيق\"\n"
    "    }\n"
    "\n"
)

once(
    "    private var lastCands: List<Sig.Cand>? = null\n",
    "    private var lastCands: List<Sig.Cand>? = null\n"
    "    private var snapFeed: Feed? = null\n"
    "    private var snapNews: List<News.Event> = emptyList()\n"
    "    private var snapAt = 0L\n",
)

once(
    "        tc.addView(shareB)\n",
    "        tc.addView(shareB)\n"
    "        val pallyB = Th.action(this, \"شارك مع بولي\")\n"
    "        pallyB.setOnClickListener { shareSnapshot() }\n"
    "        tc.addView(pallyB)\n",
)

once(
    "        status.setTextColor(Th.MU)\n",
    "        status.setTextColor(Th.MU)\n"
    "        snapFeed = feed\n"
    "        snapNews = news\n"
    "        snapAt = nowMs\n",
)

once(
    "    private fun copyReport() {\n",
    METHOD + "    private fun copyReport() {\n",
)

with io.open(APP, "w", encoding="utf-8", newline="\n") as f:
    f.write(src)

print("patched " + APP)
