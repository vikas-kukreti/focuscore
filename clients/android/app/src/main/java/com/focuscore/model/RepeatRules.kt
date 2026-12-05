package com.focuscore.model

/** Recurrence options shared by the UI, widget and storage. */
object RepeatRules {
    const val NONE = "none"

    val options = listOf(NONE, "daily", "weekdays", "weekly", "monthly")

    fun label(rule: String): String = when (rule) {
        "daily" -> "Daily"
        "weekdays" -> "Weekdays"
        "weekly" -> "Weekly"
        "monthly" -> "Monthly"
        else -> "No repeat"
    }

    /** Compact quick-add chip text; "Once" reads better than "No repeat". */
    fun quickLabel(rule: String): String = if (rule == NONE) "Once" else label(rule)

    /** Compact badge text for cards and widgets; empty when not repeating. */
    fun badge(rule: String): String =
        if (rule == NONE) "" else "↻ " + label(rule)
}
