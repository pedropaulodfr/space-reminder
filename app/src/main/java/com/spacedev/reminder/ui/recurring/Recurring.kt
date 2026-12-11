package com.spacedev.reminder.ui.recurring

import android.content.Intent
import android.os.Bundle
import android.text.InputType
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import com.spacedev.reminder.R
import com.spacedev.reminder.data.models.RecurringCommitment
import com.spacedev.reminder.domain.commitments.RecurrenceRules
import com.spacedev.reminder.domain.commitments.Status
import com.spacedev.reminder.domain.commitments.StatusRules
import com.spacedev.reminder.domain.dashboard.DashboardBuilder
import com.spacedev.reminder.domain.recurrence.Day
import com.spacedev.reminder.services.NotificationEngine
import com.spacedev.reminder.ui.Screen
import com.spacedev.reminder.ui.bindRow
import com.spacedev.reminder.utils.Clock
import com.spacedev.reminder.utils.Fmt
import com.spacedev.reminder.utils.Money

class RecurringListActivity : Screen() {
    private var showInactive = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        header("Contas", action = "Nova") { startActivity(Intent(this, RecurringEditActivity::class.java)) }
        setupNav(R.id.navRecurring)
    }

    override fun refresh() {
        content.removeAllViews()
        val all = repo.commitments()
        val active = all.filter { it.active }; val inactive = all.filter { !it.active }
        chips(listOf("Ativas · ${active.size}", "Inativas · ${inactive.size}"), if (showInactive) 1 else 0) { showInactive = it == 1; refresh() }
            .apply { setPadding(0, (12 * resources.displayMetrics.density).toInt(), 0, 0) }
        val today = Clock.today()
        if (!showInactive) {
            section(Fmt.monthYear(today.year, today.month), "por dia de vencimento")
            val m = DashboardBuilder.build(today, active, repo.dashboardOccurrences(today), emptyList(), repo.settings().defaultAdvanceDays)
            val rows = (m.unpaid + m.paid).sortedBy { it.commitment.dueDay }
            if (rows.isEmpty()) note("Nenhuma conta ativa. Toque em Nova para cadastrar.")
            for (r in rows) {
                val c = r.commitment
                val adv = c.advanceDays ?: repo.settings().defaultAdvanceDays
                val meta = listOfNotNull("todo dia ${c.dueDay}", c.amountCents?.let { Money.format(it) },
                    if (c.notify) "aviso $adv ${if (adv == 1) "dia" else "dias"}" else "sem aviso").joinToString(" · ")
                val row = layoutInflater.inflate(R.layout.row_list, content, false)
                bindRow(row, palette, r.status, c.name, meta, if (r.status == Status.TODAY) "Hoje" else r.label)
                row.setOnClickListener { startActivity(Intent(this, RecurringEditActivity::class.java).putExtra("id", c.id)) }
                content.addView(row)
            }
        } else {
            section("Desativadas (o histórico é mantido)")
            if (inactive.isEmpty()) note("Nenhuma conta desativada.")
            for (c in inactive) {
                val row = layoutInflater.inflate(R.layout.row_list, content, false)
                bindRow(row, palette, Status.PENDING, c.name, "todo dia ${c.dueDay}" + (c.amountCents?.let { " · " + Money.format(it) } ?: ""), "inativa")
                row.setOnClickListener { startActivity(Intent(this, RecurringEditActivity::class.java).putExtra("id", c.id)) }
                content.addView(row)
            }
        }
    }
}

class RecurringEditActivity : Screen() {
    private var existing: RecurringCommitment? = null
    private var categories = listOf("Casa", "Cartão", "Serviços", "Veículo", "Outros")
    private var category: String? = null
    private var advance: Int? = null
    private var active = true
    private var notify = true

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        existing = intent.getLongExtra("id", 0).takeIf { it != 0L }?.let { repo.commitment(it) }
        val e = existing
        header(if (e == null) "Nova conta" else "Editar conta", back = true)
        category = e?.category; advance = e?.advanceDays; active = e?.active ?: true; notify = e?.notify ?: true

