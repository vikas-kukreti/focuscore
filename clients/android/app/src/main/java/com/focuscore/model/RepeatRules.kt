package com.focuscore.model

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** Recurrence options shared by the UI, widget and storage. */
object RepeatRules {
    const val NONE = "none"

    val options = listOf(NONE, "daily", "weekdays", "weekly", "monthly")

    /** Presentation order for the Repeat bottom sheet (matches supported rules). */
    val sheetOptions = listOf(NONE, "daily", "weekly", "monthly", "weekdays")

    fun label(rule: String): String = when (rule) {
        "daily" -> "Daily"
        "weekdays" -> "Weekdays"
        "weekly" -> "Weekly"
        "monthly" -> "Monthly"
        else -> "No repeat"
    }

    fun sheetTitle(rule: String): String = when (rule) {
        "daily" -> "Daily"
        "weekly" -> "Weekly"
        "monthly" -> "Monthly"
        "weekdays" -> "Every Weekday"
        else -> "None"
    }

    /** Parenthetical hint shown next to Weekly / Monthly / Every Weekday options. */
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
        "weekdays" -> "(Mon - Fri)"
        else -> null
    }

    /** Compact quick-add chip text; "Once" reads better than "No repeat". */
    fun quickLabel(rule: String): String = if (rule == NONE) "Once" else label(rule)

    /** Compact badge text for cards and widgets; empty when not repeating. */
    fun badge(rule: String): String =
        if (rule == NONE) "" else "↻ " + label(rule)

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
