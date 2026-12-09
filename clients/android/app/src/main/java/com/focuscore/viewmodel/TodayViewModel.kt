package com.focuscore.viewmodel

import android.app.Application
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.AndroidViewModel
import com.focuscore.core.FocusCoreClient
import com.focuscore.data.TaskStore
import com.focuscore.model.Recurrence
import com.focuscore.model.RepeatRules
import com.focuscore.model.Task
import com.focuscore.model.TaskQueries
import com.focuscore.model.TimeEntry
import com.focuscore.widget.WidgetUpdater
import java.util.Date
import java.util.UUID

class TodayViewModel(application: Application) : AndroidViewModel(application) {

    private var nextTaskId = System.currentTimeMillis()

    private val _tasks = mutableStateOf(listOf<Task>())
    val tasks: State<List<Task>>
        get() = _tasks

    private val _todayLoggedSeconds = mutableIntStateOf(0)
    val todayLoggedSeconds: State<Int>
        get() = _todayLoggedSeconds

    private val _todaySessionCount = mutableIntStateOf(0)
    val todaySessionCount: State<Int>
        get() = _todaySessionCount

    private val _todayPomoCount = mutableIntStateOf(0)
    val todayPomoCount: State<Int>
        get() = _todayPomoCount

    init {
        loadTasks()
    }

    fun reloadFromStore() {
        loadTasks()
    }

    private fun loadTasks() {
        _tasks.value = TaskStore.load(getApplication())
        _todayLoggedSeconds.intValue = TaskStore.todayLoggedSeconds(getApplication())
        _todaySessionCount.intValue = TaskStore.todaySessionCount(getApplication())
        _todayPomoCount.intValue = TaskStore.todayPomoCount(getApplication())
        nextTaskId = maxOf(System.currentTimeMillis(), _tasks.value.maxOfOrNull { it.id } ?: 0L)
    }

    fun refreshStats() {
        _todayLoggedSeconds.intValue = TaskStore.todayLoggedSeconds(getApplication())
        _todaySessionCount.intValue = TaskStore.todaySessionCount(getApplication())
        _todayPomoCount.intValue = TaskStore.todayPomoCount(getApplication())
    }

    fun taskLoggedSeconds(taskId: Long): Int =
        TaskStore.taskLoggedSeconds(getApplication(), taskId)

    fun loadTimeEntries(): List<TimeEntry> =
        TaskStore.loadTimeEntries(getApplication())

    private fun nextId(): Long {
        nextTaskId += 1
        return nextTaskId
    }

    fun addTask(
        title: String,
        notes: String = "",
        repeatRule: String = RepeatRules.NONE,
        repeatInterval: Int = 1,
        repeatUnit: String = "day",
        repeatWeekdays: String = "",
        scheduledDate: Date? = Date(),
        scheduledTimeMin: Int? = null,
        durationMin: Int? = null,
        reminderEnabled: Boolean = true,
        reminderTimeMin: Int? = null,
        reminderOffsetMin: Int = 0,
    ): Task? {
        val trimmed = title.trim()
        if (trimmed.isEmpty()) return null
        val now = System.currentTimeMillis()
        val normalizedDate = scheduledDate?.let { TaskQueries.startOfDay(it) }
        val clampedTime = scheduledTimeMin?.takeIf { it >= 0 }?.coerceIn(0, 1439)
        val clampedDuration = durationMin?.takeIf { it > 0 }?.coerceIn(1, 1440)
        val pomodoroSec = (clampedDuration ?: 25) * 60
        val clampedRemTime = if (normalizedDate != null) {
            reminderTimeMin?.takeIf { it >= 0 }?.coerceIn(0, 1439)
        } else {
            null
        }
        val task = Task(
            id = nextId(),
            title = trimmed,
            notes = notes.trim(),
            scheduledDate = normalizedDate,
            scheduledTimeMin = clampedTime,
            durationMin = clampedDuration,
            pomodoroTotalSeconds = pomodoroSec,
            reminderEnabled = if (clampedRemTime != null) reminderEnabled else false,
            reminderTimeMin = clampedRemTime,
            reminderOffsetMin = reminderOffsetMin.coerceIn(0, 10080),
            repeatRule = Recurrence.normalizeRule(repeatRule),
            repeatInterval = Recurrence.clampInterval(repeatInterval),
            repeatUnit = Recurrence.normalizeUnit(repeatUnit),
            repeatWeekdays = Recurrence.normalizeWeekdays(repeatWeekdays),
            syncId = UUID.randomUUID().toString(),
            createdAt = now,
            updatedAt = now,
            isDirty = true,
        )
        FocusCoreClient.quickAdd(trimmed)
        _tasks.value = _tasks.value + listOf(task)
        save()
        return task
    }

