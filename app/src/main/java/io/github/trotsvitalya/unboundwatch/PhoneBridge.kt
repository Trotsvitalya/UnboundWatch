package io.github.trotsvitalya.unboundwatch

import android.annotation.SuppressLint
import android.app.*
import android.appwidget.*
import android.content.*
import android.media.*
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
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

    private var lastToggle = -1000L

    fun music(code: Int) {
        val audio = app.getSystemService(AudioManager::class.java)
        if (code in 1..5) {
            when (mediaAction(code, false)) {
                MediaAction.PREVIOUS -> key(audio, KeyEvent.KEYCODE_MEDIA_PREVIOUS)
                MediaAction.NEXT -> key(audio, KeyEvent.KEYCODE_MEDIA_NEXT)
                MediaAction.LOUDER,
                MediaAction.QUIETER ->
                    runCatching {
                        audio.adjustStreamVolume(
                            AudioManager.STREAM_MUSIC,
                            if (code == 4) 1 else -1,
                            0,
                        )
                    }
                else -> return
            }
            return
        }
        if (code !in listOf(0, 6, 7)) return
        val now = SystemClock.elapsedRealtime()
        if (now - lastToggle < 350) return
        lastToggle = now
        // Notification access is optional. Without it Android still routes media keys.
        val sessions =
            runCatching {
                    app.getSystemService(MediaSessionManager::class.java)
                        .getActiveSessions(ComponentName(app, NotificationRelay::class.java))
                }
                .getOrNull()
                .orEmpty()
        val active =
            sessions.firstOrNull {
                it.playbackState?.state in
                    listOf(PlaybackState.STATE_PLAYING, PlaybackState.STATE_BUFFERING)
            }
        val playing = active != null || audio.isMusicActive
        val controller =
            active
                ?: sessions.firstOrNull {
                    !playing && it.playbackState?.state == PlaybackState.STATE_PAUSED
                }
        val pause = mediaAction(code, playing) == MediaAction.PAUSE
        val action = if (pause) PlaybackState.ACTION_PAUSE else PlaybackState.ACTION_PLAY
        val supported = controller?.playbackState?.actions ?: 0L
        val handled =
            controller != null &&
                (supported and action) != 0L &&
                runCatching {
                        if (pause) controller.transportControls.pause()
                        else controller.transportControls.play()
                    }
                    .isSuccess
        if (!handled) {
            val toggleOnly = (supported and PlaybackState.ACTION_PLAY_PAUSE) != 0L
            val keyCode =
                when {
                    toggleOnly -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
                    pause -> KeyEvent.KEYCODE_MEDIA_PAUSE
                    else -> KeyEvent.KEYCODE_MEDIA_PLAY
                }
            if (!key(audio, keyCode)) return
        }
        watch.trace("Media $code • " + if (pause) "pause" else "play")
        watch.send(playerState(!pause), silent = true)
    }

    private fun key(audio: AudioManager, key: Int): Boolean =
        runCatching {
                val t = SystemClock.uptimeMillis()
                audio.dispatchMediaKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_DOWN, key, 0))
                audio.dispatchMediaKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_UP, key, 0))
            }
            .isSuccess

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
                else model.tryReconnect()
                handler.postDelayed(this, 300000)
            }
        }

    override fun onBind(intent: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        model.starting = false
        if (!model.enabled("background") || model.saved == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        try {
            startForeground(200, notification(R.string.background, true))
            model.service = true
            model.weather.schedule()
            model.tryReconnect()
            handler.removeCallbacks(tick)
            handler.postDelayed(tick, 300000)
        } catch (_: RuntimeException) {
            model.set("background", false)
            model.notice = R.string.io_error
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    override fun onDestroy() {
        handler.removeCallbacks(tick)
        model.service = false
        if (!model.visible) model.reset()
        super.onDestroy()
    }
}

class NotificationRelay : NotificationListenerService() {
    private val recent = RecentAlerts()

    override fun onListenerConnected() {
        super.onListenerConnected()
        model.notificationListener(true)
    }

    override fun onListenerDisconnected() {
        model.notificationListener(false)
        recent.clear()
        super.onListenerDisconnected()
    }

    override fun onDestroy() {
        model.notificationListener(false)
        recent.clear()
        super.onDestroy()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val w = model
        val pkg = sbn.packageName
        if (pkg == packageName || !w.trusted() || !w.state.forwarding) return
        val mode = w.prefs.alertMode(pkg)
        if (mode == AlertMode.OFF || w.prefs.alertsMuted(LocalTime.now())) return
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
        val dedup = w.enabled("alertsDedup", true)
        if (dedup && recent.contains(pkg, full, now)) return
        if (n.category == Notification.CATEGORY_TRANSPORT) {
            if (
                w.enabled("title") &&
                    mode == AlertMode.TEXT &&
                    w.forward(title, song = true) &&
                    dedup
            )
                recent.record(pkg, full, now)
            return
        }
        val label =
            runCatching {
                    packageManager
                        .getApplicationLabel(packageManager.getApplicationInfo(pkg, 0))
                        .toString()
                }
                .getOrDefault(pkg)
        val text = if (mode == AlertMode.NAME) label else "$label: $full"
        val type =
            when (pkg) {
                "org.telegram.messenger" -> 14
                "com.viber.voip" -> 15
                else -> 128
            }
        if (w.forward(text, type) && dedup) recent.record(pkg, full, now)
    }
}
