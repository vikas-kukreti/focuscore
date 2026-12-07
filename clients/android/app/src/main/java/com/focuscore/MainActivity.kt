package com.focuscore

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings as AndroidSettings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.focuscore.data.TimerStore
import com.focuscore.model.RepeatRules
import com.focuscore.model.Task
import com.focuscore.model.TimeboxSlot
import com.focuscore.model.TimerUiState
import com.focuscore.ui.theme.FocusColors
import com.focuscore.ui.theme.FocusCoreTheme
import com.focuscore.viewmodel.Celebration
import com.focuscore.viewmodel.PomodoroViewModel
import com.focuscore.viewmodel.SyncStatusUi
import com.focuscore.viewmodel.TimeboxViewModel
import com.focuscore.viewmodel.TodayViewModel
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class MainActivity : ComponentActivity() {
    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }
    private var pendingCelebration by mutableStateOf<String?>(null)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        pendingCelebration = intent.getStringExtra(FocusService.EXTRA_CELEBRATION)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        pendingCelebration = intent.getStringExtra(FocusService.EXTRA_CELEBRATION)
        com.focuscore.core.FocusCoreClient.init()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        setContent {
            val darkTheme = isSystemInDarkTheme()
            val view = LocalView.current
            SideEffect {
                val window = (view.context as Activity).window
                WindowCompat.getInsetsController(window, view).apply {
                    isAppearanceLightStatusBars = !darkTheme
                    isAppearanceLightNavigationBars = !darkTheme
                }
            }
            FocusCoreApp(pendingCelebration)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        com.focuscore.core.FocusCoreClient.close()
    }
}

private const val ROUTE_TODAY = "today"
private const val ROUTE_TIMEBOX = "timebox"
private const val ROUTE_SETTINGS = "settings"
private const val ROUTE_TASK_DETAIL = "task_detail"

private enum class TaskScope(val label: String) {
    Today("Today"),
    All("All"),
}

