package com.spacedev.reminder.data.models

import com.spacedev.reminder.domain.recurrence.Day
import com.spacedev.reminder.domain.recurrence.YearMonth

/** A monthly bill. Payment state never lives here: it belongs to each [Occurrence]. */
data class RecurringCommitment(
    val id: Long = 0,
    val name: String,
    val dueDay: Int,
    val amountCents: Long? = null,
    val description: String? = null,
    val category: String? = null,
    val active: Boolean = true,
    val notify: Boolean = true,
    /** Days of advance notice; null = use the global default. */
    val advanceDays: Int? = null,
    val startMonth: YearMonth,
    val createdAt: String = "",
    val updatedAt: String = "",
)

/** One month of a recurring commitment. Due date and amount are snapshots taken when generated. */
data class Occurrence(
    val id: Long = 0,
    val commitmentId: Long,
    val refMonth: YearMonth,
    val dueDate: Day,
    val amountCents: Long?,
    /** ISO 8601 timestamp of payment, or null while unpaid. */
    val paidAt: String? = null,
) {
    val isPaid get() = paidAt != null
    val paidDay: Day? get() = paidAt?.let { Day.parse(it) }
}

object Priority {
    const val LOW = 0
    const val MEDIUM = 1
    const val HIGH = 2
    fun label(p: Int) = when (p) { HIGH -> "alta"; LOW -> "baixa"; else -> "média" }
}

data class OneTimeCommitment(
    val id: Long = 0,
    val title: String,
    val date: Day,
    /** "HH:MM" or null. */
    val time: String? = null,
    val description: String? = null,
    val priority: Int = Priority.MEDIUM,
    val amountCents: Long? = null,
    val notify: Boolean = true,
    val advanceDays: Int? = null,
    val completedAt: String? = null,
    val createdAt: String = "",
    val updatedAt: String = "",
) {
    val isDone get() = completedAt != null
}

/** User settings with their defaults (times are minutes after midnight). */
data class AppSettings(
    val theme: String = THEME_DARK,
    val orientation: String = ORIENT_AUTO,
    val notifyMinutes: Int = 6 * 60,
    val overdueMinutes: Int = 6 * 60,
    val defaultAdvanceDays: Int = 3,
    val snoozeMinutes: Int = 60,
    val panelEnabled: Boolean = true,
    val screenOnMinutes: Int = 6 * 60,
    val screenOffMinutes: Int = 22 * 60,
) {
    companion object {
        const val THEME_DARK = "dark"
        const val THEME_LIGHT = "light"
        const val ORIENT_AUTO = "auto"
        const val ORIENT_PORTRAIT = "portrait"
        const val ORIENT_LANDSCAPE = "landscape"
    }
}
