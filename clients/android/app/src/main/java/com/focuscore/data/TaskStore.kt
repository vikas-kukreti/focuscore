package com.focuscore.data

import android.content.Context
import androidx.core.content.edit
import com.focuscore.model.Recurrence
import com.focuscore.model.Task
import com.focuscore.model.TaskQueries
import com.focuscore.model.TimeEntry
import com.focuscore.reminder.ReminderScheduler
import org.json.JSONArray
import org.json.JSONObject
import java.util.Date
import java.util.Locale
import java.util.UUID

/**
 * Single source of truth for tasks and time entries. The Compose UI, sync,
 * foreground service, and home screen widget all share this persistence layer.
 */
object TaskStore {
    const val PREFS = "focuscore"
    private const val KEY_TASKS = "tasks_json"
    private const val KEY_TIME_ENTRIES = "time_entries_json"

    fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Returns live (non-deleted) tasks. */
    fun load(context: Context): List<Task> =
        loadAllIncludingDeleted(context).filter { it.deletedAt == null }

    /** Returns all tasks including soft-deleted tombstones (for delta sync). */
    fun loadAllIncludingDeleted(context: Context): List<Task> {
        val stored = prefs(context).getString(KEY_TASKS, null)
        if (stored.isNullOrBlank()) return emptyList()
        return runCatching { parseTasks(stored) }.getOrDefault(emptyList())
    }

    fun save(context: Context, tasks: List<Task>) {
        // Preserve soft-deleted tombstones that weren't in a live-only UI list
        // unless they are already represented in `tasks`.
        val existingDeleted = loadAllIncludingDeleted(context)
            .filter { it.deletedAt != null }
            .filter { old -> tasks.none { it.id == old.id || (it.syncId.isNotBlank() && it.syncId == old.syncId) } }
        val normalized = (tasks + existingDeleted).map { task ->
            if (task.syncId.isBlank()) task.copy(syncId = UUID.randomUUID().toString()) else task
        }
        saveRawTasks(context, normalized)
    }

    fun saveRawTasks(context: Context, tasks: List<Task>) {
        val array = JSONArray()
        tasks.forEach { task ->
            val syncId = task.syncId.ifBlank { UUID.randomUUID().toString() }
            val pomodoroSec = ((task.durationMin ?: (task.pomodoroTotalSeconds / 60)).coerceAtLeast(1)) * 60
            array.put(JSONObject().apply {
                put("id", task.id)
                put("sync_id", syncId)
                if (task.parentId == null) put("parent_id", JSONObject.NULL) else put("parent_id", task.parentId)
                put("title", task.title)
                put("notes", task.notes)
                put("done", task.done)
                put("createdAt", task.createdAt)
                put("updated_at", task.updatedAt)
                if (task.deletedAt == null) put("deleted_at", JSONObject.NULL) else put("deleted_at", task.deletedAt)
                put("is_dirty", task.isDirty)
                put("sort_order", task.sortOrder)
                if (task.scheduledDate == null) {
                    put("scheduled_date", JSONObject.NULL)
                } else {
                    put("scheduled_date", task.scheduledDate.time)
                }
                if (task.scheduledTimeMin == null) {
                    put("scheduled_time_min", JSONObject.NULL)
                } else {
                    put("scheduled_time_min", task.scheduledTimeMin)
                }
                if (task.durationMin == null) {
                    put("duration_min", JSONObject.NULL)
                } else {
                    put("duration_min", task.durationMin)
                }
                put("pomodoroTotalSeconds", pomodoroSec)
                put("reminder_enabled", task.reminderEnabled)
                if (task.reminderTimeMin == null) {
                    put("reminder_time_min", JSONObject.NULL)
                } else {
                    put("reminder_time_min", task.reminderTimeMin)
                }
                put("reminder_offset_min", task.reminderOffsetMin)
                if (task.snoozedUntilMs == null) {
                    put("snoozed_until_ms", JSONObject.NULL)
                } else {
                    put("snoozed_until_ms", task.snoozedUntilMs)
                }
                put("repeat_rule", Recurrence.normalizeRule(task.repeatRule))
                put("repeat_interval", Recurrence.clampInterval(task.repeatInterval))
                put("repeat_unit", Recurrence.normalizeUnit(task.repeatUnit))
                put("repeat_weekdays", Recurrence.normalizeWeekdays(task.repeatWeekdays))
            })
        }
        prefs(context).edit { putString(KEY_TASKS, array.toString()) }
        ReminderScheduler.rescheduleAll(context)
    }

    fun find(context: Context, taskId: Long): Task? =
        load(context).firstOrNull { it.id == taskId }

    fun findBySyncId(context: Context, syncId: String): Task? =
        load(context).firstOrNull { it.syncId == syncId }

