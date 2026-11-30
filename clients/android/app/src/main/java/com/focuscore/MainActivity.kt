package com.focuscore

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.focuscore.model.Task
import com.focuscore.model.TimeboxSlot
import com.focuscore.viewmodel.PomodoroViewModel
import com.focuscore.viewmodel.TimeboxViewModel
import com.focuscore.viewmodel.TodayViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : ComponentActivity() {
    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        com.focuscore.core.FocusCoreClient.init()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        setContent {
            FocusCoreApp()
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
private const val ROUTE_TASK_DETAIL = "task_detail"

@Composable
fun FocusCoreApp() {
    val navController = rememberNavController()
    val todayViewModel: TodayViewModel = viewModel()
    MaterialTheme {
        Scaffold(
            bottomBar = { FocusBottomNav(navController) },
            floatingActionButton = {
                val backStackEntry by navController.currentBackStackEntryAsState()
                if (backStackEntry?.destination?.route == ROUTE_TODAY) {
                    QuickAddFab(todayViewModel)
                }
            }
        ) { padding ->
            NavHost(
                navController = navController,
                startDestination = ROUTE_TODAY,
                modifier = Modifier.fillMaxSize().padding(padding)
            ) {
                composable(ROUTE_TODAY) {
                    TodayScreen(navController, todayViewModel)
                }
                composable(ROUTE_INBOX) {
                    InboxScreen(navController, todayViewModel)
                }
                composable("$ROUTE_TASK_DETAIL/{taskId}") { backStackEntry ->
                    val taskId = backStackEntry.arguments?.getString("taskId")?.toLongOrNull() ?: 0L
                    TaskDetailScreen(taskId, navController, todayViewModel)
                }
                composable(ROUTE_TIMEBOX) {
                    TimeboxScreen()
                }
            }
        }
    }
}

/** Bottom navigation: Today / Inbox / Timebox. */
@Composable
fun FocusBottomNav(navController: NavController) {
    val backStackEntry by navController.currentBackStackEntryAsState()
    val route = backStackEntry?.destination?.route ?: ""
    Surface(tonalElevation = 3.dp) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            listOf(ROUTE_TODAY to "Today", ROUTE_INBOX to "Inbox", ROUTE_TIMEBOX to "Timebox")
                .forEach { (target, label) ->
                    val modifier = Modifier.weight(1f)
                    if (route == target) {
                        FilledTonalButton(
                            onClick = { navController.navigate(target) },
                            modifier = modifier
                        ) { Text(text = label) }
                    } else {
                        TextButton(
                            onClick = { navController.navigate(target) },
                            modifier = modifier
                        ) { Text(text = label) }
                    }
                }
        }
    }
}

/** FAB that opens the quick-add task dialog on the Today screen. */
@Composable
fun QuickAddFab(viewModel: TodayViewModel) {
    var open by remember { mutableStateOf(false) }
    var title by remember { mutableStateOf("") }

    FloatingActionButton(onClick = { open = true }) {
        Text(text = "+", style = MaterialTheme.typography.headlineSmall)
    }

    if (open) {
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text(text = "Quick add") },
            text = {
                TextField(
                    value = title,
                    onValueChange = { title = it },
                    placeholder = { Text(text = "New task…") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (title.isNotBlank()) {
                            viewModel.quickAdd(title)
                            title = ""
                            open = false
                        }
                    }
                ) { Text(text = "Add") }
            },
            dismissButton = {
                TextButton(onClick = { open = false }) { Text(text = "Cancel") }
            }
        )
    }
}

private fun formatTime(millis: Long): String =
    SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(millis))

