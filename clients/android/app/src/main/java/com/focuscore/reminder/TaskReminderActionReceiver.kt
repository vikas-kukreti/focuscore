package com.focuscore.reminder

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.focuscore.data.TaskStore
import com.focuscore.widget.WidgetUpdater

class TaskReminderActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val pending = goAsync()
        val appContext = context.applicationContext
        Thread {
            try {
                handleAction(appContext, intent)
            } finally {
                pending?.finish()
            }
        }.start()
    }

    companion object {
        const val ACTION_SNOOZE_10M = "com.focuscore.action.REMINDER_SNOOZE_10M"
        const val ACTION_SNOOZE_1H = "com.focuscore.action.REMINDER_SNOOZE_1H"
        const val ACTION_COMPLETE = "com.focuscore.action.REMINDER_COMPLETE"

        internal fun handleAction(
            context: Context,
            intent: Intent?,
            nowMs: Long = System.currentTimeMillis(),
        ) {
            val action = intent?.action ?: return
            val taskId = intent.getLongExtra(ReminderScheduler.EXTRA_TASK_ID, -1L)
            if (taskId <= 0L) return

            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            nm?.cancel(ReminderScheduler.notificationIdForTask(taskId))

            when (action) {
                ACTION_SNOOZE_10M -> {
                    TaskStore.snooze(context, taskId, nowMs + 10L * 60_000L)
                    ReminderScheduler.rescheduleAll(context, nowMs)
                }
                ACTION_SNOOZE_1H -> {
                    TaskStore.snooze(context, taskId, nowMs + 60L * 60_000L)
                    ReminderScheduler.rescheduleAll(context, nowMs)
                }
                ACTION_COMPLETE -> {
                    TaskStore.complete(context, taskId)
                    ReminderScheduler.cancel(context, taskId)
                    ReminderScheduler.rescheduleAll(context, nowMs)
                    WidgetUpdater.refresh(context)
                }
            }
        }
    }
}
