package com.focuscore.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.focuscore.model.RepeatRules
import com.focuscore.model.Task
import com.focuscore.model.TaskQueries
import com.focuscore.model.TimerUiState
import com.focuscore.viewmodel.PomodoroViewModel
import com.focuscore.viewmodel.TodayViewModel
import java.util.Date

@Composable
fun PomodoroScreen(
    viewModel: TodayViewModel,
    pomodoro: PomodoroViewModel,
    timerState: TimerUiState,
    selectedMode: String,
    selectedDurationSec: Int,
    selectedTaskId: Long?,
    onSelectTask: (Long?) -> Unit,
    onShowToast: (String) -> Unit,
) {
    val focusManager = LocalFocusManager.current
    val tasks by viewModel.tasks
    val todayLoggedSeconds by viewModel.todayLoggedSeconds
    val todaySessionCount by viewModel.todaySessionCount
    val motionEnabled = rememberMotionEnabled()

    var quickAddTitle by remember { mutableStateOf("") }
    var quickAddRepeat by remember { mutableStateOf(RepeatRules.NONE) }

    val openCandidates = remember(tasks) { TaskQueries.pomodoroCandidates(tasks) }
    val active = timerState.taskId != 0L || timerState.taskTitle.isNotBlank()
    val selectedTask = remember(tasks, openCandidates, selectedTaskId, timerState.taskId) {
        if (timerState.taskId > 0L) {
            tasks.firstOrNull { it.id == timerState.taskId }
        } else {
            openCandidates.firstOrNull { it.id == selectedTaskId } ?: openCandidates.firstOrNull()
        }
    }

    val submitQuickAdd = {
        val title = quickAddTitle.trim()
        if (title.isNotEmpty()) {
            val added = viewModel.quickAdd(
                title = title,
                repeatRule = quickAddRepeat,
                scheduledDate = Date(),
            )
            if (added != null) {
                onSelectTask(added.id)
                onShowToast("Added “${title.take(24)}${if (title.length > 24) "…" else ""}” to Today")
            }
            quickAddTitle = ""
            quickAddRepeat = RepeatRules.NONE
            focusManager.clearFocus()
        }
    }

    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 44.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                FocusCard(
                    state = timerState,
                    selectedTask = selectedTask,
                    selectedMode = selectedMode,
                    selectedDurationSec = selectedDurationSec,
                    motionEnabled = motionEnabled,
                    onSelectConfig = pomodoro::selectSessionConfig,
                    onStart = {
                        val target = selectedTask
                        if (target != null) {
                            val dur = if (selectedMode == "stopwatch") 0 else selectedDurationSec
                            pomodoro.start(target, dur, selectedMode)
                        } else {
                            pomodoro.startAdHoc(selectedDurationSec, selectedMode)
                        }
                    },
                    onPause = pomodoro::pause,
                    onResume = pomodoro::resume,
                    onStop = pomodoro::stop,
                    onReset = {
                        pomodoro.reset()
                        onShowToast("Timer reset")
                    },
                    onBreakLength = pomodoro::setBreakLength,
                    idlePrefix = "Up next: ",
                )
            }

            item {
                TodayFocusSummaryCard(
                    todayLoggedSeconds = todayLoggedSeconds,
                    todaySessionCount = todaySessionCount,
                    breakLengthSeconds = timerState.breakLengthSeconds,
                )
            }

            if (!active) {
                item {
                    InlineQuickAdd(
                        value = quickAddTitle,
                        onValueChange = { quickAddTitle = it },
                        repeatRule = quickAddRepeat,
                        onCycleRepeat = {
                            val index = RepeatRules.options.indexOf(quickAddRepeat)
                            quickAddRepeat = RepeatRules.options[(index + 1) % RepeatRules.options.size]
                        },
                        onSubmit = submitQuickAdd,
                        placeholder = "Add a task for today…",
                    )
                }

                if (openCandidates.isNotEmpty()) {
                    item {
                        IdleTaskPickerCard(
                            candidates = openCandidates,
                            selectedTaskId = selectedTask?.id,
                            onSelectTask = { onSelectTask(it.id) },
                            onStartTask = { task ->
                                onSelectTask(task.id)
                                val dur = if (selectedMode == "stopwatch") 0 else selectedDurationSec
                                pomodoro.start(task, dur, selectedMode)
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TodayFocusSummaryCard(
    todayLoggedSeconds: Int,
    todaySessionCount: Int,
    breakLengthSeconds: Int,
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "TODAY'S FOCUS",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 10.sp,
                        letterSpacing = 0.7.sp,
                        fontWeight = FontWeight.SemiBold,
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = TaskQueries.formattedDurationSummary(todayLoggedSeconds),
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.SemiBold,
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }

            Spacer(Modifier.width(18.dp))
            VerticalDivider(
                modifier = Modifier.height(34.dp),
                color = MaterialTheme.colorScheme.outlineVariant,
            )
            Spacer(Modifier.width(18.dp))

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "SESSIONS",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 10.sp,
                        letterSpacing = 0.7.sp,
                        fontWeight = FontWeight.SemiBold,
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = todaySessionCount.toString(),
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.SemiBold,
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }

            Spacer(Modifier.weight(1f))

            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
            ) {
                Text(
                    text = if (breakLengthSeconds == 0) {
                        "No breaks"
                    } else {
                        "${breakLengthSeconds / 60}m breaks"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                )
            }
        }
    }
}

@Composable
private fun IdleTaskPickerCard(
    candidates: List<Task>,
    selectedTaskId: Long?,
    onSelectTask: (Task) -> Unit,
    onStartTask: (Task) -> Unit,
) {
    val visible = remember(candidates) { candidates.take(6) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = "CHOOSE A TASK TO FOCUS ON",
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 10.sp,
                letterSpacing = 0.7.sp,
                fontWeight = FontWeight.SemiBold,
            ),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Card(
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Column {
                visible.forEachIndexed { index, task ->
                    val isSelected = selectedTaskId == task.id
                    val isInbox = TaskQueries.isInInbox(task)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelectTask(task) }
                            .padding(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(16.dp)
                                .clip(CircleShape)
                                .background(
                                    if (isSelected) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainerHighest
                                    }
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (isSelected) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.onPrimary),
                                )
                            }
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = task.title,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                ),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = if (isInbox) "Inbox" else "Today",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        IconButton(
                            onClick = { onStartTask(task) },
                            modifier = Modifier.size(40.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(RoundedCornerShape(7.dp))
                                    .background(MaterialTheme.colorScheme.primaryContainer),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.PlayArrow,
                                    contentDescription = "Start focus on ${task.title}",
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    }
                    if (index < visible.lastIndex) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }
                }
            }
        }
    }
}