@Composable
fun FocusCoreApp(initialCelebration: String? = null) {
    val navController = rememberNavController()
    val todayViewModel: TodayViewModel = viewModel()
    val pomodoroViewModel: PomodoroViewModel = viewModel()
    val timerState by pomodoroViewModel.uiState
    val celebration by pomodoroViewModel.celebration
    val selectedMode by pomodoroViewModel.selectedMode
    val selectedDurationSec by pomodoroViewModel.selectedDurationSeconds
    val syncUi by pomodoroViewModel.syncUi
    val dataRevision by pomodoroViewModel.dataRevision
    val backStackEntry by navController.currentBackStackEntryAsState()
    val route = backStackEntry?.destination?.route
    val motionEnabled = rememberMotionEnabled()

    var toastMessage by remember { mutableStateOf<String?>(null) }
    var toastSeq by remember { mutableIntStateOf(0) }
    val showToast: (String) -> Unit = { msg ->
        toastMessage = msg
        toastSeq += 1
    }

    LaunchedEffect(toastSeq) {
        if (toastMessage != null) {
            delay(2500)
            toastMessage = null
        }
    }

    LaunchedEffect(dataRevision) {
        if (dataRevision > 0) {
            todayViewModel.reloadFromStore()
        }
    }

    LaunchedEffect(initialCelebration) {
        if (initialCelebration != null) {
            pomodoroViewModel.showCelebration(initialCelebration)
        }
    }

    FocusCoreTheme {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .onPreviewKeyEvent { ev ->
                    if (ev.type == KeyEventType.KeyDown && ev.key == Key.Escape) {
                        when {
                            celebration != null -> {
                                pomodoroViewModel.dismissCelebration()
                                true
                            }
                            timerState.isStarting -> {
                                pomodoroViewModel.reset()
                                true
                            }
                            else -> false
                        }
                    } else {
                        false
                    }
                },
        ) {
            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
            ) { innerPadding ->
                NavHost(
                    navController = navController,
                    startDestination = ROUTE_TODAY,
                    enterTransition = {
                        if (motionEnabled) fadeIn(tween(180)) else fadeIn(tween(0))
                    },
                    exitTransition = {
                        if (motionEnabled) fadeOut(tween(140)) else fadeOut(tween(0))
                    },
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                ) {
                    composable(ROUTE_TODAY) {
                        TodayScreen(
                            navController = navController,
                            viewModel = todayViewModel,
                            pomodoro = pomodoroViewModel,
                            timerState = timerState,
                            selectedMode = selectedMode,
                            selectedDurationSec = selectedDurationSec,
                            syncUi = syncUi,
                            onShowToast = showToast,
                            onOpenTimebox = {
                                if (route != ROUTE_TIMEBOX) {
                                    navController.navigate(ROUTE_TIMEBOX) { launchSingleTop = true }
                                }
                            },
                            onOpenSettings = {
                                if (route != ROUTE_SETTINGS) {
                                    navController.navigate(ROUTE_SETTINGS) { launchSingleTop = true }
                                }
                            },
                        )
                    }
                    composable("$ROUTE_TASK_DETAIL/{taskId}") { entry ->
                        val taskId = entry.arguments?.getString("taskId")?.toLongOrNull() ?: 0L
                        TaskDetailScreen(
                            taskId = taskId,
                            navController = navController,
                            viewModel = todayViewModel,
                            pomodoro = pomodoroViewModel,
                            onShowToast = showToast,
                        )
                    }
                    composable(ROUTE_TIMEBOX) {
                        TimeboxScreen(
                            todayViewModel = todayViewModel,
                            onShowToast = showToast,
                            onBack = { navController.popBackStack() },
                        )
                    }
                    composable(ROUTE_SETTINGS) {
                        SettingsScreen(
                            pomodoro = pomodoroViewModel,
                            syncUi = syncUi,
                            onShowToast = showToast,
                            onBack = { navController.popBackStack() },
                        )
                    }
                }
            }

            if (timerState.isStarting) {
                StartingOverlay(
                    state = timerState,
                    motionEnabled = motionEnabled,
                    onCancel = pomodoroViewModel::reset,
                )
            }
            celebration?.let { moment ->
                CelebrationOverlay(
                    moment = moment,
                    motionEnabled = motionEnabled,
                    onDismiss = pomodoroViewModel::dismissCelebration,
                )
            }

            AnimatedVisibility(
                visible = toastMessage != null,
                enter = if (motionEnabled) {
                    fadeIn(tween(180)) + slideInVertically(tween(180)) { 12 }
                } else {
                    fadeIn(tween(0))
                },
                exit = if (motionEnabled) {
                    fadeOut(tween(140)) + slideOutVertically(tween(140)) { 12 }
                } else {
                    fadeOut(tween(0))
                },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 20.dp, vertical = 28.dp),
            ) {
                toastMessage?.let { msg ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        shadowElevation = 4.dp,
                    ) {
                        Text(
                            text = msg,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Main screen
// ---------------------------------------------------------------------------

@Composable
fun TodayScreen(
    navController: NavController,
    viewModel: TodayViewModel,
    pomodoro: PomodoroViewModel,
    timerState: TimerUiState,
    selectedMode: String,
    selectedDurationSec: Int,
    syncUi: SyncStatusUi,
    onShowToast: (String) -> Unit,
    onOpenTimebox: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val focusManager = LocalFocusManager.current
    val tasks by viewModel.tasks
    val todayLoggedSeconds by viewModel.todayLoggedSeconds
    val motionEnabled = rememberMotionEnabled()
    var scope by remember { mutableStateOf(TaskScope.Today) }
    var quickAddTitle by remember { mutableStateOf("") }
    var quickAddRepeat by remember { mutableStateOf(RepeatRules.NONE) }
    var selectedTaskId by remember { mutableStateOf<Long?>(null) }

    val topLevelTasks = remember(tasks) { tasks.filter { it.parentId == null } }
    val subtaskCounts = remember(tasks) {
        tasks.filter { it.parentId != null }
            .groupBy { it.parentId!! }
            .mapValues { (_, list) -> list.count { it.done } to list.size }
    }

    val visibleTasks = remember(topLevelTasks, scope) {
        val filtered = when (scope) {
            TaskScope.Today -> topLevelTasks.filter { it.scheduledDate == null || isToday(it.scheduledDate) }
            TaskScope.All -> topLevelTasks
        }
        filtered.sortedWith(
            compareBy<Task> { it.done }
                .thenBy { it.sortOrder }
                .thenBy { it.title.lowercase(Locale.getDefault()) }
        )
    }
    val openCount = visibleTasks.count { !it.done }
    val selectedTask = topLevelTasks.firstOrNull { it.id == selectedTaskId && !it.done }
        ?: visibleTasks.firstOrNull { !it.done }
    val todayFocusedMinutes = todayLoggedSeconds / 60

    val submitQuickAdd = {
        val title = quickAddTitle.trim()
        if (title.isNotEmpty()) {
            val added = viewModel.quickAdd(
                title = title,
                repeatRule = quickAddRepeat,
                scheduledDate = if (scope == TaskScope.Today) Date() else null,
            )
            if (added != null) {
                selectedTaskId = added.id
                onShowToast("Added “${title.take(24)}${if (title.length > 24) "…" else ""}”")
            }
            quickAddTitle = ""
            quickAddRepeat = RepeatRules.NONE
            focusManager.clearFocus()
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 44.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            FocusTopBar(
                date = shortTodayLabel(),
                focusedMinutesToday = todayFocusedMinutes,
                onOpenTimebox = onOpenTimebox,
                onOpenSettings = onOpenSettings,
            )
        }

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
            )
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
            )
        }

        item {
            ScopeToggle(
                scope = scope,
                openCount = openCount,
                motionEnabled = motionEnabled,
                onSelect = { scope = it },
            )
        }

        if (visibleTasks.isEmpty()) {
            item {
                EmptyListState(scope, hasTasksElsewhere = topLevelTasks.isNotEmpty())
            }
        } else {
            items(visibleTasks, key = { it.id }) { task ->
                val counts = subtaskCounts[task.id]
                TaskRow(
                    modifier = if (motionEnabled) Modifier.animateItem() else Modifier,
                    task = task,
                    subtaskCounts = counts,
                    isFocusing = timerState.taskId == task.id,
                    isSelected = selectedTaskId == task.id,
                    motionEnabled = motionEnabled,
                    onToggle = {
                        val repeating = task.repeatRule != RepeatRules.NONE && !task.done
                        val updated = viewModel.toggleDone(task)
                        if (repeating) {
                            onShowToast(RepeatRules.advanceLabel(updated?.scheduledDate))
                        }
                    },
                    onOpen = {
                        selectedTaskId = task.id
                        navController.navigate("$ROUTE_TASK_DETAIL/${task.id}")
                    },
                    onStartFocus = {
                        selectedTaskId = task.id
                        val dur = if (selectedMode == "stopwatch") 0 else task.pomodoroTotalSeconds
                        pomodoro.start(task, dur, selectedMode)
                    },
                )
            }
        }

        item {
            FocusFooter(
                syncUi = syncUi,
                onOpenSettings = onOpenSettings,
                onOpenTimebox = onOpenTimebox,
            )
        }
    }
}

