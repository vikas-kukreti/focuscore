package com.focuscore.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import com.focuscore.model.RepeatRules
import com.focuscore.model.TaskQueries
import com.focuscore.ui.theme.FocusColors
import com.focuscore.viewmodel.PomodoroViewModel
import com.focuscore.viewmodel.TodayViewModel
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TaskDetailScreen(
    taskId: Long,
    navController: NavController,
    viewModel: TodayViewModel,
    pomodoro: PomodoroViewModel,
    onShowToast: (String) -> Unit,
) {
    val tasks by viewModel.tasks
    val uiState by pomodoro.uiState
    val task = tasks.firstOrNull { it.id == taskId }
    val subtasks = remember(tasks, taskId) { tasks.filter { it.parentId == taskId } }
    val motionEnabled = rememberMotionEnabled()

    if (task == null) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text("Task not found", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(12.dp))
            Button(onClick = { navController.popBackStack() }) { Text("Go back") }
        }
        return
    }

    var title by remember(task.id) { mutableStateOf(task.title) }
    var notes by remember(task.id) { mutableStateOf(task.notes) }
    var totalSeconds by remember(task.id, task.durationMin, task.pomodoroTotalSeconds) {
        mutableIntStateOf(task.durationMin?.times(60) ?: task.pomodoroTotalSeconds)
    }
    var newSubtaskTitle by remember { mutableStateOf("") }
    var confirmDelete by remember { mutableStateOf(false) }
    var showDateSheet by remember { mutableStateOf(false) }
    var showTimeSheet by remember { mutableStateOf(false) }
    var showDurationSheet by remember { mutableStateOf(false) }
    var showReminderSheet by remember { mutableStateOf(false) }
    var showRepeatSheet by remember { mutableStateOf(false) }

    val active = uiState.taskId == task.id
    val running = active && uiState.isRunning
    val isBreak = active && uiState.phase == "break"
    val isStopwatch = active && uiState.mode == "stopwatch"
    val displaySeconds = when {
        isStopwatch -> uiState.elapsedSeconds
        active -> uiState.remainingSeconds
        else -> totalSeconds.toLong()
    }
    val loggedSeconds = remember(task.id, tasks, uiState) {
        viewModel.taskLoggedSeconds(task.id)
    }

    val scheduleBadge = remember(task.scheduledDate, task.done) {
        val scheduled = task.scheduledDate
        when {
            scheduled == null -> "Inbox"
            TaskQueries.isSameDay(scheduled, Date()) -> "Today"
            TaskQueries.isOverdue(task) && !task.done -> "Overdue · ${monthDayLabel(scheduled)}"
            else -> shortDateLabel(scheduled)
        }
    }

    val hasUnsavedTextEdits =
        title.trim().ifBlank { task.title } != task.title ||
            notes != task.notes

    val saveDetails = {
        if (hasUnsavedTextEdits) {
            viewModel.updateTask(
                taskId = task.id,
                title = title,
                notes = notes,
                repeatRule = task.repeatRule,
            )
        }
    }

    BackHandler(
        enabled = !showDateSheet &&
            !showTimeSheet &&
            !showDurationSheet &&
            !showReminderSheet &&
            !showRepeatSheet &&
            !confirmDelete
    ) {
        saveDetails()
        navController.popBackStack()
    }

    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Top navigation & action bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 760.dp)
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                onClick = {
                    saveDetails()
                    navController.popBackStack()
                },
                modifier = Modifier.size(44.dp),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    tint = MaterialTheme.colorScheme.onBackground,
                )
            }

            Spacer(Modifier.weight(1f))

            Surface(
                onClick = { showDateSheet = true },
                shape = RoundedCornerShape(999.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.DateRange,
                        contentDescription = null,
                        tint = if (TaskQueries.isOverdue(task) && !task.done) {
                            FocusColors.errorAccent()
                        } else if (task.scheduledDate != null) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = scheduleBadge,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = if (TaskQueries.isOverdue(task) && !task.done) {
                            FocusColors.errorAccent()
                        } else if (task.scheduledDate != null) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
            }

            Spacer(Modifier.width(4.dp))

            IconButton(
                onClick = {
                    saveDetails()
                    val updated = viewModel.toggleDone(task)
                    if (!task.done && task.repeatRule != RepeatRules.NONE) {
                        onShowToast(RepeatRules.advanceLabel(updated?.scheduledDate))
                    } else {
                        onShowToast(if (task.done) "Reopened" else "Completed")
                    }
                },
                modifier = Modifier.size(44.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.Check,
                    contentDescription = if (task.done) "Reopen task" else "Complete task",
                    tint = if (task.done) FocusColors.successAccent() else MaterialTheme.colorScheme.primary,
                )
            }

            IconButton(
                onClick = { confirmDelete = true },
                modifier = Modifier.size(44.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.Delete,
                    contentDescription = "Delete task",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .widthIn(max = 760.dp),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Task title, notes, schedule & repeat card
            item(key = "editor_card") {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        // Metadata pills: Date, Time, Duration, Reminder, Repeat
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            DetailMetadataPill(
                                icon = Icons.Filled.DateRange,
                                label = scheduleBadge,
                                active = task.scheduledDate != null,
                                isOverdue = TaskQueries.isOverdue(task) && !task.done,
                                contentDescription = "Date",
                                onClick = { showDateSheet = true },
                            )
                            DetailMetadataPill(
                                icon = FocusIcons.Clock,
                                label = task.scheduledTimeMin?.let { formatTimeMin(it) } ?: "Time",
                                active = task.scheduledTimeMin != null,
                                contentDescription = "Time",
                                onClick = { showTimeSheet = true },
                            )
                            DetailMetadataPill(
                                icon = FocusIcons.Timer,
                                label = task.durationMin?.let { "${it}m" } ?: "Duration",
                                active = task.durationMin != null,
                                contentDescription = "Duration",
                                onClick = { showDurationSheet = true },
                            )
                            val hasReminder = task.scheduledDate != null &&
                                task.reminderEnabled &&
                                task.reminderTimeMin != null
                            DetailMetadataPill(
                                icon = FocusIcons.Bell,
                                label = if (hasReminder) {
                                    reminderSummaryLabel(true, task.reminderTimeMin, task.reminderOffsetMin)
                                } else {
                                    "Reminder"
                                },
                                active = hasReminder,
                                contentDescription = "Reminder",
                                onClick = { showReminderSheet = true },
                            )
                            DetailMetadataPill(
                                icon = FocusIcons.Repeat,
                                label = RepeatRules.summary(task),
                                active = task.repeatRule != RepeatRules.NONE,
                                contentDescription = "Repeat",
                                onClick = { showRepeatSheet = true },
                            )
                        }

                        HorizontalDivider(
                            thickness = 0.5.dp,
                            color = MaterialTheme.colorScheme.outlineVariant,
                        )

                        // Title input
                        Box(modifier = Modifier.fillMaxWidth()) {
                            if (title.isEmpty()) {
                                Text(
                                    text = "Task title",
                                    style = MaterialTheme.typography.titleLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            BasicTextField(
                                value = title,
                                onValueChange = { title = it },
                                textStyle = MaterialTheme.typography.titleLarge.copy(
                                    fontSize = 20.sp,
                                    color = MaterialTheme.colorScheme.onSurface,
                                ),
                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                maxLines = 3,
                                keyboardOptions = KeyboardOptions(
                                    capitalization = KeyboardCapitalization.Sentences,
                                    imeAction = ImeAction.Next,
                                ),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }

                        // Notes input
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 72.dp),
                        ) {
                            if (notes.isEmpty()) {
                                Text(
                                    text = "Notes or description…",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                                )
                            }
                            BasicTextField(
                                value = notes,
                                onValueChange = { notes = it },
                                textStyle = MaterialTheme.typography.bodyMedium.copy(
                                    color = MaterialTheme.colorScheme.onSurface,
                                ),
                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                keyboardOptions = KeyboardOptions(
                                    capitalization = KeyboardCapitalization.Sentences,
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 72.dp),
                            )
                        }
                    }
                }
            }

            // Pomodoro timer & length card
            item(key = "pomodoro_card") {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = when {
                                uiState.isStarting && active -> "GET READY"
                                running && isBreak -> "BREAK"
                                running && isStopwatch -> "STOPWATCH"
                                running -> "FOCUSING"
                                active && isBreak -> "BREAK PAUSED"
                                active -> "PAUSED"
                                else -> "POMODORO"
                            },
                            style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.8.sp),
                            color = when {
                                running && isBreak -> FocusColors.breakAccent()
                                running -> MaterialTheme.colorScheme.primary
                                active -> FocusColors.pauseAccent()
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            fontWeight = FontWeight.SemiBold,
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = formatClock(displaySeconds),
                            style = MaterialTheme.typography.headlineLarge,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        if (loggedSeconds > 0) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "${(loggedSeconds / 60).coerceAtLeast(1)}m logged",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }

                        Spacer(Modifier.height(14.dp))

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(15 * 60, 25 * 60, 45 * 60, 60 * 60).forEach { seconds ->
                                val selected = totalSeconds == seconds
                                Surface(
                                    onClick = {
                                        totalSeconds = seconds
                                        viewModel.updateTask(
                                            taskId = task.id,
                                            title = title,
                                            notes = notes,
                                            repeatRule = task.repeatRule,
                                            pomodoroTotalSeconds = seconds,
                                            durationMin = seconds / 60,
                                        )
                                        if (active && !running) pomodoro.reset()
                                    },
                                    shape = RoundedCornerShape(8.dp),
                                    color = if (selected) {
                                        MaterialTheme.colorScheme.primaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainerHigh
                                    },
                                    modifier = Modifier.heightIn(min = 36.dp),
                                ) {
                                    Box(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            text = "${seconds / 60}m",
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontFamily = FontFamily.Monospace,
                                                fontWeight = FontWeight.SemiBold,
                                            ),
                                            color = if (selected) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            },
                                        )
                                    }
                                }
                            }
                        }

                        Spacer(Modifier.height(14.dp))

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                enabled = !running,
                                shape = RoundedCornerShape(22.dp),
                                onClick = {
                                    if (active) {
                                        pomodoro.resume()
                                    } else {
                                        saveDetails()
                                        pomodoro.start(
                                            task.copy(
                                                title = title.trim().ifBlank { task.title },
                                                pomodoroTotalSeconds = totalSeconds,
                                            ),
                                            totalSeconds,
                                        )
                                    }
                                },
                                modifier = Modifier.heightIn(min = 44.dp),
                            ) {
                                Text(if (active) "Resume" else "Start ${totalSeconds / 60}m focus")
                            }
                            if (running) {
                                OutlinedButton(
                                    shape = RoundedCornerShape(22.dp),
                                    onClick = { pomodoro.pause() },
                                    modifier = Modifier.heightIn(min = 44.dp),
                                ) { Text("Pause") }
                            }
                            if (active) {
                                OutlinedButton(
                                    shape = RoundedCornerShape(22.dp),
                                    onClick = { pomodoro.stop() },
                                    modifier = Modifier.heightIn(min = 44.dp),
                                ) { Text("Stop") }
                            }
                        }
                    }
                }
            }

            // Subtasks card
            item(key = "subtasks_card") {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "SUBTASKS",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    letterSpacing = 0.7.sp,
                                    fontWeight = FontWeight.SemiBold,
                                ),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f),
                            )
                            if (subtasks.isNotEmpty()) {
                                Text(
                                    text = "${subtasks.count { it.done }}/${subtasks.size}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        subtasks.forEach { sub ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                FocusCheckbox(
                                    checked = sub.done,
                                    motionEnabled = motionEnabled,
                                    onToggle = { viewModel.toggleDone(sub) },
                                )
                                Text(
                                    text = sub.title,
                                    style = MaterialTheme.typography.bodyMedium,
                                    textDecoration = if (sub.done) TextDecoration.LineThrough else null,
                                    color = if (sub.done) {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                    modifier = Modifier.weight(1f),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                IconButton(
                                    onClick = { viewModel.deleteTask(sub.id) },
                                    modifier = Modifier.size(44.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Close,
                                        contentDescription = "Remove subtask",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = newSubtaskTitle,
                                onValueChange = { newSubtaskTitle = it },
                                placeholder = { Text("Add a subtask") },
                                singleLine = true,
                                shape = RoundedCornerShape(10.dp),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                keyboardActions = KeyboardActions(onDone = {
                                    if (newSubtaskTitle.isNotBlank()) {
                                        viewModel.addSubtask(task.id, newSubtaskTitle)
                                        newSubtaskTitle = ""
                                    }
                                }),
                                modifier = Modifier.weight(1f),
                            )
                            Spacer(Modifier.width(8.dp))
                            FilledTonalButton(
                                enabled = newSubtaskTitle.isNotBlank(),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.heightIn(min = 44.dp),
                                onClick = {
                                    viewModel.addSubtask(task.id, newSubtaskTitle)
                                    newSubtaskTitle = ""
                                },
                            ) { Text("Add") }
                        }
                    }
                }
            }
        }

        // Bottom Save & Complete bar (modeled on screenshot 2)
        Surface(
            color = MaterialTheme.colorScheme.background,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column {
                HorizontalDivider(
                    thickness = 0.5.dp,
                    color = MaterialTheme.colorScheme.outlineVariant,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 760.dp)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    FilledTonalButton(
                        onClick = {
                            saveDetails()
                            onShowToast("Saved changes")
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp),
                    ) {
                        Text("Save changes")
                    }

                    Button(
                        onClick = {
                            saveDetails()
                            val updated = viewModel.toggleDone(task)
                            if (!task.done && task.repeatRule != RepeatRules.NONE) {
                                onShowToast(RepeatRules.advanceLabel(updated?.scheduledDate))
                            } else {
                                onShowToast(if (task.done) "Reopened" else "Completed")
                            }
                            if (!task.done) navController.popBackStack()
                        },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.primary,
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp),
                    ) {
                        Text(
                            text = if (task.done) "Reopen" else "Complete",
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }
    }

    if (showDateSheet) {
        DatePickerSheet(
            initialDate = task.scheduledDate,
            onDismiss = { showDateSheet = false },
            onSelectDate = { picked ->
                viewModel.rescheduleTask(task.id, picked)
                onShowToast(
                    if (picked == null) "Moved to Inbox"
                    else "Scheduled for ${scheduleDisplayLabel(picked)}"
                )
                showDateSheet = false
            },
        )
    }

    if (showTimeSheet) {
        TimePickerSheet(
            initialTimeMin = task.scheduledTimeMin,
            onDismiss = { showTimeSheet = false },
            onSelectTime = { picked ->
                viewModel.setSchedule(
                    taskId = task.id,
                    scheduledDate = task.scheduledDate,
                    scheduledTimeMin = picked,
                    durationMin = task.durationMin,
                )
                onShowToast(
                    if (picked == null) "Start time cleared"
                    else "Time set to ${formatTimeMin(picked)}"
                )
                showTimeSheet = false
            },
        )
    }

    if (showDurationSheet) {
        DurationPickerSheet(
            initialDurationMin = task.durationMin,
            onDismiss = { showDurationSheet = false },
            onSelectDuration = { picked ->
                viewModel.setSchedule(
                    taskId = task.id,
                    scheduledDate = task.scheduledDate,
                    scheduledTimeMin = task.scheduledTimeMin,
                    durationMin = picked,
                )
                if (active && !running) pomodoro.reset()
                onShowToast(
                    if (picked == null) "Duration cleared"
                    else "Duration set to ${picked}m"
                )
                showDurationSheet = false
            },
        )
    }

    if (showReminderSheet) {
        ReminderPickerSheet(
            hasScheduledDate = task.scheduledDate != null,
            initialEnabled = task.reminderEnabled,
            initialTimeMin = task.reminderTimeMin,
            initialOffsetMin = task.reminderOffsetMin,
            onDismiss = { showReminderSheet = false },
            onAddDate = {
                showReminderSheet = false
                showDateSheet = true
            },
            onSave = { enabled, timeMin, offsetMin ->
                viewModel.setReminder(task.id, enabled, timeMin, offsetMin)
                onShowToast(
                    if (!enabled || timeMin == null) "Reminder cleared"
                    else "Reminder: ${reminderSummaryLabel(true, timeMin, offsetMin)}"
                )
                showReminderSheet = false
            },
        )
    }

    if (showRepeatSheet) {
        RepeatPickerSheet(
            selectedRule = task.repeatRule,
            anchorDate = task.scheduledDate ?: Date(),
            repeatInterval = task.repeatInterval,
            repeatUnit = task.repeatUnit,
            repeatWeekdays = task.repeatWeekdays,
            onDismiss = { showRepeatSheet = false },
            onSelectRepeat = { rule, interval, unit, weekdays ->
                viewModel.setRepeat(task.id, rule, interval, unit, weekdays)
                onShowToast("Repeat: ${RepeatRules.summary(rule, interval, unit, weekdays)}")
                showRepeatSheet = false
            },
        )
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete task?") },
            text = { Text("“${task.title}” will be removed from your list.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    viewModel.deleteTask(task.id)
                    onShowToast("Deleted “${task.title}”")
                    navController.popBackStack()
                }) { Text("Delete", color = FocusColors.errorAccent()) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun DetailMetadataPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    active: Boolean,
    isOverdue: Boolean = false,
    contentDescription: String,
    onClick: () -> Unit,
) {
    val tint = when {
        isOverdue -> FocusColors.errorAccent()
        active -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.heightIn(min = 36.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = tint,
                modifier = Modifier.size(14.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = tint,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
