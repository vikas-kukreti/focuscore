package com.focuscore.reminder

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.core.content.edit
import com.focuscore.data.TaskStore
import com.focuscore.model.Task
import java.util.Calendar

/**
 * Schedules and cancels local AlarmManager reminders for tasks.
 * Fire time follows `design/TASK-SCHEDULING.md`:
 *   fire_at = local_datetime(scheduled_date, reminder_time_min) - reminder_offset_min * 60_000
 *   if snoozed_until_ms > now: fire_at = snoozed_until_ms
 */
object ReminderScheduler {
    const val ACTION_FIRE_REMINDER = "com.focuscore.action.FIRE_TASK_REMINDER"
    const val EXTRA_TASK_ID = "com.focuscore.extra.REMINDER_TASK_ID"
    private const val KEY_SCHEDULED_IDS = "scheduled_reminder_task_ids"

    /** Pure calculation of the next fire timestamp (epoch ms), or null if not schedulable. */
    fun computeFireAt(
        task: Task,
        nowMs: Long = System.currentTimeMillis(),
        calendar: Calendar = Calendar.getInstance(),
    ): Long? {
        if (task.done || task.deletedAt != null) return null
        val scheduledDate = task.scheduledDate ?: return null
        if (!task.reminderEnabled) return null
        val reminderMin = task.reminderTimeMin ?: return null
        val clampedMin = reminderMin.coerceIn(0, 1439)

        val cal = (calendar.clone() as Calendar).apply {
            time = scheduledDate
            set(Calendar.HOUR_OF_DAY, clampedMin / 60)
            set(Calendar.MINUTE, clampedMin % 60)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val offsetMs = task.reminderOffsetMin.coerceAtLeast(0).toLong() * 60_000L
        val baseFireAt = cal.timeInMillis - offsetMs

        val snoozed = task.snoozedUntilMs
        val fireAt = if (snoozed != null && snoozed > nowMs) snoozed else baseFireAt
        return if (fireAt > nowMs) fireAt else null
    }

    fun requestCodeForTask(taskId: Long): Int =
        100_000 + ((taskId xor (taskId ushr 32)).toInt() and 0x0FFF_FFFF)

    fun notificationIdForTask(taskId: Long): Int =
        10_000 + ((taskId xor (taskId ushr 32)).toInt() and 0x0FFF_FFFF)

    internal fun alarmIntent(context: Context, taskId: Long): Intent =
        Intent(context.applicationContext, TaskReminderReceiver::class.java).apply {
            action = ACTION_FIRE_REMINDER
            data = Uri.parse("focuscore://reminder/$taskId")
            putExtra(EXTRA_TASK_ID, taskId)
        }

    private fun pendingAlarmIntent(context: Context, taskId: Long, flags: Int): PendingIntent? =
        PendingIntent.getBroadcast(
            context.applicationContext,
            requestCodeForTask(taskId),
            alarmIntent(context, taskId),
            flags or PendingIntent.FLAG_IMMUTABLE,
        )

    fun canScheduleExact(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        val am = context.applicationContext.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return false
        return runCatching { am.canScheduleExactAlarms() }.getOrDefault(false)
    }

    fun cancel(context: Context, taskId: Long) {
        val appContext = context.applicationContext
        val am = appContext.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        cancelAlarm(appContext, am, taskId)
    }

    private fun cancelAlarm(appContext: Context, am: AlarmManager, taskId: Long) {
        runCatching {
            val pi = pendingAlarmIntent(appContext, taskId, PendingIntent.FLAG_NO_CREATE)
            if (pi != null) {
                am.cancel(pi)
                pi.cancel()
            }
        }
    }

    private fun scheduleAlarm(appContext: Context, am: AlarmManager, taskId: Long, fireAtMs: Long) {
        val pi = pendingAlarmIntent(appContext, taskId, PendingIntent.FLAG_UPDATE_CURRENT) ?: return
        val canExact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            runCatching { am.canScheduleExactAlarms() }.getOrDefault(false)
        if (canExact) {
            try {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, fireAtMs, pi)
                return
            } catch (_: SecurityException) {
                // Fall back to inexact alarm if exact alarm privilege was revoked.
            }
        }
        runCatching {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, fireAtMs, pi)
        }
    }

    fun rescheduleAll(context: Context, nowMs: Long = System.currentTimeMillis()) {
        val appContext = context.applicationContext
        val am = appContext.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val prefs = TaskStore.prefs(appContext)
        val prevIds = prefs.getStringSet(KEY_SCHEDULED_IDS, emptySet())
            ?.mapNotNull { it.toLongOrNull() }
            .orEmpty()

        val allTasks = TaskStore.loadAllIncludingDeleted(appContext)
        val toSchedule = LinkedHashMap<Long, Long>()
        val toCancel = LinkedHashSet<Long>(prevIds)

        for (task in allTasks) {
            val fireAt = computeFireAt(task, nowMs)
            if (fireAt != null) {
                toSchedule[task.id] = fireAt
                toCancel.remove(task.id)
            } else {
                toCancel.add(task.id)
            }
        }

        for (taskId in toCancel) {
            cancelAlarm(appContext, am, taskId)
        }
        for ((taskId, fireAt) in toSchedule) {
            scheduleAlarm(appContext, am, taskId, fireAt)
        }

        prefs.edit {
            putStringSet(KEY_SCHEDULED_IDS, toSchedule.keys.map { it.toString() }.toSet())
        }
    }
}
