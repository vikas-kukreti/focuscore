package com.focuscore.data

import android.content.Context
import androidx.core.content.edit
import com.focuscore.model.Recurrence
import com.focuscore.model.Task
import com.focuscore.model.TimeEntry
import com.focuscore.reminder.ReminderScheduler
import com.focuscore.widget.WidgetUpdater
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Dependency-free sync against the Go sync server's `/timer` and `/sync`
 * endpoints. Keeps both the active timer/break and local tasks/time-entries
 * synchronized across Android, macOS, and Windows via Last-Write-Wins.
 */
object RemoteTimerSync {
    private const val KEY_LAST_SYNC_CURSOR = "sync_server_cursor"
    private const val KEY_LAST_SYNC_URL = "sync_server_cursor_url"

    @Volatile private var inFlight = false
    @Volatile private var fullSyncInFlight = false

    suspend fun sync(context: Context): Boolean = withContext(Dispatchers.IO) {
        if (inFlight) return@withContext false
        val (server, token) = TimerStore.syncSettings(context)
        if (server.isBlank() || token.isBlank()) return@withContext false

        inFlight = true
        try {
            val body = TimerStore.snapshot(context).toString()
            val connection = (URL(server.trimEnd('/') + "/timer").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 3000
                readTimeout = 3000
                doOutput = true
                setRequestProperty("Authorization", "Bearer $token")
                setRequestProperty("Content-Type", "application/json")
            }
            connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            if (connection.responseCode !in 200..299) {
                TimerStore.updateSyncState(context, "error", "Server returned ${connection.responseCode}")
                return@withContext false
            }
            val response = connection.inputStream.bufferedReader().use { it.readText() }
            val remote = JSONObject(response)
            val changed = TimerStore.applyRemote(context, remote)
            val (curStatus, _, _) = TimerStore.syncState(context)
            if (curStatus == "error") {
                TimerStore.updateSyncState(context, "synced", null, System.currentTimeMillis())
            }
            changed
        } catch (e: Exception) {
            TimerStore.updateSyncState(context, "error", e.message ?: "Network error")
            false
        } finally {
            inFlight = false
        }
    }

    /** Runs full LWW delta-sync (`POST /sync`) for tasks + time entries, then `/timer`. */
    suspend fun syncAll(context: Context): Boolean = withContext(Dispatchers.IO) {
        if (fullSyncInFlight) return@withContext false
        val (server, token) = TimerStore.syncSettings(context)
        if (server.isBlank() || token.isBlank()) {
            TimerStore.updateSyncState(context, "local_only", null)
            return@withContext false
        }

        fullSyncInFlight = true
        TimerStore.updateSyncState(context, "syncing", null)
        try {
            val baseUrl = server.trim().trimEnd('/')
            val prefs = TaskStore.prefs(context)
            val prevUrl = prefs.getString(KEY_LAST_SYNC_URL, "") ?: ""
            val lastSync = if (prevUrl == baseUrl) prefs.getLong(KEY_LAST_SYNC_CURSOR, 0L) else 0L

            val allTasks = TaskStore.loadAllIncludingDeleted(context)
            val idToSyncId = allTasks.associate { it.id to it.syncId }
            val dirtyTasks = allTasks.filter { it.isDirty }
            val allEntries = TaskStore.loadAllTimeEntriesIncludingDeleted(context)
            val dirtyEntries = allEntries.filter { it.isDirty }

            val reqJson = JSONObject().apply {
                put("last_sync", lastSync)
                put("tasks", JSONArray().apply {
                    dirtyTasks.forEach { put(taskToRow(it, idToSyncId)) }
                })
                put("time_entries", JSONArray().apply {
                    dirtyEntries.forEach { put(entryToRow(it)) }
                })
            }

            val connection = (URL("$baseUrl/sync").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 5000
                readTimeout = 5000
                doOutput = true
                setRequestProperty("Authorization", "Bearer $token")
                setRequestProperty("Content-Type", "application/json")
            }
            connection.outputStream.use { it.write(reqJson.toString().toByteArray(Charsets.UTF_8)) }
            if (connection.responseCode !in 200..299) {
                TimerStore.updateSyncState(context, "error", "Sync failed (${connection.responseCode})")
                return@withContext false
            }

            val body = connection.inputStream.bufferedReader().use { it.readText() }
            val resp = JSONObject(body)
            mergeSyncResponse(context, resp, dirtyTasks.map { it.syncId }.toSet(), dirtyEntries.map { it.id }.toSet())

            val now = System.currentTimeMillis()
            prefs.edit {
                putLong(KEY_LAST_SYNC_CURSOR, now)
                putString(KEY_LAST_SYNC_URL, baseUrl)
            }
            sync(context)
            TimerStore.updateSyncState(context, "synced", null, now)
            WidgetUpdater.refresh(context)
            true
        } catch (e: Exception) {
            TimerStore.updateSyncState(context, "error", e.message ?: "Sync failed")
            false
        } finally {
            fullSyncInFlight = false
        }
    }

