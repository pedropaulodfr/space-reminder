package com.spacedev.reminder

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.os.Bundle
import android.view.View
import android.view.ViewTreeObserver
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import com.spacedev.reminder.domain.commitments.Status
import com.spacedev.reminder.domain.commitments.StatusRules
import com.spacedev.reminder.domain.dashboard.DashboardBuilder
import com.spacedev.reminder.domain.dashboard.DashboardModel
import com.spacedev.reminder.domain.notifications.ItemKind
import com.spacedev.reminder.domain.recurrence.Day
import com.spacedev.reminder.services.NotificationEngine
import com.spacedev.reminder.services.ScreenSchedule
import com.spacedev.reminder.ui.BaseActivity
import com.spacedev.reminder.ui.MonthRulerView
import com.spacedev.reminder.ui.Palette
import com.spacedev.reminder.ui.bindRow
import com.spacedev.reminder.ui.dp
import com.spacedev.reminder.ui.one_time.OneTimeEditActivity
import com.spacedev.reminder.ui.one_time.OneTimeListActivity
import com.spacedev.reminder.ui.recurring.RecurringEditActivity
import com.spacedev.reminder.ui.recurring.RecurringListActivity
import com.spacedev.reminder.utils.Clock
import com.spacedev.reminder.utils.Fmt
import com.spacedev.reminder.utils.Money

/** The panel. Everything essential fits the first screen in both orientations; only the bill list may scroll inside its own block. */
class MainActivity : BaseActivity() {

    private lateinit var clock: TextView
    private lateinit var weekday: TextView
    private lateinit var date: TextView
    private lateinit var recurringList: LinearLayout
    private lateinit var recurringScroll: ScrollView
    private lateinit var moreBelow: TextView
    private lateinit var oneTimeList: LinearLayout
    private var landscape = false
    private var shownDay: Day? = null
    private var lastReconcile = 0L
    private var tickRegistered = false

