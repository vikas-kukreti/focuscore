package com.focuscore.ui

import android.provider.Settings as AndroidSettings
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.focuscore.model.RepeatRules
import com.focuscore.model.Task
import com.focuscore.model.TaskQueries
import com.focuscore.model.TimerUiState
import com.focuscore.ui.theme.FocusColors
import com.focuscore.viewmodel.SyncStatusUi
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun rememberMotionEnabled(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        runCatching {
            AndroidSettings.Global.getFloat(
                context.contentResolver,
                AndroidSettings.Global.ANIMATOR_DURATION_SCALE,
                1f,
            ) > 0f
        }.getOrDefault(true)
    }
}

@Composable
fun FocusMark(size: Dp) {
    val paper = MaterialTheme.colorScheme.onPrimary
    Canvas(modifier = Modifier.size(size)) {
        val corner = this.size.minDimension * 0.28f
        val tile = Brush.linearGradient(
            colors = listOf(Color(0xFF6F6CF2), Color(0xFF403DB4)),
            start = Offset.Zero,
            end = Offset(this.size.width, this.size.height),
        )
        drawRoundRect(
            brush = tile,
            cornerRadius = CornerRadius(corner, corner),
        )
        val stroke = (this.size.minDimension * 0.085f).coerceAtLeast(1.5f)
        val ringDiameter = this.size.minDimension * 0.52f
        val topLeft = Offset(
            (this.size.width - ringDiameter) / 2f,
            (this.size.height - ringDiameter) / 2f,
        )
        drawArc(
            color = paper,
            startAngle = -90f,
            sweepAngle = 260f,
            useCenter = false,
            topLeft = topLeft,
            size = Size(ringDiameter, ringDiameter),
            style = Stroke(width = stroke, cap = StrokeCap.Round),
        )
        drawCircle(
            color = paper,
            radius = this.size.minDimension * 0.065f,
        )
    }
}

@Composable
fun FocusFab(
    onClick: () -> Unit,
    contentDescription: String = "Add task",
    modifier: Modifier = Modifier,
) {
    FloatingActionButton(
        onClick = onClick,
        shape = CircleShape,
        containerColor = MaterialTheme.colorScheme.primary,
        contentColor = MaterialTheme.colorScheme.onPrimary,
        elevation = FloatingActionButtonDefaults.elevation(
            defaultElevation = 2.dp,
            pressedElevation = 4.dp,
        ),
        modifier = modifier
            .size(56.dp)
            .semantics { this.contentDescription = contentDescription },
    ) {
        Icon(
            imageVector = Icons.Filled.Add,
            contentDescription = null,
            modifier = Modifier.size(26.dp),
        )
    }
}

@Composable
fun StatusDot(color: Color, breathing: Boolean, motionEnabled: Boolean, size: Dp = 7.dp) {
    val alpha = if (breathing && motionEnabled) {
        val transition = rememberInfiniteTransition(label = "status-dot")
        val value by transition.animateFloat(
            initialValue = 0.40f,
            targetValue = 0.95f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1300),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "status-alpha",
        )
        value
    } else {
        0.95f
    }
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(color.copy(alpha = alpha)),
    )
}

