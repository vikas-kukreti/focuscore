package com.focuscore.reminder

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.app.NotificationCompat
import com.focuscore.FocusService
import com.focuscore.MainActivity
import com.focuscore.NotificationChannels
import com.focuscore.R
import com.focuscore.data.TaskStore
import com.focuscore.model.Task
import java.util.Locale

class TaskReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val pending = goAsync()
        val appContext = context.applicationContext
        Thread {
            try {
                handleAlarm(appContext, intent)
            } finally {
                pending?.finish()
            }
        }.start()
    }

    companion object {
        const val EXTRA_OPEN_TASK_ID = "com.focuscore.extra.OPEN_TASK_ID"

        internal fun handleAlarm(
            context: Context,
            intent: Intent?,
            nowMs: Long = System.currentTimeMillis(),
        ) {
            if (intent == null) return
            val taskId = intent.getLongExtra(ReminderScheduler.EXTRA_TASK_ID, -1L)
            if (taskId <= 0L) return

            val task = TaskStore.find(context, taskId) ?: return
            if (task.done || task.deletedAt != null || task.scheduledDate == null) return
            if (!task.reminderEnabled || task.reminderTimeMin == null) return

            val snoozedUntil = task.snoozedUntilMs
            if (snoozedUntil != null && snoozedUntil > nowMs + 1_000L) {
                ReminderScheduler.rescheduleAll(context, nowMs)
                return
            }

            postNotification(context, task)
        }

        internal fun buildContentText(task: Task): String {
            val timePart = task.scheduledTimeMin?.let { formatMinutes(it) }
            val durationPart = task.durationMin?.let { "${it}m" }
            val scheduleSummary = listOfNotNull(timePart, durationPart).joinToString(" · ")
            if (scheduleSummary.isNotEmpty()) return scheduleSummary
            val remTime = task.reminderTimeMin?.let { formatMinutes(it) }
            if (remTime != null && task.notes.isNotBlank()) {
                return "$remTime · ${task.notes.replace('\n', ' ').trim()}"
            }
            if (task.notes.isNotBlank()) {
                return task.notes.replace('\n', ' ').trim()
            }
            return remTime?.let { "Reminder · $it" } ?: "Task reminder"
        }

        private fun formatMinutes(minutes: Int): String {
            val clamped = minutes.coerceIn(0, 1439)
            return String.format(Locale.getDefault(), "%02d:%02d", clamped / 60, clamped % 60)
        }

        private fun postNotification(context: Context, task: Task) {
            NotificationChannels.ensureCreated(context)
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return

            val openIntent = Intent(context, MainActivity::class.java).apply {
                putExtra(EXTRA_OPEN_TASK_ID, task.id)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val contentIntent = PendingIntent.getActivity(
                context,
                ReminderScheduler.requestCodeForTask(task.id),
                openIntent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )

            val snooze10m = actionIntent(context, task.id, TaskReminderActionReceiver.ACTION_SNOOZE_10M, 1)
            val snooze1h = actionIntent(context, task.id, TaskReminderActionReceiver.ACTION_SNOOZE_1H, 2)
            val complete = actionIntent(context, task.id, TaskReminderActionReceiver.ACTION_COMPLETE, 3)

            val notification = NotificationCompat.Builder(context, FocusService.CHANNEL_TASK_REMINDERS)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(task.title)
                .setContentText(buildContentText(task))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .setAutoCancel(true)
                .setContentIntent(contentIntent)
                .addAction(0, "Snooze 10m", snooze10m)
                .addAction(0, "Snooze 1h", snooze1h)
                .addAction(R.drawable.ic_done, "Complete", complete)
                .build()

            try {
                nm.notify(ReminderScheduler.notificationIdForTask(task.id), notification)
            } catch (_: SecurityException) {
                // POST_NOTIFICATIONS denied on Android 13+; ignore safely.
            }
        }

        private fun actionIntent(
            context: Context,
            taskId: Long,
            action: String,
            slot: Int,
        ): PendingIntent {
            val intent = Intent(context, TaskReminderActionReceiver::class.java).apply {
                this.action = action
                data = Uri.parse("focuscore://reminder-action/$taskId/$slot")
                putExtra(ReminderScheduler.EXTRA_TASK_ID, taskId)
            }
            val code = ReminderScheduler.requestCodeForTask(taskId) + slot * 1_000_000
            return PendingIntent.getBroadcast(
                context,
                code,
                intent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
        }
    }
}
