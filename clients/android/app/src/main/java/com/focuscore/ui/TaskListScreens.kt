package com.focuscore.ui

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import com.focuscore.model.RepeatRules
import com.focuscore.model.Task
import com.focuscore.model.TaskQueries
import com.focuscore.model.TimerUiState
import com.focuscore.ui.theme.FocusColors
import com.focuscore.viewmodel.PomodoroViewModel
import com.focuscore.viewmodel.TodayViewModel
import java.util.Date

@Composable
fun TodayScreen(
    navController: NavController,
    viewModel: TodayViewModel,
    pomodoro: PomodoroViewModel,
    timerState: TimerUiState,
    selectedMode: String,
    selectedTaskId: Long?,
    onSelectTask: (Long?) -> Unit,
    searchQuery: String,
    onClearSearch: () -> Unit,
    onNavigateDestination: (String) -> Unit,
    onShowToast: (String) -> Unit,
) {
    TaskQueueScreen(
        isTodayScreen = true,
        navController = navController,
        viewModel = viewModel,
        pomodoro = pomodoro,
        timerState = timerState,
        selectedMode = selectedMode,
        selectedTaskId = selectedTaskId,
        onSelectTask = onSelectTask,
        searchQuery = searchQuery,
        onClearSearch = onClearSearch,
        onNavigateDestination = onNavigateDestination,
        onShowToast = onShowToast,
    )
}

@Composable
fun InboxScreen(
    navController: NavController,
    viewModel: TodayViewModel,
    pomodoro: PomodoroViewModel,
    timerState: TimerUiState,
    selectedMode: String,
    selectedTaskId: Long?,
    onSelectTask: (Long?) -> Unit,
    searchQuery: String,
    onClearSearch: () -> Unit,
    onNavigateDestination: (String) -> Unit,
    onShowToast: (String) -> Unit,
) {
    TaskQueueScreen(
        isTodayScreen = false,
        navController = navController,
        viewModel = viewModel,
        pomodoro = pomodoro,
        timerState = timerState,
        selectedMode = selectedMode,
        selectedTaskId = selectedTaskId,
        onSelectTask = onSelectTask,
        searchQuery = searchQuery,
        onClearSearch = onClearSearch,
        onNavigateDestination = onNavigateDestination,
        onShowToast = onShowToast,
    )
}