@Composable
fun timerAccentColor(state: TimerUiState, motionEnabled: Boolean): Color {
    val active = state.taskId != 0L || state.taskTitle.isNotBlank()
    val running = state.isRunning
    val isBreak = state.phase == "break" && active
    val targetAccent = when {
        state.isStarting -> FocusColors.pauseAccent()
        running && isBreak -> FocusColors.breakAccent()
        running -> MaterialTheme.colorScheme.primary
        active -> FocusColors.pauseAccent()
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val accent by animateColorAsState(
        targetValue = targetAccent,
        animationSpec = tween(if (motionEnabled) 180 else 0),
        label = "timer-accent",
    )
    return accent
}

fun timerStatusText(state: TimerUiState): String {
    val active = state.taskId != 0L || state.taskTitle.isNotBlank()
    val running = state.isRunning
    val isBreak = state.phase == "break" && active
    val isStopwatch = state.mode == "stopwatch"
    return when {
        state.isStarting -> "GET READY"
        running && isBreak -> "BREAK"
        running && isStopwatch -> "STOPWATCH"
        running -> "FOCUSING"
        active && isBreak -> "BREAK PAUSED"
        active -> "PAUSED"
        else -> "READY"
    }
}

@Composable
fun CompactTimerChip(
    state: TimerUiState,
    selectedMode: String,
    selectedDurationSec: Int,
    motionEnabled: Boolean,
    onOpenPomodoro: () -> Unit,
    onToggleAction: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val active = state.taskId != 0L || state.taskTitle.isNotBlank()
    val running = state.isRunning
    val isBreak = state.phase == "break" && active
    val effectiveMode = if (active) state.mode else selectedMode
    val isStopwatch = effectiveMode == "stopwatch"
    val accent = timerAccentColor(state, motionEnabled)

    val clockText = when {
        state.isStarting -> "${state.startingSeconds}s"
        isStopwatch -> formatClock(if (active) state.elapsedSeconds else 0L)
        active -> formatClock(state.remainingSeconds)
        else -> formatClock(selectedDurationSec.toLong())
    }

    val actionIcon = when {
        state.isStarting -> Icons.Filled.Close
        running -> FocusIcons.Pause
        else -> Icons.Filled.PlayArrow
    }
    val actionLabel = when {
        state.isStarting -> "Cancel starting timer"
        running -> "Pause timer"
        active -> "Resume timer"
        else -> "Start focus"
    }

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            modifier = Modifier.padding(start = 10.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(onClick = onOpenPomodoro)
                    .padding(vertical = 3.dp, horizontal = 2.dp)
                    .semantics { contentDescription = "Timer $clockText. Open Pomodoro workspace." },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                StatusDot(
                    color = accent,
                    breathing = running,
                    motionEnabled = motionEnabled,
                    size = 6.dp,
                )
                Text(
                    text = clockText,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.SemiBold,
                    ),
                    color = if (active || state.isStarting) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 1,
                )
                if (active && !state.isStarting) {
                    val subtitle = if (isBreak) "Break" else state.taskTitle
                    if (subtitle.isNotBlank()) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isBreak) FocusColors.breakAccent() else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = 88.dp),
                        )
                    }
                }
            }

            Surface(
                onClick = onToggleAction,
                shape = RoundedCornerShape(7.dp),
                color = if (running && !state.isStarting) {
                    MaterialTheme.colorScheme.surfaceContainerHighest
                } else {
                    MaterialTheme.colorScheme.primaryContainer
                },
                modifier = Modifier
                    .size(28.dp)
                    .semantics { contentDescription = actionLabel },
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = actionIcon,
                        contentDescription = null,
                        tint = if (running && !state.isStarting) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        },
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
        }
    }
}

@Composable
fun BreakChips(selected: Int, enabled: Boolean, onSelect: (Int) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf(0 to "Off", 5 * 60 to "5m", 10 * 60 to "10m").forEach { (seconds, label) ->
            val isSelected = selected == seconds
            Surface(
                selected = isSelected,
                onClick = { onSelect(seconds) },
                enabled = enabled,
                shape = RoundedCornerShape(8.dp),
                color = if (isSelected) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHigh
                },
                modifier = Modifier.semantics {
                    contentDescription = if (seconds == 0) "No breaks" else "${seconds / 60}-minute break"
                    stateDescription = if (isSelected) "Selected" else "Not selected"
                },
            ) {
                Text(
                    text = label,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = if (isSelected) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
        }
    }
}

