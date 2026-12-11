package com.spacedev.reminder.ui

import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.AttributeSet
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.AttrRes
import androidx.appcompat.app.AppCompatActivity
import androidx.core.widget.TextViewCompat
import com.spacedev.reminder.MainActivity
import com.spacedev.reminder.R
import com.spacedev.reminder.data.models.AppSettings
import com.spacedev.reminder.data.repositories.Repository
import com.spacedev.reminder.domain.commitments.Status
import com.spacedev.reminder.domain.dashboard.RulerDot
import com.spacedev.reminder.ui.history.HistoryActivity
import com.spacedev.reminder.ui.one_time.OneTimeListActivity
import com.spacedev.reminder.ui.recurring.RecurringListActivity
import com.spacedev.reminder.ui.settings.SettingsActivity
import com.spacedev.reminder.utils.AppEvents

/** Theme colours resolved once per activity. */
class Palette(ctx: Context) {
    private fun c(ctx: Context, @AttrRes a: Int) = TypedValue().also { ctx.theme.resolveAttribute(a, it, true) }.data
    val ink = c(ctx, R.attr.srInk); val ink2 = c(ctx, R.attr.srInk2); val brand = c(ctx, R.attr.srBrand)
    val brandTint = c(ctx, R.attr.srBrandTint); val line = c(ctx, R.attr.srLine); val bg = c(ctx, R.attr.srBg)
    val field = c(ctx, R.attr.srField); val onBrand = c(ctx, R.attr.srOnBrand); val surface2 = c(ctx, R.attr.srSurface2)
    private val over = c(ctx, R.attr.srOver); private val overT = c(ctx, R.attr.srOverTint)
    private val today = c(ctx, R.attr.srToday); private val todayT = c(ctx, R.attr.srTodayTint)
    private val soon = c(ctx, R.attr.srSoon); private val soonT = c(ctx, R.attr.srSoonTint)
    private val paid = c(ctx, R.attr.srPaid); private val paidT = c(ctx, R.attr.srPaidTint)
    private val pendT = c(ctx, R.attr.srPendTint)

    fun fg(s: Status) = when (s) { Status.OVERDUE -> over; Status.TODAY -> today; Status.SOON -> soon; Status.PENDING -> ink2; Status.DONE -> paid }
    fun tint(s: Status) = when (s) { Status.OVERDUE -> overT; Status.TODAY -> todayT; Status.SOON -> soonT; Status.PENDING -> pendT; Status.DONE -> paidT }

    companion object {
        fun icon(s: Status) = when (s) {
            Status.OVERDUE -> R.drawable.ic_alert; Status.TODAY -> R.drawable.ic_clock; Status.SOON -> R.drawable.ic_bell
            Status.PENDING -> R.drawable.ic_circle; Status.DONE -> R.drawable.ic_check_circle
        }
        fun rounded(color: Int, radiusPx: Float) = GradientDrawable().apply { setColor(color); cornerRadius = radiusPx }
    }
}

fun Context.dp(v: Float) = v * resources.displayMetrics.density

/** Fills one row layout (row_dash / row_dash_compact / row_dash_land / row_list). */
fun bindRow(row: View, p: Palette, status: Status, title: String, meta: String?, label: String, pillBackground: Boolean = true) {
    row.findViewById<ImageView>(R.id.icon)?.apply { setImageResource(Palette.icon(status)); imageTintList = ColorStateList.valueOf(p.fg(status)) }
    row.findViewById<TextView>(R.id.title).text = title
    row.findViewById<TextView>(R.id.meta)?.let { if (meta == null) it.visibility = View.GONE else it.text = meta }
    row.findViewById<TextView>(R.id.pill)?.apply {
        text = label
        setTextColor(p.fg(status))
        if (pillBackground) background = Palette.rounded(p.tint(status), context.dp(12f))
    }
    row.contentDescription = listOfNotNull(title, meta, label).joinToString(", ")
}

/** Shared behaviour: theme and orientation from settings, navigation bar, live refresh. */
abstract class BaseActivity : AppCompatActivity() {
    protected val repo by lazy { Repository.get(this) }
    protected lateinit var palette: Palette
    private var appliedTheme: String? = null
    protected var recreating = false
    private val onChanged: () -> Unit = { refresh() }

    override fun onCreate(savedInstanceState: Bundle?) {
        val s = repo.settings()
        appliedTheme = s.theme
        setTheme(if (s.theme == AppSettings.THEME_LIGHT) R.style.Theme_Space_Light else R.style.Theme_Space_Dark)
        super.onCreate(savedInstanceState)
        applyOrientation()
        palette = Palette(this)
    }

    override fun onResume() {
        super.onResume()
        if (appliedTheme != repo.settings().theme) { recreating = true; recreate(); return }
        applyOrientation()
        AppEvents.add(onChanged)
        refresh()
    }

    override fun onPause() { AppEvents.remove(onChanged); super.onPause() }

    private fun applyOrientation() {
        val want = when (repo.settings().orientation) {
            AppSettings.ORIENT_PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
            AppSettings.ORIENT_LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            else -> ActivityInfo.SCREEN_ORIENTATION_FULL_USER
        }
        if (requestedOrientation != want) requestedOrientation = want
    }

    open fun refresh() {}

