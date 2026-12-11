package com.spacedev.reminder.ui.one_time

import android.content.Intent
import android.os.Bundle
import android.text.InputType
import android.view.View
import android.widget.ImageButton
import androidx.appcompat.app.AlertDialog
import com.spacedev.reminder.R
import com.spacedev.reminder.data.models.OneTimeCommitment
import com.spacedev.reminder.data.models.Priority
import com.spacedev.reminder.domain.dashboard.DashboardBuilder
import com.spacedev.reminder.domain.notifications.ItemKind
import com.spacedev.reminder.services.NotificationEngine
import com.spacedev.reminder.ui.Screen
import com.spacedev.reminder.ui.bindRow
import com.spacedev.reminder.utils.Clock
import com.spacedev.reminder.utils.Fmt
import com.spacedev.reminder.utils.Money

/** Full list of open one-time commitments, most urgent first. */
class OneTimeListActivity : Screen() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        header("Avulsos", action = "Novo") { startActivity(Intent(this, OneTimeEditActivity::class.java)) }
        setupNav(R.id.navOneTime)
    }

    override fun refresh() {
        content.removeAllViews()
        val today = Clock.today()
        val m = DashboardBuilder.build(today, emptyList(), emptyList(), repo.oneTimes(open = true), repo.settings().defaultAdvanceDays)
        section("Pendentes · ${m.oneTime.size}", "por urgência")
        if (m.oneTime.isEmpty()) note("Nenhum compromisso pendente. Toque em Novo para cadastrar.")
        for (r in m.oneTime) {
            val t = r.item
            val meta = listOfNotNull(Fmt.weekDdMm(t.date), t.time, "prioridade ${Priority.label(t.priority)}",
                t.amountCents?.let { Money.format(it) }).joinToString(" · ")
            val row = layoutInflater.inflate(R.layout.row_list, content, false)
            bindRow(row, palette, r.status, t.title, meta, r.label)
            row.setOnClickListener { startActivity(Intent(this, OneTimeEditActivity::class.java).putExtra("id", t.id)) }
            row.findViewById<ImageButton>(R.id.check).apply {
                visibility = View.VISIBLE
                contentDescription = "Concluir ${t.title}"
                setOnClickListener {
                    repo.setCompleted(t.id, true)
                    NotificationEngine.cancelFor(this@OneTimeListActivity, ItemKind.O, t.id, 0)
                    refresh()
                    showUndo("${t.title} concluído") {
                        repo.setCompleted(t.id, false); NotificationEngine.reconcile(this@OneTimeListActivity, "undo complete"); refresh()
                    }
                }
            }
            content.addView(row)
        }
        note("Concluídos vão para o Histórico.")
    }
}

class OneTimeEditActivity : Screen() {
    private var existing: OneTimeCommitment? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        existing = intent.getLongExtra("id", 0).takeIf { it != 0L }?.let { repo.oneTime(it) }
        val e = existing
        header(if (e == null) "Novo compromisso" else "Editar compromisso", back = true)
        var date = e?.date ?: Clock.today()
        var time: Int? = e?.time?.let { it.substring(0, 2).toInt() * 60 + it.substring(3, 5).toInt() }
        var priority = e?.priority ?: Priority.MEDIUM
        var advance = e?.advanceDays
        var notify = e?.notify ?: true

        label("Título *")
        val title = edit(e?.title ?: "", hint = "Ex.: Consulta no dentista")
        label("Data *")
        pickerField(dateText(date)) { tv -> pickDate(date) { date = it; tv.text = dateText(it) } }
        label("Horário (opcional)")
        val timeField = pickerField(time?.let(::hhmm) ?: "Sem horário") { tv ->
            pickTime(time ?: 9 * 60) { time = it; tv.text = hhmm(it) }
        }
        timeField.setOnLongClickListener { time = null; timeField.text = "Sem horário"; true }
        note("Toque e segure para remover o horário.")
        label("Prioridade")
        val prios = listOf(Priority.HIGH, Priority.MEDIUM, Priority.LOW)
        chips(listOf("Alta", "Média", "Baixa"), prios.indexOf(priority)) { priority = prios[it] }
        label("Valor (opcional)")
        val amount = edit(Money.forInput(e?.amountCents), InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL, hint = "R$ 0,00")
        label("Avisar antes")
        val advOptions = listOf(null, 0, 1, 3)
        chips(listOf("Padrão", "Só no dia", "1 dia", "3 dias"), advOptions.indexOf(advance).coerceAtLeast(0)) { advance = advOptions[it] }
        label("Descrição")
        val desc = edit(e?.description ?: "", hint = "Opcional")
        content.addView(View(this), android.widget.LinearLayout.LayoutParams(-1, dp10()))
        switchRow("Notificações", "Antes, no dia e diariamente até concluir", notify) { notify = it }

        if (e != null) {
            button("Excluir compromisso", 2) {
                AlertDialog.Builder(this)
                    .setTitle("Excluir \"${e.title}\"?")
                    .setMessage("O compromisso e seus avisos serão apagados. Esta ação não pode ser desfeita.")
                    .setNegativeButton("Cancelar", null)
                    .setPositiveButton("Excluir") { _, _ ->
                        NotificationEngine.cancelFor(this, ItemKind.O, e.id, 0)
                        repo.deleteOneTime(e.id)
                        NotificationEngine.reconcile(this, "one-time deleted")
                        finish()
                    }.show()
            }
        }

        formMode {
            val t = title.text.toString().trim()
            val amountText = amount.text.toString()
            val cents = Money.parse(amountText)
            when {
                t.isEmpty() -> { title.error = "Informe o título"; title.requestFocus(); return@formMode }
                amountText.isNotBlank() && cents == null -> { amount.error = "Valor inválido"; amount.requestFocus(); return@formMode }
            }
            val item = (e ?: OneTimeCommitment(title = t, date = date)).copy(
                title = t, date = date, time = time?.let(::hhmm), description = desc.text.toString(),
                priority = priority, amountCents = cents, notify = notify, advanceDays = advance)
            val id = repo.saveOneTime(item)
            NotificationEngine.cancelFor(this, ItemKind.O, id, 0)
            NotificationEngine.reconcile(this, "one-time saved")
            finish()
        }
    }

    private fun dp10() = (10 * resources.displayMetrics.density).toInt()
}
