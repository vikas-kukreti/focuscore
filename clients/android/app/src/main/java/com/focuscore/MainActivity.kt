package com.focuscore

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.focuscore.data.PairingParseResult
import com.focuscore.data.PairingUriParser
import com.focuscore.model.TaskQueries
import com.focuscore.model.TimerUiState
import com.focuscore.reminder.ReminderScheduler
import com.focuscore.reminder.TaskReminderReceiver
import com.focuscore.ui.CalendarScreen
import com.focuscore.ui.CompletedScreen
import com.focuscore.ui.FocusAppShell
import com.focuscore.ui.FocusStatsScreen
import com.focuscore.ui.InboxScreen
import com.focuscore.ui.PomodoroScreen
import com.focuscore.ui.QrScannerScreen
import com.focuscore.ui.ROUTE_CALENDAR
import com.focuscore.ui.ROUTE_COMPLETED
import com.focuscore.ui.ROUTE_FOCUS_STATS
import com.focuscore.ui.ROUTE_INBOX
import com.focuscore.ui.ROUTE_POMODORO
import com.focuscore.ui.ROUTE_QR_SCANNER
import com.focuscore.ui.ROUTE_SETTINGS
import com.focuscore.ui.ROUTE_TASK_DETAIL
import com.focuscore.ui.ROUTE_TODAY
import com.focuscore.ui.SettingsScreen
import com.focuscore.ui.TaskDetailScreen
import com.focuscore.ui.TodayScreen
import com.focuscore.ui.rememberMotionEnabled
import com.focuscore.ui.shortTodayLabel
import com.focuscore.ui.theme.FocusColors
import com.focuscore.ui.theme.FocusCoreTheme
import com.focuscore.viewmodel.Celebration
import com.focuscore.viewmodel.PomodoroViewModel
import com.focuscore.viewmodel.TodayViewModel
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class PairingUiEvent(
    val id: Int,
    val navigateToSettings: Boolean,
    val feedback: String?,
    val toastMessage: String,
)

class MainActivity : ComponentActivity() {
    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }
    private var pendingCelebration by mutableStateOf<String?>(null)
    internal var pendingPairingEvent by mutableStateOf<PairingUiEvent?>(null)
    private var pendingOpenTaskId by mutableStateOf<Long?>(null)
    private var pairingEventSeq = 0

    private fun extractPairingUri(intent: Intent?): String? {
        if (intent?.action != Intent.ACTION_VIEW) return null
        val data = intent.data ?: return null
        return if (data.scheme.equals(PairingUriParser.SCHEME, ignoreCase = true)) {
            intent.dataString ?: data.toString()
        } else {
            null
        }
    }

    private fun handlePairingIntent(intent: Intent?, pomodoroViewModel: PomodoroViewModel) {
        val raw = extractPairingUri(intent) ?: return
        intent?.data = null
        pairingEventSeq += 1
        when (val parsed = PairingUriParser.parse(raw)) {
            is PairingParseResult.Success -> {
                pomodoroViewModel.saveSyncSettings(parsed.payload.serverUrl, parsed.payload.token)
                pomodoroViewModel.syncNow()
                pendingPairingEvent = PairingUiEvent(
                    id = pairingEventSeq,
                    navigateToSettings = true,
                    feedback = "Paired with ${parsed.payload.serverUrl}. Syncing…",
                    toastMessage = "Paired with server · syncing started",
                )
            }
            is PairingParseResult.Error -> {
                pendingPairingEvent = PairingUiEvent(
                    id = pairingEventSeq,
                    navigateToSettings = false,
                    feedback = null,
                    toastMessage = parsed.message,
                )
            }
        }
    }

    private fun pomodoroViewModel(): PomodoroViewModel =
        ViewModelProvider(
            this,
            ViewModelProvider.AndroidViewModelFactory(application),
        )[PomodoroViewModel::class.java]

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        intent.getStringExtra(FocusService.EXTRA_CELEBRATION)?.let {
            pendingCelebration = it
        }
        intent.getLongExtra(TaskReminderReceiver.EXTRA_OPEN_TASK_ID, -1L)
            .takeIf { it > 0L }
            ?.let { pendingOpenTaskId = it }
        handlePairingIntent(intent, pomodoroViewModel())
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        com.focuscore.core.FocusCoreClient.init()
        NotificationChannels.ensureCreated(this)
        ReminderScheduler.rescheduleAll(this)
        val pomodoroViewModel = pomodoroViewModel()
        if (savedInstanceState == null) {
            pendingCelebration = intent.getStringExtra(FocusService.EXTRA_CELEBRATION)
            pendingOpenTaskId = intent.getLongExtra(TaskReminderReceiver.EXTRA_OPEN_TASK_ID, -1L)
                .takeIf { it > 0L }
            handlePairingIntent(intent, pomodoroViewModel)
        }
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
            FocusCoreApp(
                pomodoroViewModel = pomodoroViewModel,
                initialCelebration = pendingCelebration,
                onConsumeInitialCelebration = { pendingCelebration = null },
                pendingPairingEvent = pendingPairingEvent,
                onConsumePairingEvent = { pendingPairingEvent = null },
                pendingOpenTaskId = pendingOpenTaskId,
                onConsumeOpenTaskId = { pendingOpenTaskId = null },
            )
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        com.focuscore.core.FocusCoreClient.close()
    }
}