    fun markDone(context: Context, taskId: Long) {
        val now = System.currentTimeMillis()
        save(context, load(context).map {
            if (it.id == taskId) {
                it.copy(done = true, snoozedUntilMs = null, updatedAt = now, isDirty = true)
            } else {
                it
            }
        })
    }

    /** Updates a task's scheduled local day (null moves it to Inbox), clears snooze, and marks dirty. */
    fun reschedule(context: Context, taskId: Long, scheduledDate: Date?) {
        val now = System.currentTimeMillis()
        val normalized = scheduledDate?.let { TaskQueries.startOfDay(it) }
        save(context, load(context).map {
            if (it.id == taskId) {
                it.copy(
                    scheduledDate = normalized,
                    snoozedUntilMs = null,
                    updatedAt = now,
                    isDirty = true,
                )
            } else {
                it
            }
        })
    }

    fun setSchedule(
        context: Context,
        taskId: Long,
        scheduledDate: Date?,
        scheduledTimeMin: Int?,
        durationMin: Int?,
    ) {
        val now = System.currentTimeMillis()
        val normalizedDate = scheduledDate?.let { TaskQueries.startOfDay(it) }
        val clampedTime = scheduledTimeMin?.takeIf { it >= 0 }?.coerceIn(0, 1439)
        val clampedDuration = durationMin?.takeIf { it > 0 }?.coerceIn(1, 1440)
        save(context, load(context).map { task ->
            if (task.id == taskId) {
                val pomodoroSec = ((clampedDuration ?: (task.pomodoroTotalSeconds / 60)).coerceAtLeast(1)) * 60
                task.copy(
                    scheduledDate = normalizedDate,
                    scheduledTimeMin = clampedTime,
                    durationMin = clampedDuration,
                    pomodoroTotalSeconds = pomodoroSec,
                    snoozedUntilMs = null,
                    updatedAt = now,
                    isDirty = true,
                )
            } else {
                task
            }
        })
    }

    fun setReminder(
        context: Context,
        taskId: Long,
        enabled: Boolean,
        reminderTimeMin: Int?,
        reminderOffsetMin: Int,
    ) {
        val now = System.currentTimeMillis()
        val clampedTime = reminderTimeMin?.takeIf { it >= 0 }?.coerceIn(0, 1439)
        val clampedOffset = reminderOffsetMin.coerceIn(0, 10080)
        save(context, load(context).map { task ->
            if (task.id == taskId) {
                task.copy(
                    reminderEnabled = enabled,
                    reminderTimeMin = clampedTime,
                    reminderOffsetMin = clampedOffset,
                    snoozedUntilMs = null,
                    updatedAt = now,
                    isDirty = true,
                )
            } else {
                task
            }
        })
    }

    fun setRepeat(
        context: Context,
        taskId: Long,
        rule: String,
        interval: Int = 1,
        unit: String = "day",
        weekdays: String = "",
    ) {
        val now = System.currentTimeMillis()
        val normalizedRule = Recurrence.normalizeRule(rule)
        val clampedInterval = Recurrence.clampInterval(interval)
        val normalizedUnit = Recurrence.normalizeUnit(unit)
        val normalizedWeekdays = Recurrence.normalizeWeekdays(weekdays)
        save(context, load(context).map { task ->
            if (task.id == taskId) {
                task.copy(
                    repeatRule = normalizedRule,
                    repeatInterval = clampedInterval,
                    repeatUnit = normalizedUnit,
                    repeatWeekdays = normalizedWeekdays,
                    snoozedUntilMs = null,
                    updatedAt = now,
                    isDirty = true,
                )
            } else {
                task
            }
        })
    }

    fun snooze(context: Context, taskId: Long, untilMs: Long?) {
        val now = System.currentTimeMillis()
        val effectiveUntil = untilMs?.takeIf { it > 0L }
        save(context, load(context).map { task ->
            if (task.id == taskId) {
                task.copy(
                    snoozedUntilMs = effectiveUntil,
                    updatedAt = now,
                    isDirty = true,
                )
            } else {
                task
            }
        })
    }

    /**
     * Completes a task. Repeating tasks advance to their next occurrence (simple
     * or custom) and stay open; one-off tasks are marked done. Clears snooze.
     * `today` is the local YYYY-MM-DD so the rollover matches the rest of the app.
     */
    fun complete(context: Context, taskId: Long, today: String = todayString()) {
        val now = System.currentTimeMillis()
        save(context, load(context).map { task ->
            if (task.id != taskId) {
                task
            } else if (task.repeatRule != "none") {
                val anchor = task.scheduledDate
                    ?.let { dayString(it) }
                    ?.takeIf { it >= today }
                    ?: today
                val next = Recurrence.nextDateForTask(task, anchor)
                if (next == null) {
                    task.copy(done = true, snoozedUntilMs = null, updatedAt = now, isDirty = true)
                } else {
                    task.copy(
                        done = false,
                        scheduledDate = parseDay(next),
                        snoozedUntilMs = null,
                        updatedAt = now,
                        isDirty = true,
                    )
                }
            } else {
                task.copy(done = true, snoozedUntilMs = null, updatedAt = now, isDirty = true)
            }
        })
    }

