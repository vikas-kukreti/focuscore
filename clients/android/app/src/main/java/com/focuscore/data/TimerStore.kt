package com.focuscore.data

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import com.focuscore.FocusService
import com.focuscore.model.Task
import com.focuscore.model.TimerUiState
import com.focuscore.widget.WidgetUpdater
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/** Result of polling the local timer clock; used to fire celebrations once. */
enum class TimerTransition { NONE, BREAK_STARTED, BREAK_ENDED, SESSION_ENDED }

/**
 * Owns the persisted timer state shared by the app, the foreground service, the
 * quick-settings tile and the home screen widget.
 *
 * Work -> break -> idle transitions happen here so the phone, the desktop apps
 * and the notification all derive the same state from timestamps.
 */
object TimerStore {
    private const val KEY_KIND = "timer_kind"
    private const val KEY_TASK_ID = "current_task_id"
    private const val KEY_TASK_TITLE = "current_task_title"
    private const val KEY_STARTED_AT = "timer_started_at"
    private const val KEY_TOTAL = "timer_total_seconds"
    private const val KEY_ELAPSED = "timer_elapsed_seconds"
    private const val KEY_PHASE = "timer_phase"
    private const val KEY_BREAK_LENGTH = "timer_break_length_sec"
    private const val KEY_UPDATED_AT = "timer_updated_at"

    private const val DEFAULT_TOTAL = 25 * 60
    const val DEFAULT_BREAK_SECONDS = 5 * 60
    const val START_COUNTDOWN_SECONDS = 5

    fun current(context: Context): TimerUiState = synchronized(this) {
        val prefs = TaskStore.prefs(context)
        val total = prefs.getInt(KEY_TOTAL, DEFAULT_TOTAL)
        val kind = storedKind(prefs)
        val startedAt = prefs.getLong(KEY_STARTED_AT, 0L)
        val now = System.currentTimeMillis()

        val starting = kind == "starting" && startedAt > now
        val running = kind == "running" || kind == "starting"
        val paused = kind == "paused"
        val elapsed: Long
        val remaining: Long
        if (running && startedAt > 0) {
            elapsed = TimeUnit.MILLISECONDS.toSeconds(now - startedAt).coerceAtLeast(0)
            remaining = (total - elapsed).coerceAtLeast(0)
        } else {
            elapsed = prefs.getInt(KEY_ELAPSED, 0).toLong()
            remaining = (total - elapsed).coerceAtLeast(0)
        }
        val startingSeconds = if (starting) {
            (((startedAt - now) + 999) / 1000).toInt().coerceAtLeast(0)
        } else {
            0
        }

        TimerUiState(
            isRunning = running,
            taskId = prefs.getLong(KEY_TASK_ID, 0L),
            taskTitle = prefs.getString(KEY_TASK_TITLE, "") ?: "",
            elapsedSeconds = elapsed,
            totalSeconds = total.toLong(),
            remainingSeconds = remaining,
            phase = prefs.getString(KEY_PHASE, "work") ?: "work",
            isStarting = starting,
            startingSeconds = startingSeconds,
            breakLengthSeconds = prefs.getInt(KEY_BREAK_LENGTH, DEFAULT_BREAK_SECONDS),
            updatedAt = prefs.getLong(KEY_UPDATED_AT, 0L),
        )
    }

    fun start(context: Context, task: Task, totalSeconds: Int = task.pomodoroTotalSeconds) {
        val now = System.currentTimeMillis()
        TaskStore.prefs(context).edit {
            putString(KEY_KIND, "starting")
            putLong(KEY_TASK_ID, task.id)
            putString(KEY_TASK_TITLE, task.title)
            putLong(KEY_STARTED_AT, now + START_COUNTDOWN_SECONDS * 1000L)
            putInt(KEY_TOTAL, totalSeconds)
            putInt(KEY_ELAPSED, 0)
            putString(KEY_PHASE, "work")
            putLong(KEY_UPDATED_AT, now)
        }
        send(context, FocusService.ACTION_CMD_START, task.title, totalSeconds)
        WidgetUpdater.refresh(context)
    }

