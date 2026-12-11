package com.spacedev.reminder.domain.commitments

import com.spacedev.reminder.domain.recurrence.Day
import com.spacedev.reminder.domain.recurrence.YearMonth

/** Visual/logical state shared by monthly occurrences and one-time commitments. Order = urgency. */
enum class Status { OVERDUE, TODAY, SOON, PENDING, DONE }

object StatusRules {

    fun of(due: Day, today: Day, advanceDays: Int, done: Boolean): Status {
        if (done) return Status.DONE
        val d = today.daysUntil(due)
        return when {
            d < 0 -> Status.OVERDUE
            d == 0L -> Status.TODAY
            d <= advanceDays -> Status.SOON
            else -> Status.PENDING
        }
    }

    /** Short label shown in the status pill, e.g. "5 dias atraso", "Vence hoje", "amanhã", "em 4 dias". */
    fun label(due: Day, today: Day, status: Status, doneOn: Day? = null, recurring: Boolean = true): String {
        val d = today.daysUntil(due)
        return when (status) {
            Status.OVERDUE -> if (d == -1L) "1 dia atraso" else "${-d} dias atraso"
            Status.TODAY -> if (recurring) "Vence hoje" else "hoje"
            Status.SOON, Status.PENDING -> if (d == 1L) "amanhã" else "em $d dias"
            Status.DONE -> if (recurring) "Paga ${doneOn?.let { ddMM(it) } ?: ""}".trim() else "Concluído"
        }
    }

    fun ddMM(d: Day) = "%02d/%02d".format(d.day, d.month)
}

object RecurrenceRules {

    /**
     * First month a new commitment owes: the current month if its due date has not passed yet,
     * otherwise the next month (a bill registered on the 20th with due day 10 starts next month).
     */
    fun startMonthFor(today: Day, dueDay: Int): YearMonth {
        val ym = today.yearMonth
        return if (ym.dueDate(dueDay) >= today) ym else ym.plusMonths(1)
    }

    /** Reference months that must exist for a commitment, from its start through [through] inclusive. */
    fun monthsToEnsure(start: YearMonth, through: YearMonth): List<YearMonth> {
        val out = ArrayList<YearMonth>()
        var m = start
        while (m <= through) { out += m; m = m.plusMonths(1) }
        return out
    }
}
