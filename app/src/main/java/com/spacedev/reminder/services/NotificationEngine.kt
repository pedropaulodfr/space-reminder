package com.spacedev.reminder.services

import android.app.AlarmManager
import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.spacedev.reminder.MainActivity
import com.spacedev.reminder.R
import com.spacedev.reminder.data.repositories.Repository
import com.spacedev.reminder.domain.notifications.ItemKind
import com.spacedev.reminder.domain.notifications.NotifType
import com.spacedev.reminder.domain.notifications.NotificationPlanner
import com.spacedev.reminder.domain.notifications.PlannedNotification
import com.spacedev.reminder.domain.recurrence.Day
import com.spacedev.reminder.receivers.AlarmReceiver
import com.spacedev.reminder.receivers.NotificationActionReceiver
import com.spacedev.reminder.utils.Clock
import com.spacedev.reminder.utils.PI_FLAGS

/**
 * Notification side of the app. One exact alarm at a time: the next daily slot (06:00 by default)
 * or the earliest "remind me later". When it fires, [run] asks the planner what is due, records
 * each reminder (the unique index blocks duplicates) and posts only what was recorded.
 * Completely independent from the screen schedule.
 */
object NotificationEngine {
    private const val TAG = "SpaceReminder"
    private const val REQ_ALARM = 1001

    /** Full pass: post what is due now, cancel what is no longer pending, schedule the next alarm. */
    /** [repostDelivered]: after a reboot Android has cleared the shade, so today's still-pending reminders are shown again, silently. */
    fun reconcile(context: Context, reason: String, repostDelivered: Boolean = false) {
        val repo = Repository.get(context)
        val today = Clock.today()
        repo.ensureOccurrences(today)
        Log.i(TAG, "reconcile ($reason)")
        run(context, today, repostDelivered)
        cancelStale(context)
        scheduleNext(context)
    }

    private fun run(context: Context, today: Day, repostDelivered: Boolean) {
        val repo = Repository.get(context)
        val s = repo.settings()
        val minute = Clock.minuteOfDay()
        val commitments = repo.commitments(includeInactive = false)
        val unpaid = repo.unpaidOccurrences(today.plusDays(31))
        val open = repo.oneTimes(open = true)
        val planned = NotificationPlanner.plan(today, minute, s, commitments, unpaid, open, if (repostDelivered) emptySet() else repo.deliveredKeys(today)).toMutableList()

        // Due "remind me later" entries for items that are still pending.
        val nowMs = Clock.nowMillis()
        for (sn in repo.pendingSnoozes()) {
            if (sn.atMillis > nowMs) continue
            val p = snoozeNotification(repo, sn, today)
            if (p == null) repo.markSnooze(sn.id, "SKIPPED") else { planned += p; repo.markSnooze(sn.id, "DELIVERED") }
        }

        // Items the user snoozed stay quiet until their snooze time, even when re-showing after a reboot.
        val snoozed = repo.pendingSnoozes().map { "${it.kind}:${it.itemId}:${it.occurrenceId}" }.toSet()
        val slotIso = Clock.iso(Clock.millisAt(today, minute))
        var first = true
        for (p in planned) {
            val fresh = p.type == NotifType.SNOOZE || repo.recordDelivered(p, today, slotIso)
            if (!fresh) {
                if (repostDelivered && "${p.kind}:${p.itemId}:${p.occurrenceId}" !in snoozed) { post(context, p, alert = false); Log.i(TAG, "re-shown after boot ${p.kind}:${p.itemId}:${p.occurrenceId} ${p.type}") }
                continue
            }
            post(context, p, alert = first)
            first = false
            Log.i(TAG, "notified ${p.kind}:${p.itemId}:${p.occurrenceId} ${p.type}")
        }
        repo.pruneEvents(today)
    }

    private fun snoozeNotification(repo: Repository, sn: Repository.Snooze, today: Day): PlannedNotification? =
        if (sn.kind == ItemKind.R) {
            val o = repo.occurrence(sn.occurrenceId)?.takeIf { !it.isPaid }
            val c = repo.commitment(sn.itemId)?.takeIf { it.active }
            if (o == null || c == null) null else PlannedNotification(ItemKind.R, c.id, o.id, NotifType.SNOOZE,
                NotificationPlanner.titleRecurring(c.name, o.dueDate, today, typeByDate(o.dueDate, today)), "Lembrete adiado · dia ${o.dueDate.day}")
        } else {
            val t = repo.oneTime(sn.itemId)?.takeIf { !it.isDone }
            if (t == null) null else PlannedNotification(ItemKind.O, t.id, 0, NotifType.SNOOZE,
                NotificationPlanner.titleOneTime(t.title, t.date, today, typeByDate(t.date, today)), "Lembrete adiado")
        }

    private fun typeByDate(due: Day, today: Day) = today.daysUntil(due).let {
        if (it < 0) NotifType.OVERDUE else if (it == 0L) NotifType.DUE else NotifType.ADVANCE
    }

