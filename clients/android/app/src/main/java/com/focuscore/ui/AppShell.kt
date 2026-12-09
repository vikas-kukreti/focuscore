package com.focuscore.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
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
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.DateRange
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.focuscore.model.TimerUiState
import com.focuscore.ui.theme.FocusColors
import com.focuscore.viewmodel.SyncStatusUi
import kotlinx.coroutines.launch
import java.util.Calendar

const val ROUTE_TODAY = "today"
const val ROUTE_INBOX = "inbox"
const val ROUTE_COMPLETED = "completed"
const val ROUTE_CALENDAR = "calendar"
const val ROUTE_POMODORO = "pomodoro"
const val ROUTE_SETTINGS = "settings"
const val ROUTE_FOCUS_STATS = "focus_stats"
const val ROUTE_TASK_DETAIL = "task_detail"
const val ROUTE_QR_SCANNER = "qr_scanner"

enum class FocusDestination(
    val route: String,
    val label: String,
    val supportsSearch: Boolean,
) {
    Today(ROUTE_TODAY, "Today", supportsSearch = true),
    Inbox(ROUTE_INBOX, "Inbox", supportsSearch = true),
    Completed(ROUTE_COMPLETED, "Completed", supportsSearch = true),
    Calendar(ROUTE_CALENDAR, "Calendar", supportsSearch = true),
    Pomodoro(ROUTE_POMODORO, "Pomodoro", supportsSearch = false),
    Settings(ROUTE_SETTINGS, "Settings", supportsSearch = false),
    ;

    fun icon(isSelected: Boolean): ImageVector = when (this) {
        Today -> FocusIcons.Today
        Inbox -> FocusIcons.Inbox
        Completed -> FocusIcons.Completed
        Calendar -> if (isSelected) Icons.Filled.DateRange else Icons.Outlined.DateRange
        Pomodoro -> FocusIcons.Timer
        Settings -> if (isSelected) Icons.Filled.Settings else Icons.Outlined.Settings
    }

    companion object {
        val drawerTaskDestinations = listOf(Today, Inbox, Completed)
        val wideTaskDestinations = listOf(Today, Inbox, Completed, Calendar)
        val workspaceDestinations = listOf(Pomodoro, Settings)

        fun fromRoute(route: String?): FocusDestination? =
            entries.firstOrNull { it.route == route }
    }
}

private enum class PhoneBottomTab(
    val route: String,
    val label: String,
) {
    Tasks(ROUTE_TODAY, "Tasks"),
    Calendar(ROUTE_CALENDAR, "Calendar"),
    Pomodoro(ROUTE_POMODORO, "Pomodoro"),
    Settings(ROUTE_SETTINGS, "Settings"),
}

