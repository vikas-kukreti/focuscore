package com.focuscore.ui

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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
    selectedDate: Date,
    onSelectDate: (Date) -> Unit,
    onDisplayedMonthChange: (Date) -> Unit,
    selectedTaskId: Long?,
    onSelectTask: (Long?) -> Unit,
    searchQuery: String,
    onClearSearch: () -> Unit,
    onShowToast: (String) -> Unit,
) {
    val focusManager = LocalFocusManager.current
    val tasks by viewModel.tasks
    val motionEnabled = rememberMotionEnabled()

    var displayedMonth by remember { mutableStateOf(TaskQueries.startOfMonth(selectedDate)) }
    var quickAddTitle by remember { mutableStateOf("") }
    var quickAddRepeat by remember { mutableStateOf(RepeatRules.NONE) }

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
    val monthTitle = remember(displayedMonth) {
        SimpleDateFormat("MMMM yyyy", Locale.getDefault()).format(displayedMonth)
    }
    val selectedDayShort = remember(selectedDate) { shortDateLabel(selectedDate) }
    val selectedDayFull = remember(selectedDate) {
        SimpleDateFormat("EEEE, MMM d, yyyy", Locale.getDefault()).format(selectedDate)
    }
    val isSelectedToday = TaskQueries.isSameDay(selectedDate, today, calendar)
    val openCount = selectedDayTasks.count { !it.done }
    val doneCount = selectedDayTasks.count { it.done }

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

    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 820.dp),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 44.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                MonthCalendarCard(
                    monthTitle = monthTitle,
                    displayedMonth = displayedMonth,
                    selectedDate = selectedDate,
                    today = today,
                    weekdayLabels = weekdayLabels,
                    gridDates = gridDates,
                    dayCounts = dayCounts,
                    onPreviousMonth = {
                        displayedMonth = TaskQueries.shiftMonth(displayedMonth, -1)
                    },
                    onToday = {
                        val now = TaskQueries.startOfDay(Date())
                        displayedMonth = TaskQueries.startOfMonth(now)
                        onSelectDate(now)
                    },
                    onNextMonth = {
                        displayedMonth = TaskQueries.shiftMonth(displayedMonth, 1)
                    },
                    onSelectDay = { day ->
                        val normalized = TaskQueries.startOfDay(day)
                        onSelectDate(normalized)
                        if (!TaskQueries.isSameMonth(normalized, displayedMonth)) {
                            displayedMonth = TaskQueries.startOfMonth(normalized)
                        }
                    },
                )
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = selectedDayFull,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    if (isSelectedToday) {
                        Spacer(Modifier.width(8.dp))
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                        ) {
                            Text(
                                text = "Today",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                            )
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    val countSummary = buildList {
                        if (openCount > 0) add("$openCount open")
                        if (doneCount > 0) add("$doneCount completed")
                    }.joinToString(" · ").ifEmpty { "No tasks" }
                    Text(
                        text = countSummary,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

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
                    placeholder = "Add a task for $selectedDayShort…",
                )
            }

            if (selectedDayTasks.isEmpty()) {
                item {
                    CalendarEmptyDayCard(
                        selectedDayShort = selectedDayShort,
                        searchQuery = searchQuery.trim(),
                        onClearSearch = onClearSearch,
                    )
                }
            } else {
                items(selectedDayTasks, key = { it.id }) { task ->
                    TaskRow(
                        modifier = if (motionEnabled) Modifier.animateItem() else Modifier,
                        task = task,
                        subtaskCounts = subtaskCounts[task.id],
                        isFocusing = timerState.taskId == task.id,
                        isSelected = selectedTaskId == task.id,
                        motionEnabled = motionEnabled,
                        showOverdueDate = false,
                        loggedSeconds = viewModel.taskLoggedSeconds(task.id),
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
                            val dur = if (selectedMode == "stopwatch") 0 else task.pomodoroTotalSeconds
                            pomodoro.start(task, dur, selectedMode)
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun MonthCalendarCard(
    monthTitle: String,
    displayedMonth: Date,
    selectedDate: Date,
    today: Date,
    weekdayLabels: List<String>,
    gridDates: List<Date>,
    dayCounts: Map<Int, DayTaskCount>,
    onPreviousMonth: () -> Unit,
    onToday: () -> Unit,
    onNextMonth: () -> Unit,
    onSelectDay: (Date) -> Unit,
) {
    val weeks = remember(gridDates) { gridDates.chunked(7) }

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = monthTitle,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    IconButton(
                        onClick = onPreviousMonth,
                        modifier = Modifier.size(34.dp),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                            contentDescription = "Previous month",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Surface(
                        onClick = onToday,
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        Text(
                            text = "Today",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        )
                    }
                    IconButton(
                        onClick = onNextMonth,
                        modifier = Modifier.size(34.dp),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = "Next month",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }

            Row(modifier = Modifier.fillMaxWidth()) {
                weekdayLabels.forEach { label ->
                    Text(
                        text = label.uppercase(Locale.getDefault()),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 10.sp,
                            letterSpacing = 0.5.sp,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .weight(1f)
                            .padding(vertical = 2.dp),
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                weeks.forEach { week ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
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
    val cellShape = RoundedCornerShape(10.dp)
    val bgColor = if (isSelected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent
    val borderColor = when {
        isSelected -> MaterialTheme.colorScheme.primary
        isToday -> MaterialTheme.colorScheme.outlineVariant
        else -> Color.Transparent
    }
    val borderWidth = if (isSelected) 1.5.dp else 1.dp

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
            .clip(cellShape)
            .background(bgColor)
            .then(
                if (borderColor != Color.Transparent) {
                    Modifier.border(borderWidth, borderColor, cellShape)
                } else {
                    Modifier
                }
            )
            .clickable(role = Role.Button, onClick = onClick)
            .semantics {
                this.selected = isSelected
                contentDescription = accessibilityLabel
            }
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Box(
            modifier = Modifier
                .size(24.dp)
                .clip(CircleShape)
                .background(if (isToday) MaterialTheme.colorScheme.primary else Color.Transparent),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = dayNumber.toString(),
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp,
                    fontWeight = if (isToday || isSelected) FontWeight.Bold else FontWeight.Medium,
                ),
                color = when {
                    isToday -> MaterialTheme.colorScheme.onPrimary
                    !isInMonth -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.42f)
                    isSelected -> MaterialTheme.colorScheme.onPrimaryContainer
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
        modifier = Modifier.height(10.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (counts.total > 0) {
            val openDots = counts.open.coerceAtMost(3)
            val doneDots = counts.done.coerceAtMost((3 - openDots).coerceAtLeast(0))
            Row(
                horizontalArrangement = Arrangement.spacedBy(2.dp),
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
                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (isInMonth) 0.48f else 0.25f)
                            ),
                    )
                }
                if (counts.total > 3) {
                    Text(
                        text = counts.total.toString(),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 8.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (isInMonth) 0.9f else 0.45f),
                    )
                }
            }
        }
    }
}

@Composable
private fun CalendarEmptyDayCard(
    selectedDayShort: String,
    searchQuery: String,
    onClearSearch: () -> Unit,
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
                .padding(horizontal = 20.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (searchQuery.isNotEmpty()) {
                Text(
                    text = "No matching tasks",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "No tasks on $selectedDayShort match “$searchQuery”.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(4.dp))
                OutlinedButton(
                    onClick = onClearSearch,
                    shape = RoundedCornerShape(8.dp),
                ) { Text("Clear search") }
            } else {
                Text(
                    text = "No tasks for $selectedDayShort",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "Type above to schedule a task on this day.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}
