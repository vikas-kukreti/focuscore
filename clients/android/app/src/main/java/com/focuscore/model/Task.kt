package com.focuscore.model

data class Task(
    val id: Long = 0,
    val title: String,
    val notes: String = "",
    val done: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    /** Local day the task is scheduled for (null = inbox). */
    val scheduledDate: java.util.Date? = null,
    /** Epoch millis when the scheduled timebox block starts (null if unscheduled). */
    val timeboxAt: Long? = null,
    val timeboxMinutes: Int = 0,
    val pomodoroTotalSeconds: Int = 25 * 60,
    /** 'none' | 'daily' | 'weekdays' | 'weekly' | 'monthly' */
    val repeatRule: String = "none"
)

data class TimerUiState(
    val isRunning: Boolean = false,
    val taskId: Long = 0,
    val taskTitle: String = "",
    val elapsedSeconds: Long = 0,
    val totalSeconds: Long = 25 * 60,
    val remainingSeconds: Long = 25 * 60,
    /** 'work' | 'break' */
    val phase: String = "work",
    val isStarting: Boolean = false,
    val startingSeconds: Int = 0,
    val breakLengthSeconds: Int = 5 * 60,
    val updatedAt: Long = 0,
)

data class TimeboxSlot(
    val startMillis: Long,
    val taskId: Long = 0,
    val taskTitle: String = ""
)
