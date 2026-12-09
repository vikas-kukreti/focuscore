package com.focuscore.reminder

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.focuscore.NotificationChannels

class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action in SUPPORTED_ACTIONS) {
            val pending = goAsync()
            val appContext = context.applicationContext
            Thread {
                try {
                    NotificationChannels.ensureCreated(appContext)
                    ReminderScheduler.rescheduleAll(appContext)
                } finally {
                    pending?.finish()
                }
            }.start()
        }
    }

    companion object {
        private val SUPPORTED_ACTIONS = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED,
        )
    }
}
