package com.spacedev.reminder.data.repositories

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import com.spacedev.reminder.data.database.Db
import com.spacedev.reminder.data.models.AppSettings
import com.spacedev.reminder.data.models.OneTimeCommitment
import com.spacedev.reminder.data.models.Occurrence
import com.spacedev.reminder.data.models.RecurringCommitment
import com.spacedev.reminder.domain.commitments.RecurrenceRules
import com.spacedev.reminder.domain.notifications.ItemKind
import com.spacedev.reminder.domain.notifications.NotifType
import com.spacedev.reminder.domain.notifications.PlannedNotification
import com.spacedev.reminder.domain.recurrence.Day
import com.spacedev.reminder.domain.recurrence.YearMonth
import com.spacedev.reminder.utils.Clock

/** Paid occurrence joined with its commitment name, for the history screen. */
data class PaidEntry(val name: String, val occurrence: Occurrence)

class Repository private constructor(context: Context) {

    private val helper = Db(context.applicationContext)
    val db: SQLiteDatabase get() = helper.writableDatabase

    // ---------------------------------------------------------------- settings

    @Volatile private var settingsCache: AppSettings? = null

    fun settings(): AppSettings = settingsCache ?: loadSettings().also { settingsCache = it }

    private fun loadSettings(): AppSettings {
        val m = HashMap<String, String>()
        db.rawQuery("SELECT key, value FROM app_settings", null).use { c -> while (c.moveToNext()) m[c.getString(0)] = c.getString(1) }
        val d = AppSettings()
        fun int(k: String, def: Int) = m[k]?.toIntOrNull() ?: def
        return AppSettings(
            theme = m["theme"] ?: d.theme,
            orientation = m["orientation"] ?: d.orientation,
            notifyMinutes = int("notify_minutes", d.notifyMinutes),
            overdueMinutes = int("overdue_minutes", d.overdueMinutes),
            defaultAdvanceDays = int("default_advance_days", d.defaultAdvanceDays),
            snoozeMinutes = int("snooze_minutes", d.snoozeMinutes),
            panelEnabled = m["panel_enabled"]?.let { it == "1" } ?: d.panelEnabled,
            screenOnMinutes = int("screen_on_minutes", d.screenOnMinutes),
            screenOffMinutes = int("screen_off_minutes", d.screenOffMinutes),
        )
    }

    fun saveSettings(s: AppSettings) {
        val pairs = mapOf(
            "theme" to s.theme, "orientation" to s.orientation,
            "notify_minutes" to s.notifyMinutes.toString(), "overdue_minutes" to s.overdueMinutes.toString(),
            "default_advance_days" to s.defaultAdvanceDays.toString(), "snooze_minutes" to s.snoozeMinutes.toString(),
            "panel_enabled" to if (s.panelEnabled) "1" else "0",
            "screen_on_minutes" to s.screenOnMinutes.toString(), "screen_off_minutes" to s.screenOffMinutes.toString(),
        )
        tx {
            for ((k, v) in pairs) db.insertWithOnConflict("app_settings", null,
                ContentValues().apply { put("key", k); put("value", v) }, SQLiteDatabase.CONFLICT_REPLACE)
        }
        settingsCache = s
    }

    fun invalidateSettings() { settingsCache = null }

    // ---------------------------------------------------------------- recurring

    fun commitments(includeInactive: Boolean = true): List<RecurringCommitment> =
        db.rawQuery("SELECT * FROM recurring_commitments ${if (includeInactive) "" else "WHERE active = 1"} ORDER BY due_day, name COLLATE NOCASE", null)
            .use { c -> c.map(::commitment) }

    fun commitment(id: Long): RecurringCommitment? =
        db.rawQuery("SELECT * FROM recurring_commitments WHERE id = ?", arrayOf(id.toString())).use { c -> c.map(::commitment).firstOrNull() }

