package com.focuscore.core

/**
 * Android persistence/timer facade.
 *
 * The Android build intentionally ships without the Rust core: task and timer
 * state live in `SharedPreferences` (see `PomodoroViewModel`), and task lists
 * are held in memory by `TodayViewModel`. Keeping this small, dependency-free
 * API means the UI code does not have to change if the native core is wired in
 * later, while launch never depends on a native library being present.
 */
object FocusCoreClient {
    fun init() = Unit

    fun close() = Unit

    fun quickAdd(title: String): Long = 0L

    fun timerStart(taskId: Long, totalSeconds: Int) = Unit

    fun timerPause() = Unit

    fun timerStop() = Unit

    fun timerRemaining(): Long = 0L

    fun timerIsRunning(): Boolean = false
}
