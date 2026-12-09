package com.focuscore.model

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** Recurrence options shared by the UI, widget and storage. */
object RepeatRules {
    const val NONE = "none"

    val options = listOf(NONE, "daily", "weekdays", "weekly", "monthly", "yearly")

    /** Presentation order for the Repeat bottom sheet (matches supported rules). */
    val sheetOptions = listOf(NONE, "daily", "weekly", "monthly", "yearly", "weekdays", "custom")

    fun label(rule: String): String = when (rule) {
        "daily" -> "Daily"
        "weekdays" -> "Weekdays"
        "weekly" -> "Weekly"
        "monthly" -> "Monthly"
        "yearly" -> "Yearly"
        "custom" -> "Custom"
        else -> "No repeat"
    }

    fun summary(
        rule: String,
        interval: Int = 1,
        unit: String = "day",
        weekdays: String = "",
    ): String = when (rule) {
        "custom" -> Recurrence.customSummary(interval, unit, weekdays)
        else -> label(rule)
    }

    fun summary(task: Task): String =
        summary(task.repeatRule, task.repeatInterval, task.repeatUnit, task.repeatWeekdays)

    fun sheetTitle(rule: String): String = when (rule) {
        "daily" -> "Daily"
        "weekly" -> "Weekly"
        "monthly" -> "Monthly"
        "yearly" -> "Yearly"
        "weekdays" -> "Every Weekday"
        "custom" -> "Custom"
        else -> "None"
    }

    /** Parenthetical hint shown next to Weekly / Monthly / Yearly / Every Weekday options. */
    fun sheetSubtitle(
        rule: String,
        anchorDate: Date = Date(),
        calendar: Calendar = Calendar.getInstance(),
        locale: Locale = Locale.getDefault(),
    ): String? = when (rule) {
        "weekly" -> {
            val dayName = SimpleDateFormat("EEE", locale).format(anchorDate)
            "($dayName)"
        }
        "monthly" -> {
            val cal = (calendar.clone() as Calendar).apply { time = anchorDate }
            "(Day ${cal.get(Calendar.DAY_OF_MONTH)})"
        }
        "yearly" -> {
            val dateLabel = SimpleDateFormat("MMM d", locale).format(anchorDate)
            "($dateLabel)"
        }
        "weekdays" -> "(Mon - Fri)"
        else -> null
    }

    /** Compact quick-add chip text; "Once" reads better than "No repeat". */
    fun quickLabel(rule: String): String = if (rule == NONE) "Once" else label(rule)

    /** Compact badge text for cards and widgets; empty when not repeating. */
    fun badge(rule: String): String =
        if (rule == NONE) "" else "↻ " + label(rule)

    fun badge(task: Task): String =
        if (task.repeatRule == NONE) "" else "↻ " + summary(task)

    /** Human-readable toast text when a repeating task advances to its next occurrence. */
    fun advanceLabel(nextDate: Date?, now: Date = Date()): String {
        if (nextDate == null) return "Advanced to Tomorrow"
        val todayCal = Calendar.getInstance().apply {
            time = now
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val nextCal = Calendar.getInstance().apply {
            time = nextDate
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val diffDays = ((nextCal.timeInMillis - todayCal.timeInMillis) / 86_400_000L).toInt()
        if (diffDays <= 1) return "Advanced to Tomorrow"
        val formatted = SimpleDateFormat("EEE, MMM d", Locale.getDefault()).format(nextDate)
        return "Advanced to $formatted"
    }
}