@Composable
fun InlineQuickAdd(
    value: String,
    onValueChange: (String) -> Unit,
    repeatRule: String,
    onCycleRepeat: () -> Unit,
    onSubmit: () -> Unit,
    placeholder: String = "What do you want to focus on?",
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            modifier = Modifier.padding(start = 14.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Filled.Add,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp),
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 10.dp, vertical = 12.dp),
            ) {
                if (value.isEmpty()) {
                    Text(
                        text = placeholder,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                        color = MaterialTheme.colorScheme.onSurface,
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { onSubmit() }),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Surface(
                onClick = onCycleRepeat,
                shape = RoundedCornerShape(8.dp),
                color = if (repeatRule == RepeatRules.NONE) {
                    MaterialTheme.colorScheme.surfaceContainerHigh
                } else {
                    MaterialTheme.colorScheme.primaryContainer
                },
                modifier = Modifier.semantics {
                    contentDescription = "Repeat rule ${RepeatRules.quickLabel(repeatRule)}. Tap to cycle."
                },
            ) {
                Text(
                    text = RepeatRules.quickLabel(repeatRule),
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (repeatRule == RepeatRules.NONE) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    },
                )
            }
            if (value.isNotBlank()) {
                Spacer(Modifier.width(6.dp))
                Surface(
                    onClick = onSubmit,
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.primary,
                ) {
                    Text(
                        text = "Add",
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                }
            }
        }
    }
}

@Composable
fun FocusCheckbox(
    checked: Boolean,
    motionEnabled: Boolean,
    onToggle: () -> Unit,
) {
    val progress by animateFloatAsState(
        targetValue = if (checked) 1f else 0f,
        animationSpec = tween(durationMillis = if (motionEnabled) 180 else 0),
        label = "check-stroke",
    )
    val primary = MaterialTheme.colorScheme.primary
    val onPrimary = MaterialTheme.colorScheme.onPrimary
    val border = MaterialTheme.colorScheme.outline

    Box(
        modifier = Modifier
            .size(44.dp)
            .clickable(role = Role.Checkbox, onClick = onToggle)
            .semantics {
                stateDescription = if (checked) "Completed" else "Not completed"
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.size(19.dp)) {
            val radius = 5.dp.toPx()
            if (progress > 0.05f) {
                drawRoundRect(
                    color = primary.copy(alpha = progress.coerceIn(0f, 1f)),
                    cornerRadius = CornerRadius(radius, radius),
                )
            }
            drawRoundRect(
                color = if (checked) primary else border,
                cornerRadius = CornerRadius(radius, radius),
                style = Stroke(width = 1.6.dp.toPx()),
            )
            if (progress > 0.05f) {
                val fullPath = Path().apply {
                    moveTo(size.width * 0.22f, size.height * 0.52f)
                    lineTo(size.width * 0.43f, size.height * 0.72f)
                    lineTo(size.width * 0.78f, size.height * 0.29f)
                }
                val outPath = Path()
                val measure = PathMeasure()
                measure.setPath(fullPath, false)
                measure.getSegment(0f, measure.length * progress, outPath, true)
                drawPath(
                    path = outPath,
                    color = onPrimary,
                    style = Stroke(
                        width = 2.dp.toPx(),
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round,
                    ),
                )
            }
        }
    }
}

