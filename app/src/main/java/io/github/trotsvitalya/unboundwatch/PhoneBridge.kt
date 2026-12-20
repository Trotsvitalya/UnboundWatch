package io.github.trotsvitalya.unboundwatch

import android.annotation.SuppressLint
import android.app.*
import android.appwidget.*
import android.content.*
import android.media.*
import android.os.*
import android.service.notification.*
import android.view.KeyEvent
import android.widget.RemoteViews
import java.time.*

private fun Context.notification(id: Int, persistent: Boolean = false): Notification {
    val channel = if (persistent) "connection" else "alerts"
    val manager = getSystemService(NotificationManager::class.java)
    manager.createNotificationChannel(
        NotificationChannel(
            channel,
            getString(if (persistent) R.string.background else R.string.alerts),
            if (persistent) NotificationManager.IMPORTANCE_LOW
            else NotificationManager.IMPORTANCE_DEFAULT,
        )
    )
    return Notification.Builder(this, channel)
        .setSmallIcon(R.drawable.ic_watch)
        .setContentTitle("UnboundWatch")
        .setContentText(getString(id))
        .setOngoing(persistent)
        .setContentIntent(openWatch())
        .setAutoCancel(!persistent)
        .build()
}

private fun Context.openWatch() =
    PendingIntent.getActivity(
        this,
        0,
        Intent(this, MainActivity::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

class PhoneBridge(private val app: Application, private val watch: WatchModel) {
    private val handler = Handler(Looper.getMainLooper())
    private var tone: Ringtone? = null
    private val end = Runnable { ring(false) }

    fun ring(on: Boolean) {
        tone?.stop()
        tone = null
        handler.removeCallbacks(end)
        if (on) {
            tone =
                RingtoneManager.getRingtone(
                    app,
                    RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE),
                )
            tone?.play()
            handler.postDelayed(end, 10000)
        }
    }

    fun music(action: Int) {
        val audio = app.getSystemService(AudioManager::class.java)
        if (action == 4 || action == 5) {
            runCatching {
                audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, if (action == 4) 1 else -1, 0)
            }
            return
        }
        val key =
            when (action) {
                0 -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
                1 -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
                2 -> KeyEvent.KEYCODE_MEDIA_NEXT
                6 -> KeyEvent.KEYCODE_MEDIA_PLAY
                7 -> KeyEvent.KEYCODE_MEDIA_PAUSE
                else -> return
            }
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, key))
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, key))
    }

    @SuppressLint("MissingPermission")
    fun alert(id: Int, text: Int) {
        if (
            Build.VERSION.SDK_INT < 33 ||
                app.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) ==
                    android.content.pm.PackageManager.PERMISSION_GRANTED
        )
            app.getSystemService(NotificationManager::class.java).notify(id, app.notification(text))
    }

    fun battery(value: Int) {
        val p = watch.prefs
        val threshold = p.getInt("low", 20)
        if (value <= threshold && watch.enabled("alertLow") && !watch.enabled("warned")) {
            alert(300, R.string.low_battery)
            watch.set("warned", true)
        }
        if (value > threshold && watch.enabled("warned")) watch.set("warned", false)
        p.edit().putInt("percent", value).putLong("updated", System.currentTimeMillis()).apply()
        WatchWidget.update(app)
    }

    fun steps(value: Int) {
        val p = watch.prefs
        val today = LocalDate.now().toString()
        p.edit().putInt("steps", value).putString("day", today).apply()
        if (
            watch.enabled("goalAlert") &&
                value >= p.getInt("goal", 10000) &&
                p.getString("reached", "") != today
        ) {
            p.edit().putString("reached", today).apply()
            alert(302, R.string.goal_met)
        }
        if (watch.enabled("tasker")) {
            app.sendBroadcast(
                Intent("io.github.trotsvitalya.unboundwatch.SYNC")
                    .setPackage("net.dinglisch.android.taskerm")
                    .putExtra("steps", value)
                    .putExtra("battery", p.getInt("percent", -1))
            )
        }
        WatchWidget.update(app)
    }
}

class WatchWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) =
        update(context)

    companion object {
        fun update(context: Context) {
            val p = context.model.prefs
            val v = RemoteViews(context.packageName, R.layout.widget)
            val date = p.getLong("updated", 0L)
            val steps =
                if (p.getString("day", "") == LocalDate.now().toString())
                    p.getInt("steps", 0).toString()
                else "—"
            val time =
                if (date > 0)
                    java.text.DateFormat.getDateTimeInstance(3, 3).format(java.util.Date(date))
                else "—"
            v.setTextViewText(
                R.id.widget_text,
                "UnboundWatch   " +
                    (if (date > 0) "${p.getInt("percent",0)}%" else "—") +
                    "\n" +
                    context.getString(R.string.steps) +
                    "   " +
                    steps +
                    "\n" +
                    time,
            )
            v.setOnClickPendingIntent(R.id.widget_text, context.openWatch())
            AppWidgetManager.getInstance(context)
                .updateAppWidget(ComponentName(context, WatchWidget::class.java), v)
        }
    }
}

class SyncService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private val tick =
        object : Runnable {
            override fun run() {
                if (model.state.percent != null && !model.state.busy) model.refresh()
                else if (
                    model.state.selected == null &&
                        model.enabled("auto", true) &&
                        model.state.message != R.string.scanning
                )
                    model.saved?.let(model::connect)
                handler.postDelayed(this, 300000)
            }
        }

    override fun onBind(intent: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        model.starting = false
        try {
            startForeground(200, notification(R.string.background, true))
            model.service = true
            handler.removeCallbacks(tick)
            handler.postDelayed(tick, 300000)
        } catch (_: SecurityException) {
            stopSelf()
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        handler.removeCallbacks(tick)
        model.service = false
        if (!model.visible) model.reset()
        super.onDestroy()
    }
}

class NotificationRelay : NotificationListenerService() {
    private var lastKey = ""
    private var lastTime = 0L

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val w = model
        val pkg = sbn.packageName
        if (pkg == packageName || !w.trusted() || !w.enabled("relay")) return
        val allowed = w.prefs.getStringSet("allowed", emptySet()).orEmpty()
        if (pkg !in allowed) return
        val n = sbn.notification
        if (
            n.flags and Notification.FLAG_GROUP_SUMMARY != 0 ||
                n.visibility == Notification.VISIBILITY_SECRET
        )
            return
        val title = n.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val body = n.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        val full = listOf(title, body).filter { it.isNotBlank() }.joinToString(": ")
        if (
            full.isBlank() ||
                (sbn.isOngoing &&
                    n.category != Notification.CATEGORY_CALL &&
                    n.category != Notification.CATEGORY_TRANSPORT)
        )
            return
        val exclude = w.prefs.getString("filter", "").orEmpty().split(',').map { it.trim() }
        if (exclude.any { it.isNotEmpty() && full.contains(it, true) }) return
        val now = SystemClock.elapsedRealtime()
        if (lastKey == sbn.key && now - lastTime < 5000) return
        lastKey = sbn.key
        lastTime = now
        if (n.category == Notification.CATEGORY_TRANSPORT) {
            if (w.enabled("title") && !w.enabled("hide", true))
                w.send(Protocol.frame(68, bytes(0) + title.utf8(100)), silent = true)
            return
        }
        val label =
            runCatching {
                    packageManager
                        .getApplicationLabel(packageManager.getApplicationInfo(pkg, 0))
                        .toString()
                }
                .getOrDefault(pkg)
        val text = if (w.enabled("hide", true)) label else "$label: $full"
        val type =
            when (pkg) {
                "org.telegram.messenger" -> 14
                "com.viber.voip" -> 15
                else -> 128
            }
        w.send(Protocol.message(text, type), silent = true)
    }
}
