package com.focuscore.data

import android.content.Context
import androidx.core.content.edit
import com.focuscore.model.Task
import com.focuscore.model.TimeEntry
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar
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
                put("pomodoroTotalSeconds", task.pomodoroTotalSeconds)
                put("repeat_rule", task.repeatRule)
            })
        }
        prefs(context).edit { putString(KEY_TASKS, array.toString()) }
    }

    fun find(context: Context, taskId: Long): Task? =
        load(context).firstOrNull { it.id == taskId }

    fun findBySyncId(context: Context, syncId: String): Task? =
        load(context).firstOrNull { it.syncId == syncId }

    fun markDone(context: Context, taskId: Long) {
        val now = System.currentTimeMillis()
        save(context, load(context).map {
            if (it.id == taskId) it.copy(done = true, updatedAt = now, isDirty = true) else it
        })
    }

    /** Updates a task's scheduled local day (null moves it to Inbox) and marks it dirty for sync. */
    fun reschedule(context: Context, taskId: Long, scheduledDate: Date?) {
        val now = System.currentTimeMillis()
        val normalized = scheduledDate?.let { com.focuscore.model.TaskQueries.startOfDay(it) }
        save(context, load(context).map {
            if (it.id == taskId) {
                it.copy(scheduledDate = normalized, updatedAt = now, isDirty = true)
            } else {
                it
            }
        })
    }

    /**
     * Completes a task. Repeating tasks advance to their next occurrence and
     * stay open; one-off tasks are marked done. `today` is the local
     * YYYY-MM-DD so the rollover matches the rest of the app.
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
                val next = nextRepeatDate(task.repeatRule, anchor)
                if (next == null) {
                    task.copy(done = true, updatedAt = now, isDirty = true)
                } else {
                    task.copy(
                        done = false,
                        scheduledDate = parseDay(next),
                        updatedAt = now,
                        isDirty = true,
                    )
                }
            } else {
                task.copy(done = true, updatedAt = now, isDirty = true)
            }
        })
    }

    fun softDelete(context: Context, taskId: Long) {
        val now = System.currentTimeMillis()
        val updated = loadAllIncludingDeleted(context).map { task ->
            if (task.id == taskId || task.parentId == taskId) {
                task.copy(deletedAt = now, updatedAt = now, isDirty = true)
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

    /** Mirrors `core/src/recurrence.rs`; Calendar.add clamps short months. */
    fun nextRepeatDate(rule: String, fromDay: String): String? {
        val cal = Calendar.getInstance()
        cal.time = parseDay(fromDay) ?: return null
        when (rule) {
            "daily" -> cal.add(Calendar.DAY_OF_YEAR, 1)
            "weekdays" -> {
                do {
                    cal.add(Calendar.DAY_OF_YEAR, 1)
                } while (cal.get(Calendar.DAY_OF_WEEK) == Calendar.SATURDAY ||
                    cal.get(Calendar.DAY_OF_WEEK) == Calendar.SUNDAY
                )
            }
            "weekly" -> cal.add(Calendar.DAY_OF_YEAR, 7)
            "monthly" -> cal.add(Calendar.MONTH, 1)
            else -> return null
        }
        return dayString(cal.time)
    }

    private fun parseTasks(json: String): List<Task> {
        val array = JSONArray(json)
        val result = ArrayList<Task>(array.length())
        for (index in 0 until array.length()) {
            val obj = array.getJSONObject(index)
            val createdAt = obj.optLong("createdAt", System.currentTimeMillis())
            result.add(
                Task(
                    id = obj.optLong("id"),
                    title = obj.optString("title"),
                    notes = obj.optString("notes"),
                    done = obj.optBoolean("done"),
                    createdAt = createdAt,
                    scheduledDate = if (obj.isNull("scheduled_date")) null
                        else Date(obj.optLong("scheduled_date")),
                    pomodoroTotalSeconds = obj.optInt("pomodoroTotalSeconds", 25 * 60),
                    repeatRule = obj.optString("repeat_rule", "none"),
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