@Composable
fun FocusCoreApp(
    pomodoroViewModel: PomodoroViewModel = viewModel(),
    initialCelebration: String? = null,
    onConsumeInitialCelebration: () -> Unit = {},
    pendingPairingEvent: PairingUiEvent? = null,
    onConsumePairingEvent: () -> Unit = {},
    pendingOpenTaskId: Long? = null,
    onConsumeOpenTaskId: () -> Unit = {},
) {
    val navController = rememberNavController()
    val todayViewModel: TodayViewModel = viewModel()
    val tasks by todayViewModel.tasks
    val todayLoggedSeconds by todayViewModel.todayLoggedSeconds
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
    var pairingFeedback by remember { mutableStateOf<String?>(null) }
    var searchQuery by remember { mutableStateOf("") }
    var selectedTaskId by remember { mutableStateOf<Long?>(null) }
    var selectedCalendarDate by remember { mutableStateOf(TaskQueries.startOfDay(Date())) }
    var calendarDisplayedMonth by remember { mutableStateOf(TaskQueries.startOfMonth(Date())) }

    val showToast: (String) -> Unit = { msg ->
        toastMessage = msg
        toastSeq += 1
    }

    val navigateToDestination: (String) -> Unit = { destRoute ->
        if (route?.startsWith(ROUTE_TASK_DETAIL) == true ||
            route == ROUTE_QR_SCANNER ||
            route == ROUTE_FOCUS_STATS
        ) {
            navController.popBackStack()
        }
        if (navController.currentBackStackEntry?.destination?.route != destRoute) {
            navController.navigate(destRoute) {
                popUpTo(ROUTE_TODAY) {
                    inclusive = false
                    saveState = true
                }
                launchSingleTop = true
                restoreState = true
            }
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                todayViewModel.reloadFromStore()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val todayOpenCount = remember(tasks) {
        TaskQueries.todayTasks(tasks, includeCompleted = false).size
    }
    val inboxOpenCount = remember(tasks) {
        TaskQueries.inboxTasks(tasks, includeCompleted = false).size
    }
    val completedCount = remember(tasks) {
        TaskQueries.completedTasks(tasks).size
    }

    val activeDestinationRoute = remember(route, backStackEntry) {
        when {
            route == ROUTE_QR_SCANNER -> ROUTE_SETTINGS
            route == ROUTE_FOCUS_STATS -> ROUTE_POMODORO
            route?.startsWith(ROUTE_TASK_DETAIL) == true -> {
                val prev = navController.previousBackStackEntry?.destination?.route
                if (prev in listOf(ROUTE_TODAY, ROUTE_INBOX, ROUTE_COMPLETED, ROUTE_CALENDAR)) prev!! else ROUTE_TODAY
            }
            else -> route ?: ROUTE_TODAY
        }
    }

    val headerSubtitle = remember(route, todayLoggedSeconds, calendarDisplayedMonth) {
        when (route) {
            ROUTE_TODAY -> {
                val mins = todayLoggedSeconds / 60
                val date = shortTodayLabel()
                if (mins > 0) "$date · ${mins}m focused" else date
            }
            ROUTE_INBOX -> "Unscheduled"
            ROUTE_COMPLETED -> "Finished tasks"
            ROUTE_CALENDAR -> SimpleDateFormat("MMMM yyyy", Locale.getDefault()).format(calendarDisplayedMonth)
            ROUTE_POMODORO -> "One thing at a time."
            ROUTE_SETTINGS -> "Local-first · Sync optional"
            else -> ""
        }
    }

    val onToggleQuickTimer: () -> Unit = {
        val active = timerState.taskId != 0L || timerState.taskTitle.isNotBlank()
        when {
            timerState.isStarting -> {
                pomodoroViewModel.reset()
                showToast("Timer cancelled")
            }
            timerState.isRunning -> pomodoroViewModel.pause()
            active -> pomodoroViewModel.resume()
            else -> {
                val target = tasks.firstOrNull { it.id == selectedTaskId && !it.done }
                    ?: TaskQueries.pomodoroCandidates(tasks).firstOrNull()
                if (target != null) {
                    val dur = if (selectedMode == "stopwatch") 0 else (target.durationMin?.times(60) ?: selectedDurationSec)
                    pomodoroViewModel.start(target, dur, selectedMode)
                } else {
                    pomodoroViewModel.startAdHoc(selectedDurationSec, selectedMode)
                }
            }
        }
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
            onConsumeInitialCelebration()
        }
    }

    LaunchedEffect(pendingOpenTaskId, tasks) {
        val openId = pendingOpenTaskId ?: return@LaunchedEffect
        onConsumeOpenTaskId()
        if (tasks.any { it.id == openId }) {
            selectedTaskId = openId
            navController.navigate("$ROUTE_TASK_DETAIL/$openId") {
                launchSingleTop = true
            }
        }
    }

    LaunchedEffect(pendingPairingEvent?.id) {
        val event = pendingPairingEvent ?: return@LaunchedEffect
        onConsumePairingEvent()
        if (event.feedback != null) {
            pairingFeedback = event.feedback
        }
        showToast(event.toastMessage)
        if (event.navigateToSettings) {
            navigateToDestination(ROUTE_SETTINGS)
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
            FocusAppShell(
                currentRoute = route,
                activeDestinationRoute = activeDestinationRoute,
                headerSubtitle = headerSubtitle,
                todayOpenCount = todayOpenCount,
                inboxOpenCount = inboxOpenCount,
                completedCount = completedCount,
                timerState = timerState,
                selectedMode = selectedMode,
                selectedDurationSec = selectedDurationSec,
                syncUi = syncUi,
                searchQuery = searchQuery,
                onSearchQueryChange = { searchQuery = it },
                motionEnabled = motionEnabled,
                onSelectDestination = navigateToDestination,
                onToggleQuickTimer = onToggleQuickTimer,
            ) { isCompactShell ->
                NavHost(
                    navController = navController,
                    startDestination = ROUTE_TODAY,
                    enterTransition = {
                        if (motionEnabled) fadeIn(tween(180)) else fadeIn(tween(0))
                    },
                    exitTransition = {
                        if (motionEnabled) fadeOut(tween(150)) else fadeOut(tween(0))
                    },
                    modifier = Modifier.fillMaxSize(),
                ) {
                    composable(ROUTE_TODAY) {
                        TodayScreen(
                            navController = navController,
                            viewModel = todayViewModel,
                            pomodoro = pomodoroViewModel,
                            timerState = timerState,
                            selectedMode = selectedMode,
                            selectedTaskId = selectedTaskId,
                            onSelectTask = { selectedTaskId = it },
                            searchQuery = searchQuery,
                            onClearSearch = { searchQuery = "" },
                            onNavigateDestination = navigateToDestination,
                            onShowToast = showToast,
                        )
                    }
                    composable(ROUTE_INBOX) {
                        InboxScreen(
                            navController = navController,
                            viewModel = todayViewModel,
                            pomodoro = pomodoroViewModel,
                            timerState = timerState,
                            selectedMode = selectedMode,
                            selectedTaskId = selectedTaskId,
                            onSelectTask = { selectedTaskId = it },
                            searchQuery = searchQuery,
                            onClearSearch = { searchQuery = "" },
                            onNavigateDestination = navigateToDestination,
                            onShowToast = showToast,
                        )
                    }
                    composable(ROUTE_COMPLETED) {
                        CompletedScreen(
                            navController = navController,
                            viewModel = todayViewModel,
                            pomodoro = pomodoroViewModel,
                            timerState = timerState,
                            selectedTaskId = selectedTaskId,
                            onSelectTask = { selectedTaskId = it },
                            searchQuery = searchQuery,
                            onClearSearch = { searchQuery = "" },
                            onNavigateDestination = navigateToDestination,
                            onShowToast = showToast,
                        )
                    }
                    composable(ROUTE_CALENDAR) {
                        CalendarScreen(
                            navController = navController,
                            viewModel = todayViewModel,
                            pomodoro = pomodoroViewModel,
                            timerState = timerState,
                            selectedMode = selectedMode,
                            isCompactShell = isCompactShell,
                            selectedDate = selectedCalendarDate,
                            onSelectDate = { selectedCalendarDate = it },
                            onDisplayedMonthChange = { calendarDisplayedMonth = it },
                            selectedTaskId = selectedTaskId,
                            onSelectTask = { selectedTaskId = it },
                            searchQuery = searchQuery,
                            onSearchQueryChange = { searchQuery = it },
                            onClearSearch = { searchQuery = "" },
                            onShowToast = showToast,
                        )
                    }
                    composable(ROUTE_POMODORO) {
                        PomodoroScreen(
                            viewModel = todayViewModel,
                            pomodoro = pomodoroViewModel,
                            timerState = timerState,
                            selectedMode = selectedMode,
                            selectedDurationSec = selectedDurationSec,
                            selectedTaskId = selectedTaskId,
                            onSelectTask = { selectedTaskId = it },
                            onOpenStats = {
                                if (navController.currentBackStackEntry?.destination?.route != ROUTE_FOCUS_STATS) {
                                    navController.navigate(ROUTE_FOCUS_STATS) { launchSingleTop = true }
                                }
                            },
                            onShowToast = showToast,
                        )
                    }
                    composable(ROUTE_FOCUS_STATS) {
                        FocusStatsScreen(
                            viewModel = todayViewModel,
                            dataRevision = dataRevision,
                            onClose = { navController.popBackStack() },
                        )
                    }
                    composable(ROUTE_SETTINGS) {
                        SettingsScreen(
                            pomodoro = pomodoroViewModel,
                            syncUi = syncUi,
                            isCompactShell = isCompactShell,
                            breakLengthSeconds = timerState.breakLengthSeconds,
                            pairingFeedback = pairingFeedback,
                            onClearPairingFeedback = { pairingFeedback = null },
                            onOpenScanner = {
                                if (navController.currentBackStackEntry?.destination?.route != ROUTE_QR_SCANNER) {
                                    navController.navigate(ROUTE_QR_SCANNER) { launchSingleTop = true }
                                }
                            },
                            onShowToast = showToast,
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
                    composable(ROUTE_QR_SCANNER) {
                        QrScannerScreen(
                            onPaired = { payload ->
                                pomodoroViewModel.saveSyncSettings(payload.serverUrl, payload.token)
                                pomodoroViewModel.syncNow()
                                pairingFeedback = "Paired with ${payload.serverUrl}. Syncing…"
                                showToast("Paired with server · syncing started")
                                navController.popBackStack()
                            },
                            onCancel = { navController.popBackStack() },
                        )
                    }
                }
            }

            if (celebration != null) {
                CelebrationOverlay(
                    moment = celebration!!,
                    motionEnabled = motionEnabled,
                    onDismiss = pomodoroViewModel::dismissCelebration,
                )
            } else if (timerState.isStarting) {
                StartingOverlay(
                    state = timerState,
                    motionEnabled = motionEnabled,
                    onCancel = pomodoroViewModel::reset,
                )
            }

            val toastBottomPadding = if (route in listOf(
                    ROUTE_TODAY,
                    ROUTE_INBOX,
                    ROUTE_COMPLETED,
                    ROUTE_CALENDAR,
                    ROUTE_POMODORO,
                    ROUTE_SETTINGS,
                )
            ) {
                78.dp
            } else {
                28.dp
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
                    .padding(horizontal = 20.dp, vertical = toastBottomPadding),
            ) {
                toastMessage?.let { msg ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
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
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        visible = true
        runCatching { focusRequester.requestFocus() }
    }

    val trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
    val arcColor = FocusColors.pauseAccent()
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.52f))
            .focusRequester(focusRequester)
            .focusable()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClickLabel = "Cancel",
                onClick = onCancel,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Box(modifier = Modifier.safeDrawingPadding()) {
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
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .padding(24.dp)
                        .widthIn(max = 420.dp)
                        .pointerInput(Unit) { detectTapGestures { } },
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
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(moment) {
        visible = true
        runCatching { focusRequester.requestFocus() }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.56f))
            .focusRequester(focusRequester)
            .focusable()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClickLabel = "Dismiss",
                onClick = onDismiss,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Box(modifier = Modifier.safeDrawingPadding()) {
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
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                    border = BorderStroke(1.dp, accent.copy(alpha = 0.35f)),
                    modifier = Modifier
                        .padding(24.dp)
                        .widthIn(max = 420.dp)
                        .pointerInput(Unit) { detectTapGestures { } },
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
                                contentColor = FocusColors.onAccent(),
                            ),
                        ) {
                            Text(if (moment.kind == "break_start") "Start break" else "Got it")
                        }
                    }
                }
            }
        }
    }
}