    /** Removes posted reminders whose item was paid, completed, deactivated or deleted. */
    private fun cancelStale(context: Context) {
        val repo = Repository.get(context)
        val nm = NotificationManagerCompat.from(context)
        val since = Clock.today().minusDays(45).iso()
        repo.db.rawQuery(
            """SELECT DISTINCT e.item_kind, e.item_id, e.occurrence_id FROM notification_events e
               LEFT JOIN recurring_occurrences o ON e.item_kind = 'R' AND o.id = e.occurrence_id
               LEFT JOIN recurring_commitments c ON e.item_kind = 'R' AND c.id = e.item_id
               LEFT JOIN one_time_commitments t ON e.item_kind = 'O' AND t.id = e.item_id
               WHERE e.state = 'DELIVERED' AND e.slot_day >= ? AND (
                 (e.item_kind = 'R' AND (o.id IS NULL OR o.paid_at IS NOT NULL OR c.active = 0 OR c.notify = 0)) OR
                 (e.item_kind = 'O' AND (t.id IS NULL OR t.completed_at IS NOT NULL OR t.notify = 0)))""", arrayOf(since)).use { c ->
            while (c.moveToNext()) {
                val kind = ItemKind.valueOf(c.getString(0))
                nm.cancel(androidId(kind, c.getLong(1), c.getLong(2)))
                repo.cancelSnoozes(kind, c.getLong(1), c.getLong(2))
            }
        }
    }

    fun cancelFor(context: Context, kind: ItemKind, itemId: Long, occurrenceId: Long) {
        NotificationManagerCompat.from(context).cancel(androidId(kind, itemId, occurrenceId))
        Repository.get(context).cancelSnoozes(kind, itemId, occurrenceId)
    }

    fun androidId(kind: ItemKind, itemId: Long, occurrenceId: Long) =
        PlannedNotification(kind, itemId, occurrenceId, NotifType.DUE, "", "").androidId

    fun snooze(context: Context, kind: ItemKind, itemId: Long, occurrenceId: Long) {
        val repo = Repository.get(context)
        val at = Clock.nowMillis() + repo.settings().snoozeMinutes * 60_000L
        NotificationManagerCompat.from(context).cancel(androidId(kind, itemId, occurrenceId))
        repo.addSnooze(kind, itemId, occurrenceId, at)
        Log.i(TAG, "snoozed $kind:$itemId:$occurrenceId until ${Clock.iso(at)}")
        scheduleNext(context)
    }

    fun scheduleNext(context: Context) {
        val repo = Repository.get(context)
        val now = Clock.nowMillis()
        var next = now + NotificationPlanner.nextSlotDelayMinutes(Clock.minuteOfDay(), repo.settings()) * 60_000L
        // Align to the start of the minute so 06:00 fires at 06:00:00.
        next -= next % 60_000L
        repo.pendingSnoozes().map { it.atMillis }.filter { it > now }.minOrNull()?.let { if (it < next) next = it }
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        am.setExact(AlarmManager.RTC_WAKEUP, next, alarmIntent(context))
        Log.i(TAG, "next notification alarm at ${Clock.iso(next)}")
    }

    private fun alarmIntent(context: Context) = PendingIntent.getBroadcast(context, REQ_ALARM,
        Intent(context, AlarmReceiver::class.java).setAction(AlarmReceiver.ACTION_NOTIFY), PI_FLAGS)

    private fun post(context: Context, p: PlannedNotification, alert: Boolean) {
        val color = ContextCompat.getColor(context, when (p.type) {
            NotifType.OVERDUE -> R.color.light_over
            NotifType.DUE -> R.color.light_today
            else -> R.color.light_soon
        })
        val open = PendingIntent.getActivity(context, p.androidId,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PI_FLAGS)
        val b = NotificationCompat.Builder(context, "reminders")
            .setSmallIcon(R.drawable.ic_stat_reminder)
            .setColor(color)
            .setContentTitle(p.title)
            .setContentText(p.text)
            // Long names are cut in the collapsed title; the expanded view shows everything.
            .setStyle(NotificationCompat.BigTextStyle().setBigContentTitle(p.title).bigText(p.text))
            .setContentIntent(open)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            // Android 5.1 ranks the shade by priority: overdue first, then due today, then advance notices.
            .setPriority(when (p.type) {
                NotifType.OVERDUE -> NotificationCompat.PRIORITY_MAX
                NotifType.DUE, NotifType.SNOOZE -> NotificationCompat.PRIORITY_HIGH
                else -> NotificationCompat.PRIORITY_DEFAULT
            })
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setAutoCancel(true)
            .setShowWhen(true)
        if (alert) b.setDefaults(Notification.DEFAULT_ALL) else b.setDefaults(Notification.DEFAULT_LIGHTS)
        val doneLabel = if (p.kind == ItemKind.R) "Paga" else "Concluído"
        b.addAction(R.drawable.ic_check, doneLabel, action(context, p, NotificationActionReceiver.ACTION_DONE))
        b.addAction(R.drawable.ic_snooze, "Mais tarde", action(context, p, NotificationActionReceiver.ACTION_SNOOZE))
        NotificationManagerCompat.from(context).notify(p.androidId, b.build())
    }

    private fun action(context: Context, p: PlannedNotification, act: String): PendingIntent {
        val i = Intent(context, NotificationActionReceiver::class.java).setAction(act)
            .putExtra("kind", p.kind.name).putExtra("item", p.itemId).putExtra("occ", p.occurrenceId)
        val req = p.androidId * 2 + if (act == NotificationActionReceiver.ACTION_DONE) 0 else 1
        return PendingIntent.getBroadcast(context, req, i, PI_FLAGS)
    }
}
