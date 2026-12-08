package com.focuscore.viewmodel

import android.app.Application
import android.app.NotificationManager
import android.content.Context
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.focuscore.FocusService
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

data class SyncStatusUi(
    val status: String = "local_only",
    val lastSyncedAt: Long = 0L,
    val error: String? = null,
)

class PomodoroViewModel(application: Application) : AndroidViewModel(application) {

    private val _uiState = mutableStateOf(TimerStore.current(application))
    val uiState: State<TimerUiState>
        get() = _uiState

    private val _celebration = mutableStateOf<Celebration?>(null)
    val celebration: State<Celebration?>
        get() = _celebration

    private val initialConfig = TimerStore.preferredConfig(application)
    private val _selectedMode = mutableStateOf(initialConfig.first)
    val selectedMode: State<String>
        get() = _selectedMode

    private val _selectedDurationSeconds = mutableIntStateOf(initialConfig.second)
    val selectedDurationSeconds: State<Int>
        get() = _selectedDurationSeconds

    private val _syncUi = mutableStateOf(loadSyncStatusUi())
    val syncUi: State<SyncStatusUi>
        get() = _syncUi

    /** Increments whenever a full `/sync` merges remote changes or logs a session. */
    private val _dataRevision = mutableIntStateOf(0)
    val dataRevision: State<Int>
        get() = _dataRevision

    /** Increments whenever sync settings (server URL / token) are persisted. */
    private val _syncSettingsRevision = mutableIntStateOf(0)
    val syncSettingsRevision: State<Int>
        get() = _syncSettingsRevision

    init {
        viewModelScope.launch {
            syncAllNow(silentIfLocal = true)
            pollTimer()
        }
    }

    private fun loadSyncStatusUi(): SyncStatusUi {
        val (status, lastAt, error) = TimerStore.syncState(getApplication())
        return SyncStatusUi(status = status, lastSyncedAt = lastAt, error = error)
    }

    /** Re-reads the shared timer state once a second and advances phases. */
    private suspend fun pollTimer() {
        var ticks = 0
        while (true) {
            delay(1000)
            val transition = TimerStore.tick(getApplication())
            val pending = TimerStore.consumePendingCelebration(getApplication())
            if (pending != null) {
                showCelebration(pending.kind, pending.subtitle)
                _dataRevision.intValue += 1
            } else if (transition != TimerTransition.NONE) {
                _dataRevision.intValue += 1
            }
            _uiState.value = TimerStore.current(getApplication())
            _syncUi.value = loadSyncStatusUi()
            ticks += 1
            if (ticks % 3 == 0) {
                RemoteTimerSync.sync(getApplication())
                _uiState.value = TimerStore.current(getApplication())
            }
            if (ticks % 30 == 0) {
                val (url, tok) = TimerStore.syncSettings(getApplication())
                if (url.isNotBlank() && tok.isNotBlank()) {
                    if (RemoteTimerSync.syncAll(getApplication())) {
                        _dataRevision.intValue += 1
                    }
                    _syncUi.value = loadSyncStatusUi()
                }
            }
        }
    }

    fun selectSessionConfig(mode: String, totalSeconds: Int) {
        val normalizedMode = if (mode == "stopwatch") "stopwatch" else "pomodoro"
        _selectedMode.value = normalizedMode
        if (totalSeconds > 0) _selectedDurationSeconds.intValue = totalSeconds
        TimerStore.setPreferredConfig(getApplication(), normalizedMode, _selectedDurationSeconds.intValue)
        _uiState.value = TimerStore.current(getApplication())
    }

    fun start(
        task: Task,
        totalSeconds: Int = _selectedDurationSeconds.intValue,
        mode: String = _selectedMode.value,
    ) {
        dismissCelebration()
        TimerStore.start(getApplication(), task, totalSeconds, mode)
        FocusCoreClient.timerStart(task.id, totalSeconds)
        _uiState.value = TimerStore.current(getApplication())
        viewModelScope.launch(Dispatchers.IO) { RemoteTimerSync.sync(getApplication()) }
    }

