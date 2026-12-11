package com.spacedev.reminder.ui

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.widget.SwitchCompat
import androidx.core.content.ContextCompat
import com.spacedev.reminder.R
import com.spacedev.reminder.domain.recurrence.Day
import com.spacedev.reminder.utils.Clock
import com.spacedev.reminder.utils.Fmt

/** Base for list, form and settings screens built on activity_list.xml. */
abstract class Screen : BaseActivity() {
    protected lateinit var content: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_list)
        content = findViewById(R.id.content)
    }

    protected fun header(title: String, back: Boolean = false, action: String? = null, onAction: (() -> Unit)? = null) {
        findViewById<TextView>(R.id.screenTitle).text = title
        findViewById<View>(R.id.back).apply { visibility = if (back) View.VISIBLE else View.GONE; setOnClickListener { finish() } }
        findViewById<TextView>(R.id.action).apply {
            visibility = if (action != null) View.VISIBLE else View.GONE
            text = action
            if (action != null) {
                setCompoundDrawablesWithIntrinsicBounds(ContextCompat.getDrawable(context, R.drawable.ic_add)?.mutate()?.apply { setTint(palette.brand); setBounds(0, 0, dp(18f).toInt(), dp(18f).toInt()) }, null, null, null)
                compoundDrawablePadding = dp(6f).toInt()
                setPadding(dp(14f).toInt(), 0, dp(16f).toInt(), 0)
            }
            setOnClickListener { onAction?.invoke() }
        }
    }

    /** Form screens: no bottom bar, Cancel / Save at the bottom. */
    protected fun formMode(onSave: () -> Unit) {
        findViewById<View>(R.id.navInclude).visibility = View.GONE
        findViewById<View>(R.id.formButtons).visibility = View.VISIBLE
        // Landscape with the keyboard open leaves about 170dp: give that room to the field being typed.
        val buttons = findViewById<View>(R.id.formButtons)
        val root = findViewById<View>(android.R.id.content)
        root.viewTreeObserver.addOnGlobalLayoutListener {
            val wanted = if (root.height > 0 && root.height < dp(240f)) View.GONE else View.VISIBLE
            if (buttons.visibility != wanted) buttons.visibility = wanted
        }
        findViewById<View>(R.id.cancel).setOnClickListener { finish() }
        findViewById<View>(R.id.save).setOnClickListener { onSave() }
    }

    protected fun section(text: String, right: String? = null): View {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.BOTTOM; setPadding(0, dp(16f).toInt(), 0, dp(6f).toInt()) }
        row.addView(TextView(this).apply { this.text = text; textSize = 13f; setTextColor(palette.ink2); typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL) },
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        if (right != null) row.addView(TextView(this).apply { this.text = right; textSize = 13f; setTextColor(palette.ink2) })
        content.addView(row)
        return row
    }

    protected fun label(text: String, top: Float = 14f): TextView = TextView(this).apply {
        this.text = text; textSize = 13f; setTextColor(palette.ink2)
        content.addView(this, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(top).toInt(); bottomMargin = dp(6f).toInt() })
    }

    protected fun note(text: String): TextView = TextView(this).apply {
        this.text = text; textSize = 13f; setTextColor(palette.ink2)
        content.addView(this, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6f).toInt() })
    }

    protected fun edit(value: String, type: Int = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES, parent: LinearLayout = content, hint: String? = null): EditText =
        EditText(this).apply {
            setText(value); inputType = type
            if (type and InputType.TYPE_NUMBER_FLAG_DECIMAL != 0) {
                // API 22 numeric keyboards drop the pt-BR comma: accept both separators explicitly.
                keyListener = android.text.method.DigitsKeyListener.getInstance("0123456789,.")
                // In landscape the full-screen (extract) keyboard hides the separators, so what the
                // user sees differs from the real field ("90" shown, "9.0" stored). Type in place.
                imeOptions = imeOptions or EditorInfo.IME_FLAG_NO_EXTRACT_UI
            }
            textSize = 16f; setTextColor(palette.ink); setHintTextColor(palette.ink2)
            this.hint = hint
            setSingleLine(type and InputType.TYPE_TEXT_FLAG_MULTI_LINE == 0)
            background = ContextCompat.getDrawable(context, R.drawable.bg_field)
            setPadding(dp(14f).toInt(), 0, dp(14f).toInt(), 0)
            parent.addView(this, LinearLayout.LayoutParams(-1, dp(48f).toInt()))
        }

    /** A read-only field that opens a picker. */
    protected fun pickerField(value: String, parent: LinearLayout = content, onClick: (TextView) -> Unit): TextView = TextView(this).apply {
        text = value; textSize = 16f; setTextColor(palette.ink); gravity = Gravity.CENTER_VERTICAL
        background = ContextCompat.getDrawable(context, R.drawable.bg_field)
        setPadding(dp(14f).toInt(), 0, dp(14f).toInt(), 0)
        setOnClickListener { onClick(this) }
        parent.addView(this, LinearLayout.LayoutParams(-1, dp(48f).toInt()))
    }

    protected fun chips(options: List<String>, selected: Int, onPick: (Int) -> Unit): LinearLayout {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val scroller = android.widget.HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; overScrollMode = View.OVER_SCROLL_NEVER; addView(row) }
        content.addView(scroller, LinearLayout.LayoutParams(-1, -2))
        fun draw(sel: Int) { row.chipRow(palette, options, sel) { i -> draw(i); onPick(i) } }
        draw(selected)
        return row
    }

    protected fun switchRow(title: String, sub: String?, checked: Boolean, onChange: (Boolean) -> Unit): SwitchCompat {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; minimumHeight = dp(56f).toInt() }
        val texts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        texts.addView(TextView(this).apply { text = title; textSize = 15f; setTextColor(palette.ink) })
        if (sub != null) texts.addView(TextView(this).apply { text = sub; textSize = 13f; setTextColor(palette.ink2) })
        row.addView(texts, LinearLayout.LayoutParams(0, -2, 1f))
        val sw = SwitchCompat(this).apply { isChecked = checked; contentDescription = title; setOnCheckedChangeListener { _, b -> onChange(b) } }
        row.addView(sw)
        row.setOnClickListener { sw.toggle() }
        divider()
        content.addView(row)
        return sw
    }

    /** Settings-style row: label left, value right, tap to change. */
    protected fun valueRow(title: String, value: String, onClick: (TextView) -> Unit): TextView {
        divider()
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; minimumHeight = dp(52f).toInt()
            background = ContextCompat.getDrawable(context, android.R.drawable.list_selector_background)
        }
        row.addView(TextView(this).apply { text = title; textSize = 15f; setTextColor(palette.ink) }, LinearLayout.LayoutParams(0, -2, 1f))
        val v = TextView(this).apply { text = value; textSize = 15f; setTextColor(palette.brand); typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL) }
        row.addView(v)
        row.setOnClickListener { onClick(v) }
        content.addView(row)
        return v
    }

    protected fun divider() = content.addView(View(this).apply { setBackgroundColor(palette.line) }, LinearLayout.LayoutParams(-1, dp(1f).toInt()))

    protected fun button(text: String, style: Int, onClick: () -> Unit): TextView = TextView(this).apply {
        this.text = text; textSize = 15f; gravity = Gravity.CENTER; typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        when (style) {
            0 -> { setTextColor(palette.onBrand); background = ContextCompat.getDrawable(context, R.drawable.bg_btn_primary) }
            1 -> { setTextColor(palette.brand); background = ContextCompat.getDrawable(context, R.drawable.bg_btn_tonal) }
            else -> { setTextColor(palette.fg(com.spacedev.reminder.domain.commitments.Status.OVERDUE)); background = ContextCompat.getDrawable(context, R.drawable.bg_btn_danger) }
        }
        setOnClickListener { onClick() }
        content.addView(this, LinearLayout.LayoutParams(-1, dp(48f).toInt()).apply { topMargin = dp(16f).toInt() })
    }

    protected fun pickDate(initial: Day, onPick: (Day) -> Unit) {
        DatePickerDialog(this, { _, y, m, d -> onPick(Day(y, m + 1, d)) }, initial.year, initial.month - 1, initial.day).show()
    }

    protected fun pickTime(initialMinutes: Int, onPick: (Int) -> Unit) {
        TimePickerDialog(this, { _, h, m -> onPick(h * 60 + m) }, initialMinutes / 60, initialMinutes % 60, true).show()
    }

    protected fun dateText(d: Day) = "${Fmt.weekDdMm(d)}/${d.year}"
    protected fun hhmm(m: Int) = Clock.hhmm(m)

    protected fun pillBg(color: Int) = GradientDrawable().apply { setColor(color); cornerRadius = dp(12f) }
}
