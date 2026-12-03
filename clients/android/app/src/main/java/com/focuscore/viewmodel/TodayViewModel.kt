package com.focuscore.viewmodel

import android.app.Application
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.AndroidViewModel
import com.focuscore.TimeboxReminderReceiver
import com.focuscore.core.FocusCoreClient
import com.focuscore.data.TaskStore
import com.focuscore.model.RepeatRules
import com.focuscore.model.Task
import com.focuscore.widget.WidgetUpdater

class TodayViewModel(application: Application) : AndroidViewModel(application) {

    private var nextTaskId = System.currentTimeMillis()

    private val _tasks = mutableStateOf(listOf<Task>())
    val tasks: State<List<Task>>
        get() = _tasks

    init {
        loadTasks()
    }

    private fun loadTasks() {
        val loaded = TaskStore.load(getApplication())
        if (loaded.isEmpty()) {
            _tasks.value = sampleTasks()
            save()
        } else {
            _tasks.value = loaded
        }
        nextTaskId = maxOf(System.currentTimeMillis(), _tasks.value.maxOfOrNull { it.id } ?: 0L)
    }

    /** Two starter tasks so a first launch is not an empty screen. */
    private fun sampleTasks(): List<Task> = listOf(
        Task(
            id = nextId(),
            title = "Review quarterly goals",
            notes = "Prepare the Q4 deck and align with product.",
        ),
        Task(
            id = nextId(),
            title = "Write weekly report",
            notes = "Include focus time metrics from this week.",
        ),
    )

    private fun nextId(): Long {
        nextTaskId += 1
        return nextTaskId
    }

    fun quickAdd(title: String, repeatRule: String = RepeatRules.NONE) {
        if (title.isBlank()) return
        val task = Task(
            id = nextId(),
            title = title.trim(),
            scheduledDate = java.util.Date(),
            repeatRule = repeatRule,
        )
        FocusCoreClient.quickAdd(title)
        _tasks.value = _tasks.value + listOf(task)
        save()
    }

    fun toggleDone(task: Task) {
        if (task.done) {
            _tasks.value = _tasks.value.map {
                if (it.id == task.id) it.copy(done = false) else it
            }
            save()
        } else {
            // Repeating tasks advance to their next occurrence instead of closing.
            TaskStore.complete(getApplication(), task.id)
            _tasks.value = TaskStore.load(getApplication())
        }
    }

    fun deleteTask(taskId: Long) {
        _tasks.value = _tasks.value.filterNot { it.id == taskId }
        save()
    }

    fun updateNotes(taskId: Long, notes: String) {
        _tasks.value = _tasks.value.map { if (it.id == taskId) it.copy(notes = notes) else it }
        save()
    }

    fun updateTask(taskId: Long, title: String, notes: String, repeatRule: String) {
        _tasks.value = _tasks.value.map {
            if (it.id == taskId) {
                it.copy(title = title.ifBlank { it.title }, notes = notes, repeatRule = repeatRule)
            } else {
                it
            }
        }
        save()
    }

    /** Schedules an exact-alarm reminder for the timebox block and tags the task. */
    fun schedule(taskId: Long, title: String, startAtMillis: Long, minutes: Int) {
        TimeboxReminderReceiver.scheduleTimeboxReminder(
            getApplication(), taskId, title, startAtMillis
        )
        _tasks.value = _tasks.value.map { task ->
            if (task.id == taskId) task.copy(timeboxAt = startAtMillis, timeboxMinutes = minutes) else task
        }
        save()
    }

    private fun save() {
        TaskStore.save(getApplication(), _tasks.value)
        // Keep the home screen widget in sync with adds, edits and completions.
        WidgetUpdater.refresh(getApplication())
    }
}