    /**
     * Inserts or updates a commitment. On update, only UNPAID occurrences from the current month on
     * receive the new due day and amount; paid and past occurrences keep their snapshot.
     */
    fun saveCommitment(input: RecurringCommitment, today: Day = Clock.today()): Long {
        val now = Clock.isoNow()
        var id = input.id
        tx {
            val old = if (id != 0L) commitment(id) else null
            var start = input.startMonth
            if (old == null) start = RecurrenceRules.startMonthFor(today, input.dueDay)
            else if (!old.active && input.active) start = maxOf(old.startMonth, RecurrenceRules.startMonthFor(today, input.dueDay))
            val cv = ContentValues().apply {
                put("name", input.name.trim()); put("due_day", input.dueDay)
                putOrNull("amount_cents", input.amountCents); putOrNull("description", input.description?.ifBlank { null })
                putOrNull("category", input.category?.ifBlank { null })
                put("active", if (input.active) 1 else 0); put("notify", if (input.notify) 1 else 0)
                putOrNull("advance_days", input.advanceDays); put("start_month", start.iso()); put("updated_at", now)
            }
            if (old == null) {
                cv.put("created_at", now)
                id = db.insertOrThrow("recurring_commitments", null, cv)
            } else {
                db.update("recurring_commitments", cv, "id = ?", arrayOf(id.toString()))
                val month = today.yearMonth
                if (!input.active) {
                    // Deactivating keeps history; open months from now on are simply dropped.
                    db.delete("recurring_occurrences", "commitment_id = ? AND paid_at IS NULL AND ref_month >= ?", arrayOf(id.toString(), month.iso()))
                } else {
                    unpaidFrom(id, month).forEach { o ->
                        val cvo = ContentValues().apply { put("due_date", o.refMonth.dueDate(input.dueDay).iso()); putOrNull("amount_cents", input.amountCents) }
                        db.update("recurring_occurrences", cvo, "id = ?", arrayOf(o.id.toString()))
                    }
                }
            }
        }
        ensureOccurrences(today)
        return id
    }

    private fun unpaidFrom(commitmentId: Long, month: YearMonth): List<Occurrence> =
        db.rawQuery("SELECT * FROM recurring_occurrences WHERE commitment_id = ? AND paid_at IS NULL AND ref_month >= ?",
            arrayOf(commitmentId.toString(), month.iso())).use { c -> c.map(::occurrence) }

    /** Creates any missing monthly occurrence for active commitments, through next month. Idempotent. */
    fun ensureOccurrences(today: Day = Clock.today()) {
        val through = today.yearMonth.plusMonths(1)
        val now = Clock.isoNow()
        tx {
            for (c in commitments(includeInactive = false)) {
                for (m in RecurrenceRules.monthsToEnsure(c.startMonth, through)) {
                    val cv = ContentValues().apply {
                        put("commitment_id", c.id); put("ref_month", m.iso()); put("due_date", m.dueDate(c.dueDay).iso())
                        putOrNull("amount_cents", c.amountCents); put("created_at", now)
                    }
                    db.insertWithOnConflict("recurring_occurrences", null, cv, SQLiteDatabase.CONFLICT_IGNORE)
                }
            }
        }
    }

    /** Occurrences the dashboard needs: every unpaid one plus anything from the current month on. */
    fun dashboardOccurrences(today: Day): List<Occurrence> = db.rawQuery(
        """SELECT o.* FROM recurring_occurrences o JOIN recurring_commitments c ON c.id = o.commitment_id
           WHERE c.active = 1 AND o.ref_month >= c.start_month AND (o.paid_at IS NULL OR o.ref_month >= ?)""",
        arrayOf(today.yearMonth.iso())).use { c -> c.map(::occurrence) }

    /** Unpaid occurrences of active commitments due up to [limit] (for the notification planner). */
    fun unpaidOccurrences(limit: Day): List<Occurrence> = db.rawQuery(
        """SELECT o.* FROM recurring_occurrences o JOIN recurring_commitments c ON c.id = o.commitment_id
           WHERE c.active = 1 AND o.paid_at IS NULL AND o.ref_month >= c.start_month AND o.due_date <= ?""",
        arrayOf(limit.iso())).use { c -> c.map(::occurrence) }

    fun occurrence(id: Long): Occurrence? =
        db.rawQuery("SELECT * FROM recurring_occurrences WHERE id = ?", arrayOf(id.toString())).use { c -> c.map(::occurrence).firstOrNull() }

    fun occurrencesOf(commitmentId: Long, limit: Int = 6): List<Occurrence> =
        db.rawQuery("SELECT * FROM recurring_occurrences WHERE commitment_id = ? ORDER BY ref_month DESC LIMIT $limit",
            arrayOf(commitmentId.toString())).use { c -> c.map(::occurrence) }

    fun setPaid(occurrenceId: Long, paid: Boolean) {
        val cv = ContentValues().apply { if (paid) put("paid_at", Clock.isoNow()) else putNull("paid_at") }
        db.update("recurring_occurrences", cv, "id = ?", arrayOf(occurrenceId.toString()))
    }

