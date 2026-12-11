package com.spacedev.reminder.data.database

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.util.Log

/**
 * SQLite schema. Every change bumps [VERSION] and appends one step to [MIGRATIONS];
 * steps run in order inside the upgrade transaction SQLiteOpenHelper already opens.
 */
class Db(context: Context) : SQLiteOpenHelper(context, NAME, null, VERSION) {

    override fun onConfigure(db: SQLiteDatabase) {
        db.setForeignKeyConstraintsEnabled(true)
    }

    override fun onCreate(db: SQLiteDatabase) {
        SCHEMA_V1.forEach(db::execSQL)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        for (v in oldVersion until newVersion) {
            Log.i("SpaceReminder", "DB migration $v -> ${v + 1}")
            MIGRATIONS[v]?.forEach(db::execSQL)
        }
    }

    companion object {
        const val NAME = "space_reminder.db"
        const val VERSION = 1

        /** Steps keyed by the version they upgrade FROM. */
        val MIGRATIONS: Map<Int, List<String>> = emptyMap()

        val SCHEMA_V1 = listOf(
            """CREATE TABLE recurring_commitments(
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                name TEXT NOT NULL CHECK(length(trim(name)) > 0),
                due_day INTEGER NOT NULL CHECK(due_day BETWEEN 1 AND 31),
                amount_cents INTEGER CHECK(amount_cents IS NULL OR amount_cents >= 0),
                description TEXT,
                category TEXT,
                active INTEGER NOT NULL DEFAULT 1 CHECK(active IN (0,1)),
                notify INTEGER NOT NULL DEFAULT 1 CHECK(notify IN (0,1)),
                advance_days INTEGER CHECK(advance_days IS NULL OR advance_days BETWEEN 0 AND 30),
                start_month TEXT NOT NULL,
                created_at TEXT NOT NULL,
                updated_at TEXT NOT NULL)""",
            """CREATE TABLE recurring_occurrences(
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                commitment_id INTEGER NOT NULL REFERENCES recurring_commitments(id) ON DELETE CASCADE,
                ref_month TEXT NOT NULL,
                due_date TEXT NOT NULL,
                amount_cents INTEGER CHECK(amount_cents IS NULL OR amount_cents >= 0),
                paid_at TEXT,
                created_at TEXT NOT NULL,
                UNIQUE(commitment_id, ref_month))""",
            "CREATE INDEX idx_occ_due ON recurring_occurrences(due_date)",
            "CREATE INDEX idx_occ_unpaid ON recurring_occurrences(paid_at, due_date)",
            """CREATE TABLE one_time_commitments(
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                title TEXT NOT NULL CHECK(length(trim(title)) > 0),
                date TEXT NOT NULL,
                time TEXT,
                description TEXT,
                priority INTEGER NOT NULL DEFAULT 1 CHECK(priority BETWEEN 0 AND 2),
                amount_cents INTEGER CHECK(amount_cents IS NULL OR amount_cents >= 0),
                notify INTEGER NOT NULL DEFAULT 1 CHECK(notify IN (0,1)),
                advance_days INTEGER CHECK(advance_days IS NULL OR advance_days BETWEEN 0 AND 30),
                completed_at TEXT,
                created_at TEXT NOT NULL,
                updated_at TEXT NOT NULL)""",
            "CREATE INDEX idx_one_time_open ON one_time_commitments(completed_at, date)",
            """CREATE TABLE notification_events(
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                item_kind TEXT NOT NULL CHECK(item_kind IN ('R','O')),
                item_id INTEGER NOT NULL,
                occurrence_id INTEGER NOT NULL DEFAULT 0,
                type TEXT NOT NULL CHECK(type IN ('ADVANCE','DUE','OVERDUE','SNOOZE')),
                slot_day TEXT NOT NULL,
                scheduled_at TEXT NOT NULL,
                delivered_at TEXT,
                state TEXT NOT NULL CHECK(state IN ('SCHEDULED','DELIVERED','CANCELLED','SKIPPED')),
                created_at TEXT NOT NULL)""",
            // One daily reminder per item, occurrence and type: the database itself refuses duplicates.
            "CREATE UNIQUE INDEX idx_notif_once ON notification_events(item_kind, item_id, occurrence_id, type, slot_day) WHERE type <> 'SNOOZE'",
            "CREATE INDEX idx_notif_state ON notification_events(state, scheduled_at)",
            "CREATE TABLE app_settings(key TEXT PRIMARY KEY, value TEXT NOT NULL)",
        )
    }
}
