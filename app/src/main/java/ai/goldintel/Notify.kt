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

/** Signal notifications.
 *  Local notifications only: no push service, no server, no account.
 *  A signal is announced once; the same candidate never repeats. */
object Notifier {

    const val CHANNEL = "gold_intel_signals"
    const val CHANNEL_SERVICE = "gold_intel_service"
    const val ID_SIGNAL = 11
    const val ID_SERVICE = 12

    private var lastKey = ""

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

    /** Notify only for a new accepted candidate, never for the same one twice. */
    fun maybe(ctx: Context, list: List<Sig.Cand>) {
        var best: Sig.Cand? = null
        for (c in list) {
            if (c.ok) {
                best = c
                break
            }
        }
        if (best == null) return
        val key = best.tf + best.dir + fmt(best.entry) + best.score
        if (key == lastKey) return
        lastKey = key
        val title = "توصية: " + (if (best.dir == "buy") "شراء " else "بيع ") + best.tf
        val text = "دخول " + fmt(best.entry) + " · وقف " + fmt(best.stop) +
            " · TP1 " + fmt(best.tp1) + " · جودة " + best.score + "/100"
        post(ctx, title, text, ID_SIGNAL, CHANNEL)
    }

    fun reset() {
        lastKey = ""
    }
}

/** Polls the market in the background while the app is running a monitor.
 *  It computes the same engines as the screen: no shortcut, no cached guesses. */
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
                val c5 = Net.candles("5m", "5d")
                val c15 = Net.candles("15m", "1mo")
                val c1h = Net.candles("1h", "2y")
                val sp = Net.spot()
                val tfs = listOf(Pair("5m", c5), Pair("15m", c15), Pair("1h", c1h))
                val all = ArrayList<Sig.Cand>()
                all.addAll(Sig.scan(tfs, sp, 70))
                all.addAll(Ext.strategies(tfs, sp, 70))
                all.sortByDescending { it.score }
                Notifier.maybe(this, all)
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