@Composable
fun FocusAppShell(
    currentRoute: String?,
    activeDestinationRoute: String,
    headerSubtitle: String,
    todayOpenCount: Int,
    inboxOpenCount: Int,
    completedCount: Int,
    timerState: TimerUiState,
    selectedMode: String,
    selectedDurationSec: Int,
    syncUi: SyncStatusUi,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    motionEnabled: Boolean,
    onSelectDestination: (String) -> Unit,
    onToggleQuickTimer: () -> Unit,
    content: @Composable (isCompactShell: Boolean) -> Unit,
) {
    val activeDestination = FocusDestination.fromRoute(currentRoute)
    val isTopLevel = activeDestination != null
    val isFullScreenPush = !isTopLevel
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    var narrowSearchOpen by remember { mutableStateOf(false) }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isWideLayout = maxWidth >= 840.dp

        val navigateAndCloseDrawer: (String) -> Unit = { destRoute ->
            onSelectDestination(destRoute)
            if (!isWideLayout) {
                scope.launch { drawerState.close() }
            }
        }

        if (isWideLayout) {
            if (isFullScreenPush) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background,
                ) {
                    content(false)
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background)
                        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Vertical + WindowInsetsSides.Start)),
                ) {
                    SidebarPanel(
                        isPhoneDrawer = false,
                        activeRoute = activeDestinationRoute,
                        todayOpenCount = todayOpenCount,
                        inboxOpenCount = inboxOpenCount,
                        completedCount = completedCount,
                        timerState = timerState,
                        selectedMode = selectedMode,
                        selectedDurationSec = selectedDurationSec,
                        syncUi = syncUi,
                        searchQuery = searchQuery,
                        onSearchQueryChange = { next ->
                            onSearchQueryChange(next)
                            if (next.isNotBlank() && !activeDestination.supportsSearch) {
                                onSelectDestination(ROUTE_TODAY)
                            }
                        },
                        onSearchSubmit = {},
                        motionEnabled = motionEnabled,
                        onSelectDestination = navigateAndCloseDrawer,
                        modifier = Modifier
                            .width(236.dp)
                            .fillMaxHeight(),
                    )

                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.End))
                            .padding(top = 10.dp, end = 10.dp, bottom = 10.dp),
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        Column(modifier = Modifier.fillMaxSize()) {
                            ShellTopBar(
                                destination = activeDestination,
                                subtitle = headerSubtitle,
                                showMenuButton = false,
                                onOpenMenu = {},
                                timerState = timerState,
                                selectedMode = selectedMode,
                                selectedDurationSec = selectedDurationSec,
                                motionEnabled = motionEnabled,
                                onOpenPomodoro = { navigateAndCloseDrawer(ROUTE_POMODORO) },
                                onToggleQuickTimer = onToggleQuickTimer,
                                searchActive = searchQuery.isNotEmpty(),
                                onToggleSearch = {
                                    if (searchQuery.isNotEmpty()) onSearchQueryChange("")
                                },
                                showSearchToggle = false,
                            )
                            if (activeDestination.supportsSearch && searchQuery.isNotEmpty()) {
                                ActiveSearchBanner(
                                    query = searchQuery,
                                    onClear = { onSearchQueryChange("") },
                                )
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                                content(false)
                            }
                        }
                    }
                }
            }
        } else {
            BackHandler(enabled = drawerState.isOpen) {
                scope.launch { drawerState.close() }
            }

            ModalNavigationDrawer(
                drawerState = drawerState,
                gesturesEnabled = isTopLevel,
                scrimColor = Color.Black.copy(alpha = 0.65f),
                drawerContent = {
                    ModalDrawerSheet(
                        modifier = Modifier.width(288.dp),
                        drawerContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                        drawerContentColor = MaterialTheme.colorScheme.onSurface,
                        drawerShape = RoundedCornerShape(topEnd = 20.dp, bottomEnd = 20.dp),
                    ) {
                        SidebarPanel(
                            isPhoneDrawer = true,
                            activeRoute = activeDestinationRoute,
                            todayOpenCount = todayOpenCount,
                            inboxOpenCount = inboxOpenCount,
                            completedCount = completedCount,
                            timerState = timerState,
                            selectedMode = selectedMode,
                            selectedDurationSec = selectedDurationSec,
                            syncUi = syncUi,
                            searchQuery = searchQuery,
                            onSearchQueryChange = onSearchQueryChange,
                            onSearchSubmit = {
                                if (activeDestination == null || !activeDestination.supportsSearch) {
                                    navigateAndCloseDrawer(ROUTE_TODAY)
                                } else {
                                    scope.launch { drawerState.close() }
                                }
                            },
                            motionEnabled = motionEnabled,
                            onSelectDestination = navigateAndCloseDrawer,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                },
            ) {
                if (isFullScreenPush) {
                    Surface(
                        modifier = Modifier.fillMaxSize(),
                        color = MaterialTheme.colorScheme.background,
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .windowInsetsPadding(WindowInsets.safeDrawing),
                        ) {
                            content(true)
                        }
                    }
                } else {
                    val showShellTopBar = activeDestination == FocusDestination.Today ||
                        activeDestination == FocusDestination.Inbox ||
                        activeDestination == FocusDestination.Completed

                    Scaffold(
                        containerColor = MaterialTheme.colorScheme.background,
                        contentWindowInsets = WindowInsets.safeDrawing.only(
                            WindowInsetsSides.Top + WindowInsetsSides.Horizontal
                        ),
                        bottomBar = {
                            PhoneBottomNavBar(
                                activeRoute = activeDestinationRoute,
                                timerRunning = timerState.isRunning,
                                motionEnabled = motionEnabled,
                                onSelectTab = { tabRoute ->
                                    if (tabRoute == ROUTE_TODAY &&
                                        activeDestinationRoute in listOf(ROUTE_TODAY, ROUTE_INBOX, ROUTE_COMPLETED)
                                    ) {
                                        onSelectDestination(ROUTE_TODAY)
                                    } else {
                                        onSelectDestination(tabRoute)
                                    }
                                },
                            )
                        },
                    ) { innerPadding ->
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(innerPadding),
                        ) {
                            if (showShellTopBar) {
                                ShellTopBar(
                                    destination = activeDestination,
                                    subtitle = headerSubtitle,
                                    showMenuButton = true,
                                    onOpenMenu = { scope.launch { drawerState.open() } },
                                    timerState = timerState,
                                    selectedMode = selectedMode,
                                    selectedDurationSec = selectedDurationSec,
                                    motionEnabled = motionEnabled,
                                    onOpenPomodoro = { navigateAndCloseDrawer(ROUTE_POMODORO) },
                                    onToggleQuickTimer = onToggleQuickTimer,
                                    searchActive = narrowSearchOpen || searchQuery.isNotEmpty(),
                                    onToggleSearch = {
                                        if (narrowSearchOpen || searchQuery.isNotEmpty()) {
                                            onSearchQueryChange("")
                                            narrowSearchOpen = false
                                        } else {
                                            narrowSearchOpen = true
                                        }
                                    },
                                    showSearchToggle = activeDestination.supportsSearch,
                                )
                                AnimatedVisibility(
                                    visible = activeDestination.supportsSearch &&
                                        (narrowSearchOpen || searchQuery.isNotEmpty()),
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
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(start = 16.dp, end = 16.dp, bottom = 10.dp),
                                    ) {
                                        SidebarSearchField(
                                            value = searchQuery,
                                            onValueChange = onSearchQueryChange,
                                            onClearOrClose = {
                                                if (searchQuery.isNotEmpty()) {
                                                    onSearchQueryChange("")
                                                } else {
                                                    narrowSearchOpen = false
                                                }
                                            },
                                        )
                                    }
                                }
                            }
                            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                                content(true)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PhoneBottomNavBar(
    activeRoute: String,
    timerRunning: Boolean,
    motionEnabled: Boolean,
    onSelectTab: (String) -> Unit,
) {
    val activeTab = when (activeRoute) {
        ROUTE_TODAY, ROUTE_INBOX, ROUTE_COMPLETED -> PhoneBottomTab.Tasks
        ROUTE_CALENDAR -> PhoneBottomTab.Calendar
        ROUTE_POMODORO -> PhoneBottomTab.Pomodoro
        ROUTE_SETTINGS -> PhoneBottomTab.Settings
        else -> PhoneBottomTab.Tasks
    }
    val todayNumber = remember {
        Calendar.getInstance().get(Calendar.DAY_OF_MONTH).toString()
    }

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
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
                    .navigationBarsPadding()
                    .height(58.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PhoneBottomTab.entries.forEach { tab ->
                    val isSelected = tab == activeTab
                    val tint by animateColorAsState(
                        targetValue = if (isSelected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        animationSpec = tween(durationMillis = if (motionEnabled) 180 else 0),
                        label = "bottom-tab-tint",
                    )

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clickable(role = Role.Tab) { onSelectTab(tab.route) }
                            .semantics {
                                contentDescription = tab.label
                                selected = isSelected
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        when (tab) {
                            PhoneBottomTab.Tasks -> {
                                Icon(
                                    imageVector = if (isSelected) {
                                        FocusIcons.TasksTabFilled
                                    } else {
                                        FocusIcons.TasksTabOutline
                                    },
                                    contentDescription = null,
                                    tint = tint,
                                    modifier = Modifier.size(23.dp),
                                )
                            }
                            PhoneBottomTab.Calendar -> {
                                CalendarBadgeIcon(
                                    dayText = todayNumber,
                                    isSelected = isSelected,
                                    tint = tint,
                                )
                            }
                            PhoneBottomTab.Pomodoro -> {
                                Box(contentAlignment = Alignment.TopEnd) {
                                    Icon(
                                        imageVector = if (isSelected) {
                                            FocusIcons.PomodoroTabFilled
                                        } else {
                                            FocusIcons.PomodoroTabOutline
                                        },
                                        contentDescription = null,
                                        tint = tint,
                                        modifier = Modifier.size(23.dp),
                                    )
                                    if (timerRunning && !isSelected) {
                                        Box(
                                            modifier = Modifier
                                                .size(7.dp)
                                                .clip(CircleShape)
                                                .background(MaterialTheme.colorScheme.primary),
                                        )
                                    }
                                }
                            }
                            PhoneBottomTab.Settings -> {
                                Icon(
                                    imageVector = if (isSelected) {
                                        FocusIcons.SettingsTabFilled
                                    } else {
                                        FocusIcons.SettingsTabOutline
                                    },
                                    contentDescription = null,
                                    tint = tint,
                                    modifier = Modifier.size(23.dp),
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
private fun CalendarBadgeIcon(
    dayText: String,
    isSelected: Boolean,
    tint: Color,
) {
    val bgColor = if (isSelected) tint else Color.Transparent
    val borderColor = tint
    val textColor = if (isSelected) MaterialTheme.colorScheme.onPrimary else tint
    Box(
        modifier = Modifier
            .size(21.dp)
            .clip(RoundedCornerShape(5.dp))
            .background(bgColor)
            .border(width = 1.9.dp, color = borderColor, shape = RoundedCornerShape(5.dp)),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = dayText,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 10.sp,
                lineHeight = 10.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
            ),
            color = textColor,
        )
    }
}

@Composable
private fun ShellTopBar(
    destination: FocusDestination,
    subtitle: String,
    showMenuButton: Boolean,
    onOpenMenu: () -> Unit,
    timerState: TimerUiState,
    selectedMode: String,
    selectedDurationSec: Int,
    motionEnabled: Boolean,
    onOpenPomodoro: () -> Unit,
    onToggleQuickTimer: () -> Unit,
    searchActive: Boolean,
    onToggleSearch: () -> Unit,
    showSearchToggle: Boolean,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = if (showMenuButton) 8.dp else 20.dp,
                end = if (showMenuButton) 12.dp else 20.dp,
                top = 10.dp,
                bottom = 8.dp,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (showMenuButton) {
            IconButton(
                onClick = onOpenMenu,
                modifier = Modifier.size(44.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.Menu,
                    contentDescription = "Open navigation menu",
                    tint = MaterialTheme.colorScheme.onBackground,
                )
            }
            Spacer(Modifier.width(4.dp))
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = destination.label,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle.isNotBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        if (destination.supportsSearch && (timerState.taskId != 0L || timerState.taskTitle.isNotBlank() || !showMenuButton)) {
            Spacer(Modifier.width(8.dp))
            CompactTimerChip(
                state = timerState,
                selectedMode = selectedMode,
                selectedDurationSec = selectedDurationSec,
                motionEnabled = motionEnabled,
                onOpenPomodoro = onOpenPomodoro,
                onToggleAction = onToggleQuickTimer,
            )
        }

        if (showSearchToggle) {
            Spacer(Modifier.width(4.dp))
            IconButton(
                onClick = onToggleSearch,
                modifier = Modifier.size(44.dp),
            ) {
                Icon(
                    imageVector = if (searchActive) Icons.Filled.Close else Icons.Filled.Search,
                    contentDescription = if (searchActive) "Close search" else "Search tasks",
                    tint = if (searchActive) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.size(21.dp),
                )
            }
        }
    }
}

@Composable
private fun ActiveSearchBanner(
    query: String,
    onClear: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 20.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "Filtering by “${query.trim()}”",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = "Clear",
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .clickable(onClick = onClear)
                .padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}

@Composable
private fun SidebarPanel(
    isPhoneDrawer: Boolean,
    activeRoute: String,
    todayOpenCount: Int,
    inboxOpenCount: Int,
    completedCount: Int,
    timerState: TimerUiState,
    selectedMode: String,
    selectedDurationSec: Int,
    syncUi: SyncStatusUi,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    onSearchSubmit: () -> Unit,
    motionEnabled: Boolean,
    onSelectDestination: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(modifier = modifier.background(MaterialTheme.colorScheme.surfaceContainer)) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .padding(horizontal = 12.dp, vertical = 14.dp),
        ) {
            // Brand header: FocusCore mark + wordmark + Settings icon on phone drawer
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FocusMark(size = 24.dp)
                Spacer(Modifier.width(10.dp))
                Text(
                    text = "FocusCore",
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    modifier = Modifier.weight(1f),
                )
                if (isPhoneDrawer) {
                    IconButton(
                        onClick = { onSelectDestination(ROUTE_SETTINGS) },
                        modifier = Modifier.size(40.dp),
                    ) {
                        Icon(
                            imageVector = FocusIcons.SettingsTabOutline,
                            contentDescription = "Settings",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                } else {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    ) {
                        Text(
                            text = "Personal",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                        )
                    }
                }
            }

            Spacer(Modifier.height(10.dp))
            SidebarSearchField(
                value = searchQuery,
                onValueChange = onSearchQueryChange,
                onClearOrClose = { onSearchQueryChange("") },
                onSubmit = onSearchSubmit,
            )

            Spacer(Modifier.height(14.dp))

            val taskList = if (isPhoneDrawer) {
                FocusDestination.drawerTaskDestinations
            } else {
                FocusDestination.wideTaskDestinations
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                SidebarSection(title = "TASKS") {
                    taskList.forEach { dest ->
                        val count = when (dest) {
                            FocusDestination.Today -> todayOpenCount
                            FocusDestination.Inbox -> inboxOpenCount
                            FocusDestination.Completed -> completedCount
                            else -> 0
                        }
                        SidebarNavRow(
                            destination = dest,
                            selected = activeRoute == dest.route,
                            count = count.takeIf { it > 0 },
                            showActiveDot = false,
                            dotColor = MaterialTheme.colorScheme.primary,
                            dotBreathing = false,
                            motionEnabled = motionEnabled,
                            onClick = { onSelectDestination(dest.route) },
                        )
                    }
                }

                if (!isPhoneDrawer) {
                    SidebarSection(title = "WORKSPACE") {
                        val timerActive = timerState.taskId != 0L || timerState.taskTitle.isNotBlank()
                        val timerAccent = timerAccentColor(timerState, motionEnabled)
                        FocusDestination.workspaceDestinations.forEach { dest ->
                            SidebarNavRow(
                                destination = dest,
                                selected = activeRoute == dest.route,
                                count = null,
                                showActiveDot = dest == FocusDestination.Pomodoro && timerActive,
                                dotColor = timerAccent,
                                dotBreathing = timerState.isRunning,
                                motionEnabled = motionEnabled,
                                onClick = { onSelectDestination(dest.route) },
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            SidebarTimerCard(
                state = timerState,
                selectedMode = selectedMode,
                selectedDurationSec = selectedDurationSec,
                motionEnabled = motionEnabled,
                onClick = { onSelectDestination(ROUTE_POMODORO) },
            )

            Spacer(Modifier.height(8.dp))

            SidebarSyncRow(
                syncUi = syncUi,
                onClick = { onSelectDestination(ROUTE_SETTINGS) },
            )
        }

        if (!isPhoneDrawer) {
            VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }
    }
}

@Composable
private fun SidebarSection(
    title: String,
    content: @Composable () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 10.sp,
                letterSpacing = 0.7.sp,
                fontWeight = FontWeight.SemiBold,
            ),
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 2.dp),
        )
        content()
    }
}

@Composable
private fun SidebarNavRow(
    destination: FocusDestination,
    selected: Boolean,
    count: Int?,
    showActiveDot: Boolean,
    dotColor: Color,
    dotBreathing: Boolean,
    motionEnabled: Boolean,
    onClick: () -> Unit,
) {
    val bg = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent
    val iconTint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    val textColor = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(bg)
            .clickable(role = Role.Tab, onClick = onClick)
            .semantics { this.selected = selected }
            .padding(horizontal = 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = destination.icon(selected),
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(19.dp),
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = destination.label,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            ),
            color = textColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (showActiveDot) {
            StatusDot(
                color = dotColor,
                breathing = dotBreathing,
                motionEnabled = motionEnabled,
                size = 7.dp,
            )
        } else if (count != null) {
            Text(
                text = count.toString(),
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Medium,
                ),
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
fun SidebarSearchField(
    value: String,
    onValueChange: (String) -> Unit,
    onClearOrClose: () -> Unit,
    onSubmit: () -> Unit = {},
) {
    val focusManager = LocalFocusManager.current
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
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
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(8.dp))
            Box(modifier = Modifier.weight(1f)) {
                if (value.isEmpty()) {
                    Text(
                        text = "Search tasks…",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodySmall.copy(
                        color = MaterialTheme.colorScheme.onSurface,
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = {
                        focusManager.clearFocus()
                        onSubmit()
                    }),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (value.isNotEmpty()) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = "Clear search",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .size(18.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onClearOrClose),
                )
            }
        }
    }
}

@Composable
private fun SidebarTimerCard(
    state: TimerUiState,
    selectedMode: String,
    selectedDurationSec: Int,
    motionEnabled: Boolean,
    onClick: () -> Unit,
) {
    val active = state.taskId != 0L || state.taskTitle.isNotBlank()
    val isBreak = state.phase == "break" && active
    val effectiveMode = if (active) state.mode else selectedMode
    val isStopwatch = effectiveMode == "stopwatch"
    val accent = timerAccentColor(state, motionEnabled)
    val status = timerStatusText(state)
    val clockText = when {
        state.isStarting -> "${state.startingSeconds}s"
        isStopwatch -> formatClock(if (active) state.elapsedSeconds else 0L)
        active -> formatClock(state.remainingSeconds)
        else -> formatClock(selectedDurationSec.toLong())
    }
    val subtitle = when {
        isBreak -> "Take a break"
        state.taskTitle.isNotBlank() -> state.taskTitle
        else -> "No active task"
    }

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .semantics { contentDescription = "Pomodoro timer $status $clockText" },
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                StatusDot(
                    color = accent,
                    breathing = state.isRunning,
                    motionEnabled = motionEnabled,
                    size = 6.dp,
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = status,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 10.sp,
                        letterSpacing = 0.6.sp,
                        fontWeight = FontWeight.SemiBold,
                    ),
                    color = accent,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = clockText,
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                    ),
                    color = if (active || state.isStarting) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                color = if (active) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun SidebarSyncRow(
    syncUi: SyncStatusUi,
    onClick: () -> Unit,
) {
    val dotColor = syncDotColor(syncUi)
    val label = syncStatusSummary(syncUi)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(dotColor),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (syncUi.status == "error") {
                FocusColors.errorAccent()
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
