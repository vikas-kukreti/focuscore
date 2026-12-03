package com.focuscore.data

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import com.focuscore.FocusService
import com.focuscore.model.Task
import com.focuscore.model.TimerUiState
import com.focuscore.widget.WidgetUpdater
import java.util.concurrent.TimeUnit

/**
 * Owns the persisted timer state shared by the app, the foreground service, the
 * quick-settings tile and the home screen widget.
 *
 * All entry points (in-app controls, notification actions, widget play buttons)
 * go through here so the notification and widget always agree with the UI.
 */
object TimerStore {
    private const val KEY_RUNNING = "timer_running"
    private const val KEY_TASK_ID = "current_task_id"
    private const val KEY_TASK_TITLE = "current_task_title"
    private const val KEY_STARTED_AT = "timer_started_at"
    private const val KEY_TOTAL = "timer_total_seconds"
    private const val KEY_ELAPSED = "timer_elapsed_seconds"

    private const val DEFAULT_TOTAL = 25 * 60

    fun current(context: Context): TimerUiState {
        val prefs = TaskStore.prefs(context)
        val total = prefs.getInt(KEY_TOTAL, DEFAULT_TOTAL)
        val running = prefs.getBoolean(KEY_RUNNING, false)
        val startedAt = prefs.getLong(KEY_STARTED_AT, 0L)
        // Running: derive elapsed from the wall clock so the value is correct
        // even after process death. Paused: use the captured elapsed value.
        val elapsed = if (running && startedAt > 0) {
            TimeUnit.MILLISECONDS.toSeconds(System.currentTimeMillis() - startedAt).coerceAtLeast(0)
        } else {
            prefs.getInt(KEY_ELAPSED, 0).toLong()
        }
        return TimerUiState(
            isRunning = running,
            taskId = prefs.getLong(KEY_TASK_ID, 0L),
            taskTitle = prefs.getString(KEY_TASK_TITLE, "") ?: "",
            elapsedSeconds = elapsed,
            totalSeconds = total.toLong(),
            remainingSeconds = (total - elapsed).coerceAtLeast(0),
        )
    }

    fun start(context: Context, task: Task, totalSeconds: Int = task.pomodoroTotalSeconds) {
        TaskStore.prefs(context).edit {
            putBoolean(KEY_RUNNING, true)
            putLong(KEY_TASK_ID, task.id)
            putString(KEY_TASK_TITLE, task.title)
            putLong(KEY_STARTED_AT, System.currentTimeMillis())
            putInt(KEY_TOTAL, totalSeconds)
            putInt(KEY_ELAPSED, 0)
        }
        send(context, FocusService.ACTION_CMD_START, task.title, totalSeconds)
        WidgetUpdater.refresh(context)
    }

    fun pause(context: Context, notifyService: Boolean = true) {
        val prefs = TaskStore.prefs(context)
        val startedAt = prefs.getLong(KEY_STARTED_AT, 0L)
        val elapsed = if (startedAt > 0) {
            TimeUnit.MILLISECONDS.toSeconds(System.currentTimeMillis() - startedAt)
                .coerceAtLeast(0).toInt()
        } else {
            prefs.getInt(KEY_ELAPSED, 0)
        }
        prefs.edit {
            putBoolean(KEY_RUNNING, false)
            putInt(KEY_ELAPSED, elapsed)
            remove(KEY_STARTED_AT)
        }
        if (notifyService) send(context, FocusService.ACTION_CMD_PAUSE)
        WidgetUpdater.refresh(context)
    }

    /** Continues a paused session from where it stopped instead of restarting it. */
    fun resume(context: Context, notifyService: Boolean = true) {
        val prefs = TaskStore.prefs(context)
        val taskId = prefs.getLong(KEY_TASK_ID, 0L)
        if (taskId == 0L) return
        val total = prefs.getInt(KEY_TOTAL, DEFAULT_TOTAL)
        val elapsed = prefs.getInt(KEY_ELAPSED, 0)
        prefs.edit {
            putBoolean(KEY_RUNNING, true)
            putLong(KEY_STARTED_AT, System.currentTimeMillis() - elapsed * 1000L)
        }
        if (notifyService) {
            send(context, FocusService.ACTION_CMD_START, prefs.getString(KEY_TASK_TITLE, "") ?: "", total)
        }
        WidgetUpdater.refresh(context)
    }

    fun stop(context: Context, notifyService: Boolean = true) {
        clear(context)
        if (notifyService) {
            context.applicationContext.stopService(Intent(context, FocusService::class.java))
        }
        WidgetUpdater.refresh(context)
    }

    /** Marks the focused task done and stops the session (notification "Done"). */
    fun completeCurrent(context: Context) {
        val taskId = TaskStore.prefs(context).getLong(KEY_TASK_ID, 0L)
        if (taskId != 0L) TaskStore.markDone(context, taskId)
        stop(context)
    }

    private fun clear(context: Context) {
        TaskStore.prefs(context).edit {
            putBoolean(KEY_RUNNING, false)
            remove(KEY_TASK_ID)
            remove(KEY_TASK_TITLE)
            remove(KEY_STARTED_AT)
            remove(KEY_ELAPSED)
        }
    }

    private fun send(
        context: Context,
        action: String,
        title: String? = null,
        totalSeconds: Int = 0,
    ) {
        val intent = Intent(context, FocusService::class.java).apply {
            this.action = action
            if (title != null) putExtra(FocusService.EXTRA_TASK_TITLE, title)
            if (totalSeconds > 0) putExtra(FocusService.EXTRA_TOTAL_SECONDS, totalSeconds)
        }
        try {
            ContextCompat.startForegroundService(context, intent)
        } catch (e: Exception) {
            // Background start restrictions: the timer state is persisted, so the
            // app still shows the right countdown when it comes back.
            android.util.Log.w("FocusCore", "Could not start timer service", e)
        }
    }
}
