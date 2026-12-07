package com.focuscore.viewmodel

import android.app.Application
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.AndroidViewModel
import com.focuscore.TimeboxReminderReceiver
import com.focuscore.core.FocusCoreClient
import com.focuscore.data.TaskStore
import com.focuscore.model.RepeatRules
import com.focuscore.model.Task
import com.focuscore.widget.WidgetUpdater
import java.util.UUID

class TodayViewModel(application: Application) : AndroidViewModel(application) {

    private var nextTaskId = System.currentTimeMillis()

    private val _tasks = mutableStateOf(listOf<Task>())
    val tasks: State<List<Task>>
        get() = _tasks

    private val _todayLoggedSeconds = mutableIntStateOf(0)
    val todayLoggedSeconds: State<Int>
        get() = _todayLoggedSeconds

    init {
        loadTasks()
    }

    fun reloadFromStore() {
        loadTasks()
    }

    private fun loadTasks() {
        _tasks.value = TaskStore.load(getApplication())
        _todayLoggedSeconds.intValue = TaskStore.todayLoggedSeconds(getApplication())
        nextTaskId = maxOf(System.currentTimeMillis(), _tasks.value.maxOfOrNull { it.id } ?: 0L)
    }

    fun refreshStats() {
        _todayLoggedSeconds.intValue = TaskStore.todayLoggedSeconds(getApplication())
    }

    fun taskLoggedSeconds(taskId: Long): Int =
        TaskStore.taskLoggedSeconds(getApplication(), taskId)

    private fun nextId(): Long {
        nextTaskId += 1
        return nextTaskId
    }

    fun quickAdd(
        title: String,
        repeatRule: String = RepeatRules.NONE,
        scheduledDate: java.util.Date? = java.util.Date(),
    ): Task? {
        val trimmed = title.trim()
        if (trimmed.isEmpty()) return null
        val now = System.currentTimeMillis()
        val task = Task(
            id = nextId(),
            title = trimmed,
            scheduledDate = scheduledDate,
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
        TimeboxReminderReceiver.cancelTimeboxReminder(getApplication(), taskId)
        TaskStore.softDelete(getApplication(), taskId)
        _tasks.value = TaskStore.load(getApplication())
        WidgetUpdater.refresh(getApplication())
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

    /** Assigns a timebox block directly onto an existing task (clearing any prior owner of that slot). */
    fun setTimebox(taskId: Long, startAtMillis: Long, minutes: Int = 30) {
        val now = System.currentTimeMillis()
        var targetTitle = ""
        val clearedOtherIds = mutableListOf<Long>()
        _tasks.value = _tasks.value.map { task ->
            when {
                task.id == taskId -> {
                    targetTitle = task.title
                    task.copy(
                        scheduledDate = task.scheduledDate ?: java.util.Date(startAtMillis),
                        timeboxAt = startAtMillis,
                        timeboxMinutes = minutes,
                        updatedAt = now,
                        isDirty = true,
                    )
                }
                task.timeboxAt == startAtMillis -> {
                    clearedOtherIds.add(task.id)
                    task.copy(timeboxAt = null, timeboxMinutes = 0, updatedAt = now, isDirty = true)
                }
                else -> task
            }
        }
        clearedOtherIds.forEach { TimeboxReminderReceiver.cancelTimeboxReminder(getApplication(), it) }
        if (targetTitle.isNotEmpty()) {
            TimeboxReminderReceiver.scheduleTimeboxReminder(
                getApplication(), taskId, targetTitle, startAtMillis
            )
        }
        save()
    }

    fun clearTimebox(taskId: Long) {
        val now = System.currentTimeMillis()
        TimeboxReminderReceiver.cancelTimeboxReminder(getApplication(), taskId)
        _tasks.value = _tasks.value.map { task ->
            if (task.id == taskId) {
                task.copy(timeboxAt = null, timeboxMinutes = 0, updatedAt = now, isDirty = true)
            } else {
                task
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
