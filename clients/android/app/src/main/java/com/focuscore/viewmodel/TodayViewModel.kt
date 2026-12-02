package com.focuscore.viewmodel

import android.app.Application
import android.content.Context
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import com.focuscore.TimeboxReminderReceiver
import com.focuscore.core.FocusCoreClient
import com.focuscore.model.Task
import org.json.JSONArray
import org.json.JSONObject

class TodayViewModel(application: Application) : AndroidViewModel(application) {

    private val prefs =
        application.getSharedPreferences("focuscore", Context.MODE_PRIVATE)

    private var nextTaskId = System.currentTimeMillis()

    private val _tasks = mutableStateOf(listOf<Task>())
    val tasks: State<List<Task>>
        get() = _tasks

    init {
        loadTasks()
    }

    private fun loadTasks() {
        val stored = prefs.getString(KEY_TASKS, null)
        val loaded = if (stored.isNullOrBlank()) {
            emptyList()
        } else {
            runCatching { parseTasks(stored) }.getOrDefault(emptyList())
        }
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

    fun quickAdd(title: String) {
        if (title.isBlank()) return
        val task = Task(id = nextId(), title = title.trim())
        FocusCoreClient.quickAdd(title)
        _tasks.value = _tasks.value + listOf(task)
        save()
    }

    fun toggleDone(task: Task) {
        _tasks.value = _tasks.value.map { if (it.id == task.id) it.copy(done = !it.done) else it }
        save()
    }

    fun updateNotes(taskId: Long, notes: String) {
        _tasks.value = _tasks.value.map { if (it.id == taskId) it.copy(notes = notes) else it }
        save()
    }

    fun updateTask(taskId: Long, title: String, notes: String) {
        _tasks.value = _tasks.value.map {
            if (it.id == taskId) it.copy(title = title.ifBlank { it.title }, notes = notes) else it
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
        val array = JSONArray()
        _tasks.value.forEach { task ->
            array.put(JSONObject().apply {
                put("id", task.id)
                put("title", task.title)
                put("notes", task.notes)
                put("done", task.done)
                put("createdAt", task.createdAt)
                if (task.timeboxAt == null) {
                    put("timeboxAt", JSONObject.NULL)
                } else {
                    put("timeboxAt", task.timeboxAt)
                }
                put("timeboxMinutes", task.timeboxMinutes)
                put("pomodoroTotalSeconds", task.pomodoroTotalSeconds)
            })
        }
        prefs.edit { putString(KEY_TASKS, array.toString()) }
    }

    private fun parseTasks(json: String): List<Task> {
        val array = JSONArray(json)
        val result = ArrayList<Task>(array.length())
        for (index in 0 until array.length()) {
            val obj = array.getJSONObject(index)
            result.add(
                Task(
                    id = obj.optLong("id"),
                    title = obj.optString("title"),
                    notes = obj.optString("notes"),
                    done = obj.optBoolean("done"),
                    createdAt = obj.optLong("createdAt", System.currentTimeMillis()),
                    timeboxAt = if (obj.isNull("timeboxAt")) null else obj.optLong("timeboxAt"),
                    timeboxMinutes = obj.optInt("timeboxMinutes"),
                    pomodoroTotalSeconds = obj.optInt("pomodoroTotalSeconds", 25 * 60),
                )
            )
        }
        return result
    }

    private companion object {
        const val KEY_TASKS = "tasks_json"
    }
}
