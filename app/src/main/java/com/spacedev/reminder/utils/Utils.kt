package com.spacedev.reminder.utils

import com.spacedev.reminder.domain.recurrence.Day
import java.util.Calendar
import java.util.TimeZone

object Money {
    /** 128490 -> "R$ 1.284,90" (pt-BR grouping, no Locale dependency). */
    fun format(cents: Long): String {
        val neg = cents < 0
        val abs = Math.abs(cents)
        val reais = (abs / 100).toString().reversed().chunked(3).joinToString(".").reversed()
        return (if (neg) "-" else "") + "R$ " + reais + "," + "%02d".format(abs % 100)
    }

    /** Parses "1.284,90", "R$ 89,4", "89.40" or "200" into cents; null when blank or invalid. */
    fun parse(input: String?): Long? {
        var s = input?.replace("R$", "")?.replace(" ", "")?.trim() ?: return null
        if (s.isEmpty()) return null
        if (s.contains(',')) s = s.replace(".", "").replace(',', '.')
        // Without a comma, dots followed by exactly three digits are pt-BR thousands ("1.284").
        else if (s.count { it == '.' } > 1 || (s.contains('.') && s.substringAfterLast('.').length == 3)) s = s.replace(".", "")
        val v = s.toBigDecimalOrNull() ?: return null
        if (v.signum() < 0) return null
        return v.movePointRight(2).setScale(0, java.math.RoundingMode.HALF_UP).toLong()
    }

    /** Value for an edit field: 128490 -> "1.284,90". */
    fun forInput(cents: Long?): String = cents?.let { format(it).removePrefix("R$ ") } ?: ""
}

/** Wall clock, replaceable in tests. */
object Clock {
    var nowMillis: () -> Long = { System.currentTimeMillis() }

    fun calendar(): Calendar = Calendar.getInstance().apply { timeInMillis = nowMillis() }
    fun today(): Day = calendar().let { Day(it.get(Calendar.YEAR), it.get(Calendar.MONTH) + 1, it.get(Calendar.DAY_OF_MONTH)) }
    fun minuteOfDay(): Int = calendar().let { it.get(Calendar.HOUR_OF_DAY) * 60 + it.get(Calendar.MINUTE) }

    /** ISO 8601 local timestamp with offset, e.g. 2026-12-10T06:00:00-03:00. */
    fun isoNow(): String = iso(nowMillis())

    fun iso(millis: Long): String {
        val c = Calendar.getInstance().apply { timeInMillis = millis }
        val off = TimeZone.getDefault().getOffset(millis) / 60000
        val sign = if (off < 0) '-' else '+'
        val a = Math.abs(off)
        return "%04d-%02d-%02dT%02d:%02d:%02d%c%02d:%02d".format(
            c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH),
            c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE), c.get(Calendar.SECOND), sign, a / 60, a % 60)
    }

    /** Epoch millis of [day] at [minuteOfDay] in the device time zone. */
    fun millisAt(day: Day, minuteOfDay: Int): Long = Calendar.getInstance().apply {
        clear(); set(day.year, day.month - 1, day.day, minuteOfDay / 60, minuteOfDay % 60, 0)
    }.timeInMillis

    fun hhmm(minutes: Int) = "%02d:%02d".format(minutes / 60, minutes % 60)
}

object Fmt {
    private val weekdays = arrayOf("segunda-feira", "terça-feira", "quarta-feira", "quinta-feira", "sexta-feira", "sábado", "domingo")
    private val weekShort = arrayOf("seg", "ter", "qua", "qui", "sex", "sáb", "dom")
    private val months = arrayOf("janeiro", "fevereiro", "março", "abril", "maio", "junho", "julho", "agosto", "setembro", "outubro", "novembro", "dezembro")

    fun weekday(d: Day) = weekdays[d.dayOfWeek - 1]
    fun weekShort(d: Day) = weekShort[d.dayOfWeek - 1]
    fun monthName(m: Int) = months[m - 1]
    fun longDate(d: Day) = "${d.day} de ${months[d.month - 1]} de ${d.year}"
    fun shortDate(d: Day) = "${d.day} de ${months[d.month - 1]}"
    /** "qua, 09/12" */
    fun weekDdMm(d: Day) = "${weekShort(d)}, %02d/%02d".format(d.day, d.month)
    fun monthYear(year: Int, month: Int) = "${months[month - 1].replaceFirstChar { it.uppercase() }} de $year"
}

/** PendingIntent flags: FLAG_IMMUTABLE only exists from API 23; the Moto G runs API 22. */
val PI_FLAGS: Int = android.app.PendingIntent.FLAG_UPDATE_CURRENT or
    (if (android.os.Build.VERSION.SDK_INT >= 23) android.app.PendingIntent.FLAG_IMMUTABLE else 0)

/** In-process "data changed" signal so open screens refresh after a notification action. */
object AppEvents {
    private val listeners = java.util.concurrent.CopyOnWriteArrayList<() -> Unit>()
    private val main = android.os.Handler(android.os.Looper.getMainLooper())
    fun add(l: () -> Unit) { listeners += l }
    fun remove(l: () -> Unit) { listeners -= l }
    fun changed() { main.post { listeners.forEach { it() } } }
}