fun groupedRowShape(index: Int, count: Int): Shape = when {
    count <= 1 -> RoundedCornerShape(16.dp)
    index == 0 -> RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp)
    index == count - 1 -> RoundedCornerShape(bottomStart = 16.dp, bottomEnd = 16.dp)
    else -> RoundedCornerShape(0.dp)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TaskRow(
    modifier: Modifier = Modifier,
    task: Task,
    subtaskCounts: Pair<Int, Int>?,
    isFocusing: Boolean,
    isSelected: Boolean,
    motionEnabled: Boolean,
    showOverdueDate: Boolean = false,
    showScheduledDate: Boolean = false,
    loggedSeconds: Int = 0,
    shape: Shape = RoundedCornerShape(16.dp),
    showTopDivider: Boolean = false,
    showCardContainer: Boolean = true,
    onToggle: () -> Unit,
    onOpen: () -> Unit,
    onStartFocus: () -> Unit,
    onSchedule: (() -> Unit)? = null,
    onRepeat: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null,
) {
    var menuExpanded by remember { mutableStateOf(false) }

    val isOverdue = showOverdueDate && !task.done && TaskQueries.isOverdue(task)
    val dateMeta = when {
        isOverdue && task.scheduledDate != null -> "Overdue · ${monthDayLabel(task.scheduledDate)}"
        showScheduledDate && task.scheduledDate != null -> monthDayLabel(task.scheduledDate)
        showScheduledDate -> "Inbox"
        else -> null
    }
    val timeDurationMeta = remember(task.scheduledTimeMin, task.durationMin) {
        val timePart = task.scheduledTimeMin?.let { formatTimeMin(it) }
        val durationPart = task.durationMin?.let { "${it}m" }
        listOfNotNull(timePart, durationPart).joinToString(" · ").takeIf { it.isNotEmpty() }
    }
    val hasReminder = task.scheduledDate != null && task.reminderEnabled && task.reminderTimeMin != null
    val hasSubtasks = subtaskCounts != null && subtaskCounts.second > 0
    val hasRepeat = task.repeatRule != RepeatRules.NONE
    val notesSnippet = task.notes.replace('\n', ' ').trim()
    val hasMetadata = dateMeta != null ||
        timeDurationMeta != null ||
        hasReminder ||
        hasRepeat ||
        hasSubtasks ||
        notesSnippet.isNotEmpty()

    val bgColor = when {
        isFocusing -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f)
        isSelected -> MaterialTheme.colorScheme.surfaceContainerHigh
        showCardContainer -> MaterialTheme.colorScheme.surfaceContainerLow
        else -> Color.Transparent
    }

    val rowContent: @Composable () -> Unit = {
        Column {
            if (showTopDivider) {
                HorizontalDivider(
                    thickness = 0.5.dp,
                    color = MaterialTheme.colorScheme.outlineVariant,
                    modifier = Modifier.padding(start = 54.dp, end = 14.dp),
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(bgColor)
                    .clickable(onClick = onOpen)
                    .padding(start = 6.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (isFocusing || isSelected) {
                    Box(
                        modifier = Modifier
                            .width(3.dp)
                            .height(24.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(
                                if (isFocusing) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.outline
                            ),
                    )
                } else {
                    Spacer(Modifier.width(3.dp))
                }

                FocusCheckbox(
                    checked = task.done,
                    motionEnabled = motionEnabled,
                    onToggle = onToggle,
                )

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 4.dp, vertical = 2.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = task.title,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium,
                        ),
                        textDecoration = if (task.done) TextDecoration.LineThrough else null,
                        color = if (task.done) {
                            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (hasMetadata) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            if (dateMeta != null) {
                                Text(
                                    text = dateMeta,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isOverdue) {
                                        FocusColors.errorAccent()
                                    } else {
                                        MaterialTheme.colorScheme.primary
                                    },
                                    maxLines = 1,
                                )
                            }
                            if (timeDurationMeta != null) {
                                Text(
                                    text = timeDurationMeta,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontFamily = FontFamily.Monospace,
                                    ),
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                )
                            }
                            if (hasReminder) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Icon(
                                        imageVector = FocusIcons.Bell,
                                        contentDescription = "Reminder set",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(12.dp),
                                    )
                                    val remLabel = task.reminderTimeMin?.let { formatTimeMin(it) }
                                    if (remLabel != null) {
                                        Text(
                                            text = remLabel,
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontFamily = FontFamily.Monospace,
                                            ),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                        )
                                    }
                                }
                            }
                            if (hasRepeat) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                                ) {
                                    Icon(
                                        imageVector = FocusIcons.Repeat,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(12.dp),
                                    )
                                    Text(
                                        text = RepeatRules.summary(task),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            if (hasSubtasks) {
                                Text(
                                    text = "${subtaskCounts!!.first}/${subtaskCounts.second}",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontFamily = FontFamily.Monospace,
                                    ),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                )
                            }
                            if (notesSnippet.isNotEmpty()) {
                                Text(
                                    text = notesSnippet,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }

                if (loggedSeconds >= 60) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.padding(end = 2.dp),
                    ) {
                        Text(
                            text = "${loggedSeconds / 60}m",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }

                if (!task.done) {
                    IconButton(
                        onClick = onStartFocus,
                        modifier = Modifier.size(44.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Filled.PlayArrow,
                                contentDescription = "Start focus on ${task.title}",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }

                Box {
                    IconButton(
                        onClick = { menuExpanded = true },
                        modifier = Modifier.size(44.dp),
                    ) {
                        Icon(
                            imageVector = FocusIcons.MoreVert,
                            contentDescription = "More actions for ${task.title}",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false },
                    ) {
                        if (!task.done) {
                            DropdownMenuItem(
                                text = { Text("Start focus") },
                                onClick = {
                                    menuExpanded = false
                                    onStartFocus()
                                },
                            )
                        }
                        if (onSchedule != null) {
                            DropdownMenuItem(
                                text = { Text("Schedule…") },
                                onClick = {
                                    menuExpanded = false
                                    onSchedule()
                                },
                            )
                        }
                        if (onRepeat != null) {
                            DropdownMenuItem(
                                text = { Text("Repeat…") },
                                onClick = {
                                    menuExpanded = false
                                    onRepeat()
                                },
                            )
                        }
                        DropdownMenuItem(
                            text = { Text("Edit details") },
                            onClick = {
                                menuExpanded = false
                                onOpen()
                            },
                        )
                        if (onDelete != null) {
                            DropdownMenuItem(
                                text = { Text("Delete", color = FocusColors.errorAccent()) },
                                onClick = {
                                    menuExpanded = false
                                    onDelete()
                                },
                            )
                        }
                    }
                }
            }
        }
    }

    if (showCardContainer) {
        Surface(
            modifier = modifier.fillMaxWidth(),
            shape = shape,
            color = bgColor,
        ) {
            rowContent()
        }
    } else {
        Box(modifier = modifier.fillMaxWidth()) {
            rowContent()
        }
    }
}