    fun paidHistory(limit: Int = 200): List<PaidEntry> = db.rawQuery(
        """SELECT o.*, c.name AS cname FROM recurring_occurrences o JOIN recurring_commitments c ON c.id = o.commitment_id
           WHERE o.paid_at IS NOT NULL ORDER BY o.ref_month DESC, o.due_date LIMIT $limit""", null)
        .use { c -> c.map { PaidEntry(it.str("cname")!!, occurrence(it)) } }

    // ---------------------------------------------------------------- one-time

    fun oneTimes(open: Boolean): List<OneTimeCommitment> = db.rawQuery(
        if (open) "SELECT * FROM one_time_commitments WHERE completed_at IS NULL ORDER BY date, time"
        else "SELECT * FROM one_time_commitments WHERE completed_at IS NOT NULL ORDER BY completed_at DESC LIMIT 200", null)
        .use { c -> c.map(::oneTime) }

    fun oneTime(id: Long): OneTimeCommitment? =
        db.rawQuery("SELECT * FROM one_time_commitments WHERE id = ?", arrayOf(id.toString())).use { c -> c.map(::oneTime).firstOrNull() }

    fun saveOneTime(t: OneTimeCommitment): Long {
        val now = Clock.isoNow()
        val cv = ContentValues().apply {
            put("title", t.title.trim()); put("date", t.date.iso()); putOrNull("time", t.time)
            putOrNull("description", t.description?.ifBlank { null }); put("priority", t.priority)
            putOrNull("amount_cents", t.amountCents); put("notify", if (t.notify) 1 else 0)
            putOrNull("advance_days", t.advanceDays); put("updated_at", now)
        }
        return if (t.id == 0L) { cv.put("created_at", now); db.insertOrThrow("one_time_commitments", null, cv) }
        else { db.update("one_time_commitments", cv, "id = ?", arrayOf(t.id.toString())); t.id }
    }

    fun setCompleted(id: Long, done: Boolean) {
        val cv = ContentValues().apply { if (done) put("completed_at", Clock.isoNow()) else putNull("completed_at") }
        db.update("one_time_commitments", cv, "id = ?", arrayOf(id.toString()))
    }

    fun deleteOneTime(id: Long) = tx {
        db.delete("one_time_commitments", "id = ?", arrayOf(id.toString()))
        db.delete("notification_events", "item_kind = 'O' AND item_id = ?", arrayOf(id.toString()))
    }

    // ---------------------------------------------------------------- notification events

    fun deliveredKeys(day: Day): Set<String> = db.rawQuery(
        "SELECT item_kind, item_id, occurrence_id, type FROM notification_events WHERE slot_day = ? AND type <> 'SNOOZE'",
        arrayOf(day.iso())).use { c ->
        val s = HashSet<String>()
        while (c.moveToNext()) s += "${c.getString(0)}:${c.getLong(1)}:${c.getLong(2)}:${c.getString(3)}:${day.iso()}"
        s
    }

    /** Records a reminder for today. Returns false when it already exists (the unique index refuses it). */
    fun recordDelivered(p: PlannedNotification, day: Day, scheduledIso: String): Boolean {
        val now = Clock.isoNow()
        val cv = ContentValues().apply {
            put("item_kind", p.kind.name); put("item_id", p.itemId); put("occurrence_id", p.occurrenceId)
            put("type", p.type.name); put("slot_day", day.iso()); put("scheduled_at", scheduledIso)
            put("delivered_at", now); put("state", "DELIVERED"); put("created_at", now)
        }
        return db.insertWithOnConflict("notification_events", null, cv, SQLiteDatabase.CONFLICT_IGNORE) != -1L
    }

    fun addSnooze(kind: ItemKind, itemId: Long, occurrenceId: Long, atMillis: Long) {
        val now = Clock.isoNow()
        tx {
            cancelSnoozes(kind, itemId, occurrenceId)
            db.insertOrThrow("notification_events", null, ContentValues().apply {
                put("item_kind", kind.name); put("item_id", itemId); put("occurrence_id", occurrenceId)
                put("type", NotifType.SNOOZE.name); put("slot_day", Day.parse(Clock.iso(atMillis)).iso())
                put("scheduled_at", Clock.iso(atMillis)); put("state", "SCHEDULED"); put("created_at", now)
            })
        }
    }

    data class Snooze(val id: Long, val kind: ItemKind, val itemId: Long, val occurrenceId: Long, val atMillis: Long)

    fun pendingSnoozes(): List<Snooze> = db.rawQuery(
        "SELECT id, item_kind, item_id, occurrence_id, scheduled_at FROM notification_events WHERE type = 'SNOOZE' AND state = 'SCHEDULED'", null)
        .use { c -> c.map { Snooze(it.getLong(0), ItemKind.valueOf(it.getString(1)), it.getLong(2), it.getLong(3), parseIso(it.getString(4))) } }

