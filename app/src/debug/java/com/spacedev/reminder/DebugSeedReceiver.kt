package com.spacedev.reminder

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.spacedev.reminder.data.models.OneTimeCommitment
import com.spacedev.reminder.data.models.Priority
import com.spacedev.reminder.data.models.RecurringCommitment
import com.spacedev.reminder.data.repositories.Repository
import com.spacedev.reminder.domain.recurrence.Day
import com.spacedev.reminder.services.NotificationEngine
import com.spacedev.reminder.utils.AppEvents
import com.spacedev.reminder.utils.Clock

/**
 * adb shell am broadcast -a com.spacedev.reminder.DEBUG_SEED --es set sample|overflow|clear
 * Recreates the sample data used in the approved prototype, relative to today.
 */
class DebugSeedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val repo = Repository.get(context)
        val db = repo.db
        val set = intent.getStringExtra("set") ?: "sample"
        if (set == "times") {
            // --ei on M --ei off M --ei notify M --ei overdue M (minutes after midnight)
            var st = repo.settings()
            if (intent.hasExtra("on")) st = st.copy(screenOnMinutes = intent.getIntExtra("on", 360))
            if (intent.hasExtra("off")) st = st.copy(screenOffMinutes = intent.getIntExtra("off", 1320))
            if (intent.hasExtra("notify")) st = st.copy(notifyMinutes = intent.getIntExtra("notify", 360))
            if (intent.hasExtra("overdue")) st = st.copy(overdueMinutes = intent.getIntExtra("overdue", 360))
            repo.saveSettings(st)
            com.spacedev.reminder.services.ScreenSchedule.reschedule(context)
            NotificationEngine.reconcile(context, "debug times")
            AppEvents.changed()
            Log.i("SpaceReminder", "debug times $st")
            return
        }
        val today = Clock.today()
        val first = Day(today.year, today.month, 1)
        repo.tx {
            for (t in listOf("notification_events", "recurring_occurrences", "recurring_commitments", "one_time_commitments")) db.delete(t, null, null)
        }
        if (set == "reset") { db.delete("app_settings", null, null); repo.invalidateSettings(); com.spacedev.reminder.services.ScreenSchedule.reschedule(context) }
        if (set != "clear" && set != "reset") {
            fun bill(name: String, day: Int, cents: Long?) =
                repo.saveCommitment(RecurringCommitment(name = name, dueDay = day, amountCents = cents, startMonth = first.yearMonth), first)
            val bills = mutableListOf(
                bill("Diarista", 5, 20000), bill("Cartão principal", 8, 128490), bill("Internet", 10, 11990),
                bill("Cozinheira", 12, 65000), bill("Seguro da moto", 15, 8940))
            val reserva = bill("Cartão reserva", 3, 54000)
            if (set == "overflow") {
                bills += bill("Academia", 18, 9900); bills += bill("Streaming", 20, 3990)
                bills += bill("Plano de saúde", 22, 48000); bills += bill("Condomínio", 28, 72000); bills += bill("Água e luz", 31, 21000)
            }
            val occ = repo.occurrencesOf(reserva, 3).first { it.refMonth == today.yearMonth }
            db.execSQL("UPDATE recurring_occurrences SET paid_at = ? WHERE id = ?", arrayOf(Day(today.year, today.month, 2).iso() + "T09:12:00-03:00", occ.id))
            fun task(title: String, offset: Int, time: String? = null, prio: Int = Priority.MEDIUM, cents: Long? = null): Long =
                repo.saveOneTime(OneTimeCommitment(title = title, date = today.plusDays(offset.toLong()), time = time, priority = prio, amountCents = cents))
            task("Renovar a CNH", -1, prio = Priority.HIGH)
            task("Buscar exame", 0, "14:00")
            task("Consulta no dentista", 2, "09:30")
            task("Revisão da moto", 8)
            task("Comprar presente", 10, prio = Priority.LOW)
            task("Pagar o IPTU", 20, cents = 94000)
        }
        Log.i("SpaceReminder", "debug seed '$set' done")
        NotificationEngine.reconcile(context, "debug seed")
        AppEvents.changed()
    }
}
