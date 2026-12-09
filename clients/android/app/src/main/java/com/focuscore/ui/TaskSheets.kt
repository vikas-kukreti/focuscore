package com.focuscore.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimeInput
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.focuscore.model.Recurrence
import com.focuscore.model.RepeatRules
import com.focuscore.model.Task
import com.focuscore.model.TaskQueries
import com.focuscore.ui.theme.FocusColors
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private val SheetTopShape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TaskComposerSheet(
    initialDate: Date?,
    initialRepeatRule: String = RepeatRules.NONE,
    onDismiss: () -> Unit,
    onSave: (
        title: String,
        notes: String,
        scheduledDate: Date?,
        scheduledTimeMin: Int?,
        durationMin: Int?,
        reminderEnabled: Boolean,
        reminderTimeMin: Int?,
        reminderOffsetMin: Int,
        repeatRule: String,
        repeatInterval: Int,
        repeatUnit: String,
        repeatWeekdays: String,
    ) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var title by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var scheduledDate by remember(initialDate) {
        mutableStateOf(initialDate?.let { TaskQueries.startOfDay(it) })
    }
    var scheduledTimeMin by remember { mutableStateOf<Int?>(null) }
    var durationMin by remember { mutableStateOf<Int?>(null) }
    var reminderEnabled by remember { mutableStateOf(false) }
    var reminderTimeMin by remember { mutableStateOf<Int?>(null) }
    var reminderOffsetMin by remember { mutableIntStateOf(0) }
    var repeatRule by remember(initialRepeatRule) { mutableStateOf(initialRepeatRule) }
    var repeatInterval by remember { mutableIntStateOf(1) }
    var repeatUnit by remember { mutableStateOf("day") }
    var repeatWeekdays by remember { mutableStateOf("") }

    var showDateSheet by remember { mutableStateOf(false) }
    var showTimeSheet by remember { mutableStateOf(false) }
    var showDurationSheet by remember { mutableStateOf(false) }
    var showReminderSheet by remember { mutableStateOf(false) }
    var showRepeatSheet by remember { mutableStateOf(false) }

    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }

    val submit = {
        val trimmed = title.trim()
        if (trimmed.isNotEmpty()) {
            onSave(
                trimmed,
                notes.trim(),
                scheduledDate,
                scheduledTimeMin,
                durationMin,
                reminderEnabled,
                reminderTimeMin,
                reminderOffsetMin,
                repeatRule,
                repeatInterval,
                repeatUnit,
                repeatWeekdays,
            )
            onDismiss()
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = SheetTopShape,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface,
        scrimColor = Color.Black.copy(alpha = 0.62f),
        dragHandle = null,
        contentWindowInsets = { WindowInsets.ime },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(modifier = Modifier.fillMaxWidth()) {
                if (title.isEmpty()) {
                    Text(
                        text = "What would you like to do?",
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Normal,
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                BasicTextField(
                    value = title,
                    onValueChange = { title = it },
                    textStyle = MaterialTheme.typography.titleMedium.copy(
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface,
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    maxLines = 3,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Sentences,
                        imeAction = ImeAction.Done,
                    ),
                    keyboardActions = KeyboardActions(onDone = { submit() }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester),
                )
            }

            Box(modifier = Modifier.fillMaxWidth()) {
                if (notes.isEmpty()) {
                    Text(
                        text = "Description",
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
                    maxLines = 4,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Sentences,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 24.dp),
                )
            }

            Spacer(Modifier.height(4.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FlowRow(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    val hasDate = scheduledDate != null
                    ComposerChip(
                        active = hasDate,
                        icon = Icons.Filled.DateRange,
                        label = scheduleDisplayLabel(scheduledDate),
                        onClick = { showDateSheet = true },
                    )
                    val hasTime = scheduledTimeMin != null
                    ComposerChip(
                        active = hasTime,
                        icon = FocusIcons.Clock,
                        label = scheduledTimeMin?.let { formatTimeMin(it) } ?: "Time",
                        onClick = { showTimeSheet = true },
                    )
                    val hasDuration = durationMin != null
                    ComposerChip(
                        active = hasDuration,
                        icon = FocusIcons.Timer,
                        label = durationMin?.let { "${it}m" } ?: "Duration",
                        onClick = { showDurationSheet = true },
                    )
                    val hasReminder = scheduledDate != null && reminderEnabled && reminderTimeMin != null
                    ComposerChip(
                        active = hasReminder,
                        icon = FocusIcons.Bell,
                        label = if (hasReminder) {
                            reminderSummaryLabel(true, reminderTimeMin, reminderOffsetMin)
                        } else {
                            "Reminder"
                        },
                        onClick = { showReminderSheet = true },
                    )
                    val hasRepeat = repeatRule != RepeatRules.NONE
                    ComposerChip(
                        active = hasRepeat,
                        icon = FocusIcons.Repeat,
                        label = RepeatRules.summary(repeatRule, repeatInterval, repeatUnit, repeatWeekdays),
                        onClick = { showRepeatSheet = true },
                    )
                }

                Button(
                    onClick = submit,
                    enabled = title.isNotBlank(),
                    shape = RoundedCornerShape(22.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
                    modifier = Modifier.heightIn(min = 44.dp),
                ) {
                    Text(
                        text = "Save",
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
        }
    }

    if (showDateSheet) {
        DatePickerSheet(
            initialDate = scheduledDate,
            onDismiss = { showDateSheet = false },
            onSelectDate = { picked ->
                scheduledDate = picked
                showDateSheet = false
            },
        )
    }

    if (showTimeSheet) {
        TimePickerSheet(
            initialTimeMin = scheduledTimeMin,
            onDismiss = { showTimeSheet = false },
            onSelectTime = { picked ->
                scheduledTimeMin = picked
                showTimeSheet = false
            },
        )
    }

    if (showDurationSheet) {
        DurationPickerSheet(
            initialDurationMin = durationMin,
            onDismiss = { showDurationSheet = false },
            onSelectDuration = { picked ->
                durationMin = picked
                showDurationSheet = false
            },
        )
    }

    if (showReminderSheet) {
        ReminderPickerSheet(
            hasScheduledDate = scheduledDate != null,
            initialEnabled = reminderEnabled,
            initialTimeMin = reminderTimeMin,
            initialOffsetMin = reminderOffsetMin,
            onDismiss = { showReminderSheet = false },
            onAddDate = {
                showReminderSheet = false
                showDateSheet = true
            },
            onSave = { enabled, timeMin, offsetMin ->
                reminderEnabled = enabled
                reminderTimeMin = timeMin
                reminderOffsetMin = offsetMin
                showReminderSheet = false
            },
        )
    }

    if (showRepeatSheet) {
        RepeatPickerSheet(
            selectedRule = repeatRule,
            anchorDate = scheduledDate ?: Date(),
            repeatInterval = repeatInterval,
            repeatUnit = repeatUnit,
            repeatWeekdays = repeatWeekdays,
            onDismiss = { showRepeatSheet = false },
            onSelectRepeat = { rule, interval, unit, weekdays ->
                repeatRule = rule
                repeatInterval = interval
                repeatUnit = unit
                repeatWeekdays = weekdays
                showRepeatSheet = false
            },
        )
    }
}

@Composable
private fun ComposerChip(
    active: Boolean,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        color = if (active) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerHighest
        },
        modifier = Modifier.heightIn(min = 38.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (active) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier.size(15.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge.copy(fontSize = 12.sp),
                color = if (active) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DatePickerSheet(
    initialDate: Date?,
    onDismiss: () -> Unit,
    onSelectDate: (Date?) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val today = remember { TaskQueries.startOfDay(Date()) }
    var draftDate by remember(initialDate) {
        mutableStateOf(initialDate?.let { TaskQueries.startOfDay(it) })
    }
    var displayedMonth by remember(initialDate) {
        mutableStateOf(TaskQueries.startOfMonth(initialDate ?: today))
    }

    val weekdayLabels = remember { TaskQueries.orderedWeekdayLabels() }
    val gridDates = remember(displayedMonth) { TaskQueries.monthGridDates(displayedMonth) }
    val weeks = remember(gridDates) { gridDates.chunked(7) }
    val monthLabel = remember(displayedMonth, today) {
        val calDisp = Calendar.getInstance().apply { time = displayedMonth }
        val calNow = Calendar.getInstance().apply { time = today }
        val pattern = if (calDisp.get(Calendar.YEAR) == calNow.get(Calendar.YEAR)) "MMMM" else "MMMM yyyy"
        SimpleDateFormat(pattern, Locale.getDefault()).format(displayedMonth)
    }
    val isTodaySelected = draftDate != null && TaskQueries.isSameDay(draftDate!!, today)
    val isInboxSelected = draftDate == null

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = SheetTopShape,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface,
        scrimColor = Color.Black.copy(alpha = 0.62f),
        dragHandle = null,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = 12.dp),
        ) {
            // Top bar: Close | Date tab | Confirm
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(44.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Close date picker",
                        tint = MaterialTheme.colorScheme.onSurface,
                    )
                }
                Spacer(Modifier.width(4.dp))
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "Date",
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(Modifier.height(4.dp))
                    Box(
                        modifier = Modifier
                            .width(34.dp)
                            .height(2.5.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(MaterialTheme.colorScheme.primary),
                    )
                }
                Spacer(Modifier.weight(1f))
                IconButton(
                    onClick = { onSelectDate(draftDate) },
                    modifier = Modifier.size(44.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Check,
                        contentDescription = "Confirm date",
                        tint = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            // Quick shortcuts: Today & No date / Inbox
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Surface(
                    onClick = {
                        draftDate = today
                        displayedMonth = TaskQueries.startOfMonth(today)
                    },
                    shape = RoundedCornerShape(10.dp),
                    color = if (isTodaySelected) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHighest
                    },
                    modifier = Modifier.heightIn(min = 44.dp),
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "Today",
                            style = MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp),
                            color = if (isTodaySelected) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                        )
                    }
                }

                Surface(
                    onClick = { draftDate = null },
                    shape = RoundedCornerShape(10.dp),
                    color = if (isInboxSelected) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHighest
                    },
                    modifier = Modifier.heightIn(min = 44.dp),
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "No date / Inbox",
                            style = MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp),
                            color = if (isInboxSelected) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                        )
                    }
                }
            }

            // Month navigation row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = monthLabel,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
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
            }

            // Weekday labels
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp),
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

            // Month day grid
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                weeks.forEach { week ->
                    Row(modifier = Modifier.fillMaxWidth()) {
                        week.forEach { cellDate ->
                            val isInMonth = TaskQueries.isSameMonth(cellDate, displayedMonth)
                            val isTodayCell = TaskQueries.isSameDay(cellDate, today)
                            val isSelectedCell = draftDate != null && TaskQueries.isSameDay(cellDate, draftDate!!)
                            val dayNumber = remember(cellDate) {
                                Calendar.getInstance().apply { time = cellDate }.get(Calendar.DAY_OF_MONTH)
                            }
                            val dayDescription = remember(cellDate, isTodayCell) {
                                buildString {
                                    if (isTodayCell) append("Today, ")
                                    append(SimpleDateFormat("EEEE, MMMM d, yyyy", Locale.getDefault()).format(cellDate))
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(44.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable(role = Role.Button) {
                                        val normalized = TaskQueries.startOfDay(cellDate)
                                        draftDate = normalized
                                        if (!TaskQueries.isSameMonth(normalized, displayedMonth)) {
                                            displayedMonth = TaskQueries.startOfMonth(normalized)
                                        }
                                    }
                                    .semantics {
                                        this.selected = isSelectedCell
                                        contentDescription = dayDescription
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(CircleShape)
                                        .background(
                                            when {
                                                isSelectedCell -> MaterialTheme.colorScheme.primary
                                                else -> Color.Transparent
                                            }
                                        )
                                        .then(
                                            if (isTodayCell && !isSelectedCell) {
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
                                            fontSize = 14.sp,
                                            fontWeight = if (isSelectedCell || isTodayCell) FontWeight.SemiBold else FontWeight.Normal,
                                            fontFamily = FontFamily.Monospace,
                                        ),
                                        color = when {
                                            isSelectedCell -> MaterialTheme.colorScheme.onPrimary
                                            isTodayCell -> MaterialTheme.colorScheme.primary
                                            !isInMonth -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
                                            else -> MaterialTheme.colorScheme.onSurface
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            // Clear button (moves to Inbox)
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                TextButton(
                    onClick = { onSelectDate(null) },
                    modifier = Modifier.heightIn(min = 44.dp),
                ) {
                    Text(
                        text = "Clear",
                        style = MaterialTheme.typography.labelLarge,
                        color = FocusColors.errorAccent(),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RepeatPickerSheet(
    selectedRule: String,
    anchorDate: Date = Date(),
    repeatInterval: Int = 1,
    repeatUnit: String = "day",
    repeatWeekdays: String = "",
    onDismiss: () -> Unit,
    onSelectRepeat: (rule: String, interval: Int, unit: String, weekdays: String) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var showCustomSheet by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = SheetTopShape,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface,
        scrimColor = Color.Black.copy(alpha = 0.62f),
        dragHandle = null,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(top = 20.dp, bottom = 12.dp),
        ) {
            Text(
                text = "Repeat",
                style = MaterialTheme.typography.titleMedium.copy(
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                ),
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
            )
            Spacer(Modifier.height(6.dp))

            RepeatRules.sheetOptions.forEach { rule ->
                if (rule == "weekdays") {
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                    )
                }
                val isSelected = selectedRule == rule
                val subtitle = remember(rule, anchorDate, selectedRule, repeatInterval, repeatUnit, repeatWeekdays) {
                    if (rule == "custom" && selectedRule == "custom") {
                        "(${Recurrence.customSummary(repeatInterval, repeatUnit, repeatWeekdays)})"
                    } else {
                        RepeatRules.sheetSubtitle(rule, anchorDate)
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 50.dp)
                        .clickable {
                            if (rule == "custom") {
                                showCustomSheet = true
                            } else {
                                onSelectRepeat(rule, 1, "day", "")
                            }
                        }
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = RepeatRules.sheetTitle(rule),
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontSize = 16.sp,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                        ),
                        color = if (isSelected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                    )
                    if (subtitle != null) {
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    if (isSelected) {
                        Icon(
                            imageVector = Icons.Filled.Check,
                            contentDescription = "Selected",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.heightIn(min = 44.dp),
                ) {
                    Text(
                        text = "Cancel",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
    }

    if (showCustomSheet) {
        CustomRepeatSheet(
            initialInterval = repeatInterval,
            initialUnit = repeatUnit,
            initialWeekdays = repeatWeekdays,
            onDismiss = { showCustomSheet = false },
            onSave = { interval, unit, weekdays ->
                showCustomSheet = false
                onSelectRepeat("custom", interval, unit, weekdays)
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun CustomRepeatSheet(
    initialInterval: Int = 1,
    initialUnit: String = "day",
    initialWeekdays: String = "",
    onDismiss: () -> Unit,
    onSave: (interval: Int, unit: String, weekdays: String) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var interval by remember(initialInterval) { mutableIntStateOf(Recurrence.clampInterval(initialInterval)) }
    var intervalText by remember(initialInterval) {
        mutableStateOf(Recurrence.clampInterval(initialInterval).toString())
    }
    var unit by remember(initialUnit) { mutableStateOf(Recurrence.normalizeUnit(initialUnit)) }
    var selectedDays by remember(initialWeekdays) {
        mutableStateOf(Recurrence.parseWeekdays(initialWeekdays).toSet())
    }

    val weekdaysCsv = remember(selectedDays) {
        selectedDays.sorted().joinToString(",")
    }
    val summaryText = remember(interval, unit, weekdaysCsv) {
        Recurrence.customSummary(interval, unit, weekdaysCsv)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = SheetTopShape,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface,
        scrimColor = Color.Black.copy(alpha = 0.62f),
        dragHandle = null,
        contentWindowInsets = { WindowInsets.ime },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "Custom repeat",
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
            }

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = summaryText,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                )
            }

            // Interval stepper + input (1-99)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "Every",
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Surface(
                    onClick = {
                        val next = (interval - 1).coerceIn(1, 99)
                        interval = next
                        intervalText = next.toString()
                    },
                    enabled = interval > 1,
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    modifier = Modifier.size(44.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text("−", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    }
                }
                OutlinedTextField(
                    value = intervalText,
                    onValueChange = { raw ->
                        val digits = raw.filter { it.isDigit() }.take(2)
                        intervalText = digits
                        digits.toIntOrNull()?.let { parsed ->
                            interval = parsed.coerceIn(1, 99)
                        }
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                        textAlign = TextAlign.Center,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.SemiBold,
                    ),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.width(68.dp),
                )
                Surface(
                    onClick = {
                        val next = (interval + 1).coerceIn(1, 99)
                        interval = next
                        intervalText = next.toString()
                    },
                    enabled = interval < 99,
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    modifier = Modifier.size(44.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text("+", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }

            // Unit selector
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf("day" to "Day", "week" to "Week", "month" to "Month", "year" to "Year").forEach { (key, label) ->
                    val selected = unit == key
                    Surface(
                        onClick = { unit = key },
                        shape = RoundedCornerShape(10.dp),
                        color = if (selected) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHighest
                        },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 44.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp),
                                color = if (selected) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                            )
                        }
                    }
                }
            }

            // Weekday chips when unit == "week"
            if (unit == "week") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Repeat on",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        val dayChips = listOf(
                            1 to "M",
                            2 to "T",
                            3 to "W",
                            4 to "T",
                            5 to "F",
                            6 to "S",
                            7 to "S",
                        )
                        dayChips.forEach { (isoDay, shortLabel) ->
                            val isSelected = isoDay in selectedDays
                            Surface(
                                onClick = {
                                    selectedDays = if (isSelected) {
                                        selectedDays - isoDay
                                    } else {
                                        selectedDays + isoDay
                                    }
                                },
                                shape = CircleShape,
                                color = if (isSelected) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerHighest
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(40.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = shortLabel,
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            fontWeight = FontWeight.SemiBold,
                                        ),
                                        color = if (isSelected) {
                                            MaterialTheme.colorScheme.onPrimary
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.heightIn(min = 44.dp),
                ) {
                    Text("Cancel")
                }
                Spacer(Modifier.width(8.dp))
                Button(
                    onClick = {
                        val finalInterval = intervalText.toIntOrNull()?.coerceIn(1, 99) ?: interval
                        onSave(finalInterval, unit, if (unit == "week") weekdaysCsv else "")
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.heightIn(min = 44.dp),
                ) {
                    Text("Save")
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimePickerSheet(
    initialTimeMin: Int?,
    onDismiss: () -> Unit,
    onSelectTime: (Int?) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val startMin = initialTimeMin?.coerceIn(0, 1439) ?: (9 * 60)
    val timeState = rememberTimePickerState(
        initialHour = startMin / 60,
        initialMinute = startMin % 60,
        is24Hour = true,
    )

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = SheetTopShape,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface,
        scrimColor = Color.Black.copy(alpha = 0.62f),
        dragHandle = null,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(bottom = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onDismiss, modifier = Modifier.size(44.dp)) {
                    Icon(Icons.Filled.Close, contentDescription = "Close time picker")
                }
                Text(
                    text = "Time",
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                    ),
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f),
                )
                IconButton(
                    onClick = { onSelectTime(timeState.hour * 60 + timeState.minute) },
                    modifier = Modifier.size(44.dp),
                ) {
                    Icon(Icons.Filled.Check, contentDescription = "Confirm time")
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Spacer(Modifier.height(14.dp))
            TimePicker(state = timeState)
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(
                    onClick = { onSelectTime(null) },
                    modifier = Modifier.heightIn(min = 44.dp),
                ) {
                    Text("Clear", color = FocusColors.errorAccent())
                }
                Button(
                    onClick = { onSelectTime(timeState.hour * 60 + timeState.minute) },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.heightIn(min = 44.dp),
                ) {
                    Text("Save")
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun DurationPickerSheet(
    initialDurationMin: Int?,
    onDismiss: () -> Unit,
    onSelectDuration: (Int?) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var customText by remember(initialDurationMin) {
        mutableStateOf(initialDurationMin?.toString().orEmpty())
    }
    val presets = listOf(15, 25, 45, 60, 90, 120)
    val parsedMinutes = customText.toIntOrNull()?.takeIf { it in 1..1440 }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = SheetTopShape,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface,
        scrimColor = Color.Black.copy(alpha = 0.62f),
        dragHandle = null,
        contentWindowInsets = { WindowInsets.ime },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                text = "Duration",
                style = MaterialTheme.typography.titleMedium.copy(
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                ),
                color = MaterialTheme.colorScheme.onSurface,
            )

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                presets.forEach { mins ->
                    val selected = parsedMinutes == mins
                    Surface(
                        onClick = { customText = mins.toString() },
                        shape = RoundedCornerShape(10.dp),
                        color = if (selected) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHighest
                        },
                        modifier = Modifier.heightIn(min = 42.dp),
                    ) {
                        Box(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "${mins}m",
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.SemiBold,
                                ),
                                color = if (selected) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                            )
                        }
                    }
                }
            }

            OutlinedTextField(
                value = customText,
                onValueChange = { raw ->
                    customText = raw.filter { it.isDigit() }.take(4)
                },
                label = { Text("Custom minutes (1–1440)") },
                placeholder = { Text("e.g. 30") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Number,
                    imeAction = ImeAction.Done,
                ),
                keyboardActions = KeyboardActions(onDone = {
                    if (parsedMinutes != null) onSelectDuration(parsedMinutes)
                }),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth(),
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(
                    onClick = { onSelectDuration(null) },
                    modifier = Modifier.heightIn(min = 44.dp),
                ) {
                    Text("Clear", color = FocusColors.errorAccent())
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.heightIn(min = 44.dp),
                    ) {
                        Text("Cancel")
                    }
                    Button(
                        onClick = { onSelectDuration(parsedMinutes) },
                        enabled = parsedMinutes != null,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.heightIn(min = 44.dp),
                    ) {
                        Text("Save")
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReminderPickerSheet(
    hasScheduledDate: Boolean,
    initialEnabled: Boolean,
    initialTimeMin: Int?,
    initialOffsetMin: Int,
    onDismiss: () -> Unit,
    onSave: (enabled: Boolean, timeMin: Int?, offsetMin: Int) -> Unit,
    onAddDate: (() -> Unit)? = null,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val initiallyOn = initialEnabled && initialTimeMin != null
    var selectedOffset by remember(initialEnabled, initialTimeMin, initialOffsetMin) {
        mutableStateOf(if (initiallyOn) initialOffsetMin else null)
    }
    val defaultTime = (initialTimeMin ?: (9 * 60)).coerceIn(0, 1439)
    val timeState = rememberTimePickerState(
        initialHour = defaultTime / 60,
        initialMinute = defaultTime % 60,
        is24Hour = true,
    )
    var showDialPicker by remember { mutableStateOf(false) }

    val offsetOptions = listOf(
        null to "None",
        0 to "On the day",
        1440 to "1 day early",
        2880 to "2 days early",
        4320 to "3 days early",
        10080 to "1 week early",
    )

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = SheetTopShape,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface,
        scrimColor = Color.Black.copy(alpha = 0.62f),
        dragHandle = null,
        contentWindowInsets = { WindowInsets.ime },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(top = 20.dp, bottom = 14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "Reminder",
                style = MaterialTheme.typography.titleMedium.copy(
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                ),
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(horizontal = 20.dp),
            )

            if (!hasScheduledDate) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 6.dp),
                ) {
                    Text(
                        text = "Add a date first.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp),
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (initiallyOn) {
                        TextButton(
                            onClick = { onSave(false, null, 0) },
                            modifier = Modifier.heightIn(min = 44.dp),
                        ) {
                            Text("Clear", color = FocusColors.errorAccent())
                        }
                    } else {
                        Spacer(Modifier.width(1.dp))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(
                            onClick = onDismiss,
                            modifier = Modifier.heightIn(min = 44.dp),
                        ) {
                            Text("Close")
                        }
                        if (onAddDate != null) {
                            Button(
                                onClick = onAddDate,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.heightIn(min = 44.dp),
                            ) {
                                Text("Add date")
                            }
                        }
                    }
                }
            } else {
                offsetOptions.forEach { (offsetValue, label) ->
                    val isSelected = selectedOffset == offsetValue
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 46.dp)
                            .clickable { selectedOffset = offsetValue }
                            .padding(horizontal = 20.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontSize = 15.sp,
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                            ),
                            color = if (isSelected) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                            modifier = Modifier.weight(1f),
                        )
                        if (isSelected) {
                            Icon(
                                imageVector = Icons.Filled.Check,
                                contentDescription = "Selected",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }

                if (selectedOffset != null) {
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "At time",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(onClick = { showDialPicker = !showDialPicker }) {
                                Text(if (showDialPicker) "Keyboard input" else "Clock dial")
                            }
                        }
                        if (showDialPicker) {
                            TimePicker(state = timeState)
                        } else {
                            TimeInput(state = timeState)
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(
                        onClick = { onSave(false, null, 0) },
                        modifier = Modifier.heightIn(min = 44.dp),
                    ) {
                        Text("Clear", color = FocusColors.errorAccent())
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(
                            onClick = onDismiss,
                            modifier = Modifier.heightIn(min = 44.dp),
                        ) {
                            Text("Cancel")
                        }
                        Button(
                            onClick = {
                                val chosenOffset = selectedOffset
                                if (chosenOffset == null) {
                                    onSave(false, null, 0)
                                } else {
                                    val mins = timeState.hour * 60 + timeState.minute
                                    onSave(true, mins, chosenOffset)
                                }
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.heightIn(min = 44.dp),
                        ) {
                            Text("Save")
                        }
                    }
                }
            }
        }
    }
}

fun formatTimeMin(minutes: Int): String {
    val clamped = minutes.coerceIn(0, 1439)
    return String.format(Locale.getDefault(), "%02d:%02d", clamped / 60, clamped % 60)
}

fun reminderOffsetLabel(offsetMin: Int): String = when (offsetMin) {
    0 -> "On the day"
    1440 -> "1d early"
    2880 -> "2d early"
    4320 -> "3d early"
    10080 -> "1w early"
    else -> "${offsetMin / 1440}d early"
}

fun reminderSummaryLabel(enabled: Boolean, timeMin: Int?, offsetMin: Int): String {
    if (!enabled || timeMin == null) return "Reminder"
    val timeText = formatTimeMin(timeMin)
    return if (offsetMin == 0) timeText else "${reminderOffsetLabel(offsetMin)} · $timeText"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PomodoroTaskPickerSheet(
    tasks: List<Task>,
    selectedTaskId: Long?,
    onDismiss: () -> Unit,
    onSelectTask: (Task?) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var search by remember { mutableStateOf("") }

    val todayList = remember(tasks, search) {
        TaskQueries.todayTasks(tasks, includeCompleted = false, searchQuery = search)
    }
    val inboxList = remember(tasks, search) {
        TaskQueries.inboxTasks(tasks, includeCompleted = false, searchQuery = search)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = SheetTopShape,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface,
        scrimColor = Color.Black.copy(alpha = 0.62f),
        dragHandle = null,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 560.dp)
                .navigationBarsPadding()
                .padding(bottom = 16.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 8.dp, end = 12.dp, top = 8.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(44.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Close task picker",
                        tint = MaterialTheme.colorScheme.onSurface,
                    )
                }
                Spacer(Modifier.width(4.dp))
                Text(
                    text = "Select task",
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    onClick = {
                        onSelectTask(null)
                        onDismiss()
                    },
                    modifier = Modifier.heightIn(min = 44.dp),
                ) {
                    Text(
                        text = "Free focus",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }

            // Search box
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Filled.Search,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Box(modifier = Modifier.weight(1f)) {
                        if (search.isEmpty()) {
                            Text(
                                text = "Search",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        BasicTextField(
                            value = search,
                            onValueChange = { search = it },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyMedium.copy(
                                color = MaterialTheme.colorScheme.onSurface,
                            ),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    if (search.isNotEmpty()) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = "Clear search",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .size(18.dp)
                                .clip(CircleShape)
                                .clickable { search = "" },
                        )
                    }
                }
            }

            LazyColumn(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (todayList.isNotEmpty()) {
                    item(key = "picker_today_hdr") {
                        PickerSectionHeader(title = "Today", icon = Icons.Filled.DateRange)
                    }
                    item(key = "picker_today_group") {
                        PickerTaskGroupCard(
                            tasks = todayList,
                            selectedTaskId = selectedTaskId,
                            onPick = { task ->
                                onSelectTask(task)
                                onDismiss()
                            },
                        )
                    }
                }

                if (inboxList.isNotEmpty()) {
                    item(key = "picker_inbox_hdr") {
                        PickerSectionHeader(title = "Inbox", icon = FocusIcons.Inbox)
                    }
                    item(key = "picker_inbox_group") {
                        PickerTaskGroupCard(
                            tasks = inboxList,
                            selectedTaskId = selectedTaskId,
                            onPick = { task ->
                                onSelectTask(task)
                                onDismiss()
                            },
                        )
                    }
                }

                if (todayList.isEmpty() && inboxList.isEmpty()) {
                    item(key = "picker_empty") {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier.padding(20.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = if (search.isBlank()) "No open tasks" else "No matching tasks",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = "Start a free focus session or add a task from Today.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PickerSectionHeader(
    title: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(16.dp),
        )
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium.copy(fontSize = 14.sp),
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun PickerTaskGroupCard(
    tasks: List<Task>,
    selectedTaskId: Long?,
    onPick: (Task) -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column {
            tasks.forEachIndexed { index, task ->
                val isSelected = selectedTaskId == task.id
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 50.dp)
                        .clickable { onPick(task) }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(18.dp)
                            .clip(CircleShape)
                            .background(
                                if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent
                            )
                            .border(
                                width = 1.5.dp,
                                color = if (isSelected) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.outline
                                },
                                shape = CircleShape,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (isSelected) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.onPrimary),
                            )
                        }
                    }
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = task.title,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.dp))
                    val durationDisplay = task.durationMin ?: (task.pomodoroTotalSeconds / 60)
                    Text(
                        text = "${durationDisplay}m",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Medium,
                        ),
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                if (index < tasks.lastIndex) {
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant,
                        modifier = Modifier.padding(start = 44.dp),
                    )
                }
            }
        }
    }
}

fun scheduleDisplayLabel(scheduledDate: Date?): String {
    if (scheduledDate == null) return "Inbox"
    val now = Date()
    if (TaskQueries.isSameDay(scheduledDate, now)) return "Today"
    val cal = Calendar.getInstance().apply {
        time = now
        add(Calendar.DAY_OF_YEAR, 1)
    }
    if (TaskQueries.isSameDay(scheduledDate, cal.time)) return "Tomorrow"
    return monthDayLabel(scheduledDate)
}
