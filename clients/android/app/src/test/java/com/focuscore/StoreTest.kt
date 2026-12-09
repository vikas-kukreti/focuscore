package com.focuscore

import android.app.Application
import android.content.Context
import androidx.core.content.edit
import androidx.test.core.app.ApplicationProvider
import com.focuscore.data.RemoteTimerSync
import com.focuscore.data.TaskStore
import com.focuscore.data.TimerStore
import com.focuscore.model.RepeatRules
import com.focuscore.model.Task
import com.focuscore.viewmodel.TodayViewModel
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Calendar
import java.util.Date

/**
 * Covers the shared storage the app, notification service and widget all read:
 * a task added once must be visible everywhere, and pausing must freeze the
 * elapsed time instead of resetting it.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class StoreTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun taskStoreRoundTripsAndMarksDone() {
        val tasks = listOf(
            Task(id = 10L, title = "Write the deck", notes = "Q4 numbers", done = false),
            Task(id = 11L, title = "Team sync", done = true),
        )
        TaskStore.save(context, tasks)

        val loaded = TaskStore.load(context)
        assertEquals(2, loaded.size)
        assertEquals("Write the deck", loaded[0].title)
        assertEquals("Q4 numbers", loaded[0].notes)
        assertTrue(loaded[1].done)

        TaskStore.markDone(context, 10L)
        val updated = TaskStore.find(context, 10L)
        assertEquals(true, updated?.done)
        assertEquals("Write the deck", updated?.title)
    }

    @Test
    fun pauseFreezesElapsedTimeAndResumeKeepsIt() {
        val prefs = TaskStore.prefs(context)
        val startedAt = System.currentTimeMillis() - 90_000L
        prefs.edit {
            putBoolean("timer_running", true)
            putLong("current_task_id", 7L)
            putString("current_task_title", "Deep work")
            putLong("timer_started_at", startedAt)
            putInt("timer_total_seconds", 1500)
            putInt("timer_elapsed_seconds", 0)
        }

        TimerStore.pause(context, notifyService = false)
        val paused = TimerStore.current(context)
        assertFalse(paused.isRunning)
        assertTrue("expected ~90s elapsed, got ${paused.elapsedSeconds}",
            paused.elapsedSeconds in 88L..92L)
        val frozen = paused.elapsedSeconds

        TimerStore.resume(context, notifyService = false)
        val resumed = TimerStore.current(context)
        assertTrue(resumed.isRunning)
        assertTrue(resumed.elapsedSeconds >= frozen)
        assertEquals(1500L - frozen, resumed.remainingSeconds + (resumed.elapsedSeconds - frozen))
    }

    @Test
    fun repeatingTasksRoundTripAndAdvanceOnCompletion() {
        TaskStore.save(
            context,
            listOf(
                Task(id = 31L, title = "Daily standup", scheduledDate = TaskStore.parseDayPublic("2026-12-03"), repeatRule = "daily"),
                Task(id = 32L, title = "One off", scheduledDate = TaskStore.parseDayPublic("2026-12-03")),
            )
        )

        val loaded = TaskStore.load(context)
        assertEquals("daily", loaded.first { it.id == 31L }.repeatRule)
        assertEquals("none", loaded.first { it.id == 32L }.repeatRule)

        TaskStore.complete(context, 31L, today = "2026-12-03")
        val repeating = TaskStore.find(context, 31L)!!
        assertFalse(repeating.done)
        assertEquals("2026-12-04", TaskStore.dayStringPublic(repeating.scheduledDate!!))

        TaskStore.complete(context, 32L, today = "2026-12-03")
        assertTrue(TaskStore.find(context, 32L)!!.done)
    }

    @Test
    fun repeatDateMathMatchesTheCore() {
        assertEquals("2026-12-07", TaskStore.nextRepeatDate("weekdays", "2026-12-04"))
        assertEquals("2026-02-28", TaskStore.nextRepeatDate("monthly", "2026-01-31"))
        assertEquals("2027-01-15", TaskStore.nextRepeatDate("monthly", "2026-12-15"))
        assertEquals(null, TaskStore.nextRepeatDate("none", "2026-12-03"))
    }

    @Test
    fun stopClearsTheActiveTask() {
        TaskStore.prefs(context).edit {
            putBoolean("timer_running", true)
            putLong("current_task_id", 3L)
            putString("current_task_title", "Old task")
            putLong("timer_started_at", System.currentTimeMillis())
            putInt("timer_total_seconds", 1500)
        }

        TimerStore.stop(context, notifyService = false)
        val state = TimerStore.current(context)
        assertFalse(state.isRunning)
        assertEquals(0L, state.taskId)
        assertEquals("", state.taskTitle)
    }

    @Test
    fun stopwatchModeCountsElapsedAndRecordsEntryOnStop() {
        val task = Task(id = 44L, title = "Open research", syncId = "sync-44")
        TaskStore.save(context, listOf(task))

        val prefs = TaskStore.prefs(context)
        val startedAt = System.currentTimeMillis() - 75_000L
        prefs.edit {
            putString("timer_kind", "running")
            putString("timer_mode", "stopwatch")
            putLong("current_task_id", 44L)
            putString("current_task_title", "Open research")
            putLong("timer_started_at", startedAt)
            putInt("timer_total_seconds", 0)
        }

        val state = TimerStore.current(context)
        assertTrue(state.isRunning)
        assertEquals("stopwatch", state.mode)
        assertTrue("expected >= 74s elapsed, got ${state.elapsedSeconds}", state.elapsedSeconds >= 74)

        TimerStore.stop(context, notifyService = false, recordEntry = true)
        assertTrue(TaskStore.taskLoggedSeconds(context, 44L) >= 74)
        assertTrue(TaskStore.todayLoggedSeconds(context) >= 74)
        assertTrue(TaskStore.todaySessionCount(context) >= 1)
    }

    @Test
    fun syncMergeAppliesRemoteTasksSubtasksAndTimeEntries() {
        TaskStore.save(context, emptyList())
        TaskStore.saveRawTimeEntries(context, emptyList())

        val now = System.currentTimeMillis()
        val resp = JSONObject().apply {
            put("tasks", JSONArray().apply {
                put(JSONObject().apply {
                    put("id", "remote-parent-1")
                    put("parent_id", JSONObject.NULL)
                    put("title", "Synced parent")
                    put("notes", "From desktop")
                    put("status", "todo")
                    put("scheduled_date", TaskStore.todayString())
                    put("timebox_start_min", 600)
                    put("timebox_duration_min", 30)
                    put("reminder_enabled", 1)
                    put("sort_order", 0)
                    put("repeat_rule", "daily")
                    put("created_at", now)
                    put("updated_at", now)
                    put("deleted_at", JSONObject.NULL)
                })
                put(JSONObject().apply {
                    put("id", "remote-child-1")
                    put("parent_id", "remote-parent-1")
                    put("title", "Synced child")
                    put("notes", "")
                    put("status", "done")
                    put("scheduled_date", JSONObject.NULL)
                    put("timebox_start_min", JSONObject.NULL)
                    put("timebox_duration_min", JSONObject.NULL)
                    put("reminder_enabled", 0)
                    put("sort_order", 1)
                    put("repeat_rule", "none")
                    put("created_at", now)
                    put("updated_at", now)
                    put("deleted_at", JSONObject.NULL)
                })
            })
            put("time_entries", JSONArray().apply {
                put(JSONObject().apply {
                    put("id", "entry-1")
                    put("task_id", "remote-parent-1")
                    put("mode", "pomodoro")
                    put("started_at", now - 1_500_000L)
                    put("ended_at", now)
                    put("duration_sec", 1500)
                    put("created_at", now)
                    put("updated_at", now)
                    put("deleted_at", JSONObject.NULL)
                })
            })
        }

        RemoteTimerSync.mergeSyncResponse(context, resp, emptySet(), emptySet())

        val loaded = TaskStore.load(context)
        val parent = loaded.first { it.syncId == "remote-parent-1" }
        val child = loaded.first { it.syncId == "remote-child-1" }
        assertEquals("Synced parent", parent.title)
        assertEquals("daily", parent.repeatRule)
        assertEquals(parent.id, child.parentId)
        assertTrue(child.done)
        assertEquals(1500, TaskStore.taskLoggedSeconds(context, parent.id))
    }

    @Test
    fun repeatAdvanceLabelFormatsTomorrowAndFutureDates() {
        val base = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 7, 10, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.time
        val tomorrow = Calendar.getInstance().apply {
            time = base
            add(Calendar.DAY_OF_YEAR, 1)
        }.time
        val nextWeek = Calendar.getInstance().apply {
            time = base
            add(Calendar.DAY_OF_YEAR, 7)
        }.time

        assertEquals("Advanced to Tomorrow", RepeatRules.advanceLabel(tomorrow, base))
        assertTrue(RepeatRules.advanceLabel(nextWeek, base).startsWith("Advanced to "))
        assertFalse(RepeatRules.advanceLabel(nextWeek, base) == "Advanced to Tomorrow")
    }

    @Test
    fun reschedulingTaskPersistsLocallyAndMarksDirtyForSync() {
        val original = Task(
            id = 88L,
            title = "Refactor sheets",
            scheduledDate = null,
            updatedAt = 1000L,
            isDirty = false,
            syncId = "sync-88",
        )
        TaskStore.saveRawTasks(context, listOf(original))

        val targetDate = TaskStore.parseDayPublic("2026-12-15")!!
        TaskStore.reschedule(context, 88L, targetDate)

        val scheduled = TaskStore.find(context, 88L)!!
        assertEquals("2026-12-15", TaskStore.dayStringPublic(scheduled.scheduledDate!!))
        assertTrue(scheduled.isDirty)
        assertTrue(scheduled.updatedAt > 1000L)

        // ViewModel reschedule to null moves it back to Inbox and persists.
        val vm = TodayViewModel(ApplicationProvider.getApplicationContext<Application>())
        vm.rescheduleTask(88L, null)
        val cleared = TaskStore.find(context, 88L)!!
        assertNull(cleared.scheduledDate)
        assertTrue(cleared.isDirty)
        assertNull(vm.tasks.value.first { it.id == 88L }.scheduledDate)
    }

    @Test
    fun composerAddTaskPersistsTitleNotesDateAndRepeat() {
        TaskStore.saveRawTasks(context, emptyList())
        val vm = TodayViewModel(ApplicationProvider.getApplicationContext<Application>())
        val targetDate = TaskStore.parseDayPublic("2026-12-12")!!

        val created = vm.addTask(
            title = "  Deep focus block  ",
            notes = "  Review PRs  ",
            repeatRule = "weekdays",
            scheduledDate = targetDate,
        )!!

        val reloaded = TaskStore.find(context, created.id)!!
        assertEquals("Deep focus block", reloaded.title)
        assertEquals("Review PRs", reloaded.notes)
        assertEquals("weekdays", reloaded.repeatRule)
        assertEquals("2026-12-12", TaskStore.dayStringPublic(reloaded.scheduledDate!!))
        assertTrue(reloaded.isDirty)
    }

    @Test
    fun scheduleReminderRepeatAndSnoozePersistAndClearSnoozeOnMutation() {
        val baseDate = TaskStore.parseDayPublic("2026-12-07")!!
        TaskStore.saveRawTasks(
            context,
            listOf(
                Task(id = 101L, title = "Plan sprint", syncId = "sync-101", scheduledDate = baseDate, isDirty = false)
            ),
        )

        TaskStore.setSchedule(context, 101L, baseDate, scheduledTimeMin = 9 * 60 + 30, durationMin = 45)
        var t = TaskStore.find(context, 101L)!!
        assertEquals(570, t.scheduledTimeMin)
        assertEquals(45, t.durationMin)
        assertEquals(45 * 60, t.pomodoroTotalSeconds)
        assertTrue(t.isDirty)

        TaskStore.snooze(context, 101L, 9_999_999L)
        assertEquals(9_999_999L, TaskStore.find(context, 101L)!!.snoozedUntilMs)

        // Changing reminder clears snooze.
        TaskStore.setReminder(context, 101L, enabled = true, reminderTimeMin = 540, reminderOffsetMin = 1440)
        t = TaskStore.find(context, 101L)!!
        assertTrue(t.reminderEnabled)
        assertEquals(540, t.reminderTimeMin)
        assertEquals(1440, t.reminderOffsetMin)
        assertNull(t.snoozedUntilMs)

        // Snooze again, then custom repeat clears snooze and normalizes weekdays.
        TaskStore.snooze(context, 101L, 8_888_888L)
        TaskStore.setRepeat(context, 101L, rule = "custom", interval = 2, unit = "week", weekdays = "5, 1, 3, 9, 1")
        t = TaskStore.find(context, 101L)!!
        assertEquals("custom", t.repeatRule)
        assertEquals(2, t.repeatInterval)
        assertEquals("week", t.repeatUnit)
        assertEquals("1,3,5", t.repeatWeekdays)
        assertNull(t.snoozedUntilMs)

        // Snooze again, then completing custom repeating task advances to Wed 2026-12-09 and clears snooze.
        TaskStore.snooze(context, 101L, 7_777_777L)
        TaskStore.complete(context, 101L, today = "2026-12-07")
        t = TaskStore.find(context, 101L)!!
        assertFalse(t.done)
        assertEquals("2026-12-09", TaskStore.dayStringPublic(t.scheduledDate!!))
        assertNull(t.snoozedUntilMs)

        // Snooze again, then soft delete clears snooze.
        TaskStore.snooze(context, 101L, 6_666_666L)
        TaskStore.softDelete(context, 101L)
        val deleted = TaskStore.loadAllIncludingDeleted(context).first { it.id == 101L }
        assertTrue(deleted.deletedAt != null)
        assertNull(deleted.snoozedUntilMs)
    }

    @Test
    fun legacyTaskJsonMigratesDurationMinWithoutMutatingExplicitNull() {
        val legacyArray = JSONArray().apply {
            put(JSONObject().apply {
                put("id", 201L)
                put("sync_id", "legacy-201")
                put("title", "Legacy 45m task")
                put("notes", "")
                put("done", false)
                put("createdAt", 1000L)
                put("updated_at", 1000L)
                put("scheduled_date", JSONObject.NULL)
                put("pomodoroTotalSeconds", 45 * 60)
                put("repeat_rule", "none")
            })
        }
        TaskStore.prefs(context).edit { putString("tasks_json", legacyArray.toString()) }

        val migrated = TaskStore.find(context, 201L)!!
        assertEquals(45, migrated.durationMin)
        assertEquals(45 * 60, migrated.pomodoroTotalSeconds)

        // Explicit null duration_min must remain null across save/load.
        TaskStore.saveRawTasks(
            context,
            listOf(Task(id = 202L, title = "No planned duration", durationMin = null, pomodoroTotalSeconds = 25 * 60)),
        )
        val reloaded = TaskStore.find(context, 202L)!!
        assertNull(reloaded.durationMin)
        assertEquals(25 * 60, reloaded.pomodoroTotalSeconds)
    }

    @Test
    fun syncRowMappingRoundTripsNewFieldsAndDefaultsOldServerPayloads() {
        TaskStore.saveRawTasks(context, emptyList())
        val task = Task(
            id = 301L,
            syncId = "sync-301",
            title = "Full task",
            scheduledDate = TaskStore.parseDayPublic("2026-12-10"),
            scheduledTimeMin = 14 * 60 + 15,
            durationMin = 50,
            reminderEnabled = true,
            reminderTimeMin = 9 * 60,
            reminderOffsetMin = 1440,
            snoozedUntilMs = 1_800_000_000_000L,
            repeatRule = "custom",
            repeatInterval = 3,
            repeatUnit = "week",
            repeatWeekdays = "1,4",
        )
        val row = RemoteTimerSync.taskToRow(task, emptyMap())
        assertEquals(855, row.getInt("scheduled_time_min"))
        assertEquals(50, row.getInt("duration_min"))
        assertEquals(1, row.getInt("reminder_enabled"))
        assertEquals(540, row.getInt("reminder_time_min"))
        assertEquals(1440, row.getInt("reminder_offset_min"))
        assertEquals(1_800_000_000_000L, row.getLong("snoozed_until_ms"))
        assertEquals("custom", row.getString("repeat_rule"))
        assertEquals(3, row.getInt("repeat_interval"))
        assertEquals("week", row.getString("repeat_unit"))
        assertEquals("1,4", row.getString("repeat_weekdays"))

        // Old server payload without new columns defaults safely.
        val now = System.currentTimeMillis()
        val oldServerResp = JSONObject().apply {
            put("tasks", JSONArray().apply {
                put(JSONObject().apply {
                    put("id", "old-server-task")
                    put("parent_id", JSONObject.NULL)
                    put("title", "Legacy server row")
                    put("notes", "")
                    put("status", "todo")
                    put("scheduled_date", "2026-12-11")
                    put("sort_order", 0)
                    put("repeat_rule", "weekly")
                    put("created_at", now)
                    put("updated_at", now)
                    put("deleted_at", JSONObject.NULL)
                })
                put(row.apply { put("updated_at", now) })
            })
            put("time_entries", JSONArray())
        }

        RemoteTimerSync.mergeSyncResponse(context, oldServerResp, emptySet(), emptySet())

        val legacyMerged = TaskStore.findBySyncId(context, "old-server-task")!!
        assertNull(legacyMerged.scheduledTimeMin)
        assertNull(legacyMerged.durationMin)
        assertTrue(legacyMerged.reminderEnabled)
        assertNull(legacyMerged.reminderTimeMin)
        assertEquals(0, legacyMerged.reminderOffsetMin)
        assertNull(legacyMerged.snoozedUntilMs)
        assertEquals("weekly", legacyMerged.repeatRule)
        assertEquals(1, legacyMerged.repeatInterval)
        assertEquals("day", legacyMerged.repeatUnit)
        assertEquals("", legacyMerged.repeatWeekdays)

        val fullMerged = TaskStore.findBySyncId(context, "sync-301")!!
        assertEquals(855, fullMerged.scheduledTimeMin)
        assertEquals(50, fullMerged.durationMin)
        assertEquals(50 * 60, fullMerged.pomodoroTotalSeconds)
        assertEquals(540, fullMerged.reminderTimeMin)
        assertEquals(1440, fullMerged.reminderOffsetMin)
        assertEquals(1_800_000_000_000L, fullMerged.snoozedUntilMs)
        assertEquals("custom", fullMerged.repeatRule)
        assertEquals(3, fullMerged.repeatInterval)
        assertEquals("week", fullMerged.repeatUnit)
        assertEquals("1,4", fullMerged.repeatWeekdays)
    }
}