    private val tick = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            updateClock()
            applyPanelFlags()
            if (Clock.today() != shownDay) { NotificationEngine.reconcile(this@MainActivity, "new day"); refresh() }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
        setContentView(R.layout.activity_main)
        landscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        clock = findViewById(R.id.clock); weekday = findViewById(R.id.weekday); date = findViewById(R.id.date)
        recurringList = findViewById(R.id.recurringList); recurringScroll = findViewById(R.id.recurringScroll)
        moreBelow = findViewById(R.id.moreBelow); oneTimeList = findViewById(R.id.oneTimeList)
        setupNav(R.id.navHome)
        findViewById<View>(R.id.addButton)?.setOnClickListener { chooseNew() }
        findViewById<View>(R.id.oneTimeMore).setOnClickListener { startActivity(Intent(this, OneTimeListActivity::class.java)) }
        recurringScroll.viewTreeObserver.addOnScrollChangedListener(ViewTreeObserver.OnScrollChangedListener { updateMoreBelow() })
    }

    override fun onResume() {
        super.onResume()
        if (recreating || isFinishing) return
        tickRegistered = true
        registerReceiver(tick, IntentFilter().apply {
            addAction(Intent.ACTION_TIME_TICK); addAction(Intent.ACTION_TIME_CHANGED); addAction(Intent.ACTION_DATE_CHANGED)
        })
        // Opening the app always reconciles alarms (at most once a minute).
        if (System.currentTimeMillis() - lastReconcile > 60_000) {
            lastReconcile = System.currentTimeMillis()
            NotificationEngine.reconcile(this, "app open")
            ScreenSchedule.reschedule(this)
            refresh()
        }
        applyPanelFlags()
    }

    override fun onPause() {
        if (tickRegistered) { unregisterReceiver(tick); tickRegistered = false }
        super.onPause()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.getBooleanExtra(EXTRA_PANEL_WAKE, false)) applyPanelFlags()
    }

    /** Inside panel hours the dashboard stays lit and shows over the lock screen; outside, the system timeout applies. */
    /** The panel hides the system buttons; a swipe from the edge shows them for a few seconds. */
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemBars()
    }

    @Suppress("DEPRECATION") // The replacement API starts at 30; the panel runs on API 22.
    private fun hideSystemBars() {
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
            View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_FULLSCREEN or
            View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
            View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
    }

    private fun applyPanelFlags() {
        val f = WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON or WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
            WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON or WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD
        if (ScreenSchedule.inWindow(this)) window.addFlags(f) else window.clearFlags(f)
    }

    private fun updateClock() {
        clock.text = Clock.hhmm(Clock.minuteOfDay())
        val today = Clock.today()
        weekday.text = Fmt.weekday(today)
        date.text = if (landscape) Fmt.shortDate(today) else Fmt.longDate(today)
    }

    override fun refresh() {
        applyPanelFlags()
        val today = Clock.today()
        if (shownDay != today) { repo.ensureOccurrences(today); shownDay = today }
        updateClock()
        val m = DashboardBuilder.build(today, repo.commitments(includeInactive = false), repo.dashboardOccurrences(today),
            repo.oneTimes(open = true), repo.settings().defaultAdvanceDays)
        renderCounters(m)
        findViewById<MonthRulerView>(R.id.ruler).set(m.ruler, today.day, today.yearMonth.lengthOfMonth())
        renderRecurring(m)
        renderOneTime(m)
    }

    private fun renderCounters(m: DashboardModel) {
        fun set(box: Int, count: Int, value: Int, s: Status) {
            findViewById<View>(box).background = Palette.rounded(palette.tint(s), dp(if (landscape) 10f else 12f))
            findViewById<TextView>(count).apply { text = value.toString(); setTextColor(palette.fg(s)) }
        }
        set(R.id.counterOver, R.id.countOver, m.overdueCount, Status.OVERDUE)
        set(R.id.counterToday, R.id.countToday, m.todayCount, Status.TODAY)
        set(R.id.counterSoon, R.id.countSoon, m.next7Count, Status.SOON)
    }

    private fun renderRecurring(m: DashboardModel) {
        findViewById<TextView>(R.id.recurringSummary).text =
            if (m.totalRecurring == 0) "nenhuma cadastrada" else "${m.paid.size} de ${m.totalRecurring} pagas"
        recurringList.removeAllViews()
        if (m.totalRecurring == 0) {
            val empty = layoutInflater.inflate(R.layout.row_paid_summary, recurringList, false)
            empty.findViewById<View>(R.id.icon).visibility = View.GONE
            empty.findViewById<TextView>(R.id.title).text = "Toque em + para cadastrar sua primeira conta"
            empty.setOnClickListener { startActivity(Intent(this, RecurringEditActivity::class.java)) }
            recurringList.addView(empty)
        }
        val compact = !landscape && m.unpaid.size > 5
        val layout = when { landscape -> R.layout.row_dash_land; compact -> R.layout.row_dash_compact; else -> R.layout.row_dash }
        for (r in m.unpaid) {
            val row = layoutInflater.inflate(layout, recurringList, false)
            val o = r.occurrence
            val metaParts = mutableListOf("dia ${o.dueDate.day}")
            if (o.refMonth != m.today.yearMonth) metaParts[0] = "${Fmt.monthName(o.refMonth.month).take(3)} · dia ${o.dueDate.day}"
            o.amountCents?.let { metaParts += if (landscape) Money.format(it).removePrefix("R$ ") else Money.format(it) }
            if (r.extraUnpaid > 0) metaParts += "+${r.extraUnpaid} mês aberto"
            val title = if (compact) "${r.commitment.name} · dia ${o.dueDate.day}" else r.commitment.name
            bindRow(row, palette, r.status, title, metaParts.joinToString(" · "), r.label, pillBackground = !landscape)
            row.setOnClickListener { pay(r.commitment.id, o.id, r.commitment.name) }
            row.setOnLongClickListener { edit(RecurringEditActivity::class.java, r.commitment.id); true }
            recurringList.addView(row)
        }
        if (m.paid.isNotEmpty()) {
            val row = layoutInflater.inflate(R.layout.row_paid_summary, recurringList, false)
            val txt = m.paid.joinToString(", ") { "${it.commitment.name} (${it.occurrence.paidDay?.let(StatusRules::ddMM) ?: ""})" }
            row.findViewById<TextView>(R.id.title).text = (if (m.paid.size == 1) "Paga: " else "Pagas: ") + txt
            row.setOnClickListener { startActivity(Intent(this, RecurringListActivity::class.java)) }
            recurringList.addView(row)
        }
        recurringScroll.post { updateMoreBelow() }
    }

    /** "+N abaixo" when the bill list is taller than its block. */
    private fun updateMoreBelow() {
        val visibleBottom = recurringScroll.scrollY + recurringScroll.height
        var hidden = 0
        for (i in 0 until recurringList.childCount) {
            val v = recurringList.getChildAt(i)
            if (v.top + v.height / 2 > visibleBottom) hidden++
        }
        moreBelow.visibility = if (hidden > 0) View.VISIBLE else View.GONE
        moreBelow.text = "+$hidden abaixo"
    }

    private fun renderOneTime(m: DashboardModel) {
        oneTimeList.removeAllViews()
        val max = if (landscape) 4 else 2
        // The whole section only exists while there is something pending; bills use the freed space.
        findViewById<View>(R.id.oneTimeSection).visibility = if (m.oneTime.isEmpty()) View.GONE else View.VISIBLE
        if (m.oneTime.isEmpty()) return
        val more = findViewById<TextView>(R.id.oneTimeMore)
        more.text = "Ver todos (${m.oneTime.size})"
        for (r in m.oneTime.take(max)) {
            val row = layoutInflater.inflate(if (landscape) R.layout.row_dash_land else R.layout.row_dash, oneTimeList, false)
            val t = r.item
            val meta = listOfNotNull(Fmt.weekDdMm(t.date), t.time, if (landscape) null else com.spacedev.reminder.data.models.Priority.label(t.priority)).joinToString(" · ")
            bindRow(row, palette, r.status, t.title, meta, r.label, pillBackground = !landscape)
            row.setOnClickListener { complete(t.id, t.title) }
            row.setOnLongClickListener { edit(OneTimeEditActivity::class.java, t.id); true }
            oneTimeList.addView(row)
        }
        if (landscape && m.oneTime.size > max) {
            val extra = layoutInflater.inflate(R.layout.row_paid_summary, oneTimeList, false)
            extra.findViewById<View>(R.id.icon).visibility = View.GONE
            val next = m.oneTime[max].item
            extra.findViewById<TextView>(R.id.title).text = "+${m.oneTime.size - max} mais adiante · ${next.title}"
            oneTimeList.addView(extra)
        }
    }

    private fun pay(commitmentId: Long, occurrenceId: Long, name: String) {
        repo.setPaid(occurrenceId, true)
        NotificationEngine.cancelFor(this, ItemKind.R, commitmentId, occurrenceId)
        refresh()
        showUndo("$name marcada como paga") {
            repo.setPaid(occurrenceId, false); NotificationEngine.reconcile(this, "undo pay"); refresh()
        }
    }

    private fun complete(id: Long, title: String) {
        repo.setCompleted(id, true)
        NotificationEngine.cancelFor(this, ItemKind.O, id, 0)
        refresh()
        showUndo("$title concluído") {
            repo.setCompleted(id, false); NotificationEngine.reconcile(this, "undo complete"); refresh()
        }
    }

    private fun edit(cls: Class<*>, id: Long) = startActivity(Intent(this, cls).putExtra("id", id))

    private fun chooseNew() {
        AlertDialog.Builder(this)
            .setTitle("Novo lembrete")
            .setItems(arrayOf("Conta mensal", "Compromisso avulso")) { _, which ->
                startActivity(Intent(this, if (which == 0) RecurringEditActivity::class.java else OneTimeEditActivity::class.java))
            }.show()
    }

    companion object { const val EXTRA_PANEL_WAKE = "panel_wake" }
}
