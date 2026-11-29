package com.focuscore.viewmodel

import android.app.Application
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.AndroidViewModel
import com.focuscore.TimeboxReminderReceiver
import com.focuscore.core.FocusCoreClient
import com.focuscore.model.Task

class TodayViewModel(application: Application) : AndroidViewModel(application) {

    private var nextTaskId = System.currentTimeMillis()

    private val _tasks = mutableStateOf(listOf<Task>())
    val tasks: State<List<Task>>
        get() = _tasks

    init {
        loadTasks()
    }

    private fun loadTasks() {
        // TODO: replace with the native task list from libfocuscore (generated UniFFI bindings).
        _tasks.value = listOf(
            Task(
                id = nextId(),
                title = "Review quarterly goals",
                notes = "Prepare Q4 deck and align with product."
            ),
            Task(
                id = nextId(),
                title = "Write weekly report",
                notes = "Include focus time metrics from libfocuscore timers."
            )
        )
    }

    private fun nextId(): Long {
        nextTaskId += 1
        return nextTaskId
    }

    fun quickAdd(title: String) {
        if (title.isBlank()) return
        val task = Task(id = nextId(), title = title)
        // Native: persisted by libfocuscore via generated bindings.
        FocusCoreClient.quickAdd(title)
        _tasks.value = _tasks.value + listOf(task)
    }

    fun toggleDone(task: Task) {
        _tasks.value = _tasks.value.map { if (it.id == task.id) it.copy(done = !it.done) else it }
    }

    fun updateNotes(taskId: Long, notes: String) {
        _tasks.value = _tasks.value.map { if (it.id == taskId) it.copy(notes = notes) else it }
    }

    /** Schedules an exact-alarm reminder for the timebox block and tags the task. */
    fun schedule(taskId: Long, title: String, startAtMillis: Long, minutes: Int) {
        TimeboxReminderReceiver.scheduleTimeboxReminder(
            getApplication(), taskId, title, startAtMillis
        )
        _tasks.value = _tasks.value.map { task ->
            if (task.id == taskId) task.copy(timeboxAt = startAtMillis, timeboxMinutes = minutes) else task
        }
    }
}
