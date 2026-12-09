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

data class PendingCelebration(val kind: String, val subtitle: String)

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
    private const val KEY_MODE = "timer_mode"
    private const val KEY_STARTED_AT = "timer_started_at"
    private const val KEY_TOTAL = "timer_total_seconds"
    private const val KEY_ELAPSED = "timer_elapsed_seconds"
    private const val KEY_PHASE = "timer_phase"
    private const val KEY_BREAK_LENGTH = "timer_break_length_sec"
    private const val KEY_UPDATED_AT = "timer_updated_at"
    private const val KEY_PREFERRED_DURATION = "timer_preferred_duration_sec"
    private const val KEY_PREFERRED_MODE = "timer_preferred_mode"
    private const val KEY_PENDING_CEL_KIND = "pending_celebration_kind"
    private const val KEY_PENDING_CEL_SUB = "pending_celebration_sub"
    private const val KEY_SYNC_STATUS = "sync_status"
    private const val KEY_SYNC_ERROR = "sync_error"
    private const val KEY_LAST_SYNC_AT = "sync_last_at"

    private const val DEFAULT_TOTAL = 25 * 60
    const val DEFAULT_BREAK_SECONDS = 5 * 60
    const val START_COUNTDOWN_SECONDS = 5

    fun preferredConfig(context: Context): Pair<String, Int> {
        val prefs = TaskStore.prefs(context)
        val mode = prefs.getString(KEY_PREFERRED_MODE, "pomodoro") ?: "pomodoro"
        val dur = prefs.getInt(KEY_PREFERRED_DURATION, DEFAULT_TOTAL).coerceAtLeast(60)
        return mode to dur
    }

    fun setPreferredConfig(context: Context, mode: String, durationSeconds: Int) {
        TaskStore.prefs(context).edit {
            putString(KEY_PREFERRED_MODE, if (mode == "stopwatch") "stopwatch" else "pomodoro")
            if (durationSeconds > 0) putInt(KEY_PREFERRED_DURATION, durationSeconds)
        }
    }

    fun current(context: Context): TimerUiState = synchronized(this) {
        val prefs = TaskStore.prefs(context)
        val mode = prefs.getString(KEY_MODE, "pomodoro") ?: "pomodoro"
        val (_, prefDuration) = preferredConfig(context)
        val kind = storedKind(prefs)
        val total = if (kind == "idle") {
            if (mode == "stopwatch") 0 else prefDuration
        } else {
            prefs.getInt(KEY_TOTAL, DEFAULT_TOTAL)
        }
        val startedAt = prefs.getLong(KEY_STARTED_AT, 0L)
        val now = System.currentTimeMillis()

        val starting = kind == "starting" && startedAt > now
        val running = kind == "running" || kind == "starting"
        val elapsed: Long
        val remaining: Long
        if (kind == "idle") {
            elapsed = 0
            remaining = total.toLong()
        } else if (running && startedAt > 0) {
            elapsed = if (starting) {
                0L
            } else {
                TimeUnit.MILLISECONDS.toSeconds(now - startedAt).coerceAtLeast(0)
            }
            remaining = if (mode == "stopwatch") 0L else (total - elapsed).coerceAtLeast(0)
        } else {
            elapsed = prefs.getInt(KEY_ELAPSED, 0).toLong()
            remaining = if (mode == "stopwatch") 0L else (total - elapsed).coerceAtLeast(0)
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
            mode = mode,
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

    fun start(
        context: Context,
        task: Task,
        totalSeconds: Int = task.durationMin?.times(60) ?: task.pomodoroTotalSeconds,
        mode: String = "pomodoro",
    ) {
        val now = System.currentTimeMillis()
        val effectiveMode = if (mode == "stopwatch") "stopwatch" else "pomodoro"
        val effectiveTotal = if (effectiveMode == "stopwatch") 0 else totalSeconds.coerceAtLeast(1)
        TaskStore.prefs(context).edit {
            putString(KEY_KIND, "starting")
            putLong(KEY_TASK_ID, task.id)
            putString(KEY_TASK_TITLE, task.title)
            putString(KEY_MODE, effectiveMode)
            putLong(KEY_STARTED_AT, now + START_COUNTDOWN_SECONDS * 1000L)
            putInt(KEY_TOTAL, effectiveTotal)
            putInt(KEY_ELAPSED, 0)
            putString(KEY_PHASE, "work")
            putLong(KEY_UPDATED_AT, now)
            remove(KEY_PENDING_CEL_KIND)
            remove(KEY_PENDING_CEL_SUB)
        }
        send(context, FocusService.ACTION_CMD_START, task.title, effectiveTotal)
        WidgetUpdater.refresh(context)
    }

    fun startSession(
        context: Context,
        taskId: Long,
        taskTitle: String,
        totalSeconds: Int,
        mode: String = "pomodoro",
    ) {
        start(
            context,
            Task(id = taskId, title = taskTitle, pomodoroTotalSeconds = totalSeconds),
            totalSeconds,
            mode,
        )
    }

    fun pause(context: Context, notifyService: Boolean = true) {
        val prefs = TaskStore.prefs(context)
        val kind = storedKind(prefs)
        if (kind != "running" && kind != "starting") return
        val startedAt = prefs.getLong(KEY_STARTED_AT, 0L)
        val now = System.currentTimeMillis()
        val elapsed = if (kind == "running" && startedAt > 0 && now > startedAt) {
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
        val kind = storedKind(prefs)
        if (kind != "paused") return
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

    fun stop(context: Context, notifyService: Boolean = true, recordEntry: Boolean = true) {
        val state = current(context)
        if (recordEntry && state.phase == "work" && state.elapsedSeconds >= 10 && state.taskId > 0L) {
            val now = System.currentTimeMillis()
            TaskStore.recordTimeEntry(
                context = context,
                taskId = state.taskId,
                mode = state.mode,
                startedAt = now - state.elapsedSeconds * 1000L,
                endedAt = now,
                durationSec = state.elapsedSeconds.toInt(),
            )
        }
        clear(context)
        if (notifyService) {
            context.applicationContext.stopService(Intent(context, FocusService::class.java))
        }
        WidgetUpdater.refresh(context)
    }

    fun reset(context: Context, notifyService: Boolean = true) {
        stop(context, notifyService = notifyService, recordEntry = false)
    }

    /** Marks the focused task done and stops the session (notification "Done"). */
    fun completeCurrent(context: Context) {
        val taskId = TaskStore.prefs(context).getLong(KEY_TASK_ID, 0L)
        stop(context)
        if (taskId > 0L) {
            val task = TaskStore.find(context, taskId)
            if (task != null) {
                if (task.repeatRule != "none") {
                    TaskStore.complete(context, taskId)
                } else {
                    TaskStore.markDone(context, taskId)
                }
            }
        }
        WidgetUpdater.refresh(context)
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

        val mode = prefs.getString(KEY_MODE, "pomodoro") ?: "pomodoro"
        if (mode == "stopwatch") return TimerTransition.NONE

        val total = prefs.getInt(KEY_TOTAL, DEFAULT_TOTAL)
        if (startedAt <= 0L || now < startedAt + total * 1000L) return TimerTransition.NONE

        val phase = prefs.getString(KEY_PHASE, "work") ?: "work"
        val breakLength = prefs.getInt(KEY_BREAK_LENGTH, DEFAULT_BREAK_SECONDS)
        val taskId = prefs.getLong(KEY_TASK_ID, 0L)
        val taskTitle = prefs.getString(KEY_TASK_TITLE, "") ?: ""

        if (phase == "work") {
            TaskStore.recordTimeEntry(
                context = context,
                taskId = taskId,
                mode = mode,
                startedAt = startedAt,
                endedAt = startedAt + total * 1000L,
                durationSec = total,
            )
        }

        if (phase == "work" && breakLength > 0) {
            val workEndAt = startedAt + total * 1000L
            val breakEndAt = workEndAt + breakLength * 1000L
            if (now < breakEndAt) {
                val mins = (breakLength / 60).coerceAtLeast(1)
                prefs.edit {
                    putString(KEY_KIND, "running")
                    putString(KEY_PHASE, "break")
                    putInt(KEY_TOTAL, breakLength)
                    putInt(KEY_ELAPSED, 0)
                    putLong(KEY_STARTED_AT, workEndAt)
                    putLong(KEY_UPDATED_AT, now)
                    putString(KEY_PENDING_CEL_KIND, "break_start")
                    putString(KEY_PENDING_CEL_SUB, "$mins-minute break begins now.")
                }
                WidgetUpdater.refresh(context)
                TimerTransition.BREAK_STARTED
            } else {
                clearSession(prefs)
                prefs.edit {
                    putString(KEY_PENDING_CEL_KIND, "session_end")
                    putString(KEY_PENDING_CEL_SUB, "${(total / 60).coerceAtLeast(1)}m logged · ${taskTitle.ifBlank { "Focus session" }}")
                }
                WidgetUpdater.refresh(context)
                TimerTransition.SESSION_ENDED
            }
        } else {
            val wasBreak = phase == "break"
            clearSession(prefs)
            prefs.edit {
                if (wasBreak) {
                    putString(KEY_PENDING_CEL_KIND, "break_end")
                    putString(KEY_PENDING_CEL_SUB, "Ready when you are.")
                } else {
                    putString(KEY_PENDING_CEL_KIND, "session_end")
                    putString(KEY_PENDING_CEL_SUB, "${(total / 60).coerceAtLeast(1)}m logged · ${taskTitle.ifBlank { "Focus session" }}")
                }
            }
            WidgetUpdater.refresh(context)
            if (wasBreak) TimerTransition.BREAK_ENDED else TimerTransition.SESSION_ENDED
        }
    }

    fun consumePendingCelebration(context: Context): PendingCelebration? = synchronized(this) {
        val prefs = TaskStore.prefs(context)
        val kind = prefs.getString(KEY_PENDING_CEL_KIND, null) ?: return null
        val sub = prefs.getString(KEY_PENDING_CEL_SUB, "") ?: ""
        prefs.edit {
            remove(KEY_PENDING_CEL_KIND)
            remove(KEY_PENDING_CEL_SUB)
        }
        PendingCelebration(kind, sub)
    }

    /** JSON snapshot posted to `/timer`. */
    fun snapshot(context: Context): JSONObject {
        val prefs = TaskStore.prefs(context)
        val state = current(context)
        val taskSyncId = if (state.taskId > 0L) {
            TaskStore.find(context, state.taskId)?.syncId?.takeIf { it.isNotBlank() }
        } else {
            null
        }
        val kind = storedKind(prefs)
        val startedAt = prefs.getLong(KEY_STARTED_AT, 0L)
        val pausedAt = if (kind == "paused") state.updatedAt else 0L
        return JSONObject().apply {
            put("kind", kind)
            put("task_id", taskSyncId ?: JSONObject.NULL)
            put("task_title", state.taskTitle)
            put("mode", state.mode)
            put("phase", state.phase)
            put("total_sec", state.totalSeconds)
            put("started_at", startedAt.takeIf { it > 0 } ?: JSONObject.NULL)
            put("paused_at", pausedAt.takeIf { it > 0 } ?: JSONObject.NULL)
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
        val mode = remote.optString("mode", "pomodoro")
        val totalSec = remote.optInt("total_sec", DEFAULT_TOTAL)
        val remainingSec = remote.optInt("remaining_sec", totalSec)
        val pausedDuration = remote.optInt("paused_duration_sec", 0)
        val remoteTaskIdRaw = remote.optString("task_id").takeIf { it.isNotBlank() && it != "null" }
        val localTaskId = remoteTaskIdRaw?.let { raw ->
            TaskStore.findBySyncId(context, raw)?.id ?: raw.toLongOrNull()
        } ?: 0L

        val elapsedForPause = if (mode == "stopwatch") {
            val s = if (remote.isNull("started_at")) 0L else remote.optLong("started_at")
            val p = if (remote.isNull("paused_at")) 0L else remote.optLong("paused_at")
            if (s > 0 && p > s) (((p - s) / 1000).toInt() - pausedDuration).coerceAtLeast(0) else 0
        } else {
            (totalSec - remainingSec).coerceAtLeast(0)
        }

        prefs.edit {
            putString(KEY_KIND, kind)
            putLong(KEY_TASK_ID, localTaskId)
            putString(KEY_TASK_TITLE, remote.optString("task_title", ""))
            putString(KEY_MODE, if (mode == "stopwatch") "stopwatch" else "pomodoro")
            putString(KEY_PHASE, remote.optString("phase", "work"))
            putInt(KEY_TOTAL, totalSec)
            putInt(KEY_ELAPSED, if (kind == "paused") elapsedForPause else 0)
            putInt(KEY_BREAK_LENGTH, remote.optInt("break_length_sec", DEFAULT_BREAK_SECONDS))
            putLong(KEY_UPDATED_AT, remoteUpdated)
            if (remote.isNull("started_at") || kind == "paused") {
                remove(KEY_STARTED_AT)
            } else {
                val rawStart = remote.optLong("started_at")
                putLong(KEY_STARTED_AT, rawStart + pausedDuration * 1000L)
            }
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
        val trimmedUrl = serverURL.trim()
        val trimmedToken = token.trim()
        TaskStore.prefs(context).edit {
            putString("sync_base_url", trimmedUrl)
            putString("sync_token", trimmedToken)
            putString(
                KEY_SYNC_STATUS,
                if (trimmedUrl.isNotBlank() && trimmedToken.isNotBlank()) "not_synced" else "local_only"
            )
            remove(KEY_SYNC_ERROR)
        }
    }

    fun syncState(context: Context): Triple<String, Long, String?> {
        val prefs = TaskStore.prefs(context)
        val (url, tok) = syncSettings(context)
        val defaultStatus = if (url.isNotBlank() && tok.isNotBlank()) "not_synced" else "local_only"
        val status = prefs.getString(KEY_SYNC_STATUS, defaultStatus) ?: defaultStatus
        val lastAt = prefs.getLong(KEY_LAST_SYNC_AT, 0L)
        val err = prefs.getString(KEY_SYNC_ERROR, null)
        return Triple(status, lastAt, err)
    }

    fun updateSyncState(context: Context, status: String, error: String? = null, lastAt: Long? = null) {
        TaskStore.prefs(context).edit {
            putString(KEY_SYNC_STATUS, status)
            if (error == null) remove(KEY_SYNC_ERROR) else putString(KEY_SYNC_ERROR, error)
            if (lastAt != null) putLong(KEY_LAST_SYNC_AT, lastAt)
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
        val (_, prefDuration) = run {
            val dur = prefs.getInt(KEY_PREFERRED_DURATION, DEFAULT_TOTAL).coerceAtLeast(60)
            "" to dur
        }
        val prefMode = prefs.getString(KEY_PREFERRED_MODE, "pomodoro") ?: "pomodoro"
        prefs.edit {
            putString(KEY_KIND, "idle")
            putString(KEY_MODE, prefMode)
            remove(KEY_TASK_ID)
            remove(KEY_TASK_TITLE)
            remove(KEY_STARTED_AT)
            remove(KEY_ELAPSED)
            putInt(KEY_TOTAL, if (prefMode == "stopwatch") 0 else prefDuration)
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