    fun softDelete(context: Context, taskId: Long) {
        val now = System.currentTimeMillis()
        val updated = loadAllIncludingDeleted(context).map { task ->
            if (task.id == taskId || task.parentId == taskId) {
                task.copy(deletedAt = now, snoozedUntilMs = null, updatedAt = now, isDirty = true)
            } else {
                task
            }
        }
        saveRawTasks(context, updated)
    }

    // ---- Time Entries ----

    fun loadAllTimeEntriesIncludingDeleted(context: Context): List<TimeEntry> {
        val stored = prefs(context).getString(KEY_TIME_ENTRIES, null)
        if (stored.isNullOrBlank()) return emptyList()
        return runCatching { parseTimeEntries(stored) }.getOrDefault(emptyList())
    }

    fun loadTimeEntries(context: Context): List<TimeEntry> =
        loadAllTimeEntriesIncludingDeleted(context).filter { it.deletedAt == null }

    fun saveRawTimeEntries(context: Context, entries: List<TimeEntry>) {
        val array = JSONArray()
        entries.forEach { e ->
            array.put(JSONObject().apply {
                put("id", e.id)
                put("task_id", e.taskId)
                put("task_sync_id", e.taskSyncId)
                put("mode", e.mode)
                put("started_at", e.startedAt)
                put("ended_at", e.endedAt)
                put("duration_sec", e.durationSec)
                put("created_at", e.createdAt)
                put("updated_at", e.updatedAt)
                if (e.deletedAt == null) put("deleted_at", JSONObject.NULL) else put("deleted_at", e.deletedAt)
                put("is_dirty", e.isDirty)
            })
        }
        prefs(context).edit { putString(KEY_TIME_ENTRIES, array.toString()) }
    }

    fun recordTimeEntry(
        context: Context,
        taskId: Long,
        mode: String,
        startedAt: Long,
        endedAt: Long,
        durationSec: Int,
    ) {
        if (durationSec <= 0 || taskId == 0L) return
        val task = find(context, taskId) ?: return
        val taskSyncId = task.syncId.ifBlank { return }
        val entry = TimeEntry(
            id = UUID.randomUUID().toString(),
            taskId = taskId,
            taskSyncId = taskSyncId,
            mode = mode,
            startedAt = startedAt.coerceAtMost(endedAt),
            endedAt = endedAt,
            durationSec = durationSec,
            createdAt = endedAt,
            updatedAt = endedAt,
            deletedAt = null,
            isDirty = true,
        )
        val existing = loadAllTimeEntriesIncludingDeleted(context)
        saveRawTimeEntries(context, existing + entry)
    }

    fun todayLoggedSeconds(context: Context): Int {
        val todayStr = todayString()
        return loadTimeEntries(context)
            .filter { dayString(Date(it.endedAt)) == todayStr }
            .sumOf { it.durationSec }
    }

    fun todaySessionCount(context: Context): Int {
        val todayStr = todayString()
        return loadTimeEntries(context)
            .count { dayString(Date(it.endedAt)) == todayStr }
    }

    /** Completed Pomodoro sessions only; stopwatch entries do not count as Pomodoros. */
    fun todayPomoCount(context: Context): Int {
        val todayStr = todayString()
        return loadTimeEntries(context)
            .count { it.mode == "pomodoro" && dayString(Date(it.endedAt)) == todayStr }
    }

    fun taskLoggedSeconds(context: Context, taskId: Long): Int =
        loadTimeEntries(context)
            .filter { it.taskId == taskId }
            .sumOf { it.durationSec }

    fun todayString(): String = dayString(Date())

    /** Test/preview helpers. */
    fun parseDayPublic(day: String): Date? = parseDay(day)
    fun dayStringPublic(date: Date): String = dayString(date)

    private fun dayString(date: Date): String =
        java.text.SimpleDateFormat("yyyy-MM-dd", Locale.US).format(date)

    private fun parseDay(day: String): Date? =
        runCatching {
            java.text.SimpleDateFormat("yyyy-MM-dd", Locale.US)
                .apply { isLenient = false }
                .parse(day)
        }.getOrNull()

