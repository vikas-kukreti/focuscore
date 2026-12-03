package com.focuscore

import android.content.Context
import androidx.core.content.edit
import androidx.test.core.app.ApplicationProvider
import com.focuscore.data.TaskStore
import com.focuscore.data.TimerStore
import com.focuscore.model.Task
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Covers the shared storage the app, notification service and widget all read:
 * a task added once must be visible everywhere, and pausing must freeze the
 * elapsed time instead of resetting it.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class StoreTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun taskStoreRoundTripsAndMarksDone() {
        val tasks = listOf(
            Task(id = 10L, title = "Write the deck", notes = "Q4 numbers", done = false),
            Task(id = 11L, title = "Team sync", done = true),
        )
        TaskStore.save(context, tasks)

        val loaded = TaskStore.load(context)
        assertEquals(2, loaded.size)
        assertEquals("Write the deck", loaded[0].title)
        assertEquals("Q4 numbers", loaded[0].notes)
        assertTrue(loaded[1].done)

        TaskStore.markDone(context, 10L)
        val updated = TaskStore.find(context, 10L)
        assertEquals(true, updated?.done)
        assertEquals("Write the deck", updated?.title)
    }

    @Test
    fun pauseFreezesElapsedTimeAndResumeKeepsIt() {
        val prefs = TaskStore.prefs(context)
        val startedAt = System.currentTimeMillis() - 90_000L
        prefs.edit {
            putBoolean("timer_running", true)
            putLong("current_task_id", 7L)
            putString("current_task_title", "Deep work")
            putLong("timer_started_at", startedAt)
            putInt("timer_total_seconds", 1500)
            putInt("timer_elapsed_seconds", 0)
        }

        TimerStore.pause(context, notifyService = false)
        val paused = TimerStore.current(context)
        assertFalse(paused.isRunning)
        assertTrue("expected ~90s elapsed, got ${paused.elapsedSeconds}",
            paused.elapsedSeconds in 88L..92L)
        val frozen = paused.elapsedSeconds

        TimerStore.resume(context, notifyService = false)
        val resumed = TimerStore.current(context)
        assertTrue(resumed.isRunning)
        assertTrue(resumed.elapsedSeconds >= frozen)
        assertEquals(1500L - frozen, resumed.remainingSeconds + (resumed.elapsedSeconds - frozen))
    }

    @Test
    fun stopClearsTheActiveTask() {
        TaskStore.prefs(context).edit {
            putBoolean("timer_running", true)
            putLong("current_task_id", 3L)
            putString("current_task_title", "Old task")
            putLong("timer_started_at", System.currentTimeMillis())
            putInt("timer_total_seconds", 1500)
        }

        TimerStore.stop(context, notifyService = false)
        val state = TimerStore.current(context)
        assertFalse(state.isRunning)
        assertEquals(0L, state.taskId)
        assertEquals("", state.taskTitle)
    }
}
