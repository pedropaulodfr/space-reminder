package com.spacedev.reminder.domain.notifications

import com.spacedev.reminder.data.models.AppSettings
import com.spacedev.reminder.data.models.OneTimeCommitment
import com.spacedev.reminder.data.models.Occurrence
import com.spacedev.reminder.data.models.RecurringCommitment
import com.spacedev.reminder.domain.commitments.StatusRules
import com.spacedev.reminder.domain.recurrence.Day
import com.spacedev.reminder.utils.Money

enum class NotifType { ADVANCE, DUE, OVERDUE, SNOOZE }

/** Kind of item a notification refers to: R = recurring occurrence, O = one-time commitment. */
enum class ItemKind { R, O }

data class PlannedNotification(
    val kind: ItemKind,
    /** Commitment id (recurring) or one-time id. */
    val itemId: Long,
    /** Occurrence id for recurring items, 0 for one-time. */
    val occurrenceId: Long,
    val type: NotifType,
    val title: String,
    val text: String,
) {
    /** Dedupe key for one calendar day. */
    fun key(day: Day) = "${kind.name}:$itemId:$occurrenceId:${type.name}:${day.iso()}"
    /** Stable Android notification id: a newer reminder for the same item replaces the older one. */
    val androidId: Int get() = if (kind == ItemKind.R) 1_000_000 + occurrenceId.toInt() else 2_000_000 + itemId.toInt()
}

/**
 * Pure decision of what to notify on a given day and minute. The Android engine feeds it the
 * current state and the set of keys already delivered today, and posts whatever comes back.
 */
object NotificationPlanner {

    fun plan(
        today: Day,
        minuteOfDay: Int,
        settings: AppSettings,
        commitments: List<RecurringCommitment>,
        unpaidOccurrences: List<Occurrence>,
        oneTimes: List<OneTimeCommitment>,
        deliveredKeys: Set<String>,
    ): List<PlannedNotification> {
        val normalReached = minuteOfDay >= settings.notifyMinutes
        val overdueReached = minuteOfDay >= settings.overdueMinutes
        val out = ArrayList<PlannedNotification>()
        val byId = commitments.associateBy { it.id }

        for (o in unpaidOccurrences) {
            if (o.isPaid) continue
            val c = byId[o.commitmentId] ?: continue
            if (!c.active || !c.notify) continue
            val type = typeFor(o.dueDate, today, c.advanceDays ?: settings.defaultAdvanceDays, normalReached, overdueReached) ?: continue
            val p = PlannedNotification(ItemKind.R, c.id, o.id, type, titleRecurring(c.name, o.dueDate, today, type),
                listOfNotNull(o.amountCents?.let { Money.format(it) }, "dia ${o.dueDate.day}").joinToString(" · "))
            if (p.key(today) !in deliveredKeys) out += p
        }
        for (t in oneTimes) {
            if (t.isDone || !t.notify) continue
            val type = typeFor(t.date, today, t.advanceDays ?: settings.defaultAdvanceDays, normalReached, overdueReached) ?: continue
            val whenText = listOfNotNull(StatusRules.ddMM(t.date), t.time?.let { "às $it" }).joinToString(" ")
            val p = PlannedNotification(ItemKind.O, t.id, 0, type, titleOneTime(t.title, t.date, today, type),
                listOfNotNull(whenText, t.amountCents?.let { Money.format(it) }).joinToString(" · "))
            if (p.key(today) !in deliveredKeys) out += p
        }
        return out
    }

    private fun typeFor(due: Day, today: Day, advance: Int, normal: Boolean, overdue: Boolean): NotifType? {
        val d = today.daysUntil(due)
        return when {
            d < 0 -> if (overdue) NotifType.OVERDUE else null
            d == 0L -> if (normal) NotifType.DUE else null
            d <= advance -> if (normal) NotifType.ADVANCE else null
            else -> null
        }
    }

    fun titleRecurring(name: String, due: Day, today: Day, type: NotifType): String {
        val d = today.daysUntil(due)
        return when (type) {
            NotifType.OVERDUE -> "$name está atrasada (${-d} ${if (d == -1L) "dia" else "dias"})"
            NotifType.DUE -> "$name vence hoje"
            else -> if (d == 1L) "$name vence amanhã" else "$name vence em $d dias"
        }
    }

    fun titleOneTime(title: String, due: Day, today: Day, type: NotifType): String {
        val d = today.daysUntil(due)
        return when (type) {
            NotifType.OVERDUE -> "$title: atrasado ${-d} ${if (d == -1L) "dia" else "dias"}"
            NotifType.DUE -> "$title: hoje"
            else -> if (d == 1L) "$title: amanhã" else "$title em $d dias"
        }
    }

    /** Next moment (minute of day, possibly tomorrow) at which a daily slot fires after [minuteOfDay]. */
    fun nextSlotDelayMinutes(minuteOfDay: Int, settings: AppSettings): Int {
        val slots = listOf(settings.notifyMinutes, settings.overdueMinutes)
        return slots.map { s -> if (s > minuteOfDay) s - minuteOfDay else s + 1440 - minuteOfDay }.min()
    }
}
