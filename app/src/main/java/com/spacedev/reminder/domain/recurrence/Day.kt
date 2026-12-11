package com.spacedev.reminder.domain.recurrence

/**
 * A calendar date without time zone, small and allocation-cheap.
 * java.time is not available on API 22 without desugaring, so the arithmetic
 * (civil-from-days / days-from-civil, proleptic Gregorian) lives here.
 */
data class Day(val year: Int, val month: Int, val day: Int) : Comparable<Day> {

    init {
        require(month in 1..12) { "month $month" }
        require(day in 1..lengthOfMonth(year, month)) { "day $day of $year-$month" }
    }

    val epochDay: Long get() = daysFromCivil(year, month, day)

    /** ISO weekday: 1 = Monday ... 7 = Sunday. */
    val dayOfWeek: Int get() = (Math.floorMod(epochDay + 3, 7L) + 1).toInt()

    fun plusDays(n: Long): Day = ofEpochDay(epochDay + n)
    fun minusDays(n: Long): Day = plusDays(-n)
    fun daysUntil(other: Day): Long = other.epochDay - epochDay

    val yearMonth: YearMonth get() = YearMonth(year, month)

    fun iso(): String = "%04d-%02d-%02d".format(year, month, day)
    override fun toString() = iso()
    override fun compareTo(other: Day): Int = epochDay.compareTo(other.epochDay)

    companion object {
        fun isLeap(y: Int) = (y % 4 == 0 && y % 100 != 0) || y % 400 == 0

        fun lengthOfMonth(y: Int, m: Int): Int = when (m) {
            2 -> if (isLeap(y)) 29 else 28
            4, 6, 9, 11 -> 30
            else -> 31
        }

        fun parse(iso: String): Day {
            val p = iso.substring(0, 10).split('-')
            return Day(p[0].toInt(), p[1].toInt(), p[2].toInt())
        }

        fun ofEpochDay(z0: Long): Day {
            val z = z0 + 719468
            val era = Math.floorDiv(z, 146097L)
            val doe = z - era * 146097
            val yoe = (doe - doe / 1460 + doe / 36524 - doe / 146096) / 365
            val y = yoe + era * 400
            val doy = doe - (365 * yoe + yoe / 4 - yoe / 100)
            val mp = (5 * doy + 2) / 153
            val d = doy - (153 * mp + 2) / 5 + 1
            val m = if (mp < 10) mp + 3 else mp - 9
            return Day((if (m <= 2) y + 1 else y).toInt(), m.toInt(), d.toInt())
        }

        fun daysFromCivil(y0: Int, m: Int, d: Int): Long {
            val y = (if (m <= 2) y0 - 1 else y0).toLong()
            val era = Math.floorDiv(y, 400L)
            val yoe = y - era * 400
            val mp = (m + 9) % 12
            val doy = (153 * mp + 2) / 5 + d - 1
            val doe = yoe * 365 + yoe / 4 - yoe / 100 + doy
            return era * 146097 + doe - 719468
        }
    }
}

/** A calendar month, used as the reference month ("YYYY-MM") of a recurring occurrence. */
data class YearMonth(val year: Int, val month: Int) : Comparable<YearMonth> {
    init { require(month in 1..12) }

    fun plusMonths(n: Int): YearMonth {
        val total = year * 12 + (month - 1) + n
        return YearMonth(Math.floorDiv(total, 12), Math.floorMod(total, 12) + 1)
    }

    fun lengthOfMonth() = Day.lengthOfMonth(year, month)

    /** The due date for a configured day; 29–31 fall back to the month's last day. */
    fun dueDate(dueDay: Int): Day = Day(year, month, minOf(dueDay.coerceIn(1, 31), lengthOfMonth()))

    fun iso(): String = "%04d-%02d".format(year, month)
    override fun toString() = iso()
    override fun compareTo(other: YearMonth) = compareValuesBy(this, other, { it.year }, { it.month })

    companion object {
        fun parse(iso: String): YearMonth {
            val p = iso.split('-')
            return YearMonth(p[0].toInt(), p[1].toInt())
        }
    }
}
