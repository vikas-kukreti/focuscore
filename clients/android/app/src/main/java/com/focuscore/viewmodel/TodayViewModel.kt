package com.focuscore.viewmodel

import android.app.Application
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.AndroidViewModel
import com.focuscore.core.FocusCoreClient
import com.focuscore.data.TaskStore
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
        scheduledDate: Date? = Date(),
    ): Task? {
        val trimmed = title.trim()
        if (trimmed.isEmpty()) return null
        val now = System.currentTimeMillis()
        val normalizedDate = scheduledDate?.let { TaskQueries.startOfDay(it) }
        val task = Task(
            id = nextId(),
            title = trimmed,
            notes = notes.trim(),
            scheduledDate = normalizedDate,
            repeatRule = repeatRule,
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

    fun setRepeatRule(taskId: Long, repeatRule: String) {
        val now = System.currentTimeMillis()
        _tasks.value = _tasks.value.map {
            if (it.id == taskId) {
                it.copy(repeatRule = repeatRule, updatedAt = now, isDirty = true)
            } else {
                it
            }
        }
        save()
    }

    fun updateTask(
        taskId: Long,
        title: String,
        notes: String,
        repeatRule: String,
        pomodoroTotalSeconds: Int? = null,
    ) {
        val now = System.currentTimeMillis()
        _tasks.value = _tasks.value.map {
            if (it.id == taskId) {
                it.copy(
                    title = title.trim().ifBlank { it.title },
                    notes = notes,
                    repeatRule = repeatRule,
                    pomodoroTotalSeconds = pomodoroTotalSeconds ?: it.pomodoroTotalSeconds,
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
