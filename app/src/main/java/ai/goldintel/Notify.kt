package ai.goldintel

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import java.util.ArrayList

/** Signal notifications.
 *  Local notifications only: no push service, no server, no account.
 *  One setup (timeframe + direction + strategy) alerts at most once every 45 minutes.
 *  No notification goes out inside the thin 21:00-01:59 UTC window, and none for a 5m
 *  candidate that fights the 1h bias: it still shows on screen, it just does not alert. */
object Notifier {

    const val CHANNEL = "gold_intel_signals"
    const val CHANNEL_SERVICE = "gold_intel_service"
    const val ID_SIGNAL = 11
    const val ID_SERVICE = 12

    /** A candidate may alert only at this quality or above. */
    const val MIN_ALERT_SCORE = 65

    private const val PREF = "gold_intel_notify"
    private const val COOLDOWN_MS = 45L * 60L * 1000L

    private var lastKey = ""
    private var lastAt = 0L

    fun setup(ctx: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val a = NotificationChannel(CHANNEL, "توصيات الذهب", NotificationManager.IMPORTANCE_HIGH)
            a.description = "توصية جديدة مقبولة من محرك التحليل"
            val b = NotificationChannel(CHANNEL_SERVICE, "مراقبة السوق",
                NotificationManager.IMPORTANCE_LOW)
            b.description = "تنبيه ثابت أثناء تشغيل المراقبة في الخلفية"
            nm.createNotificationChannel(a)
            nm.createNotificationChannel(b)
        }
    }

    private fun openIntent(ctx: Context): PendingIntent? {
        val i = Intent(ctx, MainActivity::class.java)
        i.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        var flags = PendingIntent.FLAG_UPDATE_CURRENT
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) flags = flags or PendingIntent.FLAG_IMMUTABLE
        return PendingIntent.getActivity(ctx, 0, i, flags)
    }

    fun post(ctx: Context, title: String, text: String, id: Int, channel: String) {
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val b = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
            Notification.Builder(ctx, channel) else Notification.Builder(ctx)
        b.setContentTitle(title).setContentText(text)
            .setSmallIcon(android.R.drawable.stat_sys_warning)
            .setAutoCancel(true)
        val pi = openIntent(ctx)
        if (pi != null) b.setContentIntent(pi)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.JELLY_BEAN) {
            b.setStyle(Notification.BigTextStyle().bigText(text))
        }
        nm.notify(id, b.build())
    }

    /** Dedupe key: timeframe + direction, plus the strategy name when the candidate
     *  carries one. Never the entry price or the score: both move on every refresh. */
    private fun keyOf(c: Sig.Cand): String {
        val s = c.structure
        val strat = if (s == "up" || s == "down" || s == "range") "" else s
        return c.tf + "|" + c.dir + "|" + strat
    }

    /** At most one notification per refresh: the highest accepted candidate, and only
     *  when its setup has not alerted in the last 45 minutes. A rejected candidate never alerts. */
    fun maybe(ctx: Context, list: List<Sig.Cand>) {
        if (Eight.thinHour(System.currentTimeMillis())) return
        var best: Sig.Cand? = null
        val setups = HashSet<String>()
        for (c in list) {
            if (!c.ok) continue
            if (c.score < MIN_ALERT_SCORE) continue
            setups.add(keyOf(c))
            val b = best
            if (b == null || c.score > b.score) best = c
        }
        val pick = best ?: return
        val k = keyOf(pick)
        val now = System.currentTimeMillis()
        if (k == lastKey && now - lastAt < COOLDOWN_MS) return
        val prefs = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        val at = prefs.getLong(k, 0L)
        if (at > 0L && now - at < COOLDOWN_MS) return
        prefs.edit().putLong(k, now).apply()
        lastKey = k
        lastAt = now

        var others = 0
        for (s in setups) if (s != k) others = others + 1
        val title = "توصية: " + (if (pick.dir == "buy") "شراء " else "بيع ") + pick.tf
        var text = "منطقة الدخول " + Zn.compact(pick.entryLo, pick.entryHi, pick.entry) +
            " · وقف " + fmt(pick.stop) +
            " · هدف 1 " + Zn.compact(pick.tp1Lo, pick.tp1Hi, pick.tp1) +
            " · جودة " + pick.score + "/100"
        if (others > 0) text = text + " · في " + others + " توصية تانية مستنية"
        post(ctx, title, text, ID_SIGNAL, CHANNEL)
    }

    fun reset() {
        lastKey = ""
        lastAt = 0L
    }
}

/** Polls the market in the background while the app is running a monitor.
 *  It computes the same engines as the screen: no shortcut, no cached guesses.
 *  The bridge, when it is set, is the source of the candles and the tick; the guards block a
 *  candidate the way they do on the screen, and stale data never produces a notification. */
class ScanService : Service() {

    private val ui = Handler(Looper.getMainLooper())
    private var tick: Runnable? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        Notifier.setup(this)
        val b = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
            Notification.Builder(this, Notifier.CHANNEL_SERVICE) else Notification.Builder(this)
        b.setContentTitle("مراقبة الذهب شغالة")
            .setContentText("بتفحص السوق كل دقيقة وتبعتلك لو ظهرت توصية")
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setOngoing(true)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(Notifier.ID_SERVICE, b.build(),
                android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(Notifier.ID_SERVICE, b.build())
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (tick == null) {
            val r = object : Runnable {
                override fun run() {
                    work()
                    ui.postDelayed(this, 60000)
                }
            }
            tick = r
            ui.post(r)
        }
        return START_STICKY
    }

    private fun work() {
        Thread {
            try {
                val f = Fd.load(this)
                // 15.2: the background monitor watches the same timeframes the screen does.
                val tfs = ArrayList<Pair<String, List<C>>>()
                for (tf in Tf.LIST) {
                    val cs = f.series(tf)
                    if (cs.size >= 60) tfs.add(Pair(tf, cs))
                }
                val all = ArrayList<Sig.Cand>()
                all.addAll(Sig.scan(tfs, f.price, 70))
                all.addAll(Ext.strategies(tfs, f.price, 70))
                all.sortByDescending { it.score }
                val guarded = Gd.apply(f, all)
                if (!f.stale) {
                    val bias = Eight.frameBias(f.c1h)
                    val safe = ArrayList<Sig.Cand>()
                    for (cd in guarded) if (!Eight.frameBlocked(cd, bias)) safe.add(cd)
                    Notifier.maybe(this, safe)
                }
            } catch (e: Exception) {
                Notifier.post(this, "انقطع الاتصال بالبيانات",
                    "المراقبة لسه شغالة وهتحاول تاني، لكن مفيش توصية بدون بيانات حية",
                    13, Notifier.CHANNEL)
            }
        }.start()
    }

    override fun onDestroy() {
        tick?.let { ui.removeCallbacks(it) }
        tick = null
        super.onDestroy()
    }
}
