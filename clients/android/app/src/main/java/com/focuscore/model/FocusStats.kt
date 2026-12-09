package com.focuscore.model

import java.util.Calendar
import java.util.Date

enum class StatsRange(val label: String) {
    DAY("Day"),
    WEEK("Week"),
    MONTH("Month"),
}

data class FocusRecordItem(
    val id: String,
    val taskTitle: String,
    val mode: String,
    val startedAt: Long,
    val endedAt: Long,
    val durationSec: Int,
)

data class FocusTaskBreakdown(
    val taskTitle: String,
    val durationSec: Int,
    val fraction: Float,
)

data class FocusStatsSummary(
    val todayPomoCount: Int,
    val todayFocusSec: Int,
    val yesterdayPomoCount: Int,
    val yesterdayFocusSec: Int,
    val totalPomoCount: Int,
    val totalFocusSec: Int,
    val rangeTotalSec: Int,
    val rangePomoCount: Int,
    val rangeLabel: String,
    val records: List<FocusRecordItem>,
    val taskBreakdown: List<FocusTaskBreakdown>,
)

/**
 * Aggregates existing [TimeEntry] records into summary cards, Day/Week/Month
 * breakdowns, and recent focus records using `java.util.Calendar` for minSdk 24.
 */
object FocusStats {

    fun computeFocusStats(
        entries: List<TimeEntry>,
        tasks: List<Task>,
        range: StatsRange,
        now: Date = Date(),
        calendar: Calendar = Calendar.getInstance(),
    ): FocusStatsSummary {
        val liveEntries = entries.filter { it.deletedAt == null && it.durationSec > 0 }
        val titleById = tasks.associate { it.id to it.title }
        val titleBySyncId = tasks.filter { it.syncId.isNotBlank() }.associate { it.syncId to it.title }

        fun resolveTitle(entry: TimeEntry): String =
            titleById[entry.taskId]?.takeIf { it.isNotBlank() }
                ?: titleBySyncId[entry.taskSyncId]?.takeIf { it.isNotBlank() }
                ?: "Focus session"

        val todayKey = TaskQueries.dayKey(now, calendar)
        val yesterdayCal = (calendar.clone() as Calendar).apply {
            time = now
            add(Calendar.DAY_OF_YEAR, -1)
        }
        val yesterdayKey = TaskQueries.dayKey(yesterdayCal.time, calendar)

        val todayEntries = liveEntries.filter { TaskQueries.dayKey(Date(it.endedAt), calendar) == todayKey }
        val yesterdayEntries = liveEntries.filter { TaskQueries.dayKey(Date(it.endedAt), calendar) == yesterdayKey }

        val rangeStartMs = rangeStartMillis(range, now, calendar)
        val rangeEntries = liveEntries.filter { it.endedAt >= rangeStartMs }
        val rangeTotalSec = rangeEntries.sumOf { it.durationSec }

        val byTask = LinkedHashMap<String, Int>()
        rangeEntries.forEach { entry ->
            val title = resolveTitle(entry)
            byTask[title] = (byTask[title] ?: 0) + entry.durationSec
        }
        val breakdown = byTask.entries
            .sortedByDescending { it.value }
            .take(5)
            .map { (title, sec) ->
                FocusTaskBreakdown(
                    taskTitle = title,
                    durationSec = sec,
                    fraction = if (rangeTotalSec > 0) (sec.toFloat() / rangeTotalSec).coerceIn(0f, 1f) else 0f,
                )
            }

        val records = liveEntries
            .sortedByDescending { it.endedAt }
            .take(30)
            .map { entry ->
                FocusRecordItem(
                    id = entry.id,
                    taskTitle = resolveTitle(entry),
                    mode = entry.mode,
                    startedAt = entry.startedAt,
                    endedAt = entry.endedAt,
                    durationSec = entry.durationSec,
                )
            }

        val rangePeriodLabel = when (range) {
            StatsRange.DAY -> "Today"
            StatsRange.WEEK -> "Last 7 days"
            StatsRange.MONTH -> "This month"
        }

        return FocusStatsSummary(
            todayPomoCount = todayEntries.count { it.mode == "pomodoro" },
            todayFocusSec = todayEntries.sumOf { it.durationSec },
            yesterdayPomoCount = yesterdayEntries.count { it.mode == "pomodoro" },
            yesterdayFocusSec = yesterdayEntries.sumOf { it.durationSec },
            totalPomoCount = liveEntries.count { it.mode == "pomodoro" },
            totalFocusSec = liveEntries.sumOf { it.durationSec },
            rangeTotalSec = rangeTotalSec,
            rangePomoCount = rangeEntries.count { it.mode == "pomodoro" },
            rangeLabel = rangePeriodLabel,
            records = records,
            taskBreakdown = breakdown,
        )
    }

    private fun rangeStartMillis(range: StatsRange, now: Date, calendar: Calendar): Long {
        val cal = (calendar.clone() as Calendar).apply {
            time = now
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            when (range) {
                StatsRange.DAY -> Unit
                StatsRange.WEEK -> add(Calendar.DAY_OF_YEAR, -6)
                StatsRange.MONTH -> set(Calendar.DAY_OF_MONTH, 1)
            }
        }
        return cal.timeInMillis
    }

    fun formatHoursMinutes(seconds: Int): String {
        val totalMins = seconds.coerceAtLeast(0) / 60
        val hours = totalMins / 60
        val mins = totalMins % 60
        return "${hours}h ${mins}m"
    }
}
