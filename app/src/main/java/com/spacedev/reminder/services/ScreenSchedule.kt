package com.spacedev.reminder.services

import android.app.AlarmManager
import android.app.PendingIntent
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import android.util.Log
import com.spacedev.reminder.MainActivity
import com.spacedev.reminder.data.repositories.Repository
import com.spacedev.reminder.receivers.AdminReceiver
import com.spacedev.reminder.receivers.ScreenReceiver
import com.spacedev.reminder.utils.Clock
import com.spacedev.reminder.utils.PI_FLAGS

/**
 * Panel mode: wake the screen at the "on" time and lock it at the "off" time, every day.
 * Kept apart from notifications on purpose: disabling the panel never touches reminders.
 */
object ScreenSchedule {
    private const val TAG = "SpaceReminder"
    private const val REQ_ON = 2001
    private const val REQ_OFF = 2002

    /** Panel hours [on, off). Handles a window that crosses midnight. */
    fun inWindow(context: Context, minute: Int = Clock.minuteOfDay()): Boolean {
        val s = Repository.get(context).settings()
        if (!s.panelEnabled) return false
        val on = s.screenOnMinutes; val off = s.screenOffMinutes
        return if (on <= off) minute in on until off else minute >= on || minute < off
    }

    fun reschedule(context: Context) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val s = Repository.get(context).settings()
        val on = pending(context, ScreenReceiver.ACTION_ON, REQ_ON)
        val off = pending(context, ScreenReceiver.ACTION_OFF, REQ_OFF)
        if (!s.panelEnabled) {
            am.cancel(on); am.cancel(off)
            Log.i(TAG, "panel schedule disabled")
            return
        }
        val tOn = nextAt(s.screenOnMinutes)
        val tOff = nextAt(s.screenOffMinutes)
        am.setExact(AlarmManager.RTC_WAKEUP, tOn, on)
        am.setExact(AlarmManager.RTC_WAKEUP, tOff, off)
        Log.i(TAG, "screen on at ${Clock.iso(tOn)}, off at ${Clock.iso(tOff)}")
    }

    private fun nextAt(minute: Int): Long {
        val now = Clock.nowMillis()
        var t = Clock.millisAt(Clock.today(), minute)
        if (t <= now) t = Clock.millisAt(Clock.today().plusDays(1), minute)
        return t
    }

    private fun pending(context: Context, action: String, req: Int) = PendingIntent.getBroadcast(context, req,
        Intent(context, ScreenReceiver::class.java).setAction(action), PI_FLAGS)

    /** Turns the screen on and brings the dashboard over the lock screen. */
    @Suppress("DEPRECATION")
    fun wake(context: Context) {
        val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        val wl = pm.newWakeLock(PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP or PowerManager.ON_AFTER_RELEASE, "SpaceReminder:wake")
        wl.acquire(10_000L)
        context.startActivity(Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .putExtra(MainActivity.EXTRA_PANEL_WAKE, true))
        Log.i(TAG, "screen wake")
    }

    fun adminComponent(context: Context) = ComponentName(context, AdminReceiver::class.java)

    fun isAdminActive(context: Context): Boolean =
        (context.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager).isAdminActive(adminComponent(context))

    /** Locks (and so switches off) the screen. Needs the Device Admin granted in Settings. */
    fun lock(context: Context): Boolean {
        val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
        return if (dpm.isAdminActive(adminComponent(context))) {
            dpm.lockNow(); Log.i(TAG, "screen locked by panel schedule"); true
        } else { Log.w(TAG, "screen off skipped: device admin not active"); false }
    }
}