    fun quickAdd(
        title: String,
        repeatRule: String = RepeatRules.NONE,
        scheduledDate: Date? = Date(),
    ): Task? = addTask(
        title = title,
        notes = "",
        repeatRule = repeatRule,
        scheduledDate = scheduledDate,
    )

    fun addSubtask(parentId: Long, title: String) {
        val trimmed = title.trim()
        if (trimmed.isEmpty()) return
        val now = System.currentTimeMillis()
        val subtask = Task(
            id = nextId(),
            title = trimmed,
            parentId = parentId,
            scheduledDate = null,
            repeatRule = RepeatRules.NONE,
            syncId = UUID.randomUUID().toString(),
            createdAt = now,
            updatedAt = now,
            isDirty = true,
        )
        _tasks.value = _tasks.value + listOf(subtask)
        save()
    }

    /** Toggles completion; returns the advanced next date when a repeating task rolls over. */
    fun toggleDone(task: Task): Task? {
        val now = System.currentTimeMillis()
        return if (task.done) {
            _tasks.value = _tasks.value.map {
                if (it.id == task.id) it.copy(done = false, updatedAt = now, isDirty = true) else it
            }
            save()
            null
        } else {
            // Repeating tasks advance to their next occurrence instead of closing.
            TaskStore.complete(getApplication(), task.id)
            _tasks.value = TaskStore.load(getApplication())
            WidgetUpdater.refresh(getApplication())
            if (task.repeatRule != RepeatRules.NONE) {
                _tasks.value.firstOrNull { it.id == task.id }
            } else {
                null
            }
        }
    }

    fun deleteTask(taskId: Long) {
        TaskStore.softDelete(getApplication(), taskId)
        _tasks.value = TaskStore.load(getApplication())
        WidgetUpdater.refresh(getApplication())
    }

    fun rescheduleTask(taskId: Long, scheduledDate: Date?) {
        TaskStore.reschedule(getApplication(), taskId, scheduledDate)
        _tasks.value = TaskStore.load(getApplication())
        WidgetUpdater.refresh(getApplication())
    }

    fun setSchedule(
        taskId: Long,
        scheduledDate: Date?,
        scheduledTimeMin: Int?,
        durationMin: Int?,
    ) {
        TaskStore.setSchedule(getApplication(), taskId, scheduledDate, scheduledTimeMin, durationMin)
        _tasks.value = TaskStore.load(getApplication())
        WidgetUpdater.refresh(getApplication())
    }

    fun setReminder(
        taskId: Long,
        enabled: Boolean,
        reminderTimeMin: Int?,
        reminderOffsetMin: Int,
    ) {
        TaskStore.setReminder(getApplication(), taskId, enabled, reminderTimeMin, reminderOffsetMin)
        _tasks.value = TaskStore.load(getApplication())
        WidgetUpdater.refresh(getApplication())
    }

    fun setRepeat(
        taskId: Long,
        rule: String,
        interval: Int = 1,
        unit: String = "day",
        weekdays: String = "",
    ) {
        TaskStore.setRepeat(getApplication(), taskId, rule, interval, unit, weekdays)
        _tasks.value = TaskStore.load(getApplication())
        WidgetUpdater.refresh(getApplication())
    }

    fun setRepeatRule(taskId: Long, repeatRule: String) {
        setRepeat(taskId, repeatRule)
    }

    fun snoozeTask(taskId: Long, untilMs: Long?) {
        TaskStore.snooze(getApplication(), taskId, untilMs)
        _tasks.value = TaskStore.load(getApplication())
        WidgetUpdater.refresh(getApplication())
    }

    fun updateTask(
        taskId: Long,
        title: String,
        notes: String,
        repeatRule: String,
        pomodoroTotalSeconds: Int? = null,
        durationMin: Int? = null,
        clearDuration: Boolean = false,
    ) {
        val now = System.currentTimeMillis()
        _tasks.value = _tasks.value.map {
            if (it.id == taskId) {
                val nextDurationMin = when {
                    clearDuration -> null
                    durationMin != null -> durationMin.coerceIn(1, 1440)
                    else -> it.durationMin
                }
                val nextPomoSec = when {
                    nextDurationMin != null -> nextDurationMin * 60
                    pomodoroTotalSeconds != null -> pomodoroTotalSeconds
                    else -> it.pomodoroTotalSeconds
                }
                it.copy(
                    title = title.trim().ifBlank { it.title },
                    notes = notes,
                    repeatRule = Recurrence.normalizeRule(repeatRule),
                    durationMin = nextDurationMin,
                    pomodoroTotalSeconds = nextPomoSec,
                    updatedAt = now,
                    isDirty = true,
                )
            } else {
                it
            }
        }
        save()
    }

    private fun save() {
        TaskStore.save(getApplication(), _tasks.value)
        // Keep the home screen widget in sync with adds, edits and completions.
        WidgetUpdater.refresh(getApplication())
    }
}