    /** Mirrors `core/src/recurrence.rs`. */
    fun nextRepeatDate(rule: String, fromDay: String): String? =
        Recurrence.nextDate(rule, fromDay)

    fun nextRepeatDate(task: Task, fromDay: String): String? =
        Recurrence.nextDateForTask(task, fromDay)

    private fun parseTasks(json: String): List<Task> {
        val array = JSONArray(json)
        val result = ArrayList<Task>(array.length())
        for (index in 0 until array.length()) {
            val obj = array.getJSONObject(index)
            val createdAt = obj.optLong("createdAt", System.currentTimeMillis())
            val rawPomodoroSec = obj.optInt("pomodoroTotalSeconds", 25 * 60)
            val durationMin = if (obj.has("duration_min")) {
                if (obj.isNull("duration_min")) null
                else obj.optInt("duration_min").takeIf { it > 0 }?.coerceIn(1, 1440)
            } else if (obj.has("pomodoroTotalSeconds") && rawPomodoroSec > 0) {
                (rawPomodoroSec / 60).takeIf { it > 0 }?.coerceIn(1, 1440)
            } else {
                null
            }
            val effectivePomodoroSec = durationMin?.times(60) ?: rawPomodoroSec
            val reminderEnabled = if (obj.has("reminder_enabled") && !obj.isNull("reminder_enabled")) {
                val raw = obj.opt("reminder_enabled")
                if (raw is Number) raw.toInt() != 0 else obj.optBoolean("reminder_enabled", true)
            } else {
                true
            }
            result.add(
                Task(
                    id = obj.optLong("id"),
                    title = obj.optString("title"),
                    notes = obj.optString("notes"),
                    done = obj.optBoolean("done"),
                    createdAt = createdAt,
                    scheduledDate = if (obj.isNull("scheduled_date")) null
                        else Date(obj.optLong("scheduled_date")),
                    scheduledTimeMin = if (!obj.has("scheduled_time_min") || obj.isNull("scheduled_time_min")) null
                        else obj.optInt("scheduled_time_min").takeIf { it in 0..1439 },
                    durationMin = durationMin,
                    pomodoroTotalSeconds = effectivePomodoroSec,
                    reminderEnabled = reminderEnabled,
                    reminderTimeMin = if (!obj.has("reminder_time_min") || obj.isNull("reminder_time_min")) null
                        else obj.optInt("reminder_time_min").takeIf { it in 0..1439 },
                    reminderOffsetMin = obj.optInt("reminder_offset_min", 0).coerceIn(0, 10080),
                    snoozedUntilMs = if (!obj.has("snoozed_until_ms") || obj.isNull("snoozed_until_ms")) null
                        else obj.optLong("snoozed_until_ms").takeIf { it > 0L },
                    repeatRule = Recurrence.normalizeRule(obj.optString("repeat_rule", "none")),
                    repeatInterval = Recurrence.clampInterval(obj.optInt("repeat_interval", 1)),
                    repeatUnit = Recurrence.normalizeUnit(obj.optString("repeat_unit", "day")),
                    repeatWeekdays = Recurrence.normalizeWeekdays(obj.optString("repeat_weekdays", "")),
                    syncId = obj.optString("sync_id", "").ifBlank { UUID.randomUUID().toString() },
                    parentId = if (obj.isNull("parent_id")) null else obj.optLong("parent_id"),
                    sortOrder = obj.optInt("sort_order", 0),
                    updatedAt = obj.optLong("updated_at", createdAt),
                    deletedAt = if (obj.isNull("deleted_at")) null else obj.optLong("deleted_at"),
                    isDirty = obj.optBoolean("is_dirty", true),
                )
            )
        }
        return result
    }

    private fun parseTimeEntries(json: String): List<TimeEntry> {
        val array = JSONArray(json)
        val result = ArrayList<TimeEntry>(array.length())
        for (index in 0 until array.length()) {
            val obj = array.getJSONObject(index)
            val endedAt = obj.optLong("ended_at", System.currentTimeMillis())
            result.add(
                TimeEntry(
                    id = obj.optString("id"),
                    taskId = obj.optLong("task_id"),
                    taskSyncId = obj.optString("task_sync_id"),
                    mode = obj.optString("mode", "pomodoro"),
                    startedAt = obj.optLong("started_at", endedAt),
                    endedAt = endedAt,
                    durationSec = obj.optInt("duration_sec", 0),
                    createdAt = obj.optLong("created_at", endedAt),
                    updatedAt = obj.optLong("updated_at", endedAt),
                    deletedAt = if (obj.isNull("deleted_at")) null else obj.optLong("deleted_at"),
                    isDirty = obj.optBoolean("is_dirty", true),
                )
            )
        }
        return result
    }
}
