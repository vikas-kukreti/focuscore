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
                if (task.scheduledDate == null) {
                    put("scheduled_date", JSONObject.NULL)
                } else {
                    put("scheduled_date", task.scheduledDate.time)
                }
                if (task.timeboxAt == null) {
                    put("timeboxAt", JSONObject.NULL)
                } else {
                    put("timeboxAt", task.timeboxAt)
                }
                put("timeboxMinutes", task.timeboxMinutes)
                put("pomodoroTotalSeconds", task.pomodoroTotalSeconds)
                put("repeat_rule", task.repeatRule)
            })
        }
        prefs(context).edit { putString(KEY_TASKS, array.toString()) }
    }

    fun find(context: Context, taskId: Long): Task? =
        load(context).firstOrNull { it.id == taskId }

    fun markDone(context: Context, taskId: Long) {
        save(context, load(context).map { if (it.id == taskId) it.copy(done = true) else it })
    }

    /**
     * Completes a task. Repeating tasks advance to their next occurrence and
     * stay open; one-off tasks are marked done. `today` is the local
     * YYYY-MM-DD so the rollover matches the rest of the app.
     */
    fun complete(context: Context, taskId: Long, today: String = todayString()) {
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
                    task.copy(done = true)
                } else {
                    task.copy(
                        done = false,
                        scheduledDate = parseDay(next),
                    )
                }
            } else {
                task.copy(done = true)
            }
        })
    }

    fun todayString(): String = dayString(java.util.Date())

    /** Test/preview helpers. */
    fun parseDayPublic(day: String): java.util.Date? = parseDay(day)
    fun dayStringPublic(date: java.util.Date): String = dayString(date)

    private fun dayString(date: java.util.Date): String =
        java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(date)

    private fun parseDay(day: String): java.util.Date? =
        runCatching {
            java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
                .apply { isLenient = false }
                .parse(day)
        }.getOrNull()

    /** Mirrors `core/src/recurrence.rs`; Calendar.add clamps short months. */
    fun nextRepeatDate(rule: String, fromDay: String): String? {
        val cal = java.util.Calendar.getInstance()
        cal.time = parseDay(fromDay) ?: return null
        when (rule) {
            "daily" -> cal.add(java.util.Calendar.DAY_OF_YEAR, 1)
            "weekdays" -> {
                do {
                    cal.add(java.util.Calendar.DAY_OF_YEAR, 1)
                } while (cal.get(java.util.Calendar.DAY_OF_WEEK) == java.util.Calendar.SATURDAY ||
                    cal.get(java.util.Calendar.DAY_OF_WEEK) == java.util.Calendar.SUNDAY
                )
            }
            "weekly" -> cal.add(java.util.Calendar.DAY_OF_YEAR, 7)
            "monthly" -> cal.add(java.util.Calendar.MONTH, 1)
            else -> return null
        }
        return dayString(cal.time)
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
                    scheduledDate = if (obj.isNull("scheduled_date")) null
                        else java.util.Date(obj.optLong("scheduled_date")),
                    timeboxAt = if (obj.isNull("timeboxAt")) null else obj.optLong("timeboxAt"),
                    timeboxMinutes = obj.optInt("timeboxMinutes"),
                    pomodoroTotalSeconds = obj.optInt("pomodoroTotalSeconds", 25 * 60),
                    repeatRule = obj.optString("repeat_rule", "none"),
                )
            )
        }
        return result
    }
}