@Composable
private fun TaskQueueScreen(
    isTodayScreen: Boolean,
    navController: NavController,
    viewModel: TodayViewModel,
    pomodoro: PomodoroViewModel,
    timerState: TimerUiState,
    selectedMode: String,
    selectedTaskId: Long?,
    onSelectTask: (Long?) -> Unit,
    searchQuery: String,
    onClearSearch: () -> Unit,
    onNavigateDestination: (String) -> Unit,
    onShowToast: (String) -> Unit,
) {
    val focusManager = LocalFocusManager.current
    val tasks by viewModel.tasks
    val motionEnabled = rememberMotionEnabled()
    var quickAddTitle by remember { mutableStateOf("") }
    var quickAddRepeat by remember { mutableStateOf(RepeatRules.NONE) }
    var showCompleted by rememberSaveable(isTodayScreen) { mutableStateOf(false) }

    var showComposer by remember { mutableStateOf(false) }
    var schedulingTask by remember { mutableStateOf<Task?>(null) }
    var repeatingTask by remember { mutableStateOf<Task?>(null) }

    val subtaskCounts = remember(tasks) { TaskQueries.subtaskCounts(tasks) }
    val allScopedTasks = remember(tasks, isTodayScreen, searchQuery) {
        if (isTodayScreen) {
            TaskQueries.todayTasks(
                tasks = tasks,
                includeCompleted = true,
                searchQuery = searchQuery,
            )
        } else {
            TaskQueries.inboxTasks(
                tasks = tasks,
                includeCompleted = true,
                searchQuery = searchQuery,
            )
        }
    }
    val openTasks = remember(allScopedTasks) { allScopedTasks.filter { !it.done } }
    val completedTasks = remember(allScopedTasks) { allScopedTasks.filter { it.done } }
    val overdueCount = remember(openTasks, isTodayScreen) {
        if (isTodayScreen) openTasks.count { TaskQueries.isOverdue(it) } else 0
    }

    val otherOpenCount = remember(tasks, isTodayScreen) {
        if (isTodayScreen) {
            TaskQueries.inboxTasks(tasks, includeCompleted = false).size
        } else {
            TaskQueries.todayTasks(tasks, includeCompleted = false).size
        }
    }
    val trimmedSearch = searchQuery.trim()

    val submitQuickAdd = {
        val title = quickAddTitle.trim()
        if (title.isNotEmpty()) {
            val added = viewModel.quickAdd(
                title = title,
                repeatRule = quickAddRepeat,
                scheduledDate = if (isTodayScreen) Date() else null,
            )
            if (added != null) {
                onSelectTask(added.id)
                onShowToast("Added “${title.take(24)}${if (title.length > 24) "…" else ""}”")
            }
            quickAddTitle = ""
            quickAddRepeat = RepeatRules.NONE
            focusManager.clearFocus()
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 820.dp),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item(key = "quick_add") {
                    InlineQuickAdd(
                        value = quickAddTitle,
                        onValueChange = { quickAddTitle = it },
                        repeatRule = quickAddRepeat,
                        onCycleRepeat = {
                            val index = RepeatRules.options.indexOf(quickAddRepeat)
                            quickAddRepeat = RepeatRules.options[(index + 1) % RepeatRules.options.size]
                        },
                        onSubmit = submitQuickAdd,
                        placeholder = if (isTodayScreen) {
                            "What do you want to focus on?"
                        } else {
                            "Add a task to Inbox…"
                        },
                    )
                }

                item(key = "summary_row") {
                    val summary = buildString {
                        append(if (isTodayScreen) "${openTasks.size} open" else "${openTasks.size} unscheduled")
                        if (overdueCount > 0) append(" · $overdueCount overdue")
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = summary,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (overdueCount > 0) {
                                FocusColors.errorAccent()
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.weight(1f),
                        )
                        if (completedTasks.isNotEmpty() || showCompleted) {
                            FilterChip(
                                selected = showCompleted,
                                onClick = { showCompleted = !showCompleted },
                                label = {
                                    Text(
                                        text = if (completedTasks.isNotEmpty()) {
                                            "Show completed (${completedTasks.size})"
                                        } else {
                                            "Show completed"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                    )
                                },
                            )
                        }
                    }
                }

                val nothingToShow = openTasks.isEmpty() && (!showCompleted || completedTasks.isEmpty())
                if (nothingToShow) {
                    item(key = "empty_state") {
                        TaskQueueEmptyState(
                            isTodayScreen = isTodayScreen,
                            searchQuery = trimmedSearch,
                            completedHiddenCount = if (!showCompleted) completedTasks.size else 0,
                            otherOpenCount = otherOpenCount,
                            onClearSearch = onClearSearch,
                            onShowCompleted = { showCompleted = true },
                            onOpenOther = {
                                onNavigateDestination(if (isTodayScreen) ROUTE_INBOX else ROUTE_TODAY)
                            },
                        )
                    }
                } else {
                    if (openTasks.isNotEmpty()) {
                        itemsIndexed(openTasks, key = { _, task -> task.id }) { index, task ->
                            TaskRow(
                                modifier = if (motionEnabled) Modifier.animateItem() else Modifier,
                                task = task,
                                subtaskCounts = subtaskCounts[task.id],
                                isFocusing = timerState.taskId == task.id,
                                isSelected = selectedTaskId == task.id,
                                motionEnabled = motionEnabled,
                                showOverdueDate = isTodayScreen,
                                loggedSeconds = viewModel.taskLoggedSeconds(task.id),
                                shape = groupedRowShape(index, openTasks.size),
                                showTopDivider = index > 0,
                                onToggle = {
                                    val repeating = task.repeatRule != RepeatRules.NONE && !task.done
                                    val updated = viewModel.toggleDone(task)
                                    if (repeating) {
                                        onShowToast(RepeatRules.advanceLabel(updated?.scheduledDate))
                                    }
                                },
                                onOpen = {
                                    onSelectTask(task.id)
                                    navController.navigate("$ROUTE_TASK_DETAIL/${task.id}")
                                },
                                onStartFocus = {
                                    onSelectTask(task.id)
                                    val dur = if (selectedMode == "stopwatch") {
                                        0
                                    } else {
                                        task.durationMin?.times(60) ?: task.pomodoroTotalSeconds
                                    }
                                    pomodoro.start(task, dur, selectedMode)
                                },
                                onSchedule = { schedulingTask = task },
                                onRepeat = { repeatingTask = task },
                                onDelete = {
                                    viewModel.deleteTask(task.id)
                                    onShowToast("Deleted “${task.title.take(24)}”")
                                },
                            )
                        }
                    }

                    if (showCompleted && completedTasks.isNotEmpty()) {
                        item(key = "completed_header") {
                            Text(
                                text = "COMPLETED (${completedTasks.size})",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 10.sp,
                                    letterSpacing = 0.7.sp,
                                    fontWeight = FontWeight.SemiBold,
                                ),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(start = 4.dp, top = 8.dp, bottom = 2.dp),
                            )
                        }
                        itemsIndexed(completedTasks, key = { _, task -> "done_${task.id}" }) { index, task ->
                            TaskRow(
                                modifier = if (motionEnabled) Modifier.animateItem() else Modifier,
                                task = task,
                                subtaskCounts = subtaskCounts[task.id],
                                isFocusing = timerState.taskId == task.id,
                                isSelected = selectedTaskId == task.id,
                                motionEnabled = motionEnabled,
                                showOverdueDate = false,
                                loggedSeconds = viewModel.taskLoggedSeconds(task.id),
                                shape = groupedRowShape(index, completedTasks.size),
                                showTopDivider = index > 0,
                                onToggle = { viewModel.toggleDone(task) },
                                onOpen = {
                                    onSelectTask(task.id)
                                    navController.navigate("$ROUTE_TASK_DETAIL/${task.id}")
                                },
                                onStartFocus = {},
                                onSchedule = { schedulingTask = task },
                                onRepeat = { repeatingTask = task },
                                onDelete = {
                                    viewModel.deleteTask(task.id)
                                    onShowToast("Deleted “${task.title.take(24)}”")
                                },
                            )
                        }
                    }
                }
            }
        }

        FocusFab(
            onClick = { showComposer = true },
            contentDescription = if (isTodayScreen) "Add task to Today" else "Add task to Inbox",
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 18.dp, bottom = 18.dp),
        )
    }

    if (showComposer) {
        TaskComposerSheet(
            initialDate = if (isTodayScreen) Date() else null,
            onDismiss = { showComposer = false },
            onSave = { title, notes, date, timeMin, durationMin, remEnabled, remTimeMin, remOffsetMin, repeat, interval, unit, weekdays ->
                val added = viewModel.addTask(
                    title = title,
                    notes = notes,
                    repeatRule = repeat,
                    repeatInterval = interval,
                    repeatUnit = unit,
                    repeatWeekdays = weekdays,
                    scheduledDate = date,
                    scheduledTimeMin = timeMin,
                    durationMin = durationMin,
                    reminderEnabled = remEnabled,
                    reminderTimeMin = remTimeMin,
                    reminderOffsetMin = remOffsetMin,
                )
                if (added != null) {
                    onSelectTask(added.id)
                    onShowToast("Added “${title.take(24)}${if (title.length > 24) "…" else ""}”")
                }
            },
        )
    }

    schedulingTask?.let { target ->
        DatePickerSheet(
            initialDate = target.scheduledDate,
            onDismiss = { schedulingTask = null },
            onSelectDate = { picked ->
                viewModel.rescheduleTask(target.id, picked)
                onShowToast(
                    if (picked == null) "Moved to Inbox"
                    else "Scheduled for ${scheduleDisplayLabel(picked)}"
                )
                schedulingTask = null
            },
        )
    }

    repeatingTask?.let { target ->
        RepeatPickerSheet(
            selectedRule = target.repeatRule,
            anchorDate = target.scheduledDate ?: Date(),
            repeatInterval = target.repeatInterval,
            repeatUnit = target.repeatUnit,
            repeatWeekdays = target.repeatWeekdays,
            onDismiss = { repeatingTask = null },
            onSelectRepeat = { rule, interval, unit, weekdays ->
                viewModel.setRepeat(target.id, rule, interval, unit, weekdays)
                onShowToast("Repeat: ${RepeatRules.summary(rule, interval, unit, weekdays)}")
                repeatingTask = null
            },
        )
    }
}

