package com.focuscore

import com.focuscore.model.DayTaskCount
import com.focuscore.model.RepeatRules
import com.focuscore.model.Task
import com.focuscore.model.TaskQueries
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.Date
import java.util.Locale

class TaskQueriesTest {

    private fun calAt(year: Int, month: Int, day: Int, hour: Int = 10): Date =
        Calendar.getInstance(Locale.US).apply {
            set(year, month, day, hour, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.time

    @Test
    fun todayIncludesTodayAndOverdueAndExcludesInboxAndFuture() {
        val usCal = Calendar.getInstance(Locale.US)
        val now = calAt(2026, Calendar.DECEMBER, 8, hour = 14)
        val yesterday = calAt(2026, Calendar.DECEMBER, 7, hour = 9)
        val todayMorning = calAt(2026, Calendar.DECEMBER, 8, hour = 8)
        val tomorrow = calAt(2026, Calendar.DECEMBER, 9, hour = 9)

        val tasks = listOf(
            Task(id = 1, title = "Overdue", scheduledDate = yesterday),
            Task(id = 2, title = "Today", scheduledDate = todayMorning),
            Task(id = 3, title = "Inbox", scheduledDate = null),
            Task(id = 4, title = "Tomorrow", scheduledDate = tomorrow),
            Task(id = 5, title = "Done Today", scheduledDate = todayMorning, done = true),
            Task(id = 6, title = "Subtask", parentId = 2L, scheduledDate = todayMorning),
        )

        val openToday = TaskQueries.todayTasks(tasks, includeCompleted = false, now = now, calendar = usCal)
        assertEquals(listOf("Overdue", "Today"), openToday.map { it.title })
        assertTrue(TaskQueries.isOverdue(openToday[0], now, usCal))
        assertFalse(TaskQueries.isOverdue(openToday[1], now, usCal))

        val withCompleted = TaskQueries.todayTasks(tasks, includeCompleted = true, now = now, calendar = usCal)
        assertEquals(listOf("Overdue", "Today", "Done Today"), withCompleted.map { it.title })
    }

    @Test
    fun inboxReturnsOnlyUnscheduledTopLevelTasks() {
        val today = calAt(2026, Calendar.DECEMBER, 8)
        val tasks = listOf(
            Task(id = 1, title = "Inbox open", scheduledDate = null),
            Task(id = 2, title = "Inbox done", scheduledDate = null, done = true),
            Task(id = 3, title = "Scheduled", scheduledDate = today),
            Task(id = 4, title = "Subtask", parentId = 1L, scheduledDate = null),
        )

        val openInbox = TaskQueries.inboxTasks(tasks, includeCompleted = false)
        assertEquals(listOf("Inbox open"), openInbox.map { it.title })

        val allInbox = TaskQueries.inboxTasks(tasks, includeCompleted = true)
        assertEquals(listOf("Inbox open", "Inbox done"), allInbox.map { it.title })
    }

    @Test
    fun calendarDayQueriesShowCompletedAndDotCountsAndRespectSearch() {
        val usCal = Calendar.getInstance(Locale.US)
        val dec8 = calAt(2026, Calendar.DECEMBER, 8)
        val dec10 = calAt(2026, Calendar.DECEMBER, 10)
        val tasks = listOf(
            Task(id = 1, title = "Write spec", notes = "Mobile layout", scheduledDate = dec8),
            Task(id = 2, title = "Ship release", scheduledDate = dec8, done = true),
            Task(id = 3, title = "Future spec", scheduledDate = dec10),
            Task(id = 4, title = "Inbox note", notes = "spec draft", scheduledDate = null),
        )

        val dayTasks = TaskQueries.tasksForDay(tasks, day = dec8, calendar = usCal)
        assertEquals(listOf("Write spec", "Ship release"), dayTasks.map { it.title })

        val counts = TaskQueries.dayTaskCounts(tasks, calendar = usCal)
        assertEquals(DayTaskCount(open = 1, done = 1), counts[TaskQueries.dayKey(dec8, usCal)])
        assertEquals(DayTaskCount(open = 1, done = 0), counts[TaskQueries.dayKey(dec10, usCal)])

        val filteredCounts = TaskQueries.dayTaskCounts(tasks, searchQuery = "spec", calendar = usCal)
        assertEquals(DayTaskCount(open = 1, done = 0), filteredCounts[TaskQueries.dayKey(dec8, usCal)])
        assertEquals(DayTaskCount(open = 1, done = 0), filteredCounts[TaskQueries.dayKey(dec10, usCal)])
    }

    @Test
    fun pomodoroCandidatesPrioritizeTodayOverInbox() {
        val usCal = Calendar.getInstance(Locale.US)
        val now = calAt(2026, Calendar.DECEMBER, 8)
        val tomorrow = calAt(2026, Calendar.DECEMBER, 9)
        val tasks = listOf(
            Task(id = 1, title = "Inbox A", scheduledDate = null),
            Task(id = 2, title = "Today B", scheduledDate = now),
            Task(id = 3, title = "Tomorrow C", scheduledDate = tomorrow),
            Task(id = 4, title = "Done today", scheduledDate = now, done = true),
        )

        val candidates = TaskQueries.pomodoroCandidates(tasks, now = now, calendar = usCal)
        assertEquals(listOf("Today B", "Inbox A"), candidates.map { it.title })
    }

    @Test
    fun monthGridBuildsAlignedWeeksAndShiftsMonthsCleanly() {
        val usCal = Calendar.getInstance(Locale.US)
        val dec8 = calAt(2026, Calendar.DECEMBER, 8)
        val monthStart = TaskQueries.startOfMonth(dec8, usCal)
        val grid = TaskQueries.monthGridDates(monthStart, usCal)

        // Dec 1, 2026 is Tuesday -> 2 leading days (Sun Nov 29, Mon Nov 30) + 31 days + 2 trailing = 35 cells.
        assertEquals(35, grid.size)
        assertEquals(0, grid.size % 7)
        assertEquals(TaskQueries.dayKey(calAt(2026, Calendar.NOVEMBER, 29), usCal), TaskQueries.dayKey(grid.first(), usCal))
        assertEquals(TaskQueries.dayKey(calAt(2027, Calendar.JANUARY, 2), usCal), TaskQueries.dayKey(grid.last(), usCal))

        val janStart = TaskQueries.shiftMonth(monthStart, 1, usCal)
        val janCal = (usCal.clone() as Calendar).apply { time = janStart }
        assertEquals(2027, janCal.get(Calendar.YEAR))
        assertEquals(Calendar.JANUARY, janCal.get(Calendar.MONTH))

        val weekdays = TaskQueries.orderedWeekdayLabels(usCal, Locale.US)
        assertEquals(7, weekdays.size)
        assertEquals("Sun", weekdays.first())

        val ukCal = Calendar.getInstance(Locale.UK)
        val ukGrid = TaskQueries.monthGridDates(TaskQueries.startOfMonth(dec8, ukCal), ukCal)
        // Dec 1, 2026 is Tuesday; Monday-first week starts on Nov 30, 2026 (1 leading + 31 + 3 trailing = 35).
        assertEquals(35, ukGrid.size)
        assertEquals(TaskQueries.dayKey(calAt(2026, Calendar.NOVEMBER, 30), ukCal), TaskQueries.dayKey(ukGrid.first(), ukCal))
        assertEquals("Mon", TaskQueries.orderedWeekdayLabels(ukCal, Locale.UK).first())
    }

    @Test
    fun completedTasksExcludesOpenDeletedAndSubtasksAndSortsNewestFirst() {
        val tasks = listOf(
            Task(id = 1, title = "Earlier done", done = true, updatedAt = 100L),
            Task(id = 2, title = "Latest done", done = true, updatedAt = 300L, notes = "shipped"),
            Task(id = 3, title = "Still open", done = false, updatedAt = 500L),
            Task(id = 4, title = "Deleted done", done = true, updatedAt = 600L, deletedAt = 650L),
            Task(id = 5, title = "Subtask done", parentId = 2L, done = true, updatedAt = 700L),
        )

        val completed = TaskQueries.completedTasks(tasks)
        assertEquals(listOf("Latest done", "Earlier done"), completed.map { it.title })

        val searched = TaskQueries.completedTasks(tasks, searchQuery = "shipped")
        assertEquals(listOf("Latest done"), searched.map { it.title })
    }

    @Test
    fun reschedulingUpdatesTodayInboxAndCalendarFilters() {
        val usCal = Calendar.getInstance(Locale.US)
        val today = calAt(2026, Calendar.DECEMBER, 9, hour = 10)
        val tomorrow = calAt(2026, Calendar.DECEMBER, 10, hour = 10)

        val initial = listOf(
            Task(id = 1, title = "Move to tomorrow", scheduledDate = today),
            Task(id = 2, title = "Move to today", scheduledDate = null),
            Task(id = 3, title = "Clear to inbox", scheduledDate = tomorrow),
        )

        val rescheduled = initial.map { task ->
            when (task.id) {
                1L -> task.copy(scheduledDate = TaskQueries.startOfDay(tomorrow, usCal))
                2L -> task.copy(scheduledDate = TaskQueries.startOfDay(today, usCal))
                3L -> task.copy(scheduledDate = null)
                else -> task
            }
        }

        assertEquals(listOf("Move to today"), TaskQueries.todayTasks(rescheduled, now = today, calendar = usCal).map { it.title })
        assertEquals(listOf("Clear to inbox"), TaskQueries.inboxTasks(rescheduled).map { it.title })
        assertEquals(listOf("Move to tomorrow"), TaskQueries.tasksForDay(rescheduled, day = tomorrow, calendar = usCal).map { it.title })
        val counts = TaskQueries.dayTaskCounts(rescheduled, calendar = usCal)
        assertEquals(DayTaskCount(open = 1, done = 0), counts[TaskQueries.dayKey(today, usCal)])
        assertEquals(DayTaskCount(open = 1, done = 0), counts[TaskQueries.dayKey(tomorrow, usCal)])
    }

    @Test
    fun repeatSheetOptionsIncludeYearlyAndCustomWithFormattedHints() {
        assertEquals(
            listOf("none", "daily", "weekly", "monthly", "yearly", "weekdays", "custom"),
            RepeatRules.sheetOptions,
        )

        val usCal = Calendar.getInstance(Locale.US)
        val wedDec9 = calAt(2026, Calendar.DECEMBER, 9)
        assertEquals("None", RepeatRules.sheetTitle("none"))
        assertEquals("Daily", RepeatRules.sheetTitle("daily"))
        assertEquals("Weekly", RepeatRules.sheetTitle("weekly"))
        assertEquals("Monthly", RepeatRules.sheetTitle("monthly"))
        assertEquals("Yearly", RepeatRules.sheetTitle("yearly"))
        assertEquals("Every Weekday", RepeatRules.sheetTitle("weekdays"))
        assertEquals("Custom", RepeatRules.sheetTitle("custom"))

        assertNull(RepeatRules.sheetSubtitle("none", wedDec9, usCal, Locale.US))
        assertNull(RepeatRules.sheetSubtitle("daily", wedDec9, usCal, Locale.US))
        assertEquals("(Wed)", RepeatRules.sheetSubtitle("weekly", wedDec9, usCal, Locale.US))
        assertEquals("(Day 9)", RepeatRules.sheetSubtitle("monthly", wedDec9, usCal, Locale.US))
        assertEquals("(Dec 9)", RepeatRules.sheetSubtitle("yearly", wedDec9, usCal, Locale.US))
        assertEquals("(Mon - Fri)", RepeatRules.sheetSubtitle("weekdays", wedDec9, usCal, Locale.US))
        assertNull(RepeatRules.sheetSubtitle("custom", wedDec9, usCal, Locale.US))
    }
}
