package com.focuscore.model

import java.util.Calendar
import java.util.Date
import java.util.Locale

data class DayTaskCount(
    val open: Int = 0,
    val done: Int = 0,
) {
    val total: Int get() = open + done
}

/**
 * Pure Kotlin date, filter, sort, and calendar-grid queries shared across Today,
 * Inbox, Calendar, Pomodoro, and navigation badges. Uses `java.util.Calendar`
 * for full minSdk 24 compatibility.
 */
object TaskQueries {

    val taskComparator: Comparator<Task> = compareBy<Task> { it.done }
        .thenBy { it.sortOrder }
        .thenBy { it.title.lowercase(Locale.getDefault()) }

    fun startOfDay(date: Date, calendar: Calendar = Calendar.getInstance()): Date {
        val cal = (calendar.clone() as Calendar).apply {
            time = date
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return cal.time
    }

    /** Integer YYYYMMDD key in local calendar for DST-safe day comparisons. */
    fun dayKey(date: Date, calendar: Calendar = Calendar.getInstance()): Int {
        val cal = (calendar.clone() as Calendar).apply { time = date }
        val year = cal.get(Calendar.YEAR)
        val month = cal.get(Calendar.MONTH) + 1
        val day = cal.get(Calendar.DAY_OF_MONTH)
        return year * 10_000 + month * 100 + day
    }

    fun isSameDay(a: Date, b: Date, calendar: Calendar = Calendar.getInstance()): Boolean =
        dayKey(a, calendar) == dayKey(b, calendar)

    fun isInToday(
        task: Task,
        now: Date = Date(),
        calendar: Calendar = Calendar.getInstance(),
    ): Boolean {
        val scheduled = task.scheduledDate ?: return false
        return dayKey(scheduled, calendar) <= dayKey(now, calendar)
    }

    fun isOverdue(
        task: Task,
        now: Date = Date(),
        calendar: Calendar = Calendar.getInstance(),
    ): Boolean {
        val scheduled = task.scheduledDate ?: return false
        return dayKey(scheduled, calendar) < dayKey(now, calendar)
    }

    fun isInInbox(task: Task): Boolean = task.scheduledDate == null

    fun topLevelTasks(tasks: List<Task>): List<Task> =
        tasks.filter { it.parentId == null && it.deletedAt == null }

    fun subtaskCounts(tasks: List<Task>): Map<Long, Pair<Int, Int>> =
        tasks.filter { it.parentId != null && it.deletedAt == null }
            .groupBy { it.parentId!! }
            .mapValues { (_, list) -> list.count { it.done } to list.size }

    fun filterBySearch(tasks: List<Task>, searchQuery: String): List<Task> {
        val trimmed = searchQuery.trim()
        if (trimmed.isEmpty()) return tasks
        return tasks.filter {
            it.title.contains(trimmed, ignoreCase = true) ||
                it.notes.contains(trimmed, ignoreCase = true)
        }
    }

    fun todayTasks(
        tasks: List<Task>,
        includeCompleted: Boolean = false,
        searchQuery: String = "",
        now: Date = Date(),
        calendar: Calendar = Calendar.getInstance(),
    ): List<Task> {
        val scoped = topLevelTasks(tasks).filter { task ->
            isInToday(task, now, calendar) && (includeCompleted || !task.done)
        }
        return filterBySearch(scoped, searchQuery).sortedWith(taskComparator)
    }

    fun inboxTasks(
        tasks: List<Task>,
        includeCompleted: Boolean = false,
        searchQuery: String = "",
    ): List<Task> {
        val scoped = topLevelTasks(tasks).filter { task ->
            isInInbox(task) && (includeCompleted || !task.done)
        }
        return filterBySearch(scoped, searchQuery).sortedWith(taskComparator)
    }

    fun completedTasks(
        tasks: List<Task>,
        searchQuery: String = "",
    ): List<Task> {
        val scoped = topLevelTasks(tasks).filter { it.done }
        return filterBySearch(scoped, searchQuery).sortedWith(
            compareByDescending<Task> { it.updatedAt }
                .thenBy { it.title.lowercase(Locale.getDefault()) }
        )
    }

    fun tasksForDay(
        tasks: List<Task>,
        day: Date,
        searchQuery: String = "",
        calendar: Calendar = Calendar.getInstance(),
    ): List<Task> {
        val targetKey = dayKey(day, calendar)
        val scoped = topLevelTasks(tasks).filter { task ->
            val scheduled = task.scheduledDate ?: return@filter false
            dayKey(scheduled, calendar) == targetKey
        }
        return filterBySearch(scoped, searchQuery).sortedWith(taskComparator)
    }

    /** Today open tasks first, falling back to open Inbox tasks. */
    fun pomodoroCandidates(
        tasks: List<Task>,
        now: Date = Date(),
        calendar: Calendar = Calendar.getInstance(),
    ): List<Task> =
        todayTasks(tasks, includeCompleted = false, now = now, calendar = calendar) +
            inboxTasks(tasks, includeCompleted = false)

    fun dayTaskCounts(
        tasks: List<Task>,
        searchQuery: String = "",
        calendar: Calendar = Calendar.getInstance(),
    ): Map<Int, DayTaskCount> {
        val filtered = filterBySearch(topLevelTasks(tasks), searchQuery)
        val counts = LinkedHashMap<Int, DayTaskCount>()
        for (task in filtered) {
            val scheduled = task.scheduledDate ?: continue
            val key = dayKey(scheduled, calendar)
            val prev = counts[key] ?: DayTaskCount()
            counts[key] = if (task.done) {
                prev.copy(done = prev.done + 1)
            } else {
                prev.copy(open = prev.open + 1)
            }
        }
        return counts
    }

    fun startOfMonth(date: Date, calendar: Calendar = Calendar.getInstance()): Date {
        val cal = (calendar.clone() as Calendar).apply {
            time = date
            set(Calendar.DAY_OF_MONTH, 1)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return cal.time
    }

    fun shiftMonth(
        monthStart: Date,
        deltaMonths: Int,
        calendar: Calendar = Calendar.getInstance(),
    ): Date {
        val cal = (calendar.clone() as Calendar).apply {
            time = startOfMonth(monthStart, calendar)
            add(Calendar.MONTH, deltaMonths)
        }
        return cal.time
    }

    fun isSameMonth(a: Date, b: Date, calendar: Calendar = Calendar.getInstance()): Boolean {
        val calA = (calendar.clone() as Calendar).apply { time = a }
        val calB = (calendar.clone() as Calendar).apply { time = b }
        return calA.get(Calendar.YEAR) == calB.get(Calendar.YEAR) &&
            calA.get(Calendar.MONTH) == calB.get(Calendar.MONTH)
    }

    /** Seven short weekday labels ordered by `calendar.firstDayOfWeek`. */
    fun orderedWeekdayLabels(
        calendar: Calendar = Calendar.getInstance(),
        locale: Locale = Locale.getDefault(),
    ): List<String> {
        val symbols = java.text.DateFormatSymbols.getInstance(locale).shortWeekdays
        // DateFormatSymbols.shortWeekdays is 1-indexed (Calendar.SUNDAY..Calendar.SATURDAY).
        val first = calendar.firstDayOfWeek.coerceIn(Calendar.SUNDAY, Calendar.SATURDAY)
        return (0 until 7).map { offset ->
            val dayOfWeek = ((first - Calendar.SUNDAY + offset) % 7) + Calendar.SUNDAY
            val raw = symbols.getOrNull(dayOfWeek)?.trim().orEmpty()
            raw.ifEmpty { dayOfWeek.toString() }
        }
    }

    /** Full week-aligned calendar grid dates (always a multiple of 7). */
    fun monthGridDates(
        monthStart: Date,
        calendar: Calendar = Calendar.getInstance(),
    ): List<Date> {
        val normalizedMonth = startOfMonth(monthStart, calendar)
        val cal = (calendar.clone() as Calendar).apply { time = normalizedMonth }
        val firstDayOfWeek = cal.firstDayOfWeek
        val startWeekday = cal.get(Calendar.DAY_OF_WEEK)
        val leadingDays = (startWeekday - firstDayOfWeek + 7) % 7
        val daysInMonth = cal.getActualMaximum(Calendar.DAY_OF_MONTH)
        val totalCells = ((leadingDays + daysInMonth + 6) / 7) * 7
        cal.add(Calendar.DAY_OF_YEAR, -leadingDays)
        return List(totalCells) {
            val d = cal.time
            cal.add(Calendar.DAY_OF_YEAR, 1)
            d
        }
    }

    fun formattedDurationSummary(seconds: Int): String {
        val mins = seconds.coerceAtLeast(0) / 60
        if (mins >= 60) {
            val hours = mins / 60
            val rem = mins % 60
            return if (rem > 0) "${hours}h ${rem}m" else "${hours}h"
        }
        return "${mins}m"
    }
}
