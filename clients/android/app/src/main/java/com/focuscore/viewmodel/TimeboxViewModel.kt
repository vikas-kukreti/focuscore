package com.focuscore.viewmodel

import android.app.Application
import android.content.SharedPreferences
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import com.focuscore.TimeboxReminderReceiver
import com.focuscore.data.TaskStore
import com.focuscore.model.TimeboxSlot
import java.util.Calendar

class TimeboxViewModel(application: Application) : AndroidViewModel(application) {

    private val prefs: SharedPreferences =
        getApplication<Application>().getSharedPreferences("focuscore", android.content.Context.MODE_PRIVATE)

    private val _slots = mutableStateOf(buildSlots())
    val slots: State<List<TimeboxSlot>>
        get() = _slots

    /** Half-hour slots from 06:00 to 23:00 today, unified with Task.timeboxAt. */
    private fun buildSlots(): List<TimeboxSlot> {
        val tasks = TaskStore.load(getApplication()).filter { it.parentId == null && it.timeboxAt != null }
        val slots = mutableListOf<TimeboxSlot>()
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 6)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val end = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 23)
            set(Calendar.MINUTE, 0)
        }
        while (cal.timeInMillis <= end.timeInMillis) {
            val start = cal.timeInMillis
            val taskMatch = tasks.firstOrNull { it.timeboxAt == start }
            val legacyId = prefs.getLong("timebox_id_$start", 0L)
            val legacyTitle = prefs.getString("timebox_title_$start", "") ?: ""
            slots.add(
                TimeboxSlot(
                    startMillis = start,
                    taskId = taskMatch?.id ?: legacyId,
                    taskTitle = taskMatch?.title ?: legacyTitle,
                )
            )
            cal.add(Calendar.MINUTE, 30)
        }
        return slots
    }

    fun refresh() {
        _slots.value = buildSlots()
    }

    /** Assigns a custom/legacy title slot (or clears legacy key when task-based). */
    fun assign(title: String, slot: TimeboxSlot) {
        prefs.edit {
            putLong("timebox_id_${slot.startMillis}", slot.startMillis)
            putString("timebox_title_${slot.startMillis}", title)
        }
        TimeboxReminderReceiver.scheduleTimeboxReminder(
            getApplication(), slot.startMillis, title, slot.startMillis
        )
        refresh()
    }

    fun unassign(slot: TimeboxSlot) {
        TimeboxReminderReceiver.cancelTimeboxReminder(getApplication(), slot.startMillis)
        prefs.edit {
            remove("timebox_id_${slot.startMillis}")
            remove("timebox_title_${slot.startMillis}")
        }
        refresh()
    }
}
