package com.focuscore.model

data class Task(
    val id: Long = 0,
    val title: String,
    val notes: String = "",
    val done: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    /** Local day the task is scheduled for (null = inbox). */
    val scheduledDate: java.util.Date? = null,
    /** Local start time, minutes from midnight (0–1439). Null = all-day. */
    val scheduledTimeMin: Int? = null,
    /** Planned task duration in minutes (1–1440). Null = unspecified. */
    val durationMin: Int? = null,
    val pomodoroTotalSeconds: Int = 25 * 60,
    val reminderEnabled: Boolean = true,
    /** Local reminder time, minutes from midnight (0–1439). Null = no reminder. */
    val reminderTimeMin: Int? = null,
    /** Minutes before the scheduled day's reminder time: 0, 1440, 2880, 4320, or 10080. */
    val reminderOffsetMin: Int = 0,
    /** Epoch ms. While in the future, the reminder is deferred to this instant. */
    val snoozedUntilMs: Long? = null,
    /** 'none' | 'daily' | 'weekdays' | 'weekly' | 'monthly' | 'yearly' | 'custom' */
    val repeatRule: String = "none",
    /** Custom repeat interval (1–99). */
    val repeatInterval: Int = 1,
    /** Custom repeat unit: 'day' | 'week' | 'month' | 'year'. */
    val repeatUnit: String = "day",
    /** CSV of ISO weekdays 1=Mon … 7=Sun for custom weekly repeats. */
    val repeatWeekdays: String = "",
    /** Stable cross-device UUID used by POST /sync and /timer. */
    val syncId: String = "",
    /** Single-level subtask parent id (null for top-level tasks). */
    val parentId: Long? = null,
    val sortOrder: Int = 0,
    val updatedAt: Long = createdAt,
    val deletedAt: Long? = null,
    val isDirty: Boolean = true,
)

data class TimeEntry(
    val id: String,
    val taskId: Long,
    val taskSyncId: String,
    /** 'pomodoro' | 'stopwatch' */
    val mode: String = "pomodoro",
    val startedAt: Long,
    val endedAt: Long,
    val durationSec: Int,
    val createdAt: Long = endedAt,
    val updatedAt: Long = endedAt,
    val deletedAt: Long? = null,
    val isDirty: Boolean = true,
)

data class TimerUiState(
    val isRunning: Boolean = false,
    val taskId: Long = 0,
    val taskTitle: String = "",
    /** 'pomodoro' | 'stopwatch' */
    val mode: String = "pomodoro",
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
