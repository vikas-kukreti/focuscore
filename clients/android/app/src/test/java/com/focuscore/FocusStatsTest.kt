package com.focuscore

import com.focuscore.model.FocusStats
import com.focuscore.model.StatsRange
import com.focuscore.model.Task
import com.focuscore.model.TimeEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.Date
import java.util.Locale

class FocusStatsTest {

    private fun calAt(year: Int, month: Int, day: Int, hour: Int = 10, minute: Int = 0): Date =
        Calendar.getInstance(Locale.US).apply {
            set(year, month, day, hour, minute, 0)
            set(Calendar.MILLISECOND, 0)
        }.time

    @Test
    fun computesTodayTotalAndRangeBreakdownsFromTimeEntries() {
        val usCal = Calendar.getInstance(Locale.US)
        val now = calAt(2026, Calendar.DECEMBER, 9, hour = 15)
        val todayEnd1 = calAt(2026, Calendar.DECEMBER, 9, hour = 9, minute = 25).time
        val todayEnd2 = calAt(2026, Calendar.DECEMBER, 9, hour = 14, minute = 0).time
        val yesterdayEnd = calAt(2026, Calendar.DECEMBER, 8, hour = 11, minute = 0).time
        val earlierMonthEnd = calAt(2026, Calendar.DECEMBER, 2, hour = 16, minute = 0).time
        val lastMonthEnd = calAt(2026, Calendar.NOVEMBER, 20, hour = 16, minute = 0).time

        val tasks = listOf(
            Task(id = 1L, title = "DSA 60m", syncId = "sync-1"),
            Task(id = 2L, title = "Write spec", syncId = "sync-2"),
        )
        val entries = listOf(
            TimeEntry("e1", 1L, "sync-1", "pomodoro", todayEnd1 - 1500_000L, todayEnd1, 1500),
            TimeEntry("e2", 2L, "sync-2", "stopwatch", todayEnd2 - 900_000L, todayEnd2, 900),
            TimeEntry("e3", 1L, "sync-1", "pomodoro", yesterdayEnd - 1500_000L, yesterdayEnd, 1500),
            TimeEntry("e4", 0L, "", "pomodoro", earlierMonthEnd - 600_000L, earlierMonthEnd, 600),
            TimeEntry("e5", 2L, "sync-2", "pomodoro", lastMonthEnd - 1800_000L, lastMonthEnd, 1800),
            TimeEntry("e6", 1L, "sync-1", "pomodoro", todayEnd2 - 1000L, todayEnd2, 600, deletedAt = todayEnd2),
        )

        val dayStats = FocusStats.computeFocusStats(entries, tasks, StatsRange.DAY, now = now, calendar = usCal)
        assertEquals(1, dayStats.todayPomoCount)
        assertEquals(2400, dayStats.todayFocusSec)
        assertEquals(1, dayStats.yesterdayPomoCount)
        assertEquals(1500, dayStats.yesterdayFocusSec)
        assertEquals(4, dayStats.totalPomoCount)
        assertEquals(6300, dayStats.totalFocusSec)
        assertEquals(2400, dayStats.rangeTotalSec)
        assertEquals(2, dayStats.taskBreakdown.size)
        assertEquals("DSA 60m", dayStats.taskBreakdown[0].taskTitle)
        assertEquals("e2", dayStats.records.first().id)
        assertEquals("Focus session", dayStats.records.first { it.id == "e4" }.taskTitle)

        val weekStats = FocusStats.computeFocusStats(entries, tasks, StatsRange.WEEK, now = now, calendar = usCal)
        // Dec 3..Dec 9 includes e1, e2, e3 (1500 + 900 + 1500 = 3900)
        assertEquals(3900, weekStats.rangeTotalSec)
        assertEquals(2, weekStats.rangePomoCount)

        val monthStats = FocusStats.computeFocusStats(entries, tasks, StatsRange.MONTH, now = now, calendar = usCal)
        // Dec 1..Dec 9 includes e1..e4 (1500 + 900 + 1500 + 600 = 4500)
        assertEquals(4500, monthStats.rangeTotalSec)
        assertEquals(3, monthStats.rangePomoCount)
    }

    @Test
    fun handlesEmptyEntriesGracefully() {
        val summary = FocusStats.computeFocusStats(emptyList(), emptyList(), StatsRange.DAY)
        assertEquals(0, summary.todayPomoCount)
        assertEquals(0, summary.todayFocusSec)
        assertEquals(0, summary.totalPomoCount)
        assertEquals(0, summary.totalFocusSec)
        assertTrue(summary.records.isEmpty())
        assertTrue(summary.taskBreakdown.isEmpty())
        assertEquals("0h 0m", FocusStats.formatHoursMinutes(0))
        assertEquals("1h 18m", FocusStats.formatHoursMinutes(4680))
    }
}
