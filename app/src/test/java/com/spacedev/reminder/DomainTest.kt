package com.spacedev.reminder

import com.spacedev.reminder.data.models.AppSettings
import com.spacedev.reminder.data.models.OneTimeCommitment
import com.spacedev.reminder.data.models.Occurrence
import com.spacedev.reminder.data.models.Priority
import com.spacedev.reminder.data.models.RecurringCommitment
import com.spacedev.reminder.domain.commitments.RecurrenceRules
import com.spacedev.reminder.domain.commitments.Status
import com.spacedev.reminder.domain.commitments.StatusRules
import com.spacedev.reminder.domain.dashboard.DashboardBuilder
import com.spacedev.reminder.domain.notifications.NotifType
import com.spacedev.reminder.domain.notifications.NotificationPlanner
import com.spacedev.reminder.domain.recurrence.Day
import com.spacedev.reminder.domain.recurrence.YearMonth
import com.spacedev.reminder.utils.Money
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DayTest {
    @Test fun epochRoundTrip() {
        for (z in -800_000L..800_000L step 997) assertEquals(z, Day.ofEpochDay(z).epochDay)
        assertEquals(0L, Day(1970, 1, 1).epochDay)
    }
    @Test fun weekday() {
        assertEquals(4, Day(2026, 12, 10).dayOfWeek) // quinta-feira, as reported by the Moto G
        assertEquals(3, Day(2026, 12, 9).dayOfWeek)
        assertEquals(6, Day(2026, 12, 12).dayOfWeek)
    }
    @Test fun leapYears() {
        assertTrue(Day.isLeap(2028)); assertTrue(Day.isLeap(2000))
        assertTrue(!Day.isLeap(2026)); assertTrue(!Day.isLeap(2100))
    }
    @Test fun monthArithmetic() {
        assertEquals(YearMonth(2027, 1), YearMonth(2026, 12).plusMonths(1))
        assertEquals(YearMonth(2025, 11), YearMonth(2026, 1).plusMonths(-2))
    }
}

class RecurrenceTest {
    @Test fun dueDay31FallsBackToLastDay() {
        assertEquals(Day(2027, 1, 31), YearMonth(2027, 1).dueDate(31))
        assertEquals(Day(2027, 2, 28), YearMonth(2027, 2).dueDate(31))
        assertEquals(Day(2028, 2, 29), YearMonth(2028, 2).dueDate(31)) // leap year
        assertEquals(Day(2027, 3, 31), YearMonth(2027, 3).dueDate(31))
        assertEquals(Day(2027, 4, 30), YearMonth(2027, 4).dueDate(31))
    }
    @Test fun dueDay29And30InFebruary() {
        assertEquals(Day(2027, 2, 28), YearMonth(2027, 2).dueDate(29))
        assertEquals(Day(2028, 2, 29), YearMonth(2028, 2).dueDate(29))
        assertEquals(Day(2028, 2, 29), YearMonth(2028, 2).dueDate(30))
    }
    @Test fun startMonth() {
        assertEquals(YearMonth(2026, 12), RecurrenceRules.startMonthFor(Day(2026, 12, 10), 10))
        assertEquals(YearMonth(2026, 12), RecurrenceRules.startMonthFor(Day(2026, 12, 10), 15))
        assertEquals(YearMonth(2027, 1), RecurrenceRules.startMonthFor(Day(2026, 12, 10), 5))
    }
    @Test fun monthsToEnsure() {
        val m = RecurrenceRules.monthsToEnsure(YearMonth(2026, 11), YearMonth(2027, 1))
        assertEquals(listOf(YearMonth(2026, 11), YearMonth(2026, 12), YearMonth(2027, 1)), m)
        assertTrue(RecurrenceRules.monthsToEnsure(YearMonth(2027, 2), YearMonth(2027, 1)).isEmpty())
    }
}

class StatusTest {
    private val today = Day(2026, 12, 10)
    @Test fun states() {
        assertEquals(Status.OVERDUE, StatusRules.of(Day(2026, 12, 5), today, 3, false))
        assertEquals(Status.TODAY, StatusRules.of(today, today, 3, false))
        assertEquals(Status.SOON, StatusRules.of(Day(2026, 12, 13), today, 3, false))
        assertEquals(Status.PENDING, StatusRules.of(Day(2026, 12, 14), today, 3, false))
        assertEquals(Status.DONE, StatusRules.of(Day(2026, 12, 5), today, 3, true))
    }
    @Test fun labels() {
        assertEquals("5 dias atraso", StatusRules.label(Day(2026, 12, 5), today, Status.OVERDUE))
        assertEquals("1 dia atraso", StatusRules.label(Day(2026, 12, 9), today, Status.OVERDUE))
        assertEquals("amanhã", StatusRules.label(Day(2026, 12, 11), today, Status.SOON))
        assertEquals("Paga 02/12", StatusRules.label(Day(2026, 12, 3), today, Status.DONE, Day(2026, 12, 2)))
    }
}