@Composable
private fun FocusTopBar(
    date: String,
    focusedMinutesToday: Int,
    onOpenTimebox: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FocusMark(size = 26.dp)
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "FocusCore",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Text(
                text = if (focusedMinutesToday > 0) "$date · ${focusedMinutesToday}m focused" else date,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        TopBarAction(Icons.Filled.DateRange, "Timebox", onOpenTimebox)
        Spacer(Modifier.width(4.dp))
        TopBarAction(Icons.Filled.Settings, "Settings", onOpenSettings)
    }
}

@Composable
private fun FocusMark(size: androidx.compose.ui.unit.Dp) {
    val primary = MaterialTheme.colorScheme.primary
    val paper = Color(0xFFF6F5F2)
    Canvas(modifier = Modifier.size(size)) {
        val corner = this.size.minDimension * 0.28f
        drawRoundRect(
            color = primary,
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
            size = androidx.compose.ui.geometry.Size(ringDiameter, ringDiameter),
            style = Stroke(width = stroke, cap = StrokeCap.Round),
        )
        drawCircle(
            color = paper,
            radius = this.size.minDimension * 0.065f,
        )
    }
}

@Composable
private fun TopBarAction(icon: ImageVector, label: String, onClick: () -> Unit) {
    IconButton(
        onClick = onClick,
        modifier = Modifier.size(44.dp),
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(9.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun FocusCard(
    state: TimerUiState,
    selectedTask: Task?,
    selectedMode: String,
    selectedDurationSec: Int,
    motionEnabled: Boolean,
    onSelectConfig: (String, Int) -> Unit,
    onStart: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onStop: () -> Unit,
    onReset: () -> Unit,
    onBreakLength: (Int) -> Unit,
) {
    val active = state.taskId != 0L || state.taskTitle.isNotBlank()
    val running = state.isRunning
    val isBreak = state.phase == "break" && active
    val isStopwatch = (if (active) state.mode else selectedMode) == "stopwatch"
    var modeMenuOpen by remember { mutableStateOf(false) }

    val status = when {
        state.isStarting -> "GET READY"
        running && isBreak -> "BREAK"
        running && isStopwatch -> "STOPWATCH"
        running -> "FOCUSING"
        active && isBreak -> "BREAK PAUSED"
        active -> "PAUSED"
        else -> "READY"
    }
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
        label = "focus-accent",
    )
    val taskLabel = when {
        isBreak -> "Take a break"
        state.taskTitle.isNotBlank() -> state.taskTitle
        selectedTask != null -> selectedTask.title
        else -> "No active task"
    }
    val total = state.totalSeconds.coerceAtLeast(1)
    val targetFraction = when {
        !active -> 0f
        isStopwatch -> 0f
        else -> (state.elapsedSeconds.toFloat() / total).coerceIn(0f, 1f)
    }
    val fraction by animateFloatAsState(
        targetValue = targetFraction,
        animationSpec = tween(durationMillis = if (motionEnabled) 300 else 0, easing = LinearEasing),
        label = "focus-progress",
    )
    val clock = when {
        state.isStarting -> state.startingSeconds.toString()
        isStopwatch -> formatClock(if (active) state.elapsedSeconds else 0L)
        active -> formatClock(state.remainingSeconds)
        else -> formatClock(selectedDurationSec.toLong())
    }

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                StatusDot(color = accent, breathing = running, motionEnabled = motionEnabled)
                Spacer(Modifier.width(6.dp))
                Text(
                    text = status,
                    style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.8.sp),
                    color = accent,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.weight(1f))
                BreakChips(
                    selected = state.breakLengthSeconds,
                    enabled = !running && !state.isStarting,
                    onSelect = onBreakLength,
                )
            }

            Text(
                text = taskLabel,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )

            Row(verticalAlignment = Alignment.Bottom) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = clock,
                        style = MaterialTheme.typography.headlineLarge,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        color = if (!active) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                    )
                    if (!active) {
                        Box {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier
                                    .padding(top = 4.dp)
                                    .clickable { modeMenuOpen = true }
                                    .semantics {
                                        contentDescription = "Session mode and length"
                                    },
                            ) {
                                Text(
                                    text = if (selectedMode == "stopwatch") "Stopwatch ▾" else "${selectedDurationSec / 60}m Pomodoro ▾",
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            DropdownMenu(
                                expanded = modeMenuOpen,
                                onDismissRequest = { modeMenuOpen = false },
                            ) {
                                listOf(15, 25, 45, 60).forEach { mins ->
                                    DropdownMenuItem(
                                        text = { Text("${mins}m Pomodoro") },
                                        onClick = {
                                            modeMenuOpen = false
                                            onSelectConfig("pomodoro", mins * 60)
                                        },
                                    )
                                }
                                DropdownMenuItem(
                                    text = { Text("Stopwatch (open-ended)") },
                                    onClick = {
                                        modeMenuOpen = false
                                        onSelectConfig("stopwatch", selectedDurationSec)
                                    },
                                )
                            }
                        }
                    }
                }
                when {
                    running -> {
                        FilledTonalButton(
                            onClick = onPause,
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        ) { Text("Pause") }
                        Spacer(Modifier.width(6.dp))
                        OutlinedButton(
                            onClick = onStop,
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        ) { Text("Stop") }
                    }
                    active -> {
                        Button(
                            onClick = onResume,
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        ) { Text("Resume") }
                        Spacer(Modifier.width(6.dp))
                        OutlinedButton(
                            onClick = onReset,
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        ) { Text("Reset") }
                    }
                    else -> {
                        Button(
                            onClick = onStart,
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp),
                        ) { Text("Start") }
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(fraction)
                        .height(3.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(accent),
                )
            }
        }
    }
}

