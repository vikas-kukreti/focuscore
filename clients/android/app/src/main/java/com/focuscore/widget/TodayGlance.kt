package com.focuscore.widget

import android.content.Context
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import android.content.Intent
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.updateAll
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.focuscore.MainActivity
import com.focuscore.R
import com.focuscore.data.TaskStore
import com.focuscore.data.TimerStore
import com.focuscore.model.RepeatRules
import com.focuscore.model.Task
import com.focuscore.model.TimerUiState

/**
 * Home screen widget: today's task list with a play button per row, plus the
 * currently focused task. Tapping the header or a task opens the app; tapping
 * the play button starts a pomodoro without leaving the launcher.
 */
class TodayGlance : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val tasks = TaskStore.load(context)
            .filter { it.parentId == null }
            .sortedWith(compareBy<Task> { it.done }.thenBy { it.sortOrder }.thenBy { it.createdAt })
            .take(MAX_TASKS)
        val timer = TimerStore.current(context)

        provideContent {
            WidgetContent(context, tasks, timer)
        }
    }

    private companion object {
        const val MAX_TASKS = 5
    }
}

@androidx.compose.runtime.Composable
private fun WidgetContent(context: Context, tasks: List<Task>, timer: TimerUiState) {
    val background = ColorProvider(R.color.focuscore_background)
    val onBackground = ColorProvider(R.color.focuscore_on_background)
    val secondary = ColorProvider(R.color.focuscore_on_surface_variant)
    val accent = ColorProvider(R.color.focuscore_primary)

    val titleStyle = TextStyle(
        color = onBackground,
        fontSize = 15.sp,
        fontWeight = FontWeight.Bold,
    )
    val bodyStyle = TextStyle(color = onBackground, fontSize = 13.sp)
    val metaStyle = TextStyle(color = secondary, fontSize = 11.sp)
    val accentStyle = TextStyle(
        color = accent,
        fontSize = 12.sp,
        fontWeight = FontWeight.Medium,
    )

    val openCount = tasks.count { !it.done }
    val active = when {
        timer.taskTitle.isNotEmpty() -> timer.taskTitle
        else -> null
    }

    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .cornerRadius(18.dp)
            .background(background)
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Row(
            modifier = GlanceModifier
                .fillMaxWidth()
                .clickable(actionStartActivity(Intent(context, MainActivity::class.java))),
            verticalAlignment = Alignment.Vertical.CenterVertically,
        ) {
            Text("Today", style = titleStyle)
            Spacer(GlanceModifier.defaultWeight())
            Text(
                context.resources.getQuantityString(
                    R.plurals.widget_open_tasks, openCount, openCount
                ),
                style = metaStyle,
            )
        }

        if (active != null) {
            Spacer(GlanceModifier.height(4.dp))
            val isStopwatch = timer.mode == "stopwatch"
            val minutes = if (isStopwatch) {
                (timer.elapsedSeconds / 60).toInt()
            } else {
                ((timer.remainingSeconds + 59) / 60).toInt()
            }
            val prefix = if (timer.isRunning) {
                context.getString(R.string.widget_focusing)
            } else {
                context.getString(R.string.widget_paused)
            }
            Row(
                modifier = GlanceModifier
                    .fillMaxWidth()
                    .clickable(actionStartActivity(Intent(context, MainActivity::class.java))),
                verticalAlignment = Alignment.Vertical.CenterVertically,
            ) {
                Text("$prefix · $active", style = accentStyle, maxLines = 1)
                Spacer(GlanceModifier.defaultWeight())
                Text(
                    if (isStopwatch) "${minutes}m"
                    else context.resources.getQuantityString(
                        R.plurals.widget_minutes_left, minutes, minutes
                    ),
                    style = metaStyle,
                )
            }
        }

        Spacer(GlanceModifier.height(6.dp))

        if (tasks.isEmpty()) {
            Text(
                context.getString(R.string.widget_empty),
                style = bodyStyle,
                maxLines = 2,
            )
        } else {
            tasks.forEach { task ->
                TaskRow(context, task, bodyStyle, metaStyle, accent)
            }
        }
    }
}

@androidx.compose.runtime.Composable
private fun TaskRow(
    context: Context,
    task: Task,
    bodyStyle: TextStyle,
    metaStyle: TextStyle,
    accent: ColorProvider,
) {
    val label = if (task.done) "✓  ${task.title}" else "○  ${task.title}"
    Row(
        modifier = GlanceModifier
            .fillMaxWidth()
            .padding(vertical = 3.dp)
            .clickable(actionStartActivity(Intent(context, MainActivity::class.java))),
        verticalAlignment = Alignment.Vertical.CenterVertically,
    ) {
        Column(modifier = GlanceModifier.defaultWeight()) {
            Text(
                label,
                style = if (task.done) metaStyle else bodyStyle,
                maxLines = 1,
            )
            val repeat = RepeatRules.badge(task)
            val timeStr = task.scheduledTimeMin?.let {
                String.format(java.util.Locale.getDefault(), "%02d:%02d", it / 60, it % 60)
            }
            val durStr = task.durationMin?.let { "${it}m" }
            val schedMeta = listOfNotNull(timeStr, durStr).joinToString(" · ")
            val subMeta = listOfNotNull(
                schedMeta.takeIf { it.isNotEmpty() },
                repeat.takeIf { it.isNotEmpty() },
            ).joinToString(" · ")
            if (subMeta.isNotEmpty() && !task.done) {
                Text(subMeta, style = metaStyle, maxLines = 1)
            }
            if (task.notes.isNotBlank() && !task.done) {
                Text(task.notes, style = metaStyle, maxLines = 1)
            }
        }
        Image(
            provider = ImageProvider(R.drawable.ic_play),
            contentDescription = context.getString(R.string.widget_start_focus),
            modifier = GlanceModifier
                .size(24.dp)
                .padding(2.dp)
                .clickable(
                    actionRunCallback<StartFocusAction>(
                        actionParametersOf(WidgetKeys.TaskId to task.id)
                    )
                ),
            colorFilter = ColorFilter.tint(accent),
        )
    }
}
