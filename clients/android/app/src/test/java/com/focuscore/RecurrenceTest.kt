package com.focuscore

import com.focuscore.model.Recurrence
import com.focuscore.model.RepeatRules
import com.focuscore.model.Task
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RecurrenceTest {

    @Test
    fun simpleRulesMatchCoreSemantics() {
        assertEquals("2026-12-04", Recurrence.nextDate("daily", "2026-12-03"))
        assertEquals("2026-12-10", Recurrence.nextDate("weekly", "2026-12-03"))

        // Weekdays: Fri -> Mon, Sat -> Mon, Sun -> Mon, Mon -> Tue.
        assertEquals("2026-12-07", Recurrence.nextDate("weekdays", "2026-12-04"))
        assertEquals("2026-12-07", Recurrence.nextDate("weekdays", "2026-12-05"))
        assertEquals("2026-12-07", Recurrence.nextDate("weekdays", "2026-12-06"))
        assertEquals("2026-12-08", Recurrence.nextDate("weekdays", "2026-12-07"))

        // Monthly clamping & year rollover.
        assertEquals("2026-02-28", Recurrence.nextDate("monthly", "2026-01-31"))
        assertEquals("2028-02-29", Recurrence.nextDate("monthly", "2028-01-31"))
        assertEquals("2027-01-15", Recurrence.nextDate("monthly", "2026-12-15"))

        // Yearly & leap-year clamping.
        assertEquals("2027-12-03", Recurrence.nextDate("yearly", "2026-12-03"))
        assertEquals("2025-02-28", Recurrence.nextDate("yearly", "2024-02-29"))
        assertEquals("2028-02-28", Recurrence.nextDate("yearly", "2027-02-28"))
    }

    @Test
    fun customDaysWeeksMonthsYearsAndClamping() {
        assertEquals("2026-12-06", Recurrence.nextDateWithOptions("custom", 3, "day", "", "2026-12-03"))
        // Interval clamped to 1..99.
        assertEquals("2026-12-04", Recurrence.nextDateWithOptions("custom", 0, "day", "", "2026-12-03"))
        assertEquals("2026-04-10", Recurrence.nextDateWithOptions("custom", 150, "day", "", "2026-01-01"))

        // Every 2 weeks with empty weekdays.
        assertEquals("2026-12-17", Recurrence.nextDateWithOptions("custom", 2, "week", "", "2026-12-03"))

        // Every 2 months / 13 months across year & leap-year boundaries.
        assertEquals("2027-02-28", Recurrence.nextDateWithOptions("custom", 2, "month", "", "2026-12-31"))
        assertEquals("2028-02-29", Recurrence.nextDateWithOptions("custom", 13, "month", "", "2027-01-31"))

        // Every 4 years preserves Feb 29, every 2 years clamps.
        assertEquals("2028-02-29", Recurrence.nextDateWithOptions("custom", 4, "year", "", "2024-02-29"))
        assertEquals("2026-02-28", Recurrence.nextDateWithOptions("custom", 2, "year", "", "2024-02-29"))
    }

    @Test
    fun customWeeklySelectedWeekdaysAndRollover() {
        // 2026-12-07 is Mon (1), 09 is Wed (3), 11 is Fri (5).
        assertEquals("2026-12-09", Recurrence.nextDateWithOptions("custom", 2, "week", "3", "2026-12-07"))
        assertEquals("2026-12-23", Recurrence.nextDateWithOptions("custom", 2, "week", "3", "2026-12-09"))

        // Unsorted CSV with multiple weekdays.
        assertEquals("2026-12-09", Recurrence.nextDateWithOptions("custom", 1, "week", "5,1,3", "2026-12-07"))
        assertEquals("2026-12-11", Recurrence.nextDateWithOptions("custom", 1, "week", "1,3,5", "2026-12-09"))
        assertEquals("2026-12-14", Recurrence.nextDateWithOptions("custom", 1, "week", "1,3,5", "2026-12-11"))

        // Rollover with interval=2: Fri 2026-12-11 -> Mon 2 weeks later (2026-12-21).
        assertEquals("2026-12-21", Recurrence.nextDateWithOptions("custom", 2, "week", "1,3,5", "2026-12-11"))
        // Sun 2026-12-13 (7) with Tue(2), interval=2 -> Tue 2026-12-22.
        assertEquals("2026-12-22", Recurrence.nextDateWithOptions("custom", 2, "week", "2", "2026-12-13"))
    }

    @Test
    fun invalidWeekdaysAndUnknownRules() {
        assertEquals("2026-12-17", Recurrence.nextDateWithOptions("custom", 2, "week", "0,8,abc,,9", "2026-12-03"))
        assertEquals("2026-12-11", Recurrence.nextDateWithOptions("custom", 1, "week", "0, 5, 8, 5", "2026-12-07"))

        assertNull(Recurrence.nextDate("none", "2026-12-03"))
        assertNull(Recurrence.nextDate("fortnightly", "2026-12-03"))
        assertNull(Recurrence.nextDate("custom", "2026-12-03"))
        assertNull(Recurrence.nextDate("daily", "2026-13-01"))
        assertNull(Recurrence.nextDateWithOptions("custom", 1, "hour", "", "2026-12-03"))
    }

    @Test
    fun taskHelperAndSummariesFormatCleanly() {
        val task = Task(
            id = 1L,
            title = "Workout",
            repeatRule = "custom",
            repeatInterval = 2,
            repeatUnit = "week",
            repeatWeekdays = "5,1,3",
        )
        assertEquals("2026-12-09", Recurrence.nextDateForTask(task, "2026-12-07"))
        assertEquals("Every 2 weeks (Mon, Wed, Fri)", RepeatRules.summary(task))
        assertEquals("↻ Every 2 weeks (Mon, Wed, Fri)", RepeatRules.badge(task))
        assertEquals("Yearly", RepeatRules.label("yearly"))
    }
}