@Composable
fun CompletedScreen(
    navController: NavController,
    viewModel: TodayViewModel,
    pomodoro: PomodoroViewModel,
    timerState: TimerUiState,
    selectedTaskId: Long?,
    onSelectTask: (Long?) -> Unit,
    searchQuery: String,
    onClearSearch: () -> Unit,
    onNavigateDestination: (String) -> Unit,
    onShowToast: (String) -> Unit,
) {
    val tasks by viewModel.tasks
    val motionEnabled = rememberMotionEnabled()
    val subtaskCounts = remember(tasks) { TaskQueries.subtaskCounts(tasks) }
    val completedTasks = remember(tasks, searchQuery) {
        TaskQueries.completedTasks(tasks, searchQuery = searchQuery)
    }
    var schedulingTask by remember { mutableStateOf<Task?>(null) }

    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 820.dp),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 44.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "completed_summary") {
                Text(
                    text = "${completedTasks.size} completed",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }

            if (completedTasks.isEmpty()) {
                item(key = "completed_empty") {
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 32.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (searchQuery.isNotBlank()) {
                                Text(
                                    text = "No matching completed tasks",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                OutlinedButton(
                                    onClick = onClearSearch,
                                    shape = RoundedCornerShape(10.dp),
                                ) { Text("Clear search") }
                            } else {
                                Text(
                                    text = "No completed tasks yet",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = "Finished tasks appear here so you can review or reopen them.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                )
                                OutlinedButton(
                                    onClick = { onNavigateDestination(ROUTE_TODAY) },
                                    shape = RoundedCornerShape(10.dp),
                                ) { Text("Go to Today") }
                            }
                        }
                    }
                }
            } else {
                itemsIndexed(completedTasks, key = { _, task -> task.id }) { index, task ->
                    TaskRow(
                        modifier = if (motionEnabled) Modifier.animateItem() else Modifier,
                        task = task,
                        subtaskCounts = subtaskCounts[task.id],
                        isFocusing = timerState.taskId == task.id,
                        isSelected = selectedTaskId == task.id,
                        motionEnabled = motionEnabled,
                        showScheduledDate = true,
                        loggedSeconds = viewModel.taskLoggedSeconds(task.id),
                        shape = groupedRowShape(index, completedTasks.size),
                        showTopDivider = index > 0,
                        onToggle = {
                            viewModel.toggleDone(task)
                            onShowToast("Reopened “${task.title.take(24)}”")
                        },
                        onOpen = {
                            onSelectTask(task.id)
                            navController.navigate("$ROUTE_TASK_DETAIL/${task.id}")
                        },
                        onStartFocus = {
                            val dur = task.durationMin?.times(60) ?: task.pomodoroTotalSeconds
                            pomodoro.start(task, dur, "pomodoro")
                        },
                        onSchedule = { schedulingTask = task },
                        onDelete = {
                            viewModel.deleteTask(task.id)
                            onShowToast("Deleted “${task.title.take(24)}”")
                        },
                    )
                }
            }
        }
    }

    schedulingTask?.let { target ->
        DatePickerSheet(
            initialDate = target.scheduledDate,
            onDismiss = { schedulingTask = null },
            onSelectDate = { picked ->
                viewModel.rescheduleTask(target.id, picked)
                onShowToast(
                    if (picked == null) "Moved to Inbox"
                    else "Scheduled for ${scheduleDisplayLabel(picked)}"
                )
                schedulingTask = null
            },
        )
    }
}