class DashboardTest {
    private val today = Day(2026, 12, 10)
    private val dec = YearMonth(2026, 12)
    private fun c(id: Long, name: String, day: Int, active: Boolean = true) =
        RecurringCommitment(id, name, day, 1000, startMonth = YearMonth(2026, 11), active = active)
    private fun o(id: Long, cid: Long, ym: YearMonth, day: Int, paid: String? = null) =
        Occurrence(id, cid, ym, ym.dueDate(day), 1000, paid)

    @Test fun picksOldestUnpaidAndSorts() {
        val cs = listOf(c(1, "Diarista", 5), c(2, "Internet", 10), c(3, "Seguro", 15), c(4, "Cartão reserva", 3), c(5, "Velha", 1, active = false))
        val occ = listOf(
            o(10, 1, YearMonth(2026, 11), 5, "2026-11-05T10:00:00-03:00"), o(11, 1, dec, 5),
            o(20, 2, YearMonth(2026, 11), 10), o(21, 2, dec, 10), // November still open
            o(30, 3, dec, 15),
            o(40, 4, dec, 3, "2026-12-02T09:00:00-03:00"),
        )
        val m = DashboardBuilder.build(today, cs, occ, emptyList(), 3)
        assertEquals(listOf("Internet", "Diarista", "Seguro"), m.unpaid.map { it.commitment.name })
        assertEquals(20L, m.unpaid[0].occurrence.id) // the November occurrence of Internet
        assertEquals(1, m.unpaid[0].extraUnpaid)
        assertEquals(listOf("Cartão reserva"), m.paid.map { it.commitment.name })
        assertEquals(2, m.overdueCount)
        assertEquals(0, m.todayCount)
        assertEquals(1, m.next7Count)
        assertEquals(4, m.totalRecurring) // inactive commitment is not shown
    }

    @Test fun payingOneMonthDoesNotTouchOthers() {
        val cs = listOf(c(1, "Diarista", 5))
        val occ = listOf(o(11, 1, dec, 5, "2026-12-04T10:00:00-03:00"), o(12, 1, YearMonth(2027, 1), 5))
        val m = DashboardBuilder.build(today, cs, occ, emptyList(), 3)
        assertEquals(1, m.paid.size)
        val jan = DashboardBuilder.build(Day(2027, 1, 2), cs, occ, emptyList(), 3)
        assertEquals(Status.SOON, jan.unpaid.single().status)
        assertEquals(12L, jan.unpaid.single().occurrence.id)
    }

    @Test fun oneTimeOrdering() {
        val items = listOf(
            OneTimeCommitment(1, "Presente", Day(2026, 12, 20), priority = Priority.MEDIUM),
            OneTimeCommitment(2, "CNH", Day(2026, 12, 9), priority = Priority.HIGH),
            OneTimeCommitment(3, "Exame", today, time = "14:00"),
            OneTimeCommitment(4, "Feito", today, completedAt = "2026-12-10T08:00:00-03:00"),
        )
        val m = DashboardBuilder.build(today, emptyList(), emptyList(), items, 3)
        assertEquals(listOf("CNH", "Exame", "Presente"), m.oneTime.map { it.item.title })
        assertEquals("hoje 14:00", m.oneTime[1].label)
    }
}

class PlannerTest {
    private val s = AppSettings()
    private val c = RecurringCommitment(1, "Internet", 10, 11990, startMonth = YearMonth(2026, 12), advanceDays = 3)
    private fun occ(day: Int) = Occurrence(7, 1, YearMonth(2026, 12), Day(2026, 12, day), 11990)

