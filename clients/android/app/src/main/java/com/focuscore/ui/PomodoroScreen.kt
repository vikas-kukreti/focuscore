package com.focuscore.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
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
    onOpenStats: () -> Unit,
    onShowToast: (String) -> Unit,
) {
    val tasks by viewModel.tasks
    val todayLoggedSeconds by viewModel.todayLoggedSeconds
    val todayPomoCount by viewModel.todayPomoCount
    val motionEnabled = rememberMotionEnabled()

    var showTaskPicker by remember { mutableStateOf(false) }
    var showTaskComposer by remember { mutableStateOf(false) }
    var overflowMenuOpen by remember { mutableStateOf(false) }
    var durationMenuOpen by remember { mutableStateOf(false) }
    var breakMenuOpen by remember { mutableStateOf(false) }
    var fullscreenFocus by remember { mutableStateOf(false) }

    val openCandidates = remember(tasks) { TaskQueries.pomodoroCandidates(tasks) }
    val active = timerState.taskId != 0L || timerState.taskTitle.isNotBlank()
    val running = timerState.isRunning
    val isBreak = active && timerState.phase == "break"
    val effectiveMode = if (active) timerState.mode else selectedMode
    val isStopwatch = effectiveMode == "stopwatch"

    val selectedTask = remember(tasks, openCandidates, selectedTaskId, timerState.taskId) {
        when {
            timerState.taskId > 0L -> tasks.firstOrNull { it.id == timerState.taskId }
            selectedTaskId != null -> openCandidates.firstOrNull { it.id == selectedTaskId }
            else -> openCandidates.firstOrNull()
        }
    }

    val accent = timerAccentColor(timerState, motionEnabled)
    val total = timerState.totalSeconds.coerceAtLeast(1)
    val targetFraction = when {
        !active -> 0f
        isStopwatch -> ((timerState.elapsedSeconds % 60L).toFloat() / 60f).coerceIn(0f, 1f)
        else -> (timerState.elapsedSeconds.toFloat() / total).coerceIn(0f, 1f)
    }
    val progress by animateFloatAsState(
        targetValue = targetFraction,
        animationSpec = tween(durationMillis = if (motionEnabled) 250 else 0, easing = LinearEasing),
        label = "pomo-ring-progress",
    )

    val clockText = when {
        timerState.isStarting -> timerState.startingSeconds.toString()
        isStopwatch -> formatClock(if (active) timerState.elapsedSeconds else 0L)
        active -> formatClock(timerState.remainingSeconds)
        else -> formatClock(selectedDurationSec.toLong())
    }

    val focusRowLabel = when {
        isBreak -> "Break"
        active && timerState.taskTitle.isNotBlank() -> timerState.taskTitle
        selectedTask != null -> selectedTask.title
        else -> "Focus"
    }

    val startFocus = {
        val target = selectedTask
        if (target != null) {
            val dur = if (selectedMode == "stopwatch") {
                0
            } else {
                target.durationMin?.times(60) ?: selectedDurationSec
            }
            pomodoro.start(target, dur, selectedMode)
        } else {
            pomodoro.startAdHoc(selectedDurationSec, selectedMode)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Top header: Pomo | Stopwatch tabs + Stats, Add, Overflow
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 680.dp)
                .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ModeTab(
                label = "Pomo",
                selected = effectiveMode == "pomodoro",
                enabled = !active,
                onClick = {
                    if (!active) {
                        pomodoro.selectSessionConfig("pomodoro", selectedDurationSec)
                    } else {
                        onShowToast("Stop the active timer to switch mode")
                    }
                },
            )
            Spacer(Modifier.width(20.dp))
            ModeTab(
                label = "Stopwatch",
                selected = effectiveMode == "stopwatch",
                enabled = !active,
                onClick = {
                    if (!active) {
                        pomodoro.selectSessionConfig("stopwatch", selectedDurationSec)
                    } else {
                        onShowToast("Stop the active timer to switch mode")
                    }
                },
            )

            Spacer(Modifier.weight(1f))

            IconButton(
                onClick = onOpenStats,
                modifier = Modifier.size(44.dp),
            ) {
                Icon(
                    imageVector = FocusIcons.Stats,
                    contentDescription = "Focus Statistics",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(21.dp),
                )
            }

            IconButton(
                onClick = { showTaskComposer = true },
                modifier = Modifier.size(44.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.Add,
                    contentDescription = "Add task",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(23.dp),
                )
            }

            Box {
                IconButton(
                    onClick = { overflowMenuOpen = true },
                    modifier = Modifier.size(44.dp),
                ) {
                    Icon(
                        imageVector = FocusIcons.MoreVert,
                        contentDescription = "Timer settings",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
                DropdownMenu(
                    expanded = overflowMenuOpen,
                    onDismissRequest = { overflowMenuOpen = false },
                ) {
                    listOf(15, 25, 45, 60).forEach { mins ->
                        val isCur = selectedMode == "pomodoro" && selectedDurationSec == mins * 60
                        DropdownMenuItem(
                            text = { Text("${mins}m Pomodoro") },
                            trailingIcon = if (isCur) {
                                { Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                            } else null,
                            enabled = !active,
                            onClick = {
                                overflowMenuOpen = false
                                pomodoro.selectSessionConfig("pomodoro", mins * 60)
                            },
                        )
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    listOf(0 to "No breaks", 5 * 60 to "5m break", 10 * 60 to "10m break").forEach { (sec, label) ->
                        val isCur = timerState.breakLengthSeconds == sec
                        DropdownMenuItem(
                            text = { Text(label) },
                            trailingIcon = if (isCur) {
                                { Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                            } else null,
                            enabled = !running && !timerState.isStarting,
                            onClick = {
                                overflowMenuOpen = false
                                pomodoro.setBreakLength(sec)
                            },
                        )
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    DropdownMenuItem(
                        text = { Text("Focus Statistics") },
                        onClick = {
                            overflowMenuOpen = false
                            onOpenStats()
                        },
                    )
                }
            }
        }

        Spacer(Modifier.weight(1f))
        Spacer(Modifier.height(16.dp))

        // Task selector row ("Focus >" or selected task title)
        Surface(
            onClick = {
                if (!active) {
                    showTaskPicker = true
                }
            },
            enabled = !active,
            shape = RoundedCornerShape(999.dp),
            color = Color.Transparent,
            modifier = Modifier
                .padding(horizontal = 24.dp)
                .heightIn(min = 44.dp),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = focusRowLabel,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Medium,
                    ),
                    color = if (active && !isBreak) {
                        MaterialTheme.colorScheme.onBackground
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 260.dp),
                )
                if (!active) {
                    Spacer(Modifier.width(2.dp))
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = "Choose task",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }

        Spacer(Modifier.height(18.dp))

        // Large circular progress ring & monospaced clock
        val ringTrack = MaterialTheme.colorScheme.outlineVariant
        val activeRingColor = if (active) accent else MaterialTheme.colorScheme.primary
        Box(
            modifier = Modifier
                .size(252.dp)
                .clip(CircleShape)
                .then(
                    if (running && !timerState.isStarting) {
                        Modifier.clickable(
                            onClickLabel = "Enter fullscreen timer",
                            onClick = { fullscreenFocus = true },
                        )
                    } else {
                        Modifier
                    }
                )
                .semantics {
                    contentDescription = "Timer $clockText"
                },
            contentAlignment = Alignment.Center,
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val stroke = 3.dp.toPx()
                val inset = stroke * 2f
                drawCircle(
                    color = ringTrack,
                    radius = size.minDimension / 2f - inset,
                    style = Stroke(width = stroke),
                )
                if (active && progress > 0f) {
                    drawArc(
                        color = activeRingColor,
                        startAngle = -90f,
                        sweepAngle = 360f * progress,
                        useCenter = false,
                        topLeft = androidx.compose.ui.geometry.Offset(inset, inset),
                        size = androidx.compose.ui.geometry.Size(
                            size.width - inset * 2f,
                            size.height - inset * 2f,
                        ),
                        style = Stroke(width = 3.5.dp.toPx(), cap = StrokeCap.Round),
                    )
                }
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                if (active || timerState.isStarting) {
                    Text(
                        text = timerStatusText(timerState),
                        style = MaterialTheme.typography.labelSmall.copy(
                            letterSpacing = 1.sp,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        color = accent,
                    )
                    Spacer(Modifier.height(6.dp))
                }
                Text(
                    text = clockText,
                    style = MaterialTheme.typography.headlineLarge.copy(
                        fontSize = 48.sp,
                        lineHeight = 54.sp,
                        fontWeight = FontWeight.Normal,
                    ),
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onBackground,
                )
            }
        }

        Spacer(Modifier.height(20.dp))

        // Compact non-cluttering session & break chips when idle
        if (!active && !timerState.isStarting) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (selectedMode == "pomodoro") {
                    Box {
                        Surface(
                            onClick = { durationMenuOpen = true },
                            shape = RoundedCornerShape(999.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier.heightIn(min = 36.dp),
                        ) {
                            Text(
                                text = "${selectedDurationSec / 60}m session",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            )
                        }
                        DropdownMenu(
                            expanded = durationMenuOpen,
                            onDismissRequest = { durationMenuOpen = false },
                        ) {
                            listOf(15, 25, 45, 60).forEach { mins ->
                                DropdownMenuItem(
                                    text = { Text("${mins}m Pomodoro") },
                                    onClick = {
                                        durationMenuOpen = false
                                        pomodoro.selectSessionConfig("pomodoro", mins * 60)
                                    },
                                )
                            }
                        }
                    }
                }

                Box {
                    Surface(
                        onClick = { breakMenuOpen = true },
                        shape = RoundedCornerShape(999.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.heightIn(min = 36.dp),
                    ) {
                        Text(
                            text = if (timerState.breakLengthSeconds == 0) {
                                "No breaks"
                            } else {
                                "${timerState.breakLengthSeconds / 60}m break"
                            },
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        )
                    }
                    DropdownMenu(
                        expanded = breakMenuOpen,
                        onDismissRequest = { breakMenuOpen = false },
                    ) {
                        listOf(0 to "No breaks", 5 * 60 to "5m break", 10 * 60 to "10m break").forEach { (sec, label) ->
                            DropdownMenuItem(
                                text = { Text(label) },
                                onClick = {
                                    breakMenuOpen = false
                                    pomodoro.setBreakLength(sec)
                                },
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(22.dp))
        } else {
            Spacer(Modifier.height(14.dp))
        }

        // Prominent Start / Pause / Resume / Stop controls
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            when {
                timerState.isStarting -> {
                    OutlinedButton(
                        onClick = {
                            pomodoro.reset()
                            onShowToast("Timer cancelled")
                        },
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 28.dp, vertical = 14.dp),
                        modifier = Modifier
                            .widthIn(min = 160.dp)
                            .heightIn(min = 48.dp),
                    ) {
                        Text("Cancel", style = MaterialTheme.typography.labelLarge)
                    }
                }
                running -> {
                    FilledTonalButton(
                        onClick = pomodoro::pause,
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 26.dp, vertical = 14.dp),
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text("Pause", style = MaterialTheme.typography.labelLarge)
                    }
                    OutlinedButton(
                        onClick = pomodoro::stop,
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 14.dp),
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text("Stop", style = MaterialTheme.typography.labelLarge)
                    }
                }
                active -> {
                    Button(
                        onClick = pomodoro::resume,
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                        ),
                        contentPadding = PaddingValues(horizontal = 28.dp, vertical = 14.dp),
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text("Resume", style = MaterialTheme.typography.labelLarge)
                    }
                    OutlinedButton(
                        onClick = {
                            pomodoro.reset()
                            onShowToast("Timer reset")
                        },
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 22.dp, vertical = 14.dp),
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text("Reset", style = MaterialTheme.typography.labelLarge)
                    }
                }
                else -> {
                    Button(
                        onClick = startFocus,
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                        ),
                        contentPadding = PaddingValues(horizontal = 36.dp, vertical = 14.dp),
                        modifier = Modifier
                            .widthIn(min = 180.dp)
                            .heightIn(min = 48.dp),
                    ) {
                        Text(
                            text = "Start",
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontSize = 16.sp,
                                fontWeight = FontWeight.SemiBold,
                            ),
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        // Today's summary (clickable -> opens Focus Statistics)
        val todayMins = todayLoggedSeconds / 60
        Text(
            text = "Today: $todayPomoCount Pomo · $todayMins min",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .clickable(onClick = onOpenStats)
                .padding(horizontal = 12.dp, vertical = 8.dp),
        )

        Spacer(Modifier.weight(1f))
    }

    if (showTaskPicker) {
        PomodoroTaskPickerSheet(
            tasks = tasks,
            selectedTaskId = selectedTask?.id,
            onDismiss = { showTaskPicker = false },
            onSelectTask = { picked ->
                onSelectTask(picked?.id)
            },
        )
    }

    if (showTaskComposer) {
        TaskComposerSheet(
            initialDate = Date(),
            onDismiss = { showTaskComposer = false },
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
                    onShowToast("Added “${title.take(24)}”")
                }
            },
        )
    }

    if (fullscreenFocus && running && !timerState.isStarting) {
        FullscreenClockDialog(
            clockText = clockText,
            onDismiss = { fullscreenFocus = false },
        )
    }
}

@Composable
private fun ModeTab(
    label: String,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(role = Role.Tab, onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.titleLarge.copy(
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
            ),
            color = when {
                selected -> MaterialTheme.colorScheme.onBackground
                enabled -> MaterialTheme.colorScheme.onSurfaceVariant
                else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
            },
        )
        Spacer(Modifier.height(4.dp))
        Box(
            modifier = Modifier
                .width(42.dp)
                .height(3.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(if (selected) MaterialTheme.colorScheme.primary else Color.Transparent),
        )
    }
}

@Composable
private fun FullscreenClockDialog(
    clockText: String,
    onDismiss: () -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        BackHandler(onBack = onDismiss)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClickLabel = "Exit fullscreen clock",
                    onClick = onDismiss,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = clockText,
                style = MaterialTheme.typography.headlineLarge.copy(
                    fontSize = 56.sp,
                    lineHeight = 64.sp,
                    fontWeight = FontWeight.Normal,
                ),
                fontFamily = FontFamily.Monospace,
                color = Color.White,
            )
        }
    }
}
