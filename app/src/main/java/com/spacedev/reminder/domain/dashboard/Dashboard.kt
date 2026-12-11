package com.spacedev.reminder.domain.dashboard

import com.spacedev.reminder.data.models.OneTimeCommitment
import com.spacedev.reminder.data.models.Occurrence
import com.spacedev.reminder.data.models.RecurringCommitment
import com.spacedev.reminder.domain.commitments.Status
import com.spacedev.reminder.domain.commitments.StatusRules
import com.spacedev.reminder.domain.recurrence.Day

data class RecurringRow(
    val commitment: RecurringCommitment,
    /** The occurrence this row represents (oldest unpaid up to this month, else this month's). */
    val occurrence: Occurrence,
    val status: Status,
    val label: String,
    /** Other unpaid occurrences up to this month besides [occurrence] (e.g. an older month also open). */
    val extraUnpaid: Int,
)

data class OneTimeRow(val item: OneTimeCommitment, val status: Status, val label: String)

data class RulerDot(val day: Int, val status: Status)

data class DashboardModel(
    val today: Day,
    val unpaid: List<RecurringRow>,
    val paid: List<RecurringRow>,
    val oneTime: List<OneTimeRow>,
    val overdueCount: Int,
    val todayCount: Int,
    val next7Count: Int,
    val ruler: List<RulerDot>,
) {
    val totalRecurring get() = unpaid.size + paid.size
}

object DashboardBuilder {

    private val rank = mapOf(Status.OVERDUE to 0, Status.TODAY to 1, Status.SOON to 2, Status.PENDING to 3, Status.DONE to 4)

    fun build(
        today: Day,
        commitments: List<RecurringCommitment>,
        occurrences: List<Occurrence>,
        oneTimes: List<OneTimeCommitment>,
        defaultAdvance: Int,
    ): DashboardModel {
        val month = today.yearMonth
        val byCommitment = occurrences.groupBy { it.commitmentId }
        val rows = commitments.filter { it.active }.mapNotNull { c ->
            val occ = (byCommitment[c.id] ?: emptyList()).sortedBy { it.refMonth }
            val openUpToNow = occ.filter { !it.isPaid && it.refMonth <= month }
            val chosen = openUpToNow.firstOrNull()
                ?: occ.firstOrNull { it.refMonth == month }
                ?: occ.firstOrNull { it.refMonth > month }
                ?: return@mapNotNull null
            val adv = c.advanceDays ?: defaultAdvance
            val st = StatusRules.of(chosen.dueDate, today, adv, chosen.isPaid)
            RecurringRow(c, chosen, st, StatusRules.label(chosen.dueDate, today, st, chosen.paidDay),
                (openUpToNow.size - 1).coerceAtLeast(0))
        }
        val unpaid = rows.filter { it.status != Status.DONE }
            .sortedWith(compareBy<RecurringRow>({ rank[it.status] }, { it.occurrence.dueDate }, { it.commitment.name.lowercase() }))
        val paid = rows.filter { it.status == Status.DONE }.sortedBy { it.occurrence.dueDate }

        val ot = oneTimes.filter { !it.isDone }.map { o ->
            val st = StatusRules.of(o.date, today, o.advanceDays ?: defaultAdvance, false)
            val base = StatusRules.label(o.date, today, st, recurring = false)
            val lbl = if (st == Status.TODAY && o.time != null) "hoje ${o.time}" else base
            OneTimeRow(o, st, lbl)
        }.sortedWith(compareBy<OneTimeRow>(
            { if (it.status == Status.OVERDUE) 0 else if (it.status == Status.TODAY) 1 else 2 },
            { it.item.date }, { -it.item.priority }, { it.item.time ?: "99:99" }))

        val ruler = rows.filter { it.occurrence.refMonth == month || it.status == Status.OVERDUE }
            .map { r ->
                val due = r.occurrence.dueDate
                // An overdue occurrence from a previous month is pinned to day 1 of the ruler.
                RulerDot(if (due.yearMonth == month) due.day else 1, r.status)
            }

        return DashboardModel(
            today = today,
            unpaid = unpaid,
            paid = paid,
            oneTime = ot,
            overdueCount = unpaid.count { it.status == Status.OVERDUE },
            todayCount = unpaid.count { it.status == Status.TODAY },
            next7Count = unpaid.count { val d = today.daysUntil(it.occurrence.dueDate); d in 1..7 },
            ruler = ruler,
        )
    }
}