    /** Wires the bottom bar / rail. Tabs replace each other; the dashboard is always the root. */
    protected fun setupNav(activeId: Int) {
        val targets = mapOf(
            R.id.navHome to MainActivity::class.java, R.id.navRecurring to RecurringListActivity::class.java,
            R.id.navOneTime to OneTimeListActivity::class.java, R.id.navHistory to HistoryActivity::class.java,
            R.id.navSettings to SettingsActivity::class.java)
        for ((id, cls) in targets) {
            val tv = findViewById<TextView>(id) ?: continue
            val active = id == activeId
            tv.setTextColor(if (active) palette.brand else palette.ink2)
            if (active) tv.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            TextViewCompat.setCompoundDrawableTintList(tv, ColorStateList.valueOf(if (active) palette.brand else palette.ink2))
            tv.setOnClickListener {
                if (active) return@setOnClickListener
                if (cls != MainActivity::class.java) startActivity(Intent(this, cls).addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION))
                if (this !is MainActivity) finish()
                overridePendingTransition(0, 0)
            }
        }
    }

    // ---- undo bar (snackbar-like, no Material dependency)
    private val handler = Handler(Looper.getMainLooper())
    private val hideUndo = Runnable { findViewById<View>(R.id.undoBar)?.visibility = View.GONE }

    protected fun showUndo(text: String, undo: () -> Unit) {
        val bar = findViewById<View>(R.id.undoBar) ?: return
        bar.findViewById<TextView>(R.id.undoText).text = text
        bar.findViewById<View>(R.id.undoAction).setOnClickListener { handler.removeCallbacks(hideUndo); bar.visibility = View.GONE; undo() }
        bar.visibility = View.VISIBLE
        handler.removeCallbacks(hideUndo)
        handler.postDelayed(hideUndo, 4000)
    }

    protected fun ViewGroup.inflateRow(layout: Int): View = layoutInflater.inflate(layout, this, false).also { addView(it) }
}

/** The month as an orbit line: one dot per bill, a white tick for today. Drawn, never animated. */
class MonthRulerView @JvmOverloads constructor(ctx: Context, attrs: AttributeSet? = null) : View(ctx, attrs) {
    private val p = Palette(ctx)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG)
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = ctx.resources.displayMetrics.scaledDensity * 13 }
    private var dots: List<RulerDot> = emptyList()
    private var todayDay = 1
    private var monthLength = 31

    fun set(dots: List<RulerDot>, today: Int, length: Int) {
        this.dots = dots; todayDay = today; monthLength = length
        contentDescription = "Régua do mês: ${dots.size} vencimentos, hoje é dia $today"
        invalidate()
    }

    override fun onDraw(c: Canvas) {
        val d = resources.displayMetrics.density
        val left = 8 * d; val right = width - 8 * d
        val y = 12 * d
        fun x(day: Int) = left + (right - left) * (day - 1) / (monthLength - 1).toFloat()
        line.strokeWidth = 2 * d
        line.color = p.line; c.drawLine(left, y, right, y, line)
        line.color = p.ink2; c.drawLine(left, y, x(todayDay), y, line)
        for (rd in dots) {
            val cx = x(rd.day.coerceIn(1, monthLength))
            dot.color = p.fg(rd.status)
            if (rd.status == Status.DONE) {
                dot.style = Paint.Style.FILL; dot.color = p.bg; c.drawCircle(cx, y, 6 * d, dot)
                dot.style = Paint.Style.STROKE; dot.strokeWidth = 2 * d; dot.color = p.fg(rd.status); c.drawCircle(cx, y, 5 * d, dot)
            } else { dot.style = Paint.Style.FILL; c.drawCircle(cx, y, 6 * d, dot) }
        }
        line.color = p.ink; c.drawLine(x(todayDay), y - 11 * d, x(todayDay), y + 10 * d, line)
        val base = height - 2 * d
        text.color = p.ink2; text.typeface = Typeface.DEFAULT
        c.drawText("1", left - 4 * d, base, text)
        val last = monthLength.toString()
        c.drawText(last, right + 4 * d - text.measureText(last), base, text)
        text.color = p.ink; text.typeface = Typeface.DEFAULT_BOLD
        val hoje = "hoje"
        val hx = (x(todayDay) - text.measureText(hoje) / 2).coerceIn(left + 14 * d, right - 18 * d - text.measureText(hoje))
        c.drawText(hoje, hx, base, text)
    }
}

/** Linear layout helper: "chips" choice row. */
fun LinearLayout.chipRow(p: Palette, options: List<String>, selected: Int, onPick: (Int) -> Unit) {
    removeAllViews()
    val ctx = context
    options.forEachIndexed { i, label ->
        val tv = TextView(ctx)
        tv.text = label
        tv.textSize = 13f
        tv.gravity = android.view.Gravity.CENTER
        val h = ctx.dp(36f).toInt()
        tv.setPadding(ctx.dp(14f).toInt(), 0, ctx.dp(14f).toInt(), 0)
        val sel = i == selected
        tv.setTextColor(if (sel) p.onBrand else p.ink)
        if (sel) tv.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        tv.background = GradientDrawable().apply {
            cornerRadius = ctx.dp(18f)
            if (sel) setColor(p.brand) else { setColor(0); setStroke(ctx.dp(1f).toInt(), p.field) }
        }
        tv.setOnClickListener { onPick(i) }
        tv.minWidth = ctx.dp(48f).toInt()
        addView(tv, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, h).apply { rightMargin = ctx.dp(8f).toInt() })
    }
}
