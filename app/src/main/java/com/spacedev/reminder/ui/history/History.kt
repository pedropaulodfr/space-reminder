package com.spacedev.reminder.ui.history

import android.os.Bundle
import androidx.appcompat.app.AlertDialog
import com.spacedev.reminder.R
import com.spacedev.reminder.domain.commitments.Status
import com.spacedev.reminder.domain.commitments.StatusRules
import com.spacedev.reminder.domain.recurrence.Day
import com.spacedev.reminder.services.NotificationEngine
import com.spacedev.reminder.ui.Screen
import com.spacedev.reminder.ui.bindRow
import com.spacedev.reminder.utils.Fmt
import com.spacedev.reminder.utils.Money

/** Paid bills and completed one-time items, newest month first. A tap reverts a mistake. */
class HistoryActivity : Screen() {
    private var tab = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        header("Histórico")
        setupNav(R.id.navHistory)
    }

    override fun refresh() {
        content.removeAllViews()
        val paid = repo.paidHistory()
        val done = repo.oneTimes(open = false)
        chips(listOf("Contas pagas · ${paid.size}", "Concluídos · ${done.size}"), tab) { tab = it; refresh() }
            .setPadding(0, (12 * resources.displayMetrics.density).toInt(), 0, 0)
        if (tab == 0) {
            if (paid.isEmpty()) note("Nenhum pagamento registrado ainda.")
            for ((month, entries) in paid.groupBy { it.occurrence.refMonth }) {
                val total = entries.mapNotNull { it.occurrence.amountCents }.sum()
                section(Fmt.monthYear(month.year, month.month), if (total > 0) Money.format(total) else null)
                for (e in entries) {
                    val o = e.occurrence
                    val paidDay = o.paidDay
                    val late = paidDay != null && paidDay.epochDay > o.dueDate.epochDay
                    val meta = listOfNotNull("venceu ${StatusRules.ddMM(o.dueDate)}", o.amountCents?.let { Money.format(it) },
                        if (late) "paga com atraso" else null).joinToString(" · ")
                    val row = layoutInflater.inflate(R.layout.row_list, content, false)
                    bindRow(row, palette, Status.DONE, e.name, meta, "Paga ${paidDay?.let(StatusRules::ddMM) ?: ""}")
                    row.setOnClickListener {
                        confirmRevert("Desmarcar pagamento?", "${e.name} (${Fmt.monthYear(month.year, month.month)}) voltará a ficar pendente.") {
                            repo.setPaid(o.id, false)
                        }
                    }
                    content.addView(row)
                }
            }
        } else {
            if (done.isEmpty()) note("Nenhum compromisso concluído ainda.")
            for ((key, items) in done.groupBy { it.completedAt?.let { s -> Day.parse(s).yearMonth } }) {
                section(key?.let { Fmt.monthYear(it.year, it.month) } ?: "Sem data")
                for (t in items) {
                    val doneDay = t.completedAt?.let { Day.parse(it) }
                    val meta = listOfNotNull("era ${Fmt.weekDdMm(t.date)}", t.amountCents?.let { Money.format(it) }).joinToString(" · ")
                    val row = layoutInflater.inflate(R.layout.row_list, content, false)
                    bindRow(row, palette, Status.DONE, t.title, meta, "Feito ${doneDay?.let(StatusRules::ddMM) ?: ""}")
                    row.setOnClickListener {
                        confirmRevert("Reabrir compromisso?", "${t.title} voltará para os pendentes.") { repo.setCompleted(t.id, false) }
                    }
                    content.addView(row)
                }
            }
        }
    }

    private fun confirmRevert(title: String, message: String, revert: () -> Unit) {
        AlertDialog.Builder(this)
            .setTitle(title)
            .setMessage(message)
            .setPositiveButton("Desmarcar") { _, _ ->
                revert()
                NotificationEngine.reconcile(this, "reverted from history")
                refresh()
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }
}