    fun markSnooze(id: Long, state: String) {
        val cv = ContentValues().apply { put("state", state); if (state == "DELIVERED") put("delivered_at", Clock.isoNow()) }
        db.update("notification_events", cv, "id = ?", arrayOf(id.toString()))
    }

    fun cancelSnoozes(kind: ItemKind, itemId: Long, occurrenceId: Long) {
        db.update("notification_events", ContentValues().apply { put("state", "CANCELLED") },
            "type = 'SNOOZE' AND state = 'SCHEDULED' AND item_kind = ? AND item_id = ? AND occurrence_id = ?",
            arrayOf(kind.name, itemId.toString(), occurrenceId.toString()))
    }

    /** Housekeeping: keep the event log from growing forever (one year is plenty). */
    fun pruneEvents(today: Day) {
        db.delete("notification_events", "slot_day < ?", arrayOf(today.minusDays(365).iso()))
    }

    // ---------------------------------------------------------------- helpers

    inline fun <T> tx(block: () -> T): T {
        val d = db
        d.beginTransaction()
        try { val r = block(); d.setTransactionSuccessful(); return r } finally { d.endTransaction() }
    }

    private fun commitment(c: Cursor) = RecurringCommitment(
        id = c.long("id"), name = c.str("name")!!, dueDay = c.int("due_day"), amountCents = c.longOrNull("amount_cents"),
        description = c.str("description"), category = c.str("category"), active = c.int("active") == 1,
        notify = c.int("notify") == 1, advanceDays = c.intOrNull("advance_days"), startMonth = YearMonth.parse(c.str("start_month")!!),
        createdAt = c.str("created_at")!!, updatedAt = c.str("updated_at")!!)

    private fun occurrence(c: Cursor) = Occurrence(
        id = c.long("id"), commitmentId = c.long("commitment_id"), refMonth = YearMonth.parse(c.str("ref_month")!!),
        dueDate = Day.parse(c.str("due_date")!!), amountCents = c.longOrNull("amount_cents"), paidAt = c.str("paid_at"))

    private fun oneTime(c: Cursor) = OneTimeCommitment(
        id = c.long("id"), title = c.str("title")!!, date = Day.parse(c.str("date")!!), time = c.str("time"),
        description = c.str("description"), priority = c.int("priority"), amountCents = c.longOrNull("amount_cents"),
        notify = c.int("notify") == 1, advanceDays = c.intOrNull("advance_days"), completedAt = c.str("completed_at"),
        createdAt = c.str("created_at")!!, updatedAt = c.str("updated_at")!!)

    companion object {
        @Volatile private var instance: Repository? = null
        fun get(context: Context): Repository = instance ?: synchronized(this) {
            instance ?: Repository(context).also { instance = it }
        }

        /** Parses the timestamps this app writes (yyyy-MM-ddTHH:mm:ss±hh:mm) back to epoch millis. */
        fun parseIso(s: String): Long {
            val d = Day.parse(s)
            val h = s.substring(11, 13).toInt(); val mi = s.substring(14, 16).toInt(); val se = s.substring(17, 19).toInt()
            val sign = if (s[19] == '-') -1 else 1
            val off = sign * (s.substring(20, 22).toInt() * 60 + s.substring(23, 25).toInt())
            return (d.epochDay * 86400L + h * 3600 + mi * 60 + se - off * 60L) * 1000L
        }
    }
}

private inline fun <T> Cursor.map(f: (Cursor) -> T): List<T> { val out = ArrayList<T>(count); while (moveToNext()) out += f(this); return out }
private fun Cursor.str(col: String): String? = getColumnIndexOrThrow(col).let { if (isNull(it)) null else getString(it) }
private fun Cursor.long(col: String): Long = getLong(getColumnIndexOrThrow(col))
private fun Cursor.int(col: String): Int = getInt(getColumnIndexOrThrow(col))
private fun Cursor.longOrNull(col: String): Long? = getColumnIndexOrThrow(col).let { if (isNull(it)) null else getLong(it) }
private fun Cursor.intOrNull(col: String): Int? = getColumnIndexOrThrow(col).let { if (isNull(it)) null else getInt(it) }
private fun ContentValues.putOrNull(k: String, v: Long?) = if (v == null) putNull(k) else put(k, v)
private fun ContentValues.putOrNull(k: String, v: Int?) = if (v == null) putNull(k) else put(k, v)
private fun ContentValues.putOrNull(k: String, v: String?) = if (v == null) putNull(k) else put(k, v)