    internal fun mergeSyncResponse(
        context: Context,
        resp: JSONObject,
        pushedTaskSyncIds: Set<String>,
        pushedEntryIds: Set<String>,
    ) {
        val currentTasks = TaskStore.loadAllIncludingDeleted(context).toMutableList()
        var nextLocalId = maxOf(
            System.currentTimeMillis(),
            (currentTasks.maxOfOrNull { it.id } ?: 0L) + 1L,
        )

        val bySyncId = currentTasks.associateBy { it.syncId }.toMutableMap()
        // Clear dirty flag on pushed tasks first.
        for (i in currentTasks.indices) {
            if (currentTasks[i].syncId in pushedTaskSyncIds) {
                val cleared = currentTasks[i].copy(isDirty = false)
                currentTasks[i] = cleared
                bySyncId[cleared.syncId] = cleared
            }
        }

        val remoteTasks = resp.optJSONArray("tasks") ?: JSONArray()
        // First pass: ensure every remote task has a local Long id.
        val syncIdToLocalId = currentTasks.associate { it.syncId to it.id }.toMutableMap()
        for (i in 0 until remoteTasks.length()) {
            val obj = remoteTasks.getJSONObject(i)
            val syncId = obj.optString("id")
            if (syncId.isNotBlank() && syncId !in syncIdToLocalId) {
                nextLocalId += 1
                syncIdToLocalId[syncId] = nextLocalId
            }
        }

        for (i in 0 until remoteTasks.length()) {
            val obj = remoteTasks.getJSONObject(i)
            val syncId = obj.optString("id").takeIf { it.isNotBlank() } ?: continue
            val remoteUpdated = obj.optLong("updated_at", 0L)
            val existing = bySyncId[syncId]
            if (existing != null && existing.updatedAt > remoteUpdated) continue

            val localId = existing?.id ?: syncIdToLocalId[syncId] ?: continue
            val parentSync = if (obj.isNull("parent_id")) null else obj.optString("parent_id").takeIf { it.isNotBlank() }
            val parentLocal = parentSync?.let { syncIdToLocalId[it] }
            val schedStr = if (obj.isNull("scheduled_date")) null else obj.optString("scheduled_date").takeIf { it.isNotBlank() }
            val schedDate = schedStr?.let { TaskStore.parseDayPublic(it) }
            val scheduledTimeMin = if (!obj.has("scheduled_time_min") || obj.isNull("scheduled_time_min")) {
                null
            } else {
                obj.optInt("scheduled_time_min").takeIf { it in 0..1439 }
            }
            val durationMin = if (!obj.has("duration_min") || obj.isNull("duration_min")) {
                null
            } else {
                obj.optInt("duration_min").takeIf { it in 1..1440 }
            }
            val reminderEnabled = if (obj.has("reminder_enabled") && !obj.isNull("reminder_enabled")) {
                val raw = obj.opt("reminder_enabled")
                if (raw is Number) raw.toInt() != 0 else obj.optBoolean("reminder_enabled", true)
            } else {
                true
            }
            val reminderTimeMin = if (!obj.has("reminder_time_min") || obj.isNull("reminder_time_min")) {
                null
            } else {
                obj.optInt("reminder_time_min").takeIf { it in 0..1439 }
            }
            val reminderOffsetMin = obj.optInt("reminder_offset_min", 0).coerceIn(0, 10080)
            val snoozedUntilMs = if (!obj.has("snoozed_until_ms") || obj.isNull("snoozed_until_ms")) {
                null
            } else {
                obj.optLong("snoozed_until_ms").takeIf { it > 0L }
            }
            val repeatRule = Recurrence.normalizeRule(obj.optString("repeat_rule", "none"))
            val repeatInterval = Recurrence.clampInterval(obj.optInt("repeat_interval", 1))
            val repeatUnit = Recurrence.normalizeUnit(obj.optString("repeat_unit", "day"))
            val repeatWeekdays = Recurrence.normalizeWeekdays(obj.optString("repeat_weekdays", ""))
            val pomodoroSec = durationMin?.times(60) ?: (existing?.pomodoroTotalSeconds ?: 25 * 60)

            val merged = Task(
                id = localId,
                title = obj.optString("title", existing?.title ?: ""),
                notes = obj.optString("notes", ""),
                done = obj.optString("status", "todo") == "done",
                createdAt = obj.optLong("created_at", existing?.createdAt ?: remoteUpdated),
                scheduledDate = schedDate,
                scheduledTimeMin = scheduledTimeMin,
                durationMin = durationMin,
                pomodoroTotalSeconds = pomodoroSec,
                reminderEnabled = reminderEnabled,
                reminderTimeMin = reminderTimeMin,
                reminderOffsetMin = reminderOffsetMin,
                snoozedUntilMs = snoozedUntilMs,
                repeatRule = repeatRule,
                repeatInterval = repeatInterval,
                repeatUnit = repeatUnit,
                repeatWeekdays = repeatWeekdays,
                syncId = syncId,
                parentId = parentLocal,
                sortOrder = obj.optInt("sort_order", 0),
                updatedAt = remoteUpdated,
                deletedAt = if (obj.isNull("deleted_at")) null else obj.optLong("deleted_at"),
                isDirty = false,
            )
            val idx = currentTasks.indexOfFirst { it.syncId == syncId }
            if (idx >= 0) currentTasks[idx] = merged else currentTasks.add(merged)
            bySyncId[syncId] = merged
        }
        TaskStore.saveRawTasks(context, currentTasks)

        // Merge time entries
        val entries = TaskStore.loadAllTimeEntriesIncludingDeleted(context).toMutableList()
        for (i in entries.indices) {
            if (entries[i].id in pushedEntryIds) {
                entries[i] = entries[i].copy(isDirty = false)
            }
        }
        val remoteEntries = resp.optJSONArray("time_entries") ?: JSONArray()
        for (i in 0 until remoteEntries.length()) {
            val obj = remoteEntries.getJSONObject(i)
            val id = obj.optString("id").takeIf { it.isNotBlank() } ?: continue
            val remoteUpdated = obj.optLong("updated_at", 0L)
            val idx = entries.indexOfFirst { it.id == id }
            if (idx >= 0 && entries[idx].updatedAt > remoteUpdated) continue
            val taskSyncId = obj.optString("task_id")
            val localTaskId = syncIdToLocalId[taskSyncId] ?: 0L
            val merged = TimeEntry(
                id = id,
                taskId = localTaskId,
                taskSyncId = taskSyncId,
                mode = obj.optString("mode", "pomodoro"),
                startedAt = obj.optLong("started_at"),
                endedAt = obj.optLong("ended_at"),
                durationSec = obj.optInt("duration_sec"),
                createdAt = obj.optLong("created_at"),
                updatedAt = remoteUpdated,
                deletedAt = if (obj.isNull("deleted_at")) null else obj.optLong("deleted_at"),
                isDirty = false,
            )
            if (idx >= 0) entries[idx] = merged else entries.add(merged)
        }
        TaskStore.saveRawTimeEntries(context, entries)
        ReminderScheduler.rescheduleAll(context)
    }

