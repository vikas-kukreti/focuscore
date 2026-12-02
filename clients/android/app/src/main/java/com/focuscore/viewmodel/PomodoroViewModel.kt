package com.focuscore.viewmodel

import android.app.Application
import android.content.Context
import android.content.Intent
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.State
import com.focuscore.core.FocusCoreClient
import com.focuscore.FocusService
import com.focuscore.model.Task
import com.focuscore.model.TimerUiState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit

class PomodoroViewModel(application: Application) : AndroidViewModel(application) {

    private val prefs: android.content.SharedPreferences =
        getApplication<Application>().getSharedPreferences("focuscore", Context.MODE_PRIVATE)

    private val _uiState = mutableStateOf(TimerUiState())
    val uiState: State<TimerUiState>
        get() = _uiState

    init {
        viewModelScope.launch {
            pollTimer()
        }
    }

    /** Polls the native timer every second and republishes UI state. */
    private suspend fun pollTimer() {
        while (true) {
            delay(1000)
            _uiState.value = currentUiState()
        }
    }

    private fun currentUiState(): TimerUiState {
        val startedAt = prefs.getLong("timer_started_at", 0L)
        val total = prefs.getInt("timer_total_seconds", 25 * 60)
        val running = prefs.getBoolean("timer_running", false)
        // While running, derive elapsed from the wall-clock start. While paused,
        // fall back to the elapsed value captured by pause().
        val elapsed = if (running && startedAt > 0) {
            TimeUnit.MILLISECONDS.toSeconds(System.currentTimeMillis() - startedAt).coerceAtLeast(0)
        } else {
            prefs.getInt("timer_elapsed_seconds", 0).toLong()
        }
        val remaining = (total - elapsed).coerceAtLeast(0)
        return TimerUiState(
            isRunning = running,
            taskId = prefs.getLong("current_task_id", 0),
            taskTitle = prefs.getString("current_task_title", "") ?: "",
            elapsedSeconds = elapsed,
            totalSeconds = total.toLong(),
            remainingSeconds = remaining
        )
    }

    fun start(task: Task, totalSeconds: Int = task.pomodoroTotalSeconds) {
        prefs.edit {
            putBoolean("timer_running", true)
            putLong("current_task_id", task.id)
            putString("current_task_title", task.title)
            putLong("timer_started_at", System.currentTimeMillis())
            putInt("timer_total_seconds", totalSeconds)
            putInt("timer_elapsed_seconds", 0)
        }

        // Delegate to native timer (libfocuscore via generated UniFFI bindings).
        FocusCoreClient.timerStart(task.id, totalSeconds)

        // Promote to an ongoing foreground service so the timer survives the background.
        startForegroundService(task.title, totalSeconds)
    }

    fun pause() {
        val startedAt = prefs.getLong("timer_started_at", 0L)
        val elapsed = if (startedAt > 0) {
            TimeUnit.MILLISECONDS.toSeconds(System.currentTimeMillis() - startedAt)
                .coerceAtLeast(0).toInt()
        } else {
            prefs.getInt("timer_elapsed_seconds", 0)
        }
        prefs.edit {
            putBoolean("timer_running", false)
            putInt("timer_elapsed_seconds", elapsed)
            remove("timer_started_at")
        }
        FocusCoreClient.timerPause()
        updateForegroundService(paused = true)
    }

    /** Resumes a paused session from where it stopped instead of restarting it. */
    fun resume() {
        val taskId = prefs.getLong("current_task_id", 0L)
        if (taskId == 0L) return
        val total = prefs.getInt("timer_total_seconds", 25 * 60)
        val elapsed = prefs.getInt("timer_elapsed_seconds", 0)
        prefs.edit {
            putBoolean("timer_running", true)
            putLong("timer_started_at", System.currentTimeMillis() - elapsed * 1000L)
        }
        FocusCoreClient.timerStart(taskId, total)
        startForegroundService(prefs.getString("current_task_title", "") ?: "", total)
    }

    fun stop() {
        prefs.edit {
            putBoolean("timer_running", false)
            remove("current_task_id")
            remove("current_task_title")
            remove("timer_started_at")
            remove("timer_elapsed_seconds")
        }

        FocusCoreClient.timerStop()
        stopForegroundService()
    }

    private fun startForegroundService(title: String, totalSeconds: Int) {
        val intent = Intent(getApplication(), FocusService::class.java).apply {
            action = FocusService.ACTION_CMD_START
            putExtra(FocusService.EXTRA_TASK_TITLE, title)
            putExtra(FocusService.EXTRA_TOTAL_SECONDS, totalSeconds)
        }
        startServiceSafely(intent)
    }

    private fun updateForegroundService(paused: Boolean) {
        val intent = Intent(getApplication(), FocusService::class.java).apply {
            action = if (paused) FocusService.ACTION_CMD_PAUSE else FocusService.ACTION_CMD_START
        }
        startServiceSafely(intent)
    }

    private fun stopForegroundService() {
        val intent = Intent(getApplication(), FocusService::class.java).apply {
            action = FocusService.ACTION_CMD_STOP
        }
        startServiceSafely(intent)
    }

    private fun startServiceSafely(intent: Intent) {
        val context = getApplication<Application>()
        try {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        } catch (e: Exception) {
            // Foreground starts are restricted in the background. The timer
            // still runs from SharedPreferences, so keep the UI alive.
            android.util.Log.w("FocusCore", "Foreground service start failed", e)
        }
    }
}