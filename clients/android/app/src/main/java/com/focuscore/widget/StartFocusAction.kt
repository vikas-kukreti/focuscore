package com.focuscore.widget

import android.content.Context
import androidx.glance.GlanceId
import androidx.glance.action.ActionParameters
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.updateAll
import com.focuscore.data.TaskStore
import com.focuscore.data.TimerStore

/** Action parameter keys used by the widget's play buttons. */
object WidgetKeys {
    val TaskId = ActionParameters.Key<Long>("taskId")
}

/**
 * Starts a focus session for the tapped task straight from the home screen,
 * without opening the app.
 */
class StartFocusAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters,
    ) {
        val taskId = parameters[WidgetKeys.TaskId] ?: return
        val task = TaskStore.find(context, taskId) ?: return
        TimerStore.start(context, task)
        TodayGlance().updateAll(context)
    }
}