@Composable
fun HeaderBlock(eyebrow: String, title: String, subtitle: String) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = eyebrow.uppercase(Locale.getDefault()),
            style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.7.sp),
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Spacer(Modifier.height(3.dp))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
fun syncDotColor(syncUi: SyncStatusUi): Color = when (syncUi.status) {
    "synced" -> FocusColors.successAccent()
    "syncing", "not_synced" -> FocusColors.pauseAccent()
    "error" -> FocusColors.errorAccent()
    else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
}

fun syncStatusSummary(syncUi: SyncStatusUi): String = when (syncUi.status) {
    "synced" -> if (syncUi.lastSyncedAt > 0L) "Synced ${relativeTime(syncUi.lastSyncedAt)}" else "Synced"
    "syncing" -> "Syncing…"
    "error" -> "Sync error · tasks stay local."
    "not_synced" -> "Sync configured · not synced yet."
    else -> "Stored locally on this phone."
}

fun formatClock(seconds: Long): String {
    val safe = seconds.coerceAtLeast(0)
    return String.format(Locale.getDefault(), "%02d:%02d", safe / 60, safe % 60)
}

fun shortTodayLabel(): String =
    SimpleDateFormat("EEE, MMM d", Locale.getDefault()).format(Date())

fun shortDateLabel(date: Date): String =
    SimpleDateFormat("EEE, MMM d", Locale.getDefault()).format(date)

fun monthDayLabel(date: Date): String =
    SimpleDateFormat("MMM d", Locale.getDefault()).format(date)

fun relativeTime(epochMs: Long): String {
    val sec = ((System.currentTimeMillis() - epochMs) / 1000L).coerceAtLeast(0)
    return when {
        sec < 45 -> "just now"
        sec < 3600 -> "${(sec / 60).coerceAtLeast(1)}m ago"
        sec < 86400 -> "${sec / 3600}h ago"
        else -> "${sec / 86400}d ago"
    }
}