@Composable
private fun TaskQueueEmptyState(
    isTodayScreen: Boolean,
    searchQuery: String,
    completedHiddenCount: Int,
    otherOpenCount: Int,
    onClearSearch: () -> Unit,
    onShowCompleted: () -> Unit,
    onOpenOther: () -> Unit,
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (searchQuery.isNotEmpty()) {
                Text(
                    text = "No matching tasks",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "No tasks match “$searchQuery” in ${if (isTodayScreen) "Today" else "Inbox"}.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(2.dp))
                OutlinedButton(
                    onClick = onClearSearch,
                    shape = RoundedCornerShape(10.dp),
                ) { Text("Clear search") }
            } else {
                Text(
                    text = if (isTodayScreen) "No tasks scheduled today" else "Inbox is clear",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = when {
                        isTodayScreen && otherOpenCount > 0 ->
                            "You have $otherOpenCount unscheduled task${if (otherOpenCount == 1) "" else "s"} in Inbox — or tap + to add one."
                        isTodayScreen ->
                            "Type above or tap + to schedule a task for today."
                        otherOpenCount > 0 ->
                            "You have $otherOpenCount open task${if (otherOpenCount == 1) "" else "s"} in Today — or capture an unscheduled task."
                        else ->
                            "Capture unscheduled tasks here before picking a day."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(top = 4.dp),
                ) {
                    if (otherOpenCount > 0) {
                        OutlinedButton(
                            onClick = onOpenOther,
                            shape = RoundedCornerShape(10.dp),
                        ) {
                            Text(if (isTodayScreen) "Check Inbox ($otherOpenCount)" else "Check Today ($otherOpenCount)")
                        }
                    }
                    if (completedHiddenCount > 0) {
                        OutlinedButton(
                            onClick = onShowCompleted,
                            shape = RoundedCornerShape(10.dp),
                        ) {
                            Text("Show completed ($completedHiddenCount)")
                        }
                    }
                }
            }
        }
    }
}
