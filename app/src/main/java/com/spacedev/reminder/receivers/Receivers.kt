package com.spacedev.reminder.receivers

import android.app.admin.DeviceAdminReceiver
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.spacedev.reminder.data.repositories.Repository
import com.spacedev.reminder.domain.notifications.ItemKind
import com.spacedev.reminder.services.NotificationEngine
import com.spacedev.reminder.services.ScreenSchedule
import com.spacedev.reminder.utils.AppEvents

/** Fires at the notification slot or a snooze time. */
class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        NotificationEngine.reconcile(context, "alarm")
        AppEvents.changed()
    }
    companion object { const val ACTION_NOTIFY = "com.spacedev.reminder.NOTIFY" }
}

/** Quick actions on a notification: paid / done, or remind me later. */
class NotificationActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val kind = ItemKind.valueOf(intent.getStringExtra("kind") ?: return)
        val item = intent.getLongExtra("item", 0)
        val occ = intent.getLongExtra("occ", 0)
        val repo = Repository.get(context)
        when (intent.action) {
            ACTION_DONE -> {
                if (kind == ItemKind.R) repo.setPaid(occ, true) else repo.setCompleted(item, true)
                Log.i("SpaceReminder", "notification action done $kind:$item:$occ")
                NotificationEngine.cancelFor(context, kind, item, occ)
                NotificationEngine.scheduleNext(context)
            }
            ACTION_SNOOZE -> NotificationEngine.snooze(context, kind, item, occ)
        }
        AppEvents.changed()
    }
    companion object {
        const val ACTION_DONE = "com.spacedev.reminder.DONE"
        const val ACTION_SNOOZE = "com.spacedev.reminder.SNOOZE"
    }
}

/** Rebuilds every alarm after a reboot, an app update or a clock / time zone change. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Log.i("SpaceReminder", "system event ${intent.action}")
        NotificationEngine.reconcile(context, intent.action ?: "boot", repostDelivered = intent.action == Intent.ACTION_BOOT_COMPLETED || intent.action == Intent.ACTION_MY_PACKAGE_REPLACED)
        ScreenSchedule.reschedule(context)
        if (intent.action == Intent.ACTION_BOOT_COMPLETED && ScreenSchedule.inWindow(context)) ScreenSchedule.wake(context)
        AppEvents.changed()
    }
}

/** Panel mode: on at the start time, lock at the end time. */
class ScreenReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ACTION_ON -> ScreenSchedule.wake(context)
            ACTION_OFF -> { AppEvents.changed(); ScreenSchedule.lock(context) }
        }
        ScreenSchedule.reschedule(context)
    }
    companion object {
        const val ACTION_ON = "com.spacedev.reminder.SCREEN_ON"
        const val ACTION_OFF = "com.spacedev.reminder.SCREEN_OFF"
    }
}

/** Device Admin used only for the force-lock policy (switching the screen off at night). */
class AdminReceiver : DeviceAdminReceiver()