/** Single task row: done checkbox, title/notes, timebox chip or Schedule button. */
@Composable
fun TaskRow(task: Task, navController: NavController, viewModel: TodayViewModel) {
    val timeLabel = task.timeboxAt?.let { formatTime(it) }
    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { navController.navigate("$ROUTE_TASK_DETAIL/${task.id}") }
                .padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Checkbox(
                checked = task.done,
                onCheckedChange = { viewModel.toggleDone(task) }
            )
            Column(modifier = Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(
                    text = task.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (task.done) 0.5f else 1f)
                )
                if (task.notes.isNotEmpty()) {
                    Text(text = task.notes, style = MaterialTheme.typography.bodySmall, maxLines = 1)
                }
                timeLabel?.let {
                    Text(
                        text = "Timebox • $it",
                        style = MaterialTheme.typography.labelSmall
                    )
                }
            }
            if (task.timeboxAt == null) {
                Button(onClick = { navController.navigate(ROUTE_TIMEBOX) }) {
                    Text(text = "Schedule")
                }
            }
        }
        HorizontalDivider()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TodayScreen(navController: NavController, viewModel: TodayViewModel) {
    val tasks by viewModel.tasks
    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(title = { Text(text = "Today") })
        LazyColumn(modifier = Modifier.weight(1f)) {
            items(items = tasks, key = { it.id }) { task ->
                TaskRow(task, navController, viewModel)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InboxScreen(navController: NavController, viewModel: TodayViewModel) {
    val tasks by viewModel.tasks
    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(title = { Text(text = "Inbox") })
        LazyColumn(modifier = Modifier.weight(1f)) {
            items(items = tasks, key = { it.id }) { task ->
                TaskRow(task, navController, viewModel)
            }
        }
    }
}

/** Task detail: editable notes and Pomodoro start/pause/stop. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TaskDetailScreen(taskId: Long, navController: NavController, viewModel: TodayViewModel) {
    val pomodoro: PomodoroViewModel = viewModel()
    val tasks by viewModel.tasks
    val uiState by pomodoro.uiState
    val task = tasks.firstOrNull { it.id == taskId } ?: Task(id = taskId, title = "")
    var notes by remember(task) { mutableStateOf(task.notes) }
    var totalSeconds by remember(task) { mutableIntStateOf(task.pomodoroTotalSeconds) }

    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text(text = task.title) },
            navigationIcon = {
                IconButton(onClick = { navController.popBackStack() }) {
                    Text(text = "←", style = MaterialTheme.typography.titleLarge)
                }
            }
        )
        Text(
            text = "Notes",
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(16.dp)
        )
        OutlinedTextField(
            value = notes,
            onValueChange = { notes = it },
            label = { Text(text = "Notes") },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
        )
        Button(
            onClick = { viewModel.updateNotes(task.id, notes) },
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
        ) { Text(text = "Save notes") }
        Spacer(Modifier.height(8.dp))
        Text(
            text = "Pomodoro",
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(16.dp)
        )
        Text(
            text = "%02d:%02d".format(uiState.remainingSeconds / 60, uiState.remainingSeconds % 60),
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 16.dp)
        )
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(enabled = !uiState.isRunning, onClick = { pomodoro.start(task, totalSeconds) }) {
                Text(text = "Start")
            }
            Button(enabled = uiState.isRunning, onClick = { pomodoro.pause() }) {
                Text(text = "Pause")
            }
            Button(enabled = uiState.isRunning, onClick = { pomodoro.stop() }) {
                Text(text = "Stop")
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(
            modifier = Modifier.padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf(25 * 60, 5 * 60, 15 * 60).forEach { seconds ->
                Button(onClick = { totalSeconds = seconds }) {
                    Text(text = "${seconds / 60}m")
                }
            }
        }
    }
}

/** Timebox schedule: half-hour slots 06:00–23:00, each assignable to a task. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimeboxScreen() {
    val viewModel: TimeboxViewModel = viewModel()
    val slots by viewModel.slots
    var assignSlot by remember { mutableStateOf<TimeboxSlot?>(null) }
    var slotTitle by remember { mutableStateOf("") }

    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(title = { Text(text = "Timebox") })
        Text(
            text = "Schedule focus blocks 06:00–23:00",
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.padding(horizontal = 16.dp)
        )
        LazyColumn(modifier = Modifier.weight(1f)) {
            items(items = slots, key = { it.startMillis }) { slot ->
                val timeLabel = formatTime(slot.startMillis)
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp, horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = timeLabel,
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.width(72.dp)
                    )
                    if (slot.taskId != 0L) {
                        Text(text = slot.taskTitle, modifier = Modifier.weight(1f))
                    } else {
                        Text(
                            text = "Empty slot",
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Button(onClick = { slotTitle = slot.taskTitle; assignSlot = slot }) {
                        Text(text = if (slot.taskId != 0L) "Change" else "Assign")
                    }
                }
                HorizontalDivider()
            }
        }

        assignSlot?.let { slot ->
            AlertDialog(
                onDismissRequest = { assignSlot = null },
                title = { Text(text = "Schedule task") },
                text = {
                    TextField(
                        value = slotTitle,
                        onValueChange = { slotTitle = it },
                        placeholder = { Text(text = "Task name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        if (slotTitle.isNotBlank()) {
                            viewModel.assign(slotTitle, slot)
                            slotTitle = ""
                            assignSlot = null
                        }
                    }) { Text(text = "Schedule") }
                },
                dismissButton = {
                    TextButton(onClick = { assignSlot = null }) { Text(text = "Cancel") }
                }
            )
        }
    }
}
