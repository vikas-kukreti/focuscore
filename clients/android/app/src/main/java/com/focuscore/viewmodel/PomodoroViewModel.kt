package com.focuscore.viewmodel

import android.app.Application
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.focuscore.core.FocusCoreClient
import com.focuscore.data.RemoteTimerSync
import com.focuscore.data.TimerStore
import com.focuscore.data.TimerTransition
import com.focuscore.model.Quotes
import com.focuscore.model.Task
import com.focuscore.model.TimerUiState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

data class Celebration(
    val kind: String,
    val title: String,
    val subtitle: String,
    val quote: String,
)

class PomodoroViewModel(application: Application) : AndroidViewModel(application) {

    private val _uiState = mutableStateOf(TimerUiState())
    val uiState: State<TimerUiState>
        get() = _uiState

    private val _celebration = mutableStateOf<Celebration?>(null)
    val celebration: State<Celebration?>
        get() = _celebration

    init {
        viewModelScope.launch { pollTimer() }
    }

    /** Re-reads the shared timer state once a second and advances phases. */
    private suspend fun pollTimer() {
        var ticks = 0
        while (true) {
            delay(1000)
            val before = TimerStore.current(getApplication())
            val transition = TimerStore.tick(getApplication())
            if (transition != TimerTransition.NONE) {
                _celebration.value = when (transition) {
                    TimerTransition.BREAK_STARTED -> Celebration(
                        kind = "break_start",
                        title = "Break time",
                        subtitle = "${(before.breakLengthSeconds / 60).coerceAtLeast(1)}-minute break begins now.",
                        quote = Quotes.breakQuote(),
                    )
                    TimerTransition.BREAK_ENDED -> Celebration(
                        kind = "break_end",
                        title = "Break complete",
                        subtitle = "Ready when you are.",
                        quote = Quotes.endQuote(),
                    )
                    TimerTransition.SESSION_ENDED -> Celebration(
                        kind = "session_end",
                        title = "Session complete",
                        subtitle = "${before.totalSeconds / 60}m logged · " +
                            before.taskTitle.ifBlank { "Focus session" },
                        quote = Quotes.endQuote(),
                    )
                    TimerTransition.NONE -> null
                }
            }
            _uiState.value = TimerStore.current(getApplication())
            ticks += 1
            if (ticks % 3 == 0) RemoteTimerSync.sync(getApplication())
        }
    }

    fun start(task: Task, totalSeconds: Int = task.pomodoroTotalSeconds) {
        TimerStore.start(getApplication(), task, totalSeconds)
        // Delegate to the native timer (no-op stub on Android today).
        FocusCoreClient.timerStart(task.id, totalSeconds)
        viewModelScope.launch(Dispatchers.IO) { RemoteTimerSync.sync(getApplication()) }
    }

    fun pause() {
        TimerStore.pause(getApplication())
        FocusCoreClient.timerPause()
        viewModelScope.launch(Dispatchers.IO) { RemoteTimerSync.sync(getApplication()) }
    }

    /** Resumes a paused session from where it stopped instead of restarting it. */
    fun resume() {
        val state = TimerStore.current(getApplication())
        if (state.taskId == 0L) return
        TimerStore.resume(getApplication())
        FocusCoreClient.timerStart(state.taskId, state.totalSeconds.toInt())
        viewModelScope.launch(Dispatchers.IO) { RemoteTimerSync.sync(getApplication()) }
    }

    fun stop() {
        TimerStore.stop(getApplication())
        FocusCoreClient.timerStop()
        viewModelScope.launch(Dispatchers.IO) { RemoteTimerSync.sync(getApplication()) }
    }

    fun setBreakLength(seconds: Int) {
        TimerStore.setBreakLength(getApplication(), seconds)
        viewModelScope.launch(Dispatchers.IO) { RemoteTimerSync.sync(getApplication()) }
    }

    fun dismissCelebration() {
        _celebration.value = null
    }

    fun saveSyncSettings(serverURL: String, token: String) {
        TimerStore.saveSyncSettings(getApplication(), serverURL, token)
        viewModelScope.launch(Dispatchers.IO) { RemoteTimerSync.sync(getApplication()) }
    }

    fun syncNow() {
        viewModelScope.launch(Dispatchers.IO) { RemoteTimerSync.sync(getApplication()) }
    }

    fun showCelebration(kind: String) {
        val state = TimerStore.current(getApplication())
        _celebration.value = when (kind) {
            "break_start", "break" -> Celebration(
                kind = "break_start",
                title = "Break time",
                subtitle = "${(state.breakLengthSeconds / 60).coerceAtLeast(1)}-minute break begins now.",
                quote = Quotes.breakQuote(),
            )
            "break_end" -> Celebration(
                kind = "break_end",
                title = "Break complete",
                subtitle = "Ready when you are.",
                quote = Quotes.endQuote(),
            )
            else -> Celebration(
                kind = "session_end",
                title = "Session complete",
                subtitle = "Nice work. Take a breath.",
                quote = Quotes.endQuote(),
            )
        }
    }
}
