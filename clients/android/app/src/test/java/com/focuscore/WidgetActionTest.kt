package com.focuscore

import android.content.Context
import androidx.glance.action.actionParametersOf
import androidx.glance.appwidget.AppWidgetId
import androidx.test.core.app.ApplicationProvider
import com.focuscore.data.TaskStore
import com.focuscore.data.TimerStore
import com.focuscore.model.Task
import com.focuscore.widget.StartFocusAction
import com.focuscore.widget.WidgetKeys
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The widget's play button must start the same persisted session as the app. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class WidgetActionTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun playActionStartsTimerForTheTappedTask() {
        TaskStore.save(
            context,
            listOf(
                Task(id = 21L, title = "Widget task"),
                Task(id = 22L, title = "Other task"),
            )
        )

        runBlocking {
            StartFocusAction().onAction(
                context,
                AppWidgetId(1),
                actionParametersOf(WidgetKeys.TaskId to 21L),
            )
        }

        val state = TimerStore.current(context)
        assertTrue(state.isRunning)
        assertEquals(21L, state.taskId)
        assertEquals("Widget task", state.taskTitle)
        assertEquals(25 * 60, state.remainingSeconds)
    }

    @Test
    fun playActionUsesDurationMinWhenSet() {
        TaskStore.save(
            context,
            listOf(
                Task(id = 23L, title = "Long deep work", durationMin = 45),
            )
        )

        runBlocking {
            StartFocusAction().onAction(
                context,
                AppWidgetId(1),
                actionParametersOf(WidgetKeys.TaskId to 23L),
            )
        }

        val state = TimerStore.current(context)
        assertTrue(state.isRunning)
        assertEquals(23L, state.taskId)
        assertEquals(45 * 60L, state.totalSeconds)
    }
}