    fun startAdHoc(
        totalSeconds: Int = _selectedDurationSeconds.intValue,
        mode: String = _selectedMode.value,
    ) {
        dismissCelebration()
        TimerStore.startSession(getApplication(), 0L, "Focus session", totalSeconds, mode)
        _uiState.value = TimerStore.current(getApplication())
        viewModelScope.launch(Dispatchers.IO) { RemoteTimerSync.sync(getApplication()) }
    }

    fun pause() {
        TimerStore.pause(getApplication())
        FocusCoreClient.timerPause()
        _uiState.value = TimerStore.current(getApplication())
        viewModelScope.launch(Dispatchers.IO) { RemoteTimerSync.sync(getApplication()) }
    }

    /** Resumes a paused session from where it stopped instead of restarting it. */
    fun resume() {
        val state = TimerStore.current(getApplication())
        if (state.taskId == 0L && state.taskTitle.isBlank()) return
        TimerStore.resume(getApplication())
        FocusCoreClient.timerStart(state.taskId, state.totalSeconds.toInt())
        _uiState.value = TimerStore.current(getApplication())
        viewModelScope.launch(Dispatchers.IO) { RemoteTimerSync.sync(getApplication()) }
    }

    fun stop() {
        TimerStore.stop(getApplication(), recordEntry = true)
        FocusCoreClient.timerStop()
        _uiState.value = TimerStore.current(getApplication())
        _dataRevision.intValue += 1
        viewModelScope.launch(Dispatchers.IO) { RemoteTimerSync.sync(getApplication()) }
    }

    fun reset() {
        TimerStore.reset(getApplication())
        FocusCoreClient.timerStop()
        _uiState.value = TimerStore.current(getApplication())
        viewModelScope.launch(Dispatchers.IO) { RemoteTimerSync.sync(getApplication()) }
    }

    fun setBreakLength(seconds: Int) {
        TimerStore.setBreakLength(getApplication(), seconds)
        _uiState.value = TimerStore.current(getApplication())
        viewModelScope.launch(Dispatchers.IO) { RemoteTimerSync.sync(getApplication()) }
    }

    fun dismissCelebration() {
        _celebration.value = null
        val nm = getApplication<Application>().getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.cancel(FocusService.CELEBRATION_ID)
    }

    fun saveSyncSettings(serverURL: String, token: String) {
        TimerStore.saveSyncSettings(getApplication(), serverURL, token)
        _syncSettingsRevision.intValue += 1
        _syncUi.value = loadSyncStatusUi()
    }

    fun syncNow() {
        viewModelScope.launch {
            syncAllNow(silentIfLocal = false)
        }
    }

    private suspend fun syncAllNow(silentIfLocal: Boolean) {
        val (url, tok) = TimerStore.syncSettings(getApplication())
        if (url.isBlank() || tok.isBlank()) {
            if (!silentIfLocal) _syncUi.value = loadSyncStatusUi()
            return
        }
        _syncUi.value = _syncUi.value.copy(status = "syncing", error = null)
        val ok = RemoteTimerSync.syncAll(getApplication())
        _syncUi.value = loadSyncStatusUi()
        _uiState.value = TimerStore.current(getApplication())
        if (ok) _dataRevision.intValue += 1
    }

    fun showCelebration(kind: String, customSubtitle: String? = null) {
        val normalizedKind = when (kind) {
            "break_start", "break" -> "break_start"
            "break_end" -> "break_end"
            else -> "session_end"
        }
        if (_celebration.value?.kind == normalizedKind) return
        val state = TimerStore.current(getApplication())
        _celebration.value = when (normalizedKind) {
            "break_start" -> Celebration(
                kind = "break_start",
                title = "Break time",
                subtitle = customSubtitle?.takeIf { it.isNotBlank() }
                    ?: "${(state.breakLengthSeconds / 60).coerceAtLeast(1)}-minute break begins now.",
                quote = Quotes.breakQuote(),
            )
            "break_end" -> Celebration(
                kind = "break_end",
                title = "Break complete",
                subtitle = customSubtitle?.takeIf { it.isNotBlank() } ?: "Ready when you are.",
                quote = Quotes.endQuote(),
            )
            else -> Celebration(
                kind = "session_end",
                title = "Session complete",
                subtitle = customSubtitle?.takeIf { it.isNotBlank() } ?: "Nice work. Take a breath.",
                quote = Quotes.endQuote(),
            )
        }
    }
}
