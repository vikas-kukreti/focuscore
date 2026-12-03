package com.focuscore

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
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
import com.focuscore.ui.theme.FocusCoreTheme
import com.focuscore.viewmodel.Celebration
import com.focuscore.viewmodel.PomodoroViewModel
import com.focuscore.viewmodel.TimeboxViewModel
import com.focuscore.viewmodel.TodayViewModel
import java.text.SimpleDateFormat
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
private const val ROUTE_INBOX = "inbox"
private const val ROUTE_TIMEBOX = "timebox"
private const val ROUTE_SETTINGS = "settings"
private const val ROUTE_TASK_DETAIL = "task_detail"

private data class NavItem(val route: String, val label: String, val icon: ImageVector)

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
            pomodoroViewModel.showCelebration(initialCelebration == "break")
        }
    }

    FocusCoreTheme {
        Box(modifier = Modifier.fillMaxSize()) {
            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                bottomBar = { FocusBottomNav(navController, route) },
                floatingActionButton = {
                    if (route == ROUTE_TODAY || route == ROUTE_INBOX) {
                        QuickAddFab(todayViewModel)
                    }
                },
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
                        )
                    }
                    composable(ROUTE_INBOX) {
                        InboxScreen(
                            navController = navController,
                            viewModel = todayViewModel,
                            timerState = timerState,
                            onStartFocus = { pomodoroViewModel.start(it) },
                        )
                    }
                    composable("$ROUTE_TASK_DETAIL/{taskId}") { entry ->
                        val taskId = entry.arguments?.getString("taskId")?.toLongOrNull() ?: 0L
                        TaskDetailScreen(
                            taskId = taskId,
                            navController = navController,
                            viewModel = todayViewModel,
                            pomodoro = pomodoroViewModel,
                        )
                    }
                    composable(ROUTE_TIMEBOX) {
                        TimeboxScreen()
                    }
                    composable(ROUTE_SETTINGS) {
                        SettingsScreen(pomodoroViewModel)
                    }
                }
            }

            if (timerState.isStarting) {
                StartingOverlay(timerState)
            }
            celebration?.let { moment ->
                CelebrationOverlay(moment) { pomodoroViewModel.dismissCelebration() }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Navigation
// ---------------------------------------------------------------------------

@Composable
fun FocusBottomNav(navController: NavController, route: String?) {
    val items = listOf(
        NavItem(ROUTE_TODAY, "Today", Icons.Filled.Home),
        NavItem(ROUTE_INBOX, "Inbox", Icons.AutoMirrored.Filled.List),
        NavItem(ROUTE_TIMEBOX, "Timebox", Icons.Filled.DateRange),
        NavItem(ROUTE_SETTINGS, "Settings", Icons.Filled.Settings),
    )
    Surface(color = MaterialTheme.colorScheme.surface) {
        Column {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            NavigationBar(
                containerColor = MaterialTheme.colorScheme.surface,
                tonalElevation = 0.dp,
            ) {
                items.forEach { item ->
                    NavigationBarItem(
                        selected = route == item.route,
                        onClick = {
                            if (route != item.route) {
                                navController.navigate(item.route) {
                                    popUpTo(ROUTE_TODAY) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            }
                        },
                        icon = { Icon(item.icon, contentDescription = item.label) },
                        label = { Text(item.label) },
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Quick add
// ---------------------------------------------------------------------------

@Composable
fun QuickAddFab(viewModel: TodayViewModel) {
    var open by remember { mutableStateOf(false) }
    FloatingActionButton(
        onClick = { open = true },
        containerColor = MaterialTheme.colorScheme.primary,
        contentColor = MaterialTheme.colorScheme.onPrimary,
        shape = RoundedCornerShape(18.dp),
    ) {
        Icon(Icons.Filled.Add, contentDescription = "Add task")
    }

    if (open) {
        QuickAddDialog(
            onDismiss = { open = false },
            onAdd = { title, repeatRule ->
                viewModel.quickAdd(title, repeatRule)
                open = false
            },
        )
    }
}

@Composable
private fun QuickAddDialog(onDismiss: () -> Unit, onAdd: (String, String) -> Unit) {
    var title by remember { mutableStateOf("") }
    var repeatRule by remember { mutableStateOf(RepeatRules.NONE) }
    val focusRequester = remember { FocusRequester() }
    val submit = {
        if (title.isNotBlank()) onAdd(title.trim(), repeatRule)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New task") },
        text = {
            Column {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    placeholder = { Text("What do you want to focus on?") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { submit() }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester),
                )
                Spacer(Modifier.height(12.dp))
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
        },
        confirmButton = {
            Button(onClick = submit, enabled = title.isNotBlank()) { Text("Add") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
    LaunchedEffect(Unit) { focusRequester.requestFocus() }
}

// ---------------------------------------------------------------------------
// Today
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
) {
    val tasks by viewModel.tasks
    val done = tasks.count { it.done }
    val remaining = tasks.size - done

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            HeaderBlock(
                eyebrow = todayLabel(),
                title = "Today",
                subtitle = when {
                    tasks.isEmpty() -> "A clean slate. Add a task to begin."
                    remaining == 0 -> "All done. Nicely focused."
                    else -> "$done of ${tasks.size} done · $remaining left"
                },
            )
        }

        if (timerState.taskId != 0L) {
            item {
                FocusCard(
                    state = timerState,
                    onPause = onPause,
                    onResume = onResume,
                    onStop = onStop,
                    onBreakLength = onBreakLength,
                )
            }
        }

        item {
            SectionHeader(
                title = "Tasks",
                trailing = if (tasks.isEmpty()) null else "$done/${tasks.size}",
            )
        }

        if (tasks.isEmpty()) {
            item {
                EmptyState(
                    icon = Icons.Filled.CheckCircle,
                    title = "Nothing scheduled",
                    body = "Tap the + button to capture your first task for today.",
                )
            }
        } else {
            items(tasks, key = { it.id }) { task ->
                TaskCard(
                    task = task,
                    isFocusing = timerState.taskId == task.id,
                    onToggle = { viewModel.toggleDone(task) },
                    onOpen = { navController.navigate("$ROUTE_TASK_DETAIL/${task.id}") },
                    onStartFocus = { onStartFocus(task) },
                )
            }
        }
    }
}

@Composable
fun InboxScreen(
    navController: NavController,
    viewModel: TodayViewModel,
    timerState: TimerUiState,
    onStartFocus: (Task) -> Unit,
) {
    val tasks by viewModel.tasks

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            HeaderBlock(
                eyebrow = "Capture",
                title = "Inbox",
                subtitle = "Everything you have not scheduled yet.",
            )
        }
        item { SectionHeader(title = "All tasks", trailing = tasks.size.toString()) }
        if (tasks.isEmpty()) {
            item {
                EmptyState(
                    icon = Icons.AutoMirrored.Filled.List,
                    title = "Inbox is empty",
                    body = "Quick-add a task and it will land here.",
                )
            }
        } else {
            items(tasks, key = { it.id }) { task ->
                TaskCard(
                    task = task,
                    isFocusing = timerState.taskId == task.id,
                    onToggle = { viewModel.toggleDone(task) },
                    onOpen = { navController.navigate("$ROUTE_TASK_DETAIL/${task.id}") },
                    onStartFocus = { onStartFocus(task) },
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Settings, get-ready countdown and celebrations
// ---------------------------------------------------------------------------

@Composable
fun SettingsScreen(pomodoro: PomodoroViewModel) {
    val context = LocalContext.current
    val (savedServer, savedToken) = remember { TimerStore.syncSettings(context) }
    var server by remember { mutableStateOf(savedServer) }
    var token by remember { mutableStateOf(savedToken) }
    var message by remember { mutableStateOf<String?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            HeaderBlock(
                eyebrow = "Options",
                title = "Settings",
                subtitle = "Local-first. Sync is optional and powers cross-device breaks.",
            )
        }
        item {
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
            ) {
                Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Sync server", style = MaterialTheme.typography.titleMedium)
                    OutlinedTextField(
                        value = server,
                        onValueChange = { server = it },
                        label = { Text("Server URL") },
                        placeholder = { Text("https://focuscore.example.com") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = token,
                        onValueChange = { token = it },
                        label = { Text("Bearer token") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = {
                            pomodoro.saveSyncSettings(server, token)
                            message = "Sync settings saved."
                        }) { Text("Save") }
                        Button(onClick = {
                            pomodoro.syncNow()
                            message = "Sync started."
                        }) { Text("Sync now") }
                    }
                    Text(
                        text = message ?: "The active timer and break appear on every connected device.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun StartingOverlay(state: TimerUiState) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.62f))
            .clickable(enabled = false) {},
        contentAlignment = Alignment.Center,
    ) {
        Card(
            shape = RoundedCornerShape(28.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        ) {
            Column(
                modifier = Modifier.padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "GET READY",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = "${state.startingSeconds}",
                    style = MaterialTheme.typography.headlineLarge,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = "Start working in a moment.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun CelebrationOverlay(moment: Celebration, onDismiss: () -> Unit) {
    val accent = if (moment.breakStarted) Color(0xFF00897B) else MaterialTheme.colorScheme.primary
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.7f)),
        contentAlignment = Alignment.Center,
    ) {
        Card(
            shape = RoundedCornerShape(28.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        ) {
            Column(
                modifier = Modifier.padding(30.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = moment.title,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = accent,
                )
                Text(
                    text = moment.subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = moment.quote,
                    style = MaterialTheme.typography.titleMedium,
                    textAlign = TextAlign.Center,
                )
                Button(onClick = onDismiss) {
                    Text(if (moment.breakStarted) "Start break" else "Got it")
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Shared components
// ---------------------------------------------------------------------------

@Composable
private fun HeaderBlock(eyebrow: String, title: String, subtitle: String) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = eyebrow.uppercase(Locale.getDefault()),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.headlineLarge,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun SectionHeader(title: String, trailing: String?) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.weight(1f),
        )
        if (trailing != null) {
            Text(
                text = trailing,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun EmptyState(icon: ImageVector, title: String, body: String) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primaryContainer,
            modifier = Modifier.size(64.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(28.dp),
                )
            }
        }
        Spacer(Modifier.height(16.dp))
        Text(text = title, style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(4.dp))
        Text(
            text = body,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun FocusCard(
    state: TimerUiState,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onStop: () -> Unit,
    onBreakLength: (Int) -> Unit,
) {
    val running = state.isRunning
    val isBreak = state.phase == "break"
    val fraction = if (state.totalSeconds > 0) {
        (state.remainingSeconds.toFloat() / state.totalSeconds).coerceIn(0f, 1f)
    } else {
        0f
    }
    val contentColor = MaterialTheme.colorScheme.onPrimaryContainer

    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = when {
                            state.isStarting -> "GET READY"
                            running && isBreak -> "BREAK"
                            running -> "Focusing"
                            else -> "Paused"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = contentColor.copy(alpha = 0.7f),
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = when {
                            isBreak -> "Take a break"
                            else -> state.taskTitle.ifBlank { "Focus session" }
                        },
                        style = MaterialTheme.typography.titleMedium,
                        color = contentColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = if (state.isStarting) "${state.startingSeconds}"
                        else formatClock(state.remainingSeconds),
                        style = MaterialTheme.typography.headlineLarge,
                        fontFamily = FontFamily.Monospace,
                        color = contentColor,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilledTonalIconButton(onClick = if (running) onPause else onResume) {
                        Icon(
                            imageVector = if (running) FocusIcons.Pause else Icons.Filled.PlayArrow,
                            contentDescription = if (running) "Pause" else "Resume",
                        )
                    }
                    FilledTonalIconButton(onClick = onStop) {
                        Icon(FocusIcons.Stop, contentDescription = "Stop")
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(contentColor.copy(alpha = 0.15f)),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(fraction)
                        .clip(RoundedCornerShape(3.dp))
                        .background(MaterialTheme.colorScheme.primary),
                )
            }
            Spacer(Modifier.height(12.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "Break",
                    style = MaterialTheme.typography.labelSmall,
                    color = contentColor.copy(alpha = 0.7f),
                )
                listOf(0 to "No break", 5 * 60 to "5m", 10 * 60 to "10m").forEach { (seconds, label) ->
                    FilterChip(
                        selected = state.breakLengthSeconds == seconds,
                        onClick = { onBreakLength(seconds) },
                        label = { Text(label) },
                        enabled = !running,
                    )
                }
            }
        }
    }
}

@Composable
private fun TaskCard(
    task: Task,
    isFocusing: Boolean,
    onToggle: () -> Unit,
    onOpen: () -> Unit,
    onStartFocus: () -> Unit,
) {
    val dimmed = task.done
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        border = BorderStroke(
            1.dp,
            if (isFocusing) MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)
            else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
        ),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(checked = task.done, onCheckedChange = { onToggle() })
            Column(modifier = Modifier
                .weight(1f)
                .padding(horizontal = 8.dp)) {
                Text(
                    text = task.title,
                    style = MaterialTheme.typography.titleMedium,
                    textDecoration = if (task.done) TextDecoration.LineThrough else null,
                    color = if (dimmed) {
                        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (task.notes.isNotBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = task.notes,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (task.repeatRule != RepeatRules.NONE) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = RepeatRules.badge(task.repeatRule),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                task.timeboxAt?.let { at ->
                    Spacer(Modifier.height(4.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.DateRange,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(13.dp),
                        )
                        Text(
                            text = formatTime(at),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
            if (!task.done) {
                FilledTonalIconButton(onClick = onStartFocus) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = "Start focus")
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
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 40.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { navController.popBackStack() }) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                Spacer(Modifier.width(4.dp))
                Text(
                    text = "Task",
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
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                ),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = when {
                            running -> "Focusing"
                            active -> "Paused"
                            else -> "Ready to focus"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.7f),
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = formatClock(displaySeconds),
                        style = MaterialTheme.typography.headlineLarge,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    Spacer(Modifier.height(20.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            enabled = !running,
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
                        Button(enabled = running, onClick = { pomodoro.pause() }) { Text("Pause") }
                        Button(
                            enabled = active,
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
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
            )
        }

        item {
            OutlinedTextField(
                value = notes,
                onValueChange = { notes = it },
                label = { Text("Notes") },
                minLines = 3,
                shape = RoundedCornerShape(12.dp),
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
fun TimeboxScreen() {
    val viewModel: TimeboxViewModel = viewModel()
    val slots by viewModel.slots
    var assignSlot by remember { mutableStateOf<TimeboxSlot?>(null) }
    var slotTitle by remember { mutableStateOf("") }
    val now = System.currentTimeMillis()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 40.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        item {
            HeaderBlock(
                eyebrow = todayLabel(),
                title = "Timebox",
                subtitle = "Plan your day in 30-minute blocks.",
            )
            Spacer(Modifier.height(8.dp))
            SectionHeader(title = "06:00 – 23:00", trailing = null)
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
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                Button(
                    enabled = title.isNotBlank(),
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
            style = MaterialTheme.typography.labelLarge,
            color = if (isNow) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(56.dp),
        )
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(
                    if (isNow) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.outlineVariant,
                ),
        )
        Spacer(Modifier.width(12.dp))
        Card(
            modifier = Modifier.weight(1f),
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(
                containerColor = if (assigned) {
                    MaterialTheme.colorScheme.surface
                } else {
                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
                },
            ),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
            border = BorderStroke(
                1.dp,
                if (isNow) MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)
                else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
            ),
        ) {
            Row(
                modifier = Modifier.padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (assigned) slot.taskTitle else "Free",
                        style = MaterialTheme.typography.titleMedium,
                        color = if (assigned) MaterialTheme.colorScheme.onSurface
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = if (isNow) "Now · 30 min" else "30 min",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isNow) MaterialTheme.colorScheme.primary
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
// Formatting helpers
// ---------------------------------------------------------------------------

private fun formatTime(millis: Long): String =
    SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(millis))

private fun formatClock(seconds: Long): String {
    val safe = seconds.coerceAtLeast(0)
    return String.format(Locale.getDefault(), "%02d:%02d", safe / 60, safe % 60)
}

private fun todayLabel(): String =
    SimpleDateFormat("EEEE, MMMM d", Locale.getDefault()).format(Date())