    @Test fun advanceDueAndOverdueDays() {
        // due on the 10th, 3 days advance: notify 7, 8, 9, 10, then daily while overdue
        for (d in 7..9) assertEquals(NotifType.ADVANCE, plan(Day(2026, 12, d), 360).single().type)
        assertEquals(NotifType.DUE, plan(Day(2026, 12, 10), 360).single().type)
        assertEquals(NotifType.OVERDUE, plan(Day(2026, 12, 11), 360).single().type)
        assertEquals(NotifType.OVERDUE, plan(Day(2026, 12, 25), 400).single().type)
        assertTrue(plan(Day(2026, 12, 6), 360).isEmpty())
    }
    @Test fun nothingBeforeTheConfiguredTime() {
        assertTrue(plan(Day(2026, 12, 10), 359).isEmpty())
    }
    @Test fun noDuplicateWhenAlreadyDelivered() {
        val first = plan(Day(2026, 12, 10), 360).single()
        assertTrue(plan(Day(2026, 12, 10), 600, setOf(first.key(Day(2026, 12, 10)))).isEmpty())
    }
    @Test fun paidOrDisabledIsSilent() {
        val paid = occ(10).copy(paidAt = "2026-12-09T10:00:00-03:00")
        assertTrue(NotificationPlanner.plan(Day(2026, 12, 10), 400, s, listOf(c), listOf(paid), emptyList(), emptySet()).isEmpty())
        assertTrue(NotificationPlanner.plan(Day(2026, 12, 10), 400, s, listOf(c.copy(notify = false)), listOf(occ(10)), emptyList(), emptySet()).isEmpty())
    }
    @Test fun oneTimeUntilCompleted() {
        val t = OneTimeCommitment(5, "CNH", Day(2026, 12, 9))
        val p = NotificationPlanner.plan(Day(2026, 12, 10), 360, s, emptyList(), emptyList(), listOf(t), emptySet())
        assertEquals(NotifType.OVERDUE, p.single().type)
        val done = t.copy(completedAt = "x")
        assertTrue(NotificationPlanner.plan(Day(2026, 12, 10), 360, s, emptyList(), emptyList(), listOf(done), emptySet()).isEmpty())
    }
    @Test fun nextSlot() {
        assertEquals(60, NotificationPlanner.nextSlotDelayMinutes(300, s))
        assertEquals(1440 - 60, NotificationPlanner.nextSlotDelayMinutes(420, s))
        assertEquals(30, NotificationPlanner.nextSlotDelayMinutes(420, s.copy(overdueMinutes = 450)))
    }
    private fun plan(day: Day, minute: Int, delivered: Set<String> = emptySet()) =
        NotificationPlanner.plan(day, minute, s, listOf(c), listOf(occ(10)), emptyList(), delivered)
}

class MoneyTest {
    @Test fun formatAndParse() {
        assertEquals("R$ 1.284,90", Money.format(128490))
        assertEquals("R$ 0,05", Money.format(5))
        assertEquals(128490L, Money.parse("1.284,90"))
        assertEquals(8940L, Money.parse("R$ 89,4"))
        assertEquals(8940L, Money.parse("89.40"))
        assertEquals(20000L, Money.parse("200"))
        assertEquals(9000L, Money.parse("90"))
        assertEquals(128400L, Money.parse("1.284"))
        assertNull(Money.parse(""))
        assertNull(Money.parse("abc"))
        assertEquals("1.284,90", Money.forInput(128490))
    }
}

class BackupValidationTest {
    private fun fails(json: String, expect: String) {
        try { com.spacedev.reminder.data.repositories.Backup.validate(json); org.junit.Assert.fail("should reject: $json") }
        catch (e: com.spacedev.reminder.data.repositories.Backup.InvalidBackup) { org.junit.Assert.assertTrue(e.message, e.message!!.contains(expect)) }
    }
    private val sections = """"recurring_commitments":[],"recurring_occurrences":[],"one_time_commitments":[],"app_settings":[]"""

    @org.junit.Test fun notJson() = fails("isto não é json", "JSON válido")
    @org.junit.Test fun otherApp() = fails("""{"format":"outro-app","version":1}""", "não é um backup")
    @org.junit.Test fun newerVersion() = fails("""{"format":"space-reminder-backup","version":99,$sections}""", "versão mais nova")
    @org.junit.Test fun missingSection() = fails("""{"format":"space-reminder-backup","version":1,"recurring_commitments":[]}""", "falta a seção")
    @org.junit.Test fun validSummary() {
        val s = com.spacedev.reminder.data.repositories.Backup.validate(
            """{"format":"space-reminder-backup","version":1,"generated_at":"2026-12-10T22:19:19-02:00",$sections}""")
        org.junit.Assert.assertEquals("0 contas recorrentes, 0 pagamentos registrados e 0 compromissos avulsos, gerado em 10/12/2026", s)
    }
}