@Composable
private fun StatusDot(color: Color, breathing: Boolean, motionEnabled: Boolean) {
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
            .size(7.dp)
            .clip(CircleShape)
            .background(color.copy(alpha = alpha)),
    )
}

@Composable
private fun rememberMotionEnabled(): Boolean {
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
private fun BreakChips(selected: Int, enabled: Boolean, onSelect: (Int) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        listOf(0 to "Off", 5 * 60 to "5m", 10 * 60 to "10m").forEach { (seconds, label) ->
            val isSelected = selected == seconds
            Surface(
                shape = RoundedCornerShape(7.dp),
                color = if (isSelected) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceVariant
                },
                modifier = Modifier
                    .clickable(enabled = enabled, role = Role.RadioButton) { onSelect(seconds) }
                    .semantics {
                        contentDescription = if (seconds == 0) "No breaks" else "${seconds / 60}-minute break"
                        stateDescription = if (isSelected) "Selected" else "Not selected"
                    },
            ) {
                Text(
                    text = label,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.labelSmall,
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
private fun InlineQuickAdd(
    value: String,
    onValueChange: (String) -> Unit,
    repeatRule: String,
    onCycleRepeat: () -> Unit,
    onSubmit: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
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
                    .padding(horizontal = 8.dp, vertical = 10.dp),
            ) {
                if (value.isEmpty()) {
                    Text(
                        text = "What do you want to focus on?",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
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
                shape = RoundedCornerShape(6.dp),
                color = if (repeatRule == RepeatRules.NONE) {
                    MaterialTheme.colorScheme.surfaceVariant
                } else {
                    MaterialTheme.colorScheme.primaryContainer
                },
                modifier = Modifier
                    .clickable(onClick = onCycleRepeat)
                    .semantics {
                        contentDescription = "Repeat rule ${RepeatRules.quickLabel(repeatRule)}. Tap to cycle."
                    },
            ) {
                Text(
                    text = RepeatRules.quickLabel(repeatRule),
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (repeatRule == RepeatRules.NONE) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    },
                )
            }
            if (value.isNotBlank()) {
                Spacer(Modifier.width(4.dp))
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.clickable(onClick = onSubmit),
                ) {
                    Text(
                        text = "Add",
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                }
            }
        }
    }
}

@Composable
private fun ScopeToggle(
    scope: TaskScope,
    openCount: Int,
    motionEnabled: Boolean,
    onSelect: (TaskScope) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
        ) {
            Row(
                modifier = Modifier.padding(2.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                TaskScope.entries.forEach { item ->
                    val selected = scope == item
                    val bg by animateColorAsState(
                        targetValue = if (selected) MaterialTheme.colorScheme.surface else Color.Transparent,
                        animationSpec = tween(if (motionEnabled) 150 else 0),
                        label = "scope-bg",
                    )
                    Surface(
                        shape = RoundedCornerShape(9.dp),
                        color = bg,
                        modifier = Modifier.clickable { onSelect(item) },
                    ) {
                        Text(
                            text = item.label,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                            style = MaterialTheme.typography.labelLarge,
                            color = if (selected) {
                                MaterialTheme.colorScheme.onSurface
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                }
            }
        }
        Spacer(Modifier.weight(1f))
        Text(
            text = "$openCount open",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun FocusCheckbox(
    checked: Boolean,
    motionEnabled: Boolean,
    onToggle: () -> Unit,
) {
    val progress by animateFloatAsState(
        targetValue = if (checked) 1f else 0f,
        animationSpec = tween(durationMillis = if (motionEnabled) 200 else 0),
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
        Canvas(modifier = Modifier.size(18.dp)) {
            val radius = 4.dp.toPx()
            if (progress > 0.05f) {
                drawRoundRect(
                    color = primary.copy(alpha = progress.coerceIn(0f, 1f)),
                    cornerRadius = CornerRadius(radius, radius),
                )
            }
            drawRoundRect(
                color = if (checked) primary else border,
                cornerRadius = CornerRadius(radius, radius),
                style = Stroke(width = 1.5.dp.toPx()),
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

@Composable
private fun TaskRow(
    modifier: Modifier = Modifier,
    task: Task,
    subtaskCounts: Pair<Int, Int>?,
    isFocusing: Boolean,
    isSelected: Boolean,
    motionEnabled: Boolean,
    onToggle: () -> Unit,
    onOpen: () -> Unit,
    onStartFocus: () -> Unit,
) {
    val meta = buildList {
        task.timeboxAt?.let {
            val dur = if (task.timeboxMinutes > 0) " · ${task.timeboxMinutes}m" else ""
            add(formatTime(it) + dur)
        }
        if (task.repeatRule != RepeatRules.NONE) add(RepeatRules.badge(task.repeatRule))
        if (subtaskCounts != null && subtaskCounts.second > 0) {
            add("${subtaskCounts.first}/${subtaskCounts.second}")
        }
        if (task.notes.isNotBlank()) add(task.notes.replace('\n', ' ').trim())
    }.joinToString(" · ")

    val highlighted = isFocusing || isSelected
    Column(modifier = modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    if (isFocusing) {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                    } else if (isSelected) {
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                    } else {
                        Color.Transparent
                    },
                    RoundedCornerShape(10.dp),
                )
                .clickable(onClick = onOpen)
                .padding(end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (highlighted) {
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
                    .padding(horizontal = 4.dp, vertical = 4.dp),
            ) {
                Text(
                    text = task.title,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                    textDecoration = if (task.done) TextDecoration.LineThrough else null,
                    color = if (task.done) {
                        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (meta.isNotEmpty()) {
                    Text(
                        text = meta,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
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
                            .size(30.dp)
                            .clip(RoundedCornerShape(7.dp))
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.PlayArrow,
                            contentDescription = "Start focus on ${task.title}",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
}

@Composable
private fun EmptyListState(scope: TaskScope, hasTasksElsewhere: Boolean) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 34.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = "Nothing scheduled",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = when {
                scope == TaskScope.Today && hasTasksElsewhere -> "Switch to All to see your full list."
                scope == TaskScope.Today -> "Type above to add a task."
                else -> "No tasks yet. Type above to add one."
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun FocusFooter(
    syncUi: SyncStatusUi,
    onOpenSettings: () -> Unit,
    onOpenTimebox: () -> Unit,
) {
    val dotColor = when (syncUi.status) {
        "synced" -> FocusColors.successAccent()
        "syncing", "not_synced" -> FocusColors.pauseAccent()
        "error" -> FocusColors.errorAccent()
        else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
    }
    val label = when (syncUi.status) {
        "synced" -> if (syncUi.lastSyncedAt > 0L) "Synced ${relativeTime(syncUi.lastSyncedAt)}" else "Synced"
        "syncing" -> "Syncing…"
        "error" -> "Sync error · tasks stay local."
        "not_synced" -> "Sync configured · not synced yet."
        else -> "Stored locally on this phone."
    }

    Column(modifier = Modifier.padding(top = 4.dp)) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier
                    .clickable(onClick = onOpenSettings)
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(dotColor),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (syncUi.status == "error") {
                        FocusColors.errorAccent()
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
            Spacer(Modifier.weight(1f))
            Text(
                text = "Timebox",
                modifier = Modifier
                    .clickable(onClick = onOpenTimebox)
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Settings and get-ready/celebration overlays
// ---------------------------------------------------------------------------

@Composable
fun SettingsScreen(
    pomodoro: PomodoroViewModel,
    syncUi: SyncStatusUi,
    onShowToast: (String) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val (savedServer, savedToken) = remember { TimerStore.syncSettings(context) }
    var server by remember { mutableStateOf(savedServer) }
    var token by remember { mutableStateOf(savedToken) }
    var localFeedback by remember { mutableStateOf<String?>(null) }

    val trimmedServer = server.trim()
    val trimmedToken = token.trim()
    val urlValid = trimmedServer.isEmpty() ||
        trimmedServer.startsWith("http://") ||
        trimmedServer.startsWith("https://")
    val configured = trimmedServer.isNotEmpty() && trimmedToken.isNotEmpty() && urlValid

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 40.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                Spacer(Modifier.width(4.dp))
                Text("Settings", style = MaterialTheme.typography.titleLarge)
            }
        }
        item {
            HeaderBlock(
                eyebrow = "Options",
                title = "Settings",
                subtitle = "Local-first. Sync is optional and powers cross-device breaks.",
            )
        }
        item {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "Cross-device sync",
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.weight(1f),
                        )
                        SyncStatusPill(syncUi)
                    }
                    OutlinedTextField(
                        value = server,
                        onValueChange = { server = it },
                        label = { Text("Server URL") },
                        placeholder = { Text("https://focuscore.example.com") },
                        isError = !urlValid,
                        supportingText = if (!urlValid) {
                            { Text("URL must start with http:// or https://") }
                        } else null,
                        singleLine = true,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = token,
                        onValueChange = { token = it },
                        label = { Text("Bearer token") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            enabled = urlValid,
                            onClick = {
                                pomodoro.saveSyncSettings(trimmedServer, trimmedToken)
                                localFeedback = if (configured) "Saved. Tap Sync now to connect." else "Saved. Sync stays off."
                                onShowToast("Sync settings saved")
                            },
                            shape = RoundedCornerShape(8.dp),
                        ) { Text("Save") }
                        OutlinedButton(
                            enabled = configured && syncUi.status != "syncing",
                            onClick = {
                                pomodoro.saveSyncSettings(trimmedServer, trimmedToken)
                                pomodoro.syncNow()
                                localFeedback = "Syncing with server…"
                            },
                            shape = RoundedCornerShape(8.dp),
                        ) { Text("Sync now") }
                        if (savedServer.isNotBlank() || trimmedServer.isNotBlank()) {
                            TextButton(
                                onClick = {
                                    server = ""
                                    token = ""
                                    pomodoro.saveSyncSettings("", "")
                                    localFeedback = "Disconnected. Everything stays local."
                                },
                            ) { Text("Disconnect") }
                        }
                    }
                    val statusDetail = when {
                        syncUi.status == "error" && !syncUi.error.isNullOrBlank() -> syncUi.error
                        syncUi.status == "synced" && syncUi.lastSyncedAt > 0L ->
                            "Synced ${relativeTime(syncUi.lastSyncedAt)}. Tasks and timer stay aligned across devices."
                        localFeedback != null -> localFeedback!!
                        else -> "The active timer and break appear on every connected device."
                    }
                    Text(
                        text = statusDetail,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (syncUi.status == "error") {
                            FocusColors.errorAccent()
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun SyncStatusPill(syncUi: SyncStatusUi) {
    val (label, bg, fg) = when (syncUi.status) {
        "synced" -> Triple("Synced", FocusColors.successSoft(), FocusColors.successAccent())
        "syncing" -> Triple("Syncing…", FocusColors.pauseSoft(), FocusColors.pauseAccent())
        "error" -> Triple("Sync error", FocusColors.errorSoft(), FocusColors.errorAccent())
        "not_synced" -> Triple(
            "Not synced",
            MaterialTheme.colorScheme.primaryContainer,
            MaterialTheme.colorScheme.onPrimaryContainer,
        )
        else -> Triple(
            "Local only",
            MaterialTheme.colorScheme.surfaceVariant,
            MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = bg,
    ) {
        Text(
            text = label,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            style = MaterialTheme.typography.labelSmall,
            color = fg,
        )
    }
}

@Composable
private fun StartingOverlay(
    state: TimerUiState,
    motionEnabled: Boolean,
    onCancel: () -> Unit,
) {
    BackHandler(onBack = onCancel)
    val clamped = state.startingSeconds.coerceIn(1, 5)
    val targetProgress = (5 - clamped) / 4f
    val progress by animateFloatAsState(
        targetValue = targetProgress,
        animationSpec = tween(durationMillis = if (motionEnabled) 850 else 0, easing = LinearEasing),
        label = "get-ready-ring",
    )
    var visible by remember { mutableStateOf(!motionEnabled) }
    LaunchedEffect(Unit) { visible = true }

    val trackColor = MaterialTheme.colorScheme.surfaceVariant
    val arcColor = FocusColors.pauseAccent()
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.58f))
            .clickable(onClick = onCancel),
        contentAlignment = Alignment.Center,
    ) {
        AnimatedVisibility(
            visible = visible,
            enter = if (motionEnabled) {
                fadeIn(tween(180)) + slideInVertically(tween(180)) { 12 }
            } else {
                fadeIn(tween(0))
            },
        ) {
            Card(
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .padding(24.dp)
                    .clickable(enabled = false, onClick = {}),
            ) {
                Column(
                    modifier = Modifier.padding(28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = "GET READY",
                        style = MaterialTheme.typography.labelLarge.copy(letterSpacing = 1.sp),
                        color = FocusColors.pauseAccent(),
                        fontWeight = FontWeight.SemiBold,
                    )
                    Box(
                        modifier = Modifier
                            .size(118.dp)
                            .semantics { contentDescription = "Starting in $clamped seconds" },
                        contentAlignment = Alignment.Center,
                    ) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val stroke = 4.dp.toPx()
                            drawCircle(
                                color = trackColor,
                                radius = size.minDimension / 2f - stroke,
                                style = Stroke(width = stroke),
                            )
                            drawArc(
                                color = arcColor,
                                startAngle = -90f,
                                sweepAngle = (360f * progress).coerceAtLeast(6f),
                                useCenter = false,
                                style = Stroke(width = stroke, cap = StrokeCap.Round),
                            )
                        }
                        Text(
                            text = clamped.toString(),
                            style = MaterialTheme.typography.headlineLarge,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    Text(
                        text = "Start working in a moment.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    TextButton(onClick = onCancel) { Text("Cancel") }
                }
            }
        }
    }
}

@Composable
private fun CelebrationOverlay(
    moment: Celebration,
    motionEnabled: Boolean,
    onDismiss: () -> Unit,
) {
    BackHandler(onBack = onDismiss)
    val accent = when (moment.kind) {
        "break_start" -> FocusColors.breakAccent()
        "break_end" -> FocusColors.successAccent()
        else -> FocusColors.pauseAccent()
    }
    val softAccent = when (moment.kind) {
        "break_start" -> FocusColors.breakSoft()
        "break_end" -> FocusColors.successSoft()
        else -> FocusColors.pauseSoft()
    }
    var visible by remember { mutableStateOf(!motionEnabled) }
    LaunchedEffect(moment) { visible = true }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.62f))
            .clickable(onClick = onDismiss),
        contentAlignment = Alignment.Center,
    ) {
        AnimatedVisibility(
            visible = visible,
            enter = if (motionEnabled) {
                fadeIn(tween(180)) + slideInVertically(tween(180)) { 12 }
            } else {
                fadeIn(tween(0))
            },
        ) {
            Card(
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, accent.copy(alpha = 0.35f)),
                modifier = Modifier
                    .padding(24.dp)
                    .clickable(enabled = false, onClick = {}),
            ) {
                Column(
                    modifier = Modifier.padding(28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(softAccent),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Check,
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                    Text(
                        text = moment.title.uppercase(Locale.getDefault()),
                        style = MaterialTheme.typography.labelLarge.copy(letterSpacing = 1.sp),
                        color = accent,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = moment.subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Text(
                        text = moment.quote,
                        style = MaterialTheme.typography.titleMedium,
                        textAlign = TextAlign.Center,
                    )
                    Button(
                        onClick = onDismiss,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = accent,
                            contentColor = Color.White,
                        ),
                    ) {
                        Text(if (moment.kind == "break_start") "Start break" else "Got it")
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Task detail
// ---------------------------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class)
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
    var totalSeconds by remember(task.id) { mutableIntStateOf(task.pomodoroTotalSeconds) }
    var repeatRule by remember(task.id) { mutableStateOf(task.repeatRule) }
    var newSubtaskTitle by remember { mutableStateOf("") }
    var confirmDelete by remember { mutableStateOf(false) }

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

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 44.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { navController.popBackStack() }) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                Spacer(Modifier.width(4.dp))
                Text(
                    text = "Task detail",
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.weight(1f),
                )
                if (!task.done) {
                    TextButton(onClick = {
                        val updated = viewModel.toggleDone(task)
                        if (task.repeatRule != RepeatRules.NONE) {
                            onShowToast(RepeatRules.advanceLabel(updated?.scheduledDate))
                        } else {
                            onShowToast("Completed")
                        }
                    }) { Text("Complete") }
                }
                IconButton(onClick = { confirmDelete = true }) {
                    Icon(Icons.Filled.Delete, contentDescription = "Delete task")
                }
            }
        }

        item {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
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
                            else -> "READY"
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
                    Spacer(Modifier.height(8.dp))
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
                    Spacer(Modifier.height(16.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            enabled = !running,
                            shape = RoundedCornerShape(8.dp),
                            onClick = {
                                if (active) {
                                    pomodoro.resume()
                                } else {
                                    viewModel.updateTask(
                                        taskId = task.id,
                                        title = title,
                                        notes = notes,
                                        repeatRule = repeatRule,
                                        pomodoroTotalSeconds = totalSeconds,
                                    )
                                    pomodoro.start(
                                        task.copy(
                                            title = title.trim().ifBlank { task.title },
                                            pomodoroTotalSeconds = totalSeconds,
                                        ),
                                        totalSeconds,
                                    )
                                }
                            },
                        ) {
                            Text(if (active) "Resume" else "Start ${totalSeconds / 60}m focus")
                        }
                        if (running) {
                            OutlinedButton(
                                shape = RoundedCornerShape(8.dp),
                                onClick = { pomodoro.pause() },
                            ) { Text("Pause") }
                        }
                        if (active) {
                            OutlinedButton(
                                shape = RoundedCornerShape(8.dp),
                                onClick = { pomodoro.stop() },
                            ) { Text("Stop") }
                        }
                    }
                }
            }
        }

        item {
            Column {
                Text(
                    text = "Pomodoro length",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(15 * 60, 25 * 60, 45 * 60, 60 * 60).forEach { seconds ->
                        FilterChip(
                            selected = totalSeconds == seconds,
                            onClick = {
                                totalSeconds = seconds
                                viewModel.updateTask(
                                    taskId = task.id,
                                    title = title,
                                    notes = notes,
                                    repeatRule = repeatRule,
                                    pomodoroTotalSeconds = seconds,
                                )
                                if (active && !running) pomodoro.reset()
                            },
                            label = { Text("${seconds / 60}m") },
                        )
                    }
                }
            }
        }

        item {
            Column {
                Text(
                    text = "Repeat",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(6.dp))
                RepeatRuleChips(
                    selected = repeatRule,
                    onSelect = { repeatRule = it },
                )
            }
        }

        item {
            Card(
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "Subtasks",
                            style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier.weight(1f),
                        )
                        if (subtasks.isNotEmpty()) {
                            Text(
                                text = "${subtasks.count { it.done }}/${subtasks.size}",
                                style = MaterialTheme.typography.labelSmall,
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
                                style = MaterialTheme.typography.bodySmall,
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
                                modifier = Modifier.size(36.dp),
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
                            shape = RoundedCornerShape(8.dp),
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
                            shape = RoundedCornerShape(8.dp),
                            onClick = {
                                viewModel.addSubtask(task.id, newSubtaskTitle)
                                newSubtaskTitle = ""
                            },
                        ) { Text("Add") }
                    }
                }
            }
        }

        if (task.timeboxAt != null) {
            item {
                Card(
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Timebox", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                text = "${formatTime(task.timeboxAt)} · ${task.timeboxMinutes.coerceAtLeast(30)}m",
                                style = MaterialTheme.typography.bodyMedium,
                                fontFamily = FontFamily.Monospace,
                            )
                        }
                        TextButton(onClick = {
                            viewModel.clearTimebox(task.id)
                            onShowToast("Timebox cleared")
                        }) { Text("Clear") }
                    }
                }
            }
        }

        item {
            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text("Title") },
                singleLine = true,
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.fillMaxWidth(),
            )
        }

        item {
            OutlinedTextField(
                value = notes,
                onValueChange = { notes = it },
                label = { Text("Notes") },
                minLines = 3,
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.fillMaxWidth(),
            )
        }

        item {
            Button(
                onClick = {
                    viewModel.updateTask(
                        taskId = task.id,
                        title = title,
                        notes = notes,
                        repeatRule = repeatRule,
                        pomodoroTotalSeconds = totalSeconds,
                    )
                    onShowToast("Saved changes")
                },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(8.dp),
            ) { Text("Save changes") }
        }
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
private fun RepeatRuleChips(selected: String, onSelect: (String) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        RepeatRules.options.forEach { rule ->
            FilterChip(
                selected = selected == rule,
                onClick = { onSelect(rule) },
                label = { Text(RepeatRules.label(rule)) },
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Timebox
// ---------------------------------------------------------------------------

@Composable
fun TimeboxScreen(
    todayViewModel: TodayViewModel,
    onShowToast: (String) -> Unit,
    onBack: () -> Unit,
) {
    val viewModel: TimeboxViewModel = viewModel()
    val slots by viewModel.slots
    val tasks by todayViewModel.tasks
    val openTopTasks = remember(tasks) { tasks.filter { it.parentId == null && !it.done } }
    var assignSlot by remember { mutableStateOf<TimeboxSlot?>(null) }
    var slotTitle by remember { mutableStateOf("") }
    val now = System.currentTimeMillis()

    LaunchedEffect(tasks) {
        viewModel.refresh()
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 40.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                Spacer(Modifier.width(4.dp))
                Text("06:00–23:00", style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace)
            }
        }
        item {
            HeaderBlock(
                eyebrow = "Plan",
                title = "Timebox",
                subtitle = "30-minute blocks · Tap to assign.",
            )
        }

        items(slots, key = { it.startMillis }) { slot ->
            val isNow = now in slot.startMillis until (slot.startMillis + 30 * 60 * 1000L)
            TimeboxRow(
                slot = slot,
                isNow = isNow,
                onAssign = {
                    slotTitle = if (slot.taskId != 0L) slot.taskTitle else ""
                    assignSlot = slot
                },
                onClear = {
                    val linkedTask = tasks.firstOrNull { it.timeboxAt == slot.startMillis }
                    if (linkedTask != null) {
                        todayViewModel.clearTimebox(linkedTask.id)
                    }
                    viewModel.unassign(slot)
                    onShowToast("Cleared ${formatTime(slot.startMillis)}")
                },
            )
        }
    }

    assignSlot?.let { slot ->
        var title by remember(slot.startMillis) { mutableStateOf(slotTitle) }
        AlertDialog(
            onDismissRequest = { assignSlot = null },
            title = { Text("Schedule ${formatTime(slot.startMillis)}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it },
                        placeholder = { Text("New or existing task name") },
                        singleLine = true,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (openTopTasks.isNotEmpty()) {
                        Text(
                            text = "Or pick a task",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        LazyColumn(modifier = Modifier.heightIn(max = 180.dp)) {
                            items(openTopTasks, key = { it.id }) { candidate ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable {
                                            todayViewModel.setTimebox(candidate.id, slot.startMillis, 30)
                                            viewModel.refresh()
                                            onShowToast("Scheduled ${candidate.title} at ${formatTime(slot.startMillis)}")
                                            assignSlot = null
                                        }
                                        .padding(horizontal = 8.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = candidate.title,
                                        style = MaterialTheme.typography.bodySmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = title.isNotBlank(),
                    shape = RoundedCornerShape(8.dp),
                    onClick = {
                        val trimmed = title.trim()
                        val existing = openTopTasks.firstOrNull { it.title.equals(trimmed, ignoreCase = true) }
                        if (existing != null) {
                            todayViewModel.setTimebox(existing.id, slot.startMillis, 30)
                        } else {
                            val created = todayViewModel.quickAdd(trimmed, scheduledDate = Date(slot.startMillis))
                            if (created != null) {
                                todayViewModel.setTimebox(created.id, slot.startMillis, 30)
                            } else {
                                viewModel.assign(trimmed, slot)
                            }
                        }
                        viewModel.refresh()
                        onShowToast("Scheduled ${formatTime(slot.startMillis)}")
                        assignSlot = null
                    },
                ) { Text("Assign") }
            },
            dismissButton = {
                TextButton(onClick = { assignSlot = null }) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun TimeboxRow(
    slot: TimeboxSlot,
    isNow: Boolean,
    onAssign: () -> Unit,
    onClear: () -> Unit,
) {
    val assigned = slot.taskId != 0L
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = formatTime(slot.startMillis),
            style = MaterialTheme.typography.labelSmall,
            fontFamily = FontFamily.Monospace,
            color = if (isNow) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(52.dp),
        )
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(
                    if (isNow) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.outlineVariant,
                ),
        )
        Spacer(Modifier.width(10.dp))
        Card(
            modifier = Modifier
                .weight(1f)
                .clickable(onClick = onAssign),
            shape = RoundedCornerShape(10.dp),
            colors = CardDefaults.cardColors(
                containerColor = when {
                    isNow -> MaterialTheme.colorScheme.primaryContainer
                    assigned -> MaterialTheme.colorScheme.surface
                    else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                },
            ),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
            border = BorderStroke(
                1.dp,
                if (isNow) MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
                else MaterialTheme.colorScheme.outlineVariant,
            ),
        ) {
            Row(
                modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (assigned) slot.taskTitle else "Free",
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                        color = if (isNow) MaterialTheme.colorScheme.onPrimaryContainer
                        else if (assigned) MaterialTheme.colorScheme.onSurface
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = if (isNow) "Now · 30m" else "30m",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isNow) MaterialTheme.colorScheme.onPrimaryContainer
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (assigned) {
                    TextButton(onClick = onClear) { Text("Clear") }
                }
                TextButton(onClick = onAssign) { Text(if (assigned) "Edit" else "Assign") }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Shared components and formatting helpers
// ---------------------------------------------------------------------------

@Composable
private fun HeaderBlock(eyebrow: String, title: String, subtitle: String) {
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

private fun isToday(date: Date): Boolean {
    val now = Calendar.getInstance()
    val then = Calendar.getInstance().apply { time = date }
    return now.get(Calendar.YEAR) == then.get(Calendar.YEAR) &&
        now.get(Calendar.DAY_OF_YEAR) == then.get(Calendar.DAY_OF_YEAR)
}

private fun formatTime(millis: Long): String =
    SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(millis))

private fun formatClock(seconds: Long): String {
    val safe = seconds.coerceAtLeast(0)
    return String.format(Locale.getDefault(), "%02d:%02d", safe / 60, safe % 60)
}

private fun shortTodayLabel(): String =
    SimpleDateFormat("EEE, MMM d", Locale.getDefault()).format(Date())

private fun relativeTime(epochMs: Long): String {
    val sec = ((System.currentTimeMillis() - epochMs) / 1000L).coerceAtLeast(0)
    return when {
        sec < 45 -> "just now"
        sec < 3600 -> "${(sec / 60).coerceAtLeast(1)}m ago"
        sec < 86400 -> "${sec / 3600}h ago"
        else -> "${sec / 86400}d ago"
    }
}
