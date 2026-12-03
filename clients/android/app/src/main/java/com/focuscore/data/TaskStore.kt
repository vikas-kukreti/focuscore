package com.focuscore.data

import android.content.Context
import androidx.core.content.edit
import com.focuscore.model.Task
import org.json.JSONArray
import org.json.JSONObject

/**
 * Single source of truth for the task list. The Compose UI and the home screen
 * widget both read the same JSON blob from SharedPreferences, so a task added in
 * either place shows up in the other.
 */
object TaskStore {
    const val PREFS = "focuscore"
    private const val KEY_TASKS = "tasks_json"

    fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun load(context: Context): List<Task> {
        val stored = prefs(context).getString(KEY_TASKS, null)
        if (stored.isNullOrBlank()) return emptyList()
        return runCatching { parse(stored) }.getOrDefault(emptyList())
    }

    fun save(context: Context, tasks: List<Task>) {
        val array = JSONArray()
        tasks.forEach { task ->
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
        prefs(context).edit { putString(KEY_TASKS, array.toString()) }
    }

    fun find(context: Context, taskId: Long): Task? =
        load(context).firstOrNull { it.id == taskId }

    fun markDone(context: Context, taskId: Long) {
        save(context, load(context).map { if (it.id == taskId) it.copy(done = true) else it })
    }

    private fun parse(json: String): List<Task> {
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
}
