package com.focuscore.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import com.focuscore.model.DayTaskCount
import com.focuscore.model.RepeatRules
import com.focuscore.model.Task
import com.focuscore.model.TaskQueries
import com.focuscore.model.TimerUiState
import com.focuscore.viewmodel.PomodoroViewModel
import com.focuscore.viewmodel.TodayViewModel
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

@Composable
fun CalendarScreen(
    navController: NavController,
    viewModel: TodayViewModel,
    pomodoro: PomodoroViewModel,
    timerState: TimerUiState,
    selectedMode: String,
    isCompactShell: Boolean,
    selectedDate: Date,
    onSelectDate: (Date) -> Unit,
    onDisplayedMonthChange: (Date) -> Unit,
    selectedTaskId: Long?,
    onSelectTask: (Long?) -> Unit,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    onClearSearch: () -> Unit,
    onShowToast: (String) -> Unit,
) {
    val focusManager = LocalFocusManager.current
    val tasks by viewModel.tasks
    val motionEnabled = rememberMotionEnabled()

    var displayedMonth by remember { mutableStateOf(TaskQueries.startOfMonth(selectedDate)) }
    var quickAddTitle by remember { mutableStateOf("") }
    var quickAddRepeat by remember { mutableStateOf(RepeatRules.NONE) }
    var calendarSearchOpen by remember { mutableStateOf(false) }
    var showComposer by remember { mutableStateOf(false) }
    var schedulingTask by remember { mutableStateOf<Task?>(null) }
    var repeatingTask by remember { mutableStateOf<Task?>(null) }

    LaunchedEffect(selectedDate) {
        if (!TaskQueries.isSameMonth(selectedDate, displayedMonth)) {
            displayedMonth = TaskQueries.startOfMonth(selectedDate)
        }
    }

    LaunchedEffect(displayedMonth) {
        onDisplayedMonthChange(displayedMonth)
    }

    val calendar = remember { Calendar.getInstance() }
    val today = remember { TaskQueries.startOfDay(Date()) }
    val subtaskCounts = remember(tasks) { TaskQueries.subtaskCounts(tasks) }
    val dayCounts = remember(tasks, searchQuery) {
        TaskQueries.dayTaskCounts(tasks, searchQuery = searchQuery)
    }
    val selectedDayTasks = remember(tasks, selectedDate, searchQuery) {
        TaskQueries.tasksForDay(tasks, day = selectedDate, searchQuery = searchQuery)
    }
    val gridDates = remember(displayedMonth) { TaskQueries.monthGridDates(displayedMonth) }
    val weekdayLabels = remember { TaskQueries.orderedWeekdayLabels() }
    val monthTitle = remember(displayedMonth, today) {
        val calDisp = Calendar.getInstance().apply { time = displayedMonth }
        val calNow = Calendar.getInstance().apply { time = today }
        val pattern = if (calDisp.get(Calendar.YEAR) == calNow.get(Calendar.YEAR)) "MMMM" else "MMMM yyyy"
        SimpleDateFormat(pattern, Locale.getDefault()).format(displayedMonth)
    }
    val selectedDayShort = remember(selectedDate) { shortDateLabel(selectedDate) }
    val isSelectedToday = TaskQueries.isSameDay(selectedDate, today, calendar)
    val selectedCardHeading = if (isSelectedToday) "Today" else selectedDayShort

    val submitQuickAdd = {
        val title = quickAddTitle.trim()
        if (title.isNotEmpty()) {
            val added = viewModel.quickAdd(
                title = title,
                repeatRule = quickAddRepeat,
                scheduledDate = TaskQueries.startOfDay(selectedDate),
            )
            if (added != null) {
                onSelectTask(added.id)
                onShowToast("Added for $selectedDayShort")
            }
            quickAddTitle = ""
            quickAddRepeat = RepeatRules.NONE
            focusManager.clearFocus()
        }
    }

    val jumpToToday = {
        val now = TaskQueries.startOfDay(Date())
        displayedMonth = TaskQueries.startOfMonth(now)
        onSelectDate(now)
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
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item(key = "month_header") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = monthTitle,
                            style = if (isCompactShell) {
                                MaterialTheme.typography.headlineMedium.copy(fontSize = 24.sp)
                            } else {
                                MaterialTheme.typography.titleLarge
                            },
                            color = MaterialTheme.colorScheme.onBackground,
                            modifier = Modifier.weight(1f),
                        )

                        IconButton(
                            onClick = { displayedMonth = TaskQueries.shiftMonth(displayedMonth, -1) },
                            modifier = Modifier.size(44.dp),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                                contentDescription = "Previous month",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }

                        Surface(
                            onClick = jumpToToday,
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        ) {
                            Text(
                                text = "Today",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            )
                        }

                        IconButton(
                            onClick = { displayedMonth = TaskQueries.shiftMonth(displayedMonth, 1) },
                            modifier = Modifier.size(44.dp),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = "Next month",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }

                        if (isCompactShell) {
                            val searchVisible = calendarSearchOpen || searchQuery.isNotEmpty()
                            IconButton(
                                onClick = {
                                    if (searchVisible) {
                                        onClearSearch()
                                        calendarSearchOpen = false
                                    } else {
                                        calendarSearchOpen = true
                                    }
                                },
                                modifier = Modifier.size(44.dp),
                            ) {
                                Icon(
                                    imageVector = if (searchVisible) Icons.Filled.Close else Icons.Filled.Search,
                                    contentDescription = if (searchVisible) "Close search" else "Search tasks",
                                    tint = if (searchVisible) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }
                }

                if (isCompactShell) {
                    item(key = "calendar_search") {
                        AnimatedVisibility(
                            visible = calendarSearchOpen || searchQuery.isNotEmpty(),
                            enter = if (motionEnabled) {
                                fadeIn(tween(180)) + expandVertically(tween(180))
                            } else {
                                fadeIn(tween(0))
                            },
                            exit = if (motionEnabled) {
                                fadeOut(tween(150)) + shrinkVertically(tween(150))
                            } else {
                                fadeOut(tween(0))
                            },
                        ) {
                            SidebarSearchField(
                                value = searchQuery,
                                onValueChange = onSearchQueryChange,
                                onClearOrClose = {
                                    if (searchQuery.isNotEmpty()) {
                                        onClearSearch()
                                    } else {
                                        calendarSearchOpen = false
                                    }
                                },
                            )
                        }
                    }
                }

                item(key = "month_grid") {
                    MonthGrid(
                        displayedMonth = displayedMonth,
                        selectedDate = selectedDate,
                        today = today,
                        weekdayLabels = weekdayLabels,
                        gridDates = gridDates,
                        dayCounts = dayCounts,
                        onSelectDay = { day ->
                            val normalized = TaskQueries.startOfDay(day)
                            onSelectDate(normalized)
                            if (!TaskQueries.isSameMonth(normalized, displayedMonth)) {
                                displayedMonth = TaskQueries.startOfMonth(normalized)
                            }
                        },
                    )
                }

                item(key = "selected_day_quick_add") {
                    InlineQuickAdd(
                        value = quickAddTitle,
                        onValueChange = { quickAddTitle = it },
                        repeatRule = quickAddRepeat,
                        onCycleRepeat = {
                            val index = RepeatRules.options.indexOf(quickAddRepeat)
                            quickAddRepeat = RepeatRules.options[(index + 1) % RepeatRules.options.size]
                        },
                        onSubmit = submitQuickAdd,
                        placeholder = "Add a task for $selectedDayShort…",
                    )
                }

                item(key = "selected_day_group") {
                    val openCount = selectedDayTasks.count { !it.done }
                    val doneCount = selectedDayTasks.count { it.done }
                    val countSummary = buildList {
                        if (openCount > 0) add("$openCount open")
                        if (doneCount > 0) add("$doneCount done")
                    }.joinToString(" · ").ifEmpty { "No tasks" }

                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = selectedCardHeading,
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.Bold,
                                    ),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f),
                                )
                                Text(
                                    text = countSummary,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }

                            if (selectedDayTasks.isEmpty()) {
                                HorizontalDivider(
                                    thickness = 0.5.dp,
                                    color = MaterialTheme.colorScheme.outlineVariant,
                                )
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 20.dp, vertical = 24.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    if (searchQuery.trim().isNotEmpty()) {
                                        Text(
                                            text = "No matching tasks on $selectedDayShort",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            textAlign = TextAlign.Center,
                                        )
                                        OutlinedButton(
                                            onClick = onClearSearch,
                                            shape = RoundedCornerShape(10.dp),
                                        ) { Text("Clear search") }
                                    } else {
                                        Text(
                                            text = "No tasks scheduled for $selectedDayShort",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            textAlign = TextAlign.Center,
                                        )
                                    }
                                }
                            } else {
                                selectedDayTasks.forEachIndexed { index, task ->
                                    TaskRow(
                                        task = task,
                                        subtaskCounts = subtaskCounts[task.id],
                                        isFocusing = timerState.taskId == task.id,
                                        isSelected = selectedTaskId == task.id,
                                        motionEnabled = motionEnabled,
                                        showOverdueDate = false,
                                        loggedSeconds = viewModel.taskLoggedSeconds(task.id),
                                        showTopDivider = true,
                                        showCardContainer = false,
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
                        }
                    }
                }
            }
        }

        FocusFab(
            onClick = { showComposer = true },
            contentDescription = "Add task for $selectedDayShort",
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 18.dp, bottom = 18.dp),
        )
    }

    if (showComposer) {
        TaskComposerSheet(
            initialDate = selectedDate,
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
                    onShowToast("Added for ${scheduleDisplayLabel(date)}")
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
private fun MonthGrid(
    displayedMonth: Date,
    selectedDate: Date,
    today: Date,
    weekdayLabels: List<String>,
    gridDates: List<Date>,
    dayCounts: Map<Int, DayTaskCount>,
    onSelectDay: (Date) -> Unit,
) {
    val weeks = remember(gridDates) { gridDates.chunked(7) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 4.dp),
        ) {
            weekdayLabels.forEach { label ->
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        weeks.forEach { week ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                week.forEach { cellDate ->
                    CalendarDayCell(
                        cellDate = cellDate,
                        isInMonth = TaskQueries.isSameMonth(cellDate, displayedMonth),
                        isToday = TaskQueries.isSameDay(cellDate, today),
                        isSelected = TaskQueries.isSameDay(cellDate, selectedDate),
                        counts = dayCounts[TaskQueries.dayKey(cellDate)] ?: DayTaskCount(),
                        onClick = { onSelectDay(cellDate) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun CalendarDayCell(
    cellDate: Date,
    isInMonth: Boolean,
    isToday: Boolean,
    isSelected: Boolean,
    counts: DayTaskCount,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cal = remember(cellDate) { Calendar.getInstance().apply { time = cellDate } }
    val dayNumber = cal.get(Calendar.DAY_OF_MONTH)

    val accessibilityLabel = buildString {
        if (isToday) append("Today, ")
        append(SimpleDateFormat("EEEE, MMMM d, yyyy", Locale.getDefault()).format(cellDate))
        if (counts.total > 0) {
            append(", ${counts.open} open, ${counts.done} completed")
        }
    }

    Column(
        modifier = modifier
            .height(48.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .semantics {
                this.selected = isSelected
                contentDescription = accessibilityLabel
            }
            .padding(vertical = 3.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(CircleShape)
                .background(
                    if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent
                )
                .then(
                    if (isToday && !isSelected) {
                        Modifier.border(
                            1.dp,
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.65f),
                            CircleShape,
                        )
                    } else {
                        Modifier
                    }
                ),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = dayNumber.toString(),
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontFamily = FontFamily.Monospace,
                    fontSize = 14.sp,
                    fontWeight = if (isSelected || isToday) FontWeight.Bold else FontWeight.Medium,
                ),
                color = when {
                    isSelected -> MaterialTheme.colorScheme.onPrimary
                    isToday -> MaterialTheme.colorScheme.primary
                    !isInMonth -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.36f)
                    else -> MaterialTheme.colorScheme.onSurface
                },
            )
        }

        DayCountDots(counts = counts, isInMonth = isInMonth)
    }
}

@Composable
private fun DayCountDots(counts: DayTaskCount, isInMonth: Boolean) {
    Box(
        modifier = Modifier.height(6.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (counts.total > 0) {
            val openDots = counts.open.coerceAtMost(3)
            val doneDots = counts.done.coerceAtMost((2 - openDots).coerceAtLeast(0))
            Row(
                horizontalArrangement = Arrangement.spacedBy(2.5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                repeat(openDots) {
                    Box(
                        modifier = Modifier
                            .size(4.dp)
                            .clip(CircleShape)
                            .background(
                                MaterialTheme.colorScheme.primary.copy(alpha = if (isInMonth) 0.95f else 0.42f)
                            ),
                    )
                }
                repeat(doneDots) {
                    Box(
                        modifier = Modifier
                            .size(4.dp)
                            .clip(CircleShape)
                            .background(
                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (isInMonth) 0.52f else 0.25f)
                            ),
                    )
                }
            }
        }
    }
}