    fun pause(context: Context, notifyService: Boolean = true) {
        val prefs = TaskStore.prefs(context)
        val kind = storedKind(prefs)
        if (kind != "running" && kind != "starting") return
        val startedAt = prefs.getLong(KEY_STARTED_AT, 0L)
        val now = System.currentTimeMillis()
        val elapsed = if (kind == "running" && startedAt > 0) {
            TimeUnit.MILLISECONDS.toSeconds(now - startedAt).coerceAtLeast(0).toInt()
        } else {
            prefs.getInt(KEY_ELAPSED, 0)
        }
        prefs.edit {
            putString(KEY_KIND, "paused")
            putInt(KEY_ELAPSED, elapsed)
            remove(KEY_STARTED_AT)
            putLong(KEY_UPDATED_AT, now)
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
        val now = System.currentTimeMillis()
        prefs.edit {
            putString(KEY_KIND, "running")
            putLong(KEY_STARTED_AT, now - elapsed * 1000L)
            putLong(KEY_UPDATED_AT, now)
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

    fun setBreakLength(context: Context, seconds: Int) {
        TaskStore.prefs(context).edit {
            putInt(KEY_BREAK_LENGTH, seconds.coerceAtLeast(0))
            putLong(KEY_UPDATED_AT, System.currentTimeMillis())
        }
        WidgetUpdater.refresh(context)
    }

    /**
     * Advances the clock and persists a phase transition at most once. Call this
     * from the UI poll and the foreground service so both stay honest.
     */
    fun tick(context: Context): TimerTransition = synchronized(this) {
        val prefs = TaskStore.prefs(context)
        val kind = storedKind(prefs)
        if (kind == "idle" || kind == "paused") return TimerTransition.NONE

        val now = System.currentTimeMillis()
        val startedAt = prefs.getLong(KEY_STARTED_AT, 0L)
        if (kind == "starting" && now >= startedAt) {
            prefs.edit {
                putString(KEY_KIND, "running")
                putLong(KEY_UPDATED_AT, now)
            }
            return TimerTransition.NONE
        }
        if (kind == "starting") return TimerTransition.NONE

        val total = prefs.getInt(KEY_TOTAL, DEFAULT_TOTAL)
        if (startedAt <= 0L || now < startedAt + total * 1000L) return TimerTransition.NONE

        val phase = prefs.getString(KEY_PHASE, "work") ?: "work"
        val breakLength = prefs.getInt(KEY_BREAK_LENGTH, DEFAULT_BREAK_SECONDS)
        if (phase == "work" && breakLength > 0) {
            prefs.edit {
                putString(KEY_KIND, "running")
                putString(KEY_PHASE, "break")
                putInt(KEY_TOTAL, breakLength)
                putInt(KEY_ELAPSED, 0)
                putLong(KEY_STARTED_AT, now)
                putLong(KEY_UPDATED_AT, now)
            }
            WidgetUpdater.refresh(context)
            TimerTransition.BREAK_STARTED
        } else {
            val wasBreak = phase == "break"
            clearSession(prefs)
            WidgetUpdater.refresh(context)
            if (wasBreak) TimerTransition.BREAK_ENDED else TimerTransition.SESSION_ENDED
        }
    }

    /** JSON snapshot posted to `/timer`. */
    fun snapshot(context: Context): JSONObject {
        val prefs = TaskStore.prefs(context)
        val state = current(context)
        return JSONObject().apply {
            put("kind", storedKind(prefs))
            put("task_id", if (state.taskId == 0L) JSONObject.NULL else state.taskId)
            put("task_title", state.taskTitle)
            put("mode", "pomodoro")
            put("phase", state.phase)
            put("total_sec", state.totalSeconds)
            put("started_at", prefs.getLong(KEY_STARTED_AT, 0L).takeIf { it > 0 } ?: JSONObject.NULL)
            put("paused_at", JSONObject.NULL)
            put("paused_duration_sec", 0)
            put("remaining_sec", state.remainingSeconds)
            put("break_length_sec", state.breakLengthSeconds)
            put("updated_at", state.updatedAt)
        }
    }

    /** Applies a newer remote snapshot, e.g. a break started on the laptop. */
    fun applyRemote(context: Context, remote: JSONObject): Boolean = synchronized(this) {
        val remoteUpdated = remote.optLong("updated_at", 0L)
        if (remoteUpdated <= 0L) return false
        val prefs = TaskStore.prefs(context)
        if (remoteUpdated <= prefs.getLong(KEY_UPDATED_AT, 0L)) return false

        val kind = remote.optString("kind", "idle")
        prefs.edit {
            putString(KEY_KIND, kind)
            putLong(
                KEY_TASK_ID,
                remote.optString("task_id").takeIf { it.isNotBlank() && it != "null" }?.toLongOrNull() ?: 0L
            )
            putString(KEY_TASK_TITLE, remote.optString("task_title", ""))
            putString(KEY_PHASE, remote.optString("phase", "work"))
            putInt(KEY_TOTAL, remote.optInt("total_sec", DEFAULT_TOTAL))
            putInt(KEY_ELAPSED, 0)
            putInt(KEY_BREAK_LENGTH, remote.optInt("break_length_sec", DEFAULT_BREAK_SECONDS))
            putLong(KEY_UPDATED_AT, remoteUpdated)
            if (remote.isNull("started_at")) remove(KEY_STARTED_AT)
            else putLong(KEY_STARTED_AT, remote.optLong("started_at"))
        }
        WidgetUpdater.refresh(context)
        true
    }

    /** Reads the sync server + token saved by Settings. */
    fun syncSettings(context: Context): Pair<String, String> {
        val prefs = TaskStore.prefs(context)
        return (prefs.getString("sync_base_url", "") ?: "") to
            (prefs.getString("sync_token", "") ?: "")
    }

    fun saveSyncSettings(context: Context, serverURL: String, token: String) {
        TaskStore.prefs(context).edit {
            putString("sync_base_url", serverURL.trim())
            putString("sync_token", token.trim())
        }
    }

    /** Reads the new kind key, falling back to the older boolean for upgrades. */
    private fun storedKind(prefs: android.content.SharedPreferences): String =
        prefs.getString(KEY_KIND, null)
            ?: if (prefs.getBoolean("timer_running", false)) "running" else "idle"

    private fun clear(context: Context) {
        clearSession(TaskStore.prefs(context))
    }

    private fun clearSession(prefs: android.content.SharedPreferences) {
        prefs.edit {
            putString(KEY_KIND, "idle")
            remove(KEY_TASK_ID)
            remove(KEY_TASK_TITLE)
            remove(KEY_STARTED_AT)
            remove(KEY_ELAPSED)
            putInt(KEY_TOTAL, DEFAULT_TOTAL)
            putString(KEY_PHASE, "work")
            putLong(KEY_UPDATED_AT, System.currentTimeMillis())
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