    internal fun taskToRow(task: Task, idToSyncId: Map<Long, String>): JSONObject {
        val parentSync = task.parentId?.let { idToSyncId[it] }
        val schedDateStr = task.scheduledDate?.let { TaskStore.dayStringPublic(it) }
        return JSONObject().apply {
            put("id", task.syncId)
            put("parent_id", parentSync ?: JSONObject.NULL)
            put("title", task.title)
            put("notes", task.notes)
            put("status", if (task.done) "done" else "todo")
            put("scheduled_date", schedDateStr ?: JSONObject.NULL)
            put("timebox_start_min", JSONObject.NULL)
            put("timebox_duration_min", JSONObject.NULL)
            put("scheduled_time_min", task.scheduledTimeMin ?: JSONObject.NULL)
            put("duration_min", task.durationMin ?: JSONObject.NULL)
            put("reminder_enabled", if (task.reminderEnabled) 1 else 0)
            put("reminder_time_min", task.reminderTimeMin ?: JSONObject.NULL)
            put("reminder_offset_min", task.reminderOffsetMin)
            put("snoozed_until_ms", task.snoozedUntilMs ?: JSONObject.NULL)
            put("sort_order", task.sortOrder)
            put("repeat_rule", Recurrence.normalizeRule(task.repeatRule))
            put("repeat_interval", Recurrence.clampInterval(task.repeatInterval))
            put("repeat_unit", Recurrence.normalizeUnit(task.repeatUnit))
            put("repeat_weekdays", Recurrence.normalizeWeekdays(task.repeatWeekdays))
            put("created_at", task.createdAt)
            put("updated_at", task.updatedAt)
            put("deleted_at", task.deletedAt ?: JSONObject.NULL)
            put("is_dirty", 1)
        }
    }

    private fun entryToRow(entry: TimeEntry): JSONObject = JSONObject().apply {
        put("id", entry.id)
        put("task_id", entry.taskSyncId)
        put("mode", entry.mode)
        put("started_at", entry.startedAt)
        put("ended_at", entry.endedAt)
        put("duration_sec", entry.durationSec)
        put("created_at", entry.createdAt)
        put("updated_at", entry.updatedAt)
        put("deleted_at", entry.deletedAt ?: JSONObject.NULL)
        put("is_dirty", 1)
    }
}
