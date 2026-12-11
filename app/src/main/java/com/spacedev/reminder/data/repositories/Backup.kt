package com.spacedev.reminder.data.repositories

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import com.spacedev.reminder.data.database.Db
import com.spacedev.reminder.utils.Clock
import org.json.JSONArray
import org.json.JSONObject

/**
 * Local JSON backup. Restore REPLACES all data inside one transaction, keeping the original ids,
 * so restoring the same file twice can never duplicate anything.
 */
object Backup {
    const val FORMAT = "space-reminder-backup"
    const val VERSION = 1

    class InvalidBackup(message: String) : Exception(message)

    /** Tables and the columns written/read, in foreign-key order. */
    private val TABLES = linkedMapOf(
        "recurring_commitments" to listOf("id", "name", "due_day", "amount_cents", "description", "category", "active", "notify", "advance_days", "start_month", "created_at", "updated_at"),
        "recurring_occurrences" to listOf("id", "commitment_id", "ref_month", "due_date", "amount_cents", "paid_at", "created_at"),
        "one_time_commitments" to listOf("id", "title", "date", "time", "description", "priority", "amount_cents", "notify", "advance_days", "completed_at", "created_at", "updated_at"),
        "notification_events" to listOf("id", "item_kind", "item_id", "occurrence_id", "type", "slot_day", "scheduled_at", "delivered_at", "state", "created_at"),
        "app_settings" to listOf("key", "value"),
    )
    private val REQUIRED = listOf("recurring_commitments", "recurring_occurrences", "one_time_commitments", "app_settings")

    fun export(db: SQLiteDatabase): String {
        val root = JSONObject()
        root.put("format", FORMAT)
        root.put("version", VERSION)
        root.put("schema_version", Db.VERSION)
        root.put("generated_at", Clock.isoNow())
        for ((table, cols) in TABLES) {
            val arr = JSONArray()
            db.rawQuery("SELECT ${cols.joinToString()} FROM $table", null).use { c ->
                while (c.moveToNext()) {
                    val o = JSONObject()
                    cols.forEachIndexed { i, col ->
                        when {
                            c.isNull(i) -> o.put(col, JSONObject.NULL)
                            c.getType(i) == android.database.Cursor.FIELD_TYPE_INTEGER -> o.put(col, c.getLong(i))
                            else -> o.put(col, c.getString(i))
                        }
                    }
                    arr.put(o)
                }
            }
            root.put(table, arr)
        }
        return root.toString(2)
    }

    /** Checks structure and version; returns a short summary for the confirmation dialog. */
    fun validate(json: String): String {
        val root = try { JSONObject(json) } catch (e: Exception) { throw InvalidBackup("O arquivo não é um JSON válido.") }
        if (root.optString("format") != FORMAT) throw InvalidBackup("Este arquivo não é um backup do Space Reminder.")
        val v = root.optInt("version", -1)
        if (v < 1) throw InvalidBackup("Versão do backup ausente ou inválida.")
        if (v > VERSION) throw InvalidBackup("Backup feito por uma versão mais nova do app (formato $v). Atualize o app antes de restaurar.")
        for (t in REQUIRED) if (root.optJSONArray(t) == null) throw InvalidBackup("Backup incompleto: falta a seção \"$t\".")
        val c = root.getJSONArray("recurring_commitments").length()
        val o = root.getJSONArray("one_time_commitments").length()
        val p = (0 until root.getJSONArray("recurring_occurrences").length()).count { !root.getJSONArray("recurring_occurrences").getJSONObject(it).isNull("paid_at") }
        fun n(k: Int, one: String, many: String) = "$k ${if (k == 1) one else many}"
        val gen = root.optString("generated_at").take(10).split("-").let { if (it.size == 3) "${it[2]}/${it[1]}/${it[0]}" else "data desconhecida" }
        return "${n(c, "conta recorrente", "contas recorrentes")}, ${n(p, "pagamento registrado", "pagamentos registrados")} e ${n(o, "compromisso avulso", "compromissos avulsos")}, gerado em $gen"
    }

    fun restore(db: SQLiteDatabase, json: String) {
        validate(json)
        val root = JSONObject(json)
        db.beginTransaction()
        try {
            for (table in TABLES.keys.reversed()) db.delete(table, null, null)
            db.delete("sqlite_sequence", null, null)
            for ((table, cols) in TABLES) {
                val arr = root.optJSONArray(table) ?: continue
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val cv = ContentValues()
                    for (col in cols) {
                        if (!o.has(col) || o.isNull(col)) { cv.putNull(col); continue }
                        when (val v = o.get(col)) {
                            is Number -> cv.put(col, v.toLong())
                            else -> cv.put(col, v.toString())
                        }
                    }
                    try {
                        db.insertOrThrow(table, null, cv)
                    } catch (e: Exception) {
                        throw InvalidBackup("Registro inválido em \"$table\" (item ${i + 1}): ${e.message?.substringBefore(" (code")}")
                    }
                }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }
}
