package com.focuscore

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.focuscore.data.RemoteTimerSync
import com.focuscore.data.TimerStore
import com.focuscore.data.TimerTransition
import com.focuscore.model.Quotes
import com.focuscore.model.TimerUiState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class FocusService : Service() {

    companion object {
        const val ACTION_CMD_START = "com.focuscore.action.CMD_START"
        const val ACTION_CMD_PAUSE = "com.focuscore.action.CMD_PAUSE"
        const val ACTION_CMD_RESUME = "com.focuscore.action.CMD_RESUME"
        const val ACTION_CMD_STOP = "com.focuscore.action.CMD_STOP"
        const val ACTION_CMD_DONE = "com.focuscore.action.CMD_DONE"

        const val EXTRA_TASK_ID = "com.focuscore.extra.TASK_ID"
        const val EXTRA_TASK_TITLE = "com.focuscore.extra.TASK_TITLE"
        const val EXTRA_TOTAL_SECONDS = "com.focuscore.extra.TOTAL_SECONDS"
        const val EXTRA_CELEBRATION = "com.focuscore.extra.CELEBRATION"

        const val NOTIFICATION_ID = 1
        const val CELEBRATION_ID = 2
        const val CHANNEL_FOREGROUND = "focuscore_foreground"
        const val CHANNEL_TIMEBOX = "focuscore_timebox"
        const val CHANNEL_CELEBRATION = "focuscore_celebration"
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var ticker: Job? = null

    override fun onCreate() {
        super.onCreate()
        NotificationChannels.ensureCreated(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Timer state lives in SharedPreferences (TimerStore). This service owns
        // the ongoing notification, phase transitions and celebration alerts.
        when (intent?.action) {
            ACTION_CMD_START, ACTION_CMD_RESUME -> {
                if (intent.action == ACTION_CMD_RESUME) {
                    TimerStore.resume(this, notifyService = false)
                }
                showForeground(running = true)
                startTicker()
            }

            ACTION_CMD_PAUSE -> {
                TimerStore.pause(this, notifyService = false)
                showForeground(running = false)
            }

            ACTION_CMD_STOP -> {
                TimerStore.stop(this, notifyService = false)
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }

            ACTION_CMD_DONE -> {
                TimerStore.completeCurrent(this)
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        ticker?.cancel()
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    /** The service is the background source of truth while a session runs. */
    private fun startTicker() {
        ticker?.cancel()
        ticker = scope.launch {
            var ticks = 0
            while (true) {
                delay(1000)
                val transition = TimerStore.tick(this@FocusService)
                if (transition != TimerTransition.NONE) {
                    showCelebration(transition)
                }
                showForeground(running = TimerStore.current(this@FocusService).isRunning)
                ticks += 1
                if (ticks % 3 == 0) RemoteTimerSync.sync(this@FocusService)
            }
        }
    }

    private fun showCelebration(transition: TimerTransition) {
        val breakStarted = transition == TimerTransition.BREAK_STARTED
        val celebrationKey = when (transition) {
            TimerTransition.BREAK_STARTED -> "break_start"
            TimerTransition.BREAK_ENDED -> "break_end"
            else -> "session_end"
        }
        val title = when (transition) {
            TimerTransition.BREAK_STARTED -> "Break time"
            TimerTransition.BREAK_ENDED -> "Break complete"
            else -> "Session complete"
        }
        val quote = if (breakStarted) Quotes.breakQuote() else Quotes.endQuote()
        val content = NotificationCompat.Builder(this, CHANNEL_CELEBRATION)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(quote)
            .setStyle(NotificationCompat.BigTextStyle().bigText(quote))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setContentIntent(celebrationIntent(celebrationKey, if (breakStarted) 2 else 3))
            .setFullScreenIntent(celebrationIntent(celebrationKey, if (breakStarted) 2 else 3), true)
            .build()
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(CELEBRATION_ID, content)
    }

    private fun celebrationIntent(kind: String, requestCode: Int): PendingIntent {
        val intent = Intent(this, MainActivity::class.java).apply {
            putExtra(EXTRA_CELEBRATION, kind)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            this, requestCode, intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    }

    /**
     * Ongoing notification with a chronometer countdown, the active task title
     * and Pause/Resume, Stop and Done actions. `setOngoing(true)` keeps it
     * pinned in the shade for the lifetime of the session.
     */
    private fun showForeground(running: Boolean) {
        val notification = buildNotification(running)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (_: SecurityException) {
            // The OS can refuse a foreground start when the app is backgrounded
            // or the FGS type is unavailable. Do not take the whole app down.
            stopSelf()
        }
    }

    private fun buildNotification(running: Boolean): Notification {
        val state = TimerStore.current(this)
        return notificationFor(state, running)
    }

    private fun notificationFor(state: TimerUiState, running: Boolean): Notification {
        val title = state.taskTitle.ifBlank { getString(R.string.app_name) }
        val remaining = state.remainingSeconds.coerceAtLeast(0)
        val minutes = (remaining + 59) / 60
        val channelId =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) CHANNEL_FOREGROUND else ""

        val text = when {
            state.isStarting -> getString(R.string.notification_starting, state.startingSeconds)
            state.mode == "stopwatch" && running -> {
                val mins = (state.elapsedSeconds / 60).toInt()
                "Stopwatch · ${mins}m elapsed"
            }
            state.mode == "stopwatch" -> {
                val mins = (state.elapsedSeconds / 60).toInt()
                "Stopwatch paused · ${mins}m"
            }
            state.phase == "break" && running -> "Break · $minutes min left"
            running -> getString(R.string.notification_focusing, minutes)
            else -> getString(R.string.notification_paused, minutes)
        }

        val builder = NotificationCompat.Builder(this, channelId)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(if (state.phase == "break" && running) "Break" else title)
            .setContentText(text)
            .setOngoing(true)
            .setAutoCancel(false)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)

        if (running && !state.isStarting) {
            if (state.mode == "stopwatch") {
                val startedAt = System.currentTimeMillis() - state.elapsedSeconds * 1000L
                builder
                    .setUsesChronometer(true)
                    .setChronometerCountDown(false)
                    .setWhen(startedAt)
                    .setShowWhen(true)
            } else {
                // Count down to the real end time, not from a synthetic base.
                val endAt = System.currentTimeMillis() + remaining * 1000L
                builder
                    .setUsesChronometer(true)
                    .setChronometerCountDown(true)
                    .setWhen(endAt)
                    .setShowWhen(true)
            }
        } else {
            builder.setUsesChronometer(false).setShowWhen(false)
        }

        val openIntent = Intent(this, MainActivity::class.java)
        builder.setContentIntent(
            PendingIntent.getActivity(
                this, 0, openIntent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
        )

        if (running) {
            builder.addAction(
                makeAction(R.drawable.ic_pause, getString(R.string.pause), ACTION_CMD_PAUSE)
            )
        } else {
            builder.addAction(
                makeAction(R.drawable.ic_play, getString(R.string.resume), ACTION_CMD_RESUME)
            )
        }
        builder.addAction(makeAction(R.drawable.ic_stop, getString(R.string.stop), ACTION_CMD_STOP))
        builder.addAction(makeAction(R.drawable.ic_done, getString(R.string.done), ACTION_CMD_DONE))

        return builder.build()
    }

    private fun makeAction(icon: Int, title: String, action: String): NotificationCompat.Action {
        val intent = Intent(this, FocusService::class.java).apply { this.action = action }
        val pending = PendingIntent.getService(
            this, action.hashCode(), intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Action.Builder(icon, title, pending).build()
    }
}

object NotificationChannels {
    fun ensureCreated(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(
            NotificationChannel(
                FocusService.CHANNEL_FOREGROUND,
                context.getString(R.string.channel_foreground_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = context.getString(R.string.channel_foreground_description)
                setShowBadge(false)
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(
                FocusService.CHANNEL_TIMEBOX,
                context.getString(R.string.channel_timebox_name),
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = context.getString(R.string.channel_timebox_description)
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(
                FocusService.CHANNEL_CELEBRATION,
                "Focus completions",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Break and focus-session celebrations."
            }
        )
    }
}
