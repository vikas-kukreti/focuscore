package com.focuscore

import android.app.AlarmManager
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.focuscore.data.TaskStore
import com.focuscore.model.Task
import com.focuscore.reminder.ReminderScheduler
import com.focuscore.reminder.TaskReminderActionReceiver
import com.focuscore.reminder.TaskReminderReceiver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.Calendar
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ReminderSchedulerTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        TaskStore.saveRawTasks(context, emptyList())
    }

    private fun cal(year: Int, month: Int, day: Int, hour: Int = 0, min: Int = 0): Calendar =
        Calendar.getInstance(Locale.US).apply {
            clear()
            set(year, month, day, hour, min, 0)
            set(Calendar.MILLISECOND, 0)
        }

    @Test
    fun computeFireAtSkipsInvalidOrUnschedulableTasks() {
        val scheduled = cal(2026, Calendar.DECEMBER, 15).time
        val now = cal(2026, Calendar.DECEMBER, 15, 8, 0).timeInMillis

        // No date
        assertNull(
            ReminderScheduler.computeFireAt(
                Task(id = 1L, title = "No date", scheduledDate = null, reminderTimeMin = 540),
                nowMs = now,
            )
        )
        // No reminder time
        assertNull(
            ReminderScheduler.computeFireAt(
                Task(id = 2L, title = "No time", scheduledDate = scheduled, reminderTimeMin = null),
                nowMs = now,
            )
        )
        // Disabled
        assertNull(
            ReminderScheduler.computeFireAt(
                Task(id = 3L, title = "Disabled", scheduledDate = scheduled, reminderEnabled = false, reminderTimeMin = 540),
                nowMs = now,
            )
        )
        // Done
        assertNull(
            ReminderScheduler.computeFireAt(
                Task(id = 4L, title = "Done", done = true, scheduledDate = scheduled, reminderTimeMin = 540),
                nowMs = now,
            )
        )
        // Deleted
        assertNull(
            ReminderScheduler.computeFireAt(
                Task(id = 5L, title = "Deleted", deletedAt = now, scheduledDate = scheduled, reminderTimeMin = 540),
                nowMs = now,
            )
        )
    }

    @Test
    fun computeFireAtCalculatesOffsetsAndSnoozeAndPastDue() {
        val scheduled = cal(2026, Calendar.DECEMBER, 15).time
        val dec8At0800 = cal(2026, Calendar.DECEMBER, 8, 8, 0).timeInMillis

        // On the day at 09:00
        val onDay = Task(id = 10L, title = "On day", scheduledDate = scheduled, reminderTimeMin = 9 * 60, reminderOffsetMin = 0)
        assertEquals(
            cal(2026, Calendar.DECEMBER, 15, 9, 0).timeInMillis,
            ReminderScheduler.computeFireAt(onDay, nowMs = dec8At0800),
        )

        // 1, 2, 3, 7 days early
        val oneDayEarly = onDay.copy(reminderOffsetMin = 1440)
        assertEquals(
            cal(2026, Calendar.DECEMBER, 14, 9, 0).timeInMillis,
            ReminderScheduler.computeFireAt(oneDayEarly, nowMs = dec8At0800),
        )
        val twoDaysEarly = onDay.copy(reminderOffsetMin = 2880)
        assertEquals(
            cal(2026, Calendar.DECEMBER, 13, 9, 0).timeInMillis,
            ReminderScheduler.computeFireAt(twoDaysEarly, nowMs = dec8At0800),
        )
        val threeDaysEarly = onDay.copy(reminderOffsetMin = 4320)
        assertEquals(
            cal(2026, Calendar.DECEMBER, 12, 9, 0).timeInMillis,
            ReminderScheduler.computeFireAt(threeDaysEarly, nowMs = dec8At0800),
        )
        val sevenDaysEarly = onDay.copy(reminderOffsetMin = 10080)
        assertEquals(
            cal(2026, Calendar.DECEMBER, 8, 9, 0).timeInMillis,
            ReminderScheduler.computeFireAt(sevenDaysEarly, nowMs = dec8At0800),
        )

        // Past due returns null
        val dec15At1000 = cal(2026, Calendar.DECEMBER, 15, 10, 0).timeInMillis
        assertNull(ReminderScheduler.computeFireAt(onDay, nowMs = dec15At1000))

        // Snoozed into the future overrides even a past-due base time
        val snoozedFuture = dec15At1000 + 600_000L
        assertEquals(
            snoozedFuture,
            ReminderScheduler.computeFireAt(onDay.copy(snoozedUntilMs = snoozedFuture), nowMs = dec15At1000),
        )
    }

    @Test
    fun rescheduleAllSchedulesAndCancelsAlarmOnCompletion() {
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val shadowAm = shadowOf(am)
        val futureDay = Calendar.getInstance().apply {
            add(Calendar.DAY_OF_YEAR, 3)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.time

        val task = Task(
            id = 501L,
            title = "Pay rent",
            scheduledDate = futureDay,
            scheduledTimeMin = 9 * 60 + 30,
            durationMin = 15,
            reminderEnabled = true,
            reminderTimeMin = 9 * 60,
            reminderOffsetMin = 0,
        )
        TaskStore.saveRawTasks(context, listOf(task))

        assertEquals(1, shadowAm.scheduledAlarms.size)

        // Completing the task cancels the alarm and prevents duplicate scheduling.
        TaskStore.complete(context, 501L)
        assertEquals(0, shadowAm.scheduledAlarms.size)
    }

    @Test
    fun reminderReceiverAndActionReceiverHandleSnoozeAndComplete() {
        val futureDay = Calendar.getInstance().apply {
            add(Calendar.DAY_OF_YEAR, 2)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.time
        val task = Task(
            id = 602L,
            title = "Standup prep",
            scheduledDate = futureDay,
            scheduledTimeMin = 10 * 60,
            durationMin = 25,
            reminderEnabled = true,
            reminderTimeMin = 9 * 60,
            repeatRule = "daily",
            syncId = "sync-602",
        )
        TaskStore.saveRawTasks(context, listOf(task))

        // Firing alarm posts notification on task_reminders channel.
        TaskReminderReceiver.handleAlarm(
            context,
            Intent().putExtra(ReminderScheduler.EXTRA_TASK_ID, 602L),
            nowMs = System.currentTimeMillis(),
        )
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val shadowNm = shadowOf(nm)
        val posted = shadowNm.getNotification(ReminderScheduler.notificationIdForTask(602L))
        assertNotNull(posted)
        assertEquals("task_reminders", posted.channelId)
        assertEquals(3, posted.actions.size)

        // Snooze 10m sets snoozedUntilMs, marks dirty, and cancels notification.
        val snoozeNow = 1_700_000_000_000L
        TaskReminderActionReceiver.handleAction(
            context,
            Intent(TaskReminderActionReceiver.ACTION_SNOOZE_10M)
                .putExtra(ReminderScheduler.EXTRA_TASK_ID, 602L),
            nowMs = snoozeNow,
        )
        val snoozed = TaskStore.find(context, 602L)!!
        assertEquals(snoozeNow + 10L * 60_000L, snoozed.snoozedUntilMs)
        assertTrue(snoozed.isDirty)
        assertNull(shadowNm.getNotification(ReminderScheduler.notificationIdForTask(602L)))

        // Complete action advances repeating task and clears snooze.
        TaskReminderActionReceiver.handleAction(
            context,
            Intent(TaskReminderActionReceiver.ACTION_COMPLETE)
                .putExtra(ReminderScheduler.EXTRA_TASK_ID, 602L),
            nowMs = snoozeNow + 5000L,
        )
        val completed = TaskStore.find(context, 602L)!!
        assertFalse(completed.done)
        assertNull(completed.snoozedUntilMs)
        assertTrue(completed.scheduledDate!!.after(futureDay))
    }
}
