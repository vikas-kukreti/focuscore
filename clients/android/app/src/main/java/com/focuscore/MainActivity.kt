package com.focuscore

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings as AndroidSettings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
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
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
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
import com.focuscore.ui.FocusIcons
import com.focuscore.ui.theme.FocusColors
import com.focuscore.ui.theme.FocusCoreTheme
import com.focuscore.viewmodel.Celebration
import com.focuscore.viewmodel.PomodoroViewModel
import com.focuscore.viewmodel.TimeboxViewModel
import com.focuscore.viewmodel.TodayViewModel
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
            // Keep the status/navigation bar icons readable: dark glyphs on the
            // light palette, light glyphs on the dark one.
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
    val backStackEntry by navController.currentBackStackEntryAsState()
    val route = backStackEntry?.destination?.route

    LaunchedEffect(initialCelebration) {
        if (initialCelebration != null) {
            pomodoroViewModel.showCelebration(initialCelebration)
        }
    }

    FocusCoreTheme {
        Box(modifier = Modifier.fillMaxSize()) {
            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
            ) { innerPadding ->
                NavHost(
                    navController = navController,
                    startDestination = ROUTE_TODAY,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                ) {
                    composable(ROUTE_TODAY) {
                        TodayScreen(
                            navController = navController,
                            viewModel = todayViewModel,
                            timerState = timerState,
                            onPause = pomodoroViewModel::pause,
                            onResume = pomodoroViewModel::resume,
                            onStop = pomodoroViewModel::stop,
                            onStartFocus = { pomodoroViewModel.start(it) },
                            onBreakLength = pomodoroViewModel::setBreakLength,
                            onOpenTimebox = {
                                if (route != ROUTE_TIMEBOX) navController.navigate(ROUTE_TIMEBOX) {
                                    launchSingleTop = true
                                }
                            },
                            onOpenSettings = {
                                if (route != ROUTE_SETTINGS) navController.navigate(ROUTE_SETTINGS) {
                                    launchSingleTop = true
                                }
                            },
                        )
                    }
                    composable(ROUTE_TASK_DETAIL + "/{taskId}") { entry ->
                        val taskId = entry.arguments?.getString("taskId")?.toLongOrNull() ?: 0L
                        TaskDetailScreen(
                            taskId = taskId,
                            navController = navController,
                            viewModel = todayViewModel,
                            pomodoro = pomodoroViewModel,
                        )
                    }
                    composable(ROUTE_TIMEBOX) {
                        TimeboxScreen(onBack = { navController.popBackStack() })
                    }
                    composable(ROUTE_SETTINGS) {
                        SettingsScreen(
                            pomodoro = pomodoroViewModel,
                            onBack = { navController.popBackStack() },
                        )
                    }
                }
            }

            if (timerState.isStarting) {
                StartingOverlay(timerState, onCancel = pomodoroViewModel::stop)
            }
            celebration?.let { moment ->
                CelebrationOverlay(moment) { pomodoroViewModel.dismissCelebration() }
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
    timerState: TimerUiState,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onStop: () -> Unit,
    onStartFocus: (Task) -> Unit,
    onBreakLength: (Int) -> Unit,
    onOpenTimebox: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val tasks by viewModel.tasks
    var scope by remember { mutableStateOf(TaskScope.Today) }
    var quickAddTitle by remember { mutableStateOf("") }
    var quickAddRepeat by remember { mutableStateOf(RepeatRules.NONE) }
    var selectedTaskId by remember { mutableStateOf<Long?>(null) }

    val visibleTasks = remember(tasks, scope) {
        val filtered = when (scope) {
            TaskScope.Today -> tasks.filter { it.scheduledDate == null || isToday(it.scheduledDate) }
            TaskScope.All -> tasks
        }
        filtered.sortedWith(compareBy<Task> { it.done }.thenBy { it.title })
    }
    val openCount = visibleTasks.count { !it.done }
    val selectedTask = tasks.firstOrNull { it.id == selectedTaskId }
        ?: tasks.firstOrNull { !it.done }
    val syncConfigured = TimerStore.syncSettings(context).first.isNotBlank()

    val submitQuickAdd = {
        val title = quickAddTitle.trim()
        if (title.isNotEmpty()) {
            viewModel.quickAdd(title, quickAddRepeat)
            quickAddTitle = ""
            quickAddRepeat = RepeatRules.NONE
            focusManager.clearFocus()
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 40.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            FocusTopBar(
                date = shortTodayLabel(),
                onOpenTimebox = onOpenTimebox,
                onOpenSettings = onOpenSettings,
            )
        }

        item {
            FocusCard(
                state = timerState,
                selectedTask = selectedTask,
                onStart = { selectedTask?.let(onStartFocus) },
                onPause = onPause,
                onResume = onResume,
                onStop = onStop,
                onBreakLength = onBreakLength,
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
                onSelect = { scope = it },
            )
        }

        if (visibleTasks.isEmpty()) {
            item {
                EmptyListState(scope)
            }
        } else {
            items(visibleTasks, key = { it.id }) { task ->
                TaskRow(
                    task = task,
                    isFocusing = timerState.taskId == task.id,
                    onToggle = {
                        val repeats = task.repeatRule != RepeatRules.NONE
                        viewModel.toggleDone(task)
                        if (repeats) {
                            Toast.makeText(context, "Advanced to Tomorrow", Toast.LENGTH_SHORT).show()
                        }
                    },
                    onOpen = {
                        selectedTaskId = task.id
                        navController.navigate("$ROUTE_TASK_DETAIL/${task.id}")
                    },
                    onStartFocus = {
                        selectedTaskId = task.id
                        onStartFocus(task)
                    },
                )
            }
        }

        item {
            FocusFooter(
                syncConfigured = syncConfigured,
                onOpenSettings = onOpenSettings,
                onOpenTimebox = onOpenTimebox,
            )
        }
    }
}

@Composable
private fun FocusTopBar(
    date: String,
    onOpenTimebox: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "FocusCore",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Text(
                text = date,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        TopBarAction(Icons.Filled.DateRange, "Timebox", onOpenTimebox)
        Spacer(Modifier.width(6.dp))
        TopBarAction(Icons.Filled.Settings, "Settings", onOpenSettings)
    }
}

@Composable
private fun TopBarAction(icon: ImageVector, label: String, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(9.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        IconButton(onClick = onClick, modifier = Modifier.size(36.dp)) {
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
    onStart: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onStop: () -> Unit,
    onBreakLength: (Int) -> Unit,
) {
    val active = state.taskId != 0L
    val running = state.isRunning
    val isBreak = state.phase == "break" && active
    val status = when {
        state.isStarting -> "GET READY"
        running && isBreak -> "BREAK"
        running -> "FOCUSING"
        active && isBreak -> "BREAK PAUSED"
        active -> "PAUSED"
        else -> "READY"
    }
    val accent = when {
        state.isStarting -> FocusColors.pauseAccent()
        running && isBreak -> FocusColors.breakAccent()
        running -> MaterialTheme.colorScheme.primary
        active -> FocusColors.pauseAccent()
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val taskLabel = when {
        isBreak -> "Take a break"
        state.taskTitle.isNotBlank() -> state.taskTitle
        selectedTask != null -> selectedTask.title
        else -> "No active task"
    }
    val total = state.totalSeconds.coerceAtLeast(1)
    val fraction = if (active) {
        (state.elapsedSeconds.toFloat() / total).coerceIn(0f, 1f)
    } else {
        0f
    }
    val clock = if (state.isStarting) {
        state.startingSeconds.toString()
    } else {
        formatClock(state.remainingSeconds)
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
                StatusDot(color = accent, breathing = running)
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
                Text(
                    text = clock,
                    style = MaterialTheme.typography.headlineLarge,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.weight(1f))
                when {
                    running -> {
                        FilledTonalButton(
                            onClick = onPause,
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                        ) { Text("Pause") }
                        Spacer(Modifier.width(6.dp))
                        OutlinedButton(
                            onClick = onStop,
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        ) { Text("Stop") }
                    }
                    active -> {
                        Button(
                            onClick = onResume,
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                        ) { Text("Resume") }
                        Spacer(Modifier.width(6.dp))
                        OutlinedButton(
                            onClick = onStop,
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        ) { Text("Stop") }
                    }
                    else -> {
                        Button(
                            onClick = onStart,
                            enabled = selectedTask != null,
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 6.dp),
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
private fun StatusDot(color: Color, breathing: Boolean) {
    val motion = rememberMotionEnabled()
    val alpha = if (breathing && motion) {
        val transition = rememberInfiniteTransition(label = "status-dot")
        val value by transition.animateFloat(
            initialValue = 0.40f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1300),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "status-alpha",
        )
        value
    } else {
        1f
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
        AndroidSettings.Global.getFloat(
            context.contentResolver,
            AndroidSettings.Global.ANIMATOR_DURATION_SCALE,
            1f,
        ) > 0f
    }
}

@Composable
private fun BreakChips(selected: Int, enabled: Boolean, onSelect: (Int) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        listOf(0 to "Off", 5 * 60 to "5m", 10 * 60 to "10m").forEach { (seconds, label) ->
            Surface(
                shape = RoundedCornerShape(7.dp),
                color = if (selected == seconds) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceVariant
                },
                modifier = Modifier.clickable(enabled = enabled) { onSelect(seconds) },
            ) {
                Text(
                    text = label,
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (selected == seconds) {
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
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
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
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.clickable { onCycleRepeat() },
            ) {
                Text(
                    text = RepeatRules.quickLabel(repeatRule),
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun ScopeToggle(scope: TaskScope, openCount: Int, onSelect: (TaskScope) -> Unit) {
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
                    Surface(
                        shape = RoundedCornerShape(9.dp),
                        color = if (scope == item) {
                            MaterialTheme.colorScheme.surface
                        } else {
                            Color.Transparent
                        },
                        modifier = Modifier.clickable { onSelect(item) },
                    ) {
                        Text(
                            text = item.label,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                            style = MaterialTheme.typography.labelLarge,
                            color = if (scope == item) {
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
private fun TaskRow(
    task: Task,
    isFocusing: Boolean,
    onToggle: () -> Unit,
    onOpen: () -> Unit,
    onStartFocus: () -> Unit,
) {
    val meta = buildList {
        task.timeboxAt?.let { add(formatTime(it)) }
        if (task.repeatRule != RepeatRules.NONE) add(RepeatRules.label(task.repeatRule))
        if (task.notes.isNotBlank()) add(task.notes)
    }.joinToString(" · ")

    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    if (isFocusing) {
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                    } else {
                        Color.Transparent
                    },
                    RoundedCornerShape(10.dp),
                )
                .clickable(onClick = onOpen)
                .padding(horizontal = 4.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(
                checked = task.done,
                onCheckedChange = { onToggle() },
                colors = CheckboxDefaults.colors(
                    checkedColor = MaterialTheme.colorScheme.primary,
                    uncheckedColor = MaterialTheme.colorScheme.outline,
                    checkmarkColor = MaterialTheme.colorScheme.onPrimary,
                ),
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 6.dp),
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
                IconButton(onClick = onStartFocus, modifier = Modifier.size(32.dp)) {
                    Icon(
                        imageVector = Icons.Filled.PlayArrow,
                        contentDescription = "Start focus",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(19.dp),
                    )
                }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
}

@Composable
private fun EmptyListState(scope: TaskScope) {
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
            text = if (scope == TaskScope.Today) {
                "Type above to add a task."
            } else {
                "No tasks yet. Type above to add one."
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun FocusFooter(
    syncConfigured: Boolean,
    onOpenSettings: () -> Unit,
    onOpenTimebox: () -> Unit,
) {
    Column(modifier = Modifier.padding(top = 4.dp)) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier.clickable(onClick = onOpenSettings),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(
                            if (syncConfigured) {
                                FocusColors.successAccent()
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
                            },
                        ),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = if (syncConfigured) {
                        "Sync configured"
                    } else {
                        "Stored locally on this phone."
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.weight(1f))
            Text(
                text = "Timebox",
                modifier = Modifier.clickable(onClick = onOpenTimebox),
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
fun SettingsScreen(pomodoro: PomodoroViewModel, onBack: () -> Unit) {
    val context = LocalContext.current
    val (savedServer, savedToken) = remember { TimerStore.syncSettings(context) }
    var server by remember { mutableStateOf(savedServer) }
    var token by remember { mutableStateOf(savedToken) }
    var message by remember { mutableStateOf<String?>(null) }
    val configured = server.isNotBlank() && token.isNotBlank()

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
                        SyncStatusPill(configured)
                    }
                    OutlinedTextField(
                        value = server,
                        onValueChange = { server = it },
                        label = { Text("Server URL") },
                        placeholder = { Text("https://focuscore.example.com") },
                        singleLine = true,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = token,
                        onValueChange = { token = it },
                        label = { Text("Bearer token") },
                        singleLine = true,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                pomodoro.saveSyncSettings(server, token)
                                message = "Sync settings saved."
                            },
                            shape = RoundedCornerShape(8.dp),
                        ) { Text("Save") }
                        OutlinedButton(
                            onClick = {
                                pomodoro.syncNow()
                                message = "Sync started."
                            },
                            shape = RoundedCornerShape(8.dp),
                        ) { Text("Sync now") }
                    }
                    Text(
                        text = message
                            ?: "The active timer and break appear on every connected device.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun SyncStatusPill(configured: Boolean) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = if (configured) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceVariant
        },
    ) {
        Text(
            text = if (configured) "Configured" else "Local only",
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            style = MaterialTheme.typography.labelSmall,
            color = if (configured) {
                MaterialTheme.colorScheme.onPrimaryContainer
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
        )
    }
}

@Composable
private fun StartingOverlay(state: TimerUiState, onCancel: () -> Unit) {
    BackHandler(onBack = onCancel)
    val progress = ((5 - state.startingSeconds).coerceIn(0, 4)) / 4f
    val trackColor = MaterialTheme.colorScheme.surfaceVariant
    val arcColor = FocusColors.pauseAccent()
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.58f)),
        contentAlignment = Alignment.Center,
    ) {
        Card(
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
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
                    modifier = Modifier.size(118.dp),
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
                            sweepAngle = 360f * progress,
                            useCenter = false,
                            style = Stroke(width = stroke, cap = StrokeCap.Round),
                        )
                    }
                    Text(
                        text = state.startingSeconds.toString(),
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

@Composable
private fun CelebrationOverlay(moment: Celebration, onDismiss: () -> Unit) {
    BackHandler(onBack = onDismiss)
    val accent = when (moment.kind) {
        "break_start" -> FocusColors.breakAccent()
        "break_end" -> FocusColors.successAccent()
        else -> FocusColors.pauseAccent()
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.62f)),
        contentAlignment = Alignment.Center,
    ) {
        Card(
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, accent.copy(alpha = 0.35f)),
        ) {
            Column(
                modifier = Modifier.padding(28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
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
                Text(
                    text = moment.quote,
                    style = MaterialTheme.typography.titleMedium,
                    textAlign = TextAlign.Center,
                )
                Button(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(8.dp),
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
) {
    val tasks by viewModel.tasks
    val uiState by pomodoro.uiState
    val task = tasks.firstOrNull { it.id == taskId }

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
    var confirmDelete by remember { mutableStateOf(false) }

    val active = uiState.taskId == task.id
    val running = active && uiState.isRunning
    val displaySeconds = if (active) uiState.remainingSeconds else totalSeconds.toLong()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 40.dp),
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
                    TextButton(onClick = { viewModel.toggleDone(task) }) { Text("Complete") }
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
                            running -> "FOCUSING"
                            active -> "PAUSED"
                            else -> "READY"
                        },
                        style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.8.sp),
                        color = when {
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
                    Spacer(Modifier.height(18.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            enabled = !running,
                            shape = RoundedCornerShape(8.dp),
                            onClick = {
                                if (active) {
                                    pomodoro.resume()
                                } else {
                                    pomodoro.start(
                                        task.copy(title = title.trim().ifBlank { task.title }),
                                        totalSeconds,
                                    )
                                }
                            },
                        ) { Text(if (active) "Resume" else "Start") }
                        OutlinedButton(
                            enabled = running,
                            shape = RoundedCornerShape(8.dp),
                            onClick = { pomodoro.pause() },
                        ) { Text("Pause") }
                        OutlinedButton(
                            enabled = active,
                            shape = RoundedCornerShape(8.dp),
                            onClick = { pomodoro.stop() },
                        ) { Text("Stop") }
                    }
                }
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(15 * 60, 25 * 60, 45 * 60, 60 * 60).forEach { seconds ->
                    FilterChip(
                        selected = totalSeconds == seconds,
                        onClick = {
                            totalSeconds = seconds
                            if (active && !running) pomodoro.stop()
                        },
                        label = { Text("${seconds / 60}m") },
                    )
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
                        title = title.trim().ifBlank { task.title },
                        notes = notes,
                        repeatRule = repeatRule,
                    )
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
                    navController.popBackStack()
                }) { Text("Delete") }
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
fun TimeboxScreen(onBack: () -> Unit) {
    val viewModel: TimeboxViewModel = viewModel()
    val slots by viewModel.slots
    var assignSlot by remember { mutableStateOf<TimeboxSlot?>(null) }
    var slotTitle by remember { mutableStateOf("") }
    val now = System.currentTimeMillis()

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
                onClear = { viewModel.unassign(slot) },
            )
        }
    }

    assignSlot?.let { slot ->
        var title by remember(slot.startMillis) { mutableStateOf(slotTitle) }
        AlertDialog(
            onDismissRequest = { assignSlot = null },
            title = { Text(if (slot.taskId != 0L) "Edit block" else "Schedule block") },
            text = {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    placeholder = { Text("Task name") },
                    singleLine = true,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                Button(
                    enabled = title.isNotBlank(),
                    shape = RoundedCornerShape(8.dp),
                    onClick = {
                        viewModel.assign(title.trim(), slot)
                        assignSlot = null
                    },
                ) { Text("Save") }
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
            modifier = Modifier.weight(1f),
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
