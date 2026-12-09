package com.focuscore.model

import java.util.Calendar
import java.util.Locale

/**
 * Pure Kotlin recurrence engine mirroring `core/src/recurrence.rs`.
 * Uses `java.util.Calendar` for full minSdk 24 compatibility.
 */
object Recurrence {

    private val validUnits = setOf("day", "week", "month", "year")
    private val validRules = setOf("none", "daily", "weekdays", "weekly", "monthly", "yearly", "custom")

    fun normalizeRule(rule: String): String =
        if (rule in validRules) rule else RepeatRules.NONE

    fun normalizeUnit(unit: String): String =
        if (unit in validUnits) unit else "day"

    fun clampInterval(interval: Int): Int = interval.coerceIn(1, 99)

    /** Parses a CSV of ISO weekdays (`1`=Mon .. `7`=Sun), sorting, deduplicating, and ignoring invalid tokens. */
    fun parseWeekdays(weekdaysCsv: String): List<Int> =
        weekdaysCsv.split(',')
            .mapNotNull { it.trim().toIntOrNull() }
            .filter { it in 1..7 }
            .distinct()
            .sorted()

    /** Normalizes a weekday CSV to sorted, deduplicated ISO weekdays (`1..7`). */
    fun normalizeWeekdays(weekdaysCsv: String): String =
        parseWeekdays(weekdaysCsv).joinToString(",")

    private fun daysInMonth(year: Int, month1To12: Int): Int = when (month1To12) {
        1, 3, 5, 7, 8, 10, 12 -> 31
        4, 6, 9, 11 -> 30
        2 -> if ((year % 4 == 0 && year % 100 != 0) || year % 400 == 0) 29 else 28
        else -> 30
    }

    /** Parses strict YYYY-MM-DD into (year, month 1..12, day 1..31). */
    fun parseDayParts(day: String): Triple<Int, Int, Int>? {
        val parts = day.split('-')
        if (parts.size != 3) return null
        val y = parts[0].toIntOrNull() ?: return null
        val m = parts[1].toIntOrNull() ?: return null
        val d = parts[2].toIntOrNull() ?: return null
        if (m !in 1..12 || d < 1 || d > daysInMonth(y, m)) return null
        return Triple(y, m, d)
    }

    fun formatDayParts(year: Int, month1To12: Int, day: Int): String =
        String.format(Locale.US, "%04d-%02d-%02d", year, month1To12, day)

    private fun calendarAt(year: Int, month1To12: Int, day: Int): Calendar =
        Calendar.getInstance(Locale.US).apply {
            clear()
            set(year, month1To12 - 1, day, 12, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }

    private fun formatCalendarDay(cal: Calendar): String =
        formatDayParts(
            cal.get(Calendar.YEAR),
            cal.get(Calendar.MONTH) + 1,
            cal.get(Calendar.DAY_OF_MONTH),
        )

    /** ISO weekday: 1=Mon .. 7=Sun. */
    fun isoWeekday(cal: Calendar): Int =
        ((cal.get(Calendar.DAY_OF_WEEK) - Calendar.MONDAY + 7) % 7) + 1

    private fun nextCustomWeek(cal: Calendar, interval: Int, weekdaysCsv: String) {
        val selected = parseWeekdays(weekdaysCsv)
        if (selected.isEmpty()) {
            cal.add(Calendar.DAY_OF_YEAR, interval * 7)
            return
        }
        val anchorIso = isoWeekday(cal)
        val nextInWeek = selected.firstOrNull { it > anchorIso }
        if (nextInWeek != null) {
            cal.add(Calendar.DAY_OF_YEAR, nextInWeek - anchorIso)
            return
        }
        val deltaDays = interval * 7 - (anchorIso - 1) + (selected.first() - 1)
        cal.add(Calendar.DAY_OF_YEAR, deltaDays)
    }

    /**
     * Advances `fromDay` (YYYY-MM-DD) to the next occurrence for simple rules
     * (`daily`, `weekdays`, `weekly`, `monthly`, `yearly`). Returns `null` when
     * the rule is unknown, unset, or `custom` (which requires custom parameters).
     */
    fun nextDate(rule: String, fromDay: String): String? {
        if (rule == "custom") return null
        return nextDateWithOptions(rule, interval = 1, unit = "day", weekdays = "", fromDay = fromDay)
    }

    /**
     * Advances `fromDay` (YYYY-MM-DD) using full recurrence parameters, including
     * `custom` interval (clamped 1..99), unit (`day` | `week` | `month` | `year`),
     * and ISO weekdays CSV (`1..7`).
     */
    fun nextDateWithOptions(
        rule: String,
        interval: Int = 1,
        unit: String = "day",
        weekdays: String = "",
        fromDay: String,
    ): String? {
        val (y, m, d) = parseDayParts(fromDay) ?: return null
        val cal = calendarAt(y, m, d)
        when (rule) {
            "daily" -> cal.add(Calendar.DAY_OF_YEAR, 1)
            "weekdays" -> {
                do {
                    cal.add(Calendar.DAY_OF_YEAR, 1)
                } while (isoWeekday(cal) >= 6)
            }
            "weekly" -> cal.add(Calendar.DAY_OF_YEAR, 7)
            "monthly" -> cal.add(Calendar.MONTH, 1)
            "yearly" -> cal.add(Calendar.YEAR, 1)
            "custom" -> {
                val clamped = clampInterval(interval)
                when (unit) {
                    "day" -> cal.add(Calendar.DAY_OF_YEAR, clamped)
                    "week" -> nextCustomWeek(cal, clamped, weekdays)
                    "month" -> cal.add(Calendar.MONTH, clamped)
                    "year" -> cal.add(Calendar.YEAR, clamped)
                    else -> return null
                }
            }
            else -> return null
        }
        return formatCalendarDay(cal)
    }

    fun nextDateForTask(task: Task, fromDay: String): String? =
        nextDateWithOptions(
            rule = task.repeatRule,
            interval = task.repeatInterval,
            unit = task.repeatUnit,
            weekdays = task.repeatWeekdays,
            fromDay = fromDay,
        )

    private val shortWeekdayNames = mapOf(
        1 to "Mon",
        2 to "Tue",
        3 to "Wed",
        4 to "Thu",
        5 to "Fri",
        6 to "Sat",
        7 to "Sun",
    )

    fun customSummary(interval: Int, unit: String, weekdaysCsv: String): String {
        val n = clampInterval(interval)
        val normalizedUnit = normalizeUnit(unit)
        val base = if (n == 1) {
            when (normalizedUnit) {
                "day" -> "Every day"
                "week" -> "Every week"
                "month" -> "Every month"
                "year" -> "Every year"
                else -> "Custom"
            }
        } else {
            val plural = when (normalizedUnit) {
                "day" -> "days"
                "week" -> "weeks"
                "month" -> "months"
                "year" -> "years"
                else -> normalizedUnit
            }
            "Every $n $plural"
        }
        if (normalizedUnit != "week") return base
        val days = parseWeekdays(weekdaysCsv)
        if (days.isEmpty()) return base
        val names = days.mapNotNull { shortWeekdayNames[it] }.joinToString(", ")
        return "$base ($names)"
    }
}