        label("Nome *")
        val name = edit(e?.name ?: "", hint = "Ex.: Internet")
        val pair = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        content.addView(pair, LinearLayout.LayoutParams(-1, -2).apply { topMargin = (14 * resources.displayMetrics.density).toInt() })
        val left = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val right = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        pair.addView(left, LinearLayout.LayoutParams(0, -2, 1f))
        pair.addView(right, LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = (12 * resources.displayMetrics.density).toInt() })
        left.addView(TextView(this).apply { text = "Dia do vencimento *"; textSize = 13f; setTextColor(palette.ink2); setPadding(0, 0, 0, 12) })
        val day = edit(e?.dueDay?.toString() ?: "", InputType.TYPE_CLASS_NUMBER, parent = left, hint = "1 a 31")
        right.addView(TextView(this).apply { text = "Valor"; textSize = 13f; setTextColor(palette.ink2); setPadding(0, 0, 0, 12) })
        val amount = edit(Money.forInput(e?.amountCents), InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL, parent = right, hint = "R$ 0,00")
        note("Dia 29 a 31: em meses mais curtos vence no último dia do mês.")

        label("Categoria")
        chips(categories, categories.indexOf(category)) { category = categories[it] }
        label("Avisar antes do vencimento")
        val advOptions = listOf(null, 1, 5, 7)
        val global = repo.settings().defaultAdvanceDays
        chips(listOf("Padrão", "1 dia", "5 dias", "7 dias"), advOptions.indexOf(advance).coerceAtLeast(0)) { advance = advOptions[it] }
        note("Padrão = $global dias, definido em Ajustes.")
        label("Descrição")
        val desc = edit(e?.description ?: "", hint = "Opcional")
        content.addView(View(this), LinearLayout.LayoutParams(-1, (10 * resources.displayMetrics.density).toInt()))
        switchRow("Notificações", "Avisos antecipados, no dia e diários após o vencimento", notify) { notify = it }
        switchRow("Conta ativa", "Desativar mantém todo o histórico", active) { active = it }

        if (e != null) {
            section("Últimas ocorrências")
            val occ = repo.occurrencesOf(e.id)
            if (occ.isEmpty()) note("Nenhuma ainda.")
            for (o in occ) {
                val st = StatusRules.of(o.dueDate, Clock.today(), 0, o.isPaid)
                val txt = "${Fmt.monthName(o.refMonth.month)} ${o.refMonth.year} · vence ${StatusRules.ddMM(o.dueDate)}" +
                    (o.amountCents?.let { " · " + Money.format(it) } ?: "") +
                    if (o.isPaid) " · paga ${o.paidDay?.let(StatusRules::ddMM)}" else ""
                note(txt).setTextColor(if (st == Status.OVERDUE) palette.fg(Status.OVERDUE) else palette.ink2)
            }
        }

        formMode {
            val n = name.text.toString().trim()
            val d = day.text.toString().toIntOrNull()
            val amountText = amount.text.toString()
            val cents = Money.parse(amountText)
            when {
                n.isEmpty() -> { name.error = "Informe o nome"; name.requestFocus(); return@formMode }
                d == null || d !in 1..31 -> { day.error = "Use um dia de 1 a 31"; day.requestFocus(); return@formMode }
                amountText.isNotBlank() && cents == null -> { amount.error = "Valor inválido"; amount.requestFocus(); return@formMode }
            }
            val today = Clock.today()
            val c = (e ?: RecurringCommitment(name = n, dueDay = d!!, startMonth = RecurrenceRules.startMonthFor(today, d))).copy(
                name = n, dueDay = d!!, amountCents = cents, description = desc.text.toString(), category = category,
                active = active, notify = notify, advanceDays = advance)
            repo.saveCommitment(c, today)
            NotificationEngine.reconcile(this, "recurring saved")
            if (e == null && RecurrenceRules.startMonthFor(today, d) != today.yearMonth)
                Toast.makeText(applicationContext, "O dia $d deste mês já passou: a primeira cobrança é em ${Fmt.monthName(today.yearMonth.plusMonths(1).month)}.", Toast.LENGTH_LONG).show()
            finish()
        }
    }
}
