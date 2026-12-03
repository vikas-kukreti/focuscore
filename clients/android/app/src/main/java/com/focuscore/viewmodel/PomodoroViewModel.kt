package com.focuscore.viewmodel

import android.app.Application
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.focuscore.core.FocusCoreClient
import com.focuscore.data.TimerStore
import com.focuscore.model.Task
import com.focuscore.model.TimerUiState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class PomodoroViewModel(application: Application) : AndroidViewModel(application) {

    private val _uiState = mutableStateOf(TimerUiState())
    val uiState: State<TimerUiState>
        get() = _uiState

    init {
        viewModelScope.launch { pollTimer() }
    }

    /** Re-reads the shared timer state once a second. */
    private suspend fun pollTimer() {
        while (true) {
            delay(1000)
            _uiState.value = TimerStore.current(getApplication())
        }
    }

    fun start(task: Task, totalSeconds: Int = task.pomodoroTotalSeconds) {
        TimerStore.start(getApplication(), task, totalSeconds)
        // Delegate to the native timer (no-op stub on Android today).
        FocusCoreClient.timerStart(task.id, totalSeconds)
    }

    fun pause() {
        TimerStore.pause(getApplication())
        FocusCoreClient.timerPause()
    }

    /** Resumes a paused session from where it stopped instead of restarting it. */
    fun resume() {
        val state = TimerStore.current(getApplication())
        if (state.taskId == 0L) return
        TimerStore.resume(getApplication())
        FocusCoreClient.timerStart(state.taskId, state.totalSeconds.toInt())
    }

    fun stop() {
        TimerStore.stop(getApplication())
        FocusCoreClient.timerStop()
    }
}
