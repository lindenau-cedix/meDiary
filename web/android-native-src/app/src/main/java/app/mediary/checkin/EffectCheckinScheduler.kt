package app.mediary.checkin

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent

/**
 * Schedules (and cancels) the local notifications of the effect check-ins.
 *
 * One alarm per pending reminder. `sync` is called by the web app with the
 * list the server reports as pending, so an answered or cancelled reminder
 * loses its alarm and a new one gets one. The alarms are inexact on purpose:
 * `setAndAllowWhileIdle` needs no special permission and a reminder that
 * arrives a few minutes late is fine.
 */
object EffectCheckinScheduler {

    const val ACTION_ALARM = "app.mediary.checkin.ALARM"
    const val EXTRA_ID = "id"
    const val EXTRA_TITLE = "title"
    const val EXTRA_BODY = "body"

    private const val FILE = "mediary_checkins"
    private const val KEY_IDS = "scheduled"

    data class Reminder(val id: Int, val dueAt: String, val title: String, val body: String)

    fun sync(context: Context, reminders: List<Reminder>) {
        val manager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val known = scheduledIds(context).toMutableSet()
        val keep = mutableSetOf<String>()
        for (reminder in reminders) {
            if (reminder.id <= 0) continue
            val triggerAt = EffectCheckinSchedule.triggerAtOrNow(reminder.dueAt) ?: continue
            manager.setAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                triggerAt,
                pendingIntent(context, reminder),
            )
            keep += reminder.id.toString()
        }
        for (id in known - keep) cancel(context, id.toIntOrNull() ?: continue)
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putStringSet(KEY_IDS, keep).apply()
    }

    fun cancel(context: Context, id: Int) {
        val manager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(context, EffectCheckinAlarmReceiver::class.java).apply { action = ACTION_ALARM }
        manager.cancel(
            PendingIntent.getBroadcast(
                context,
                id,
                intent,
                PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
            ),
        )
        val known = scheduledIds(context).toMutableSet()
        if (known.remove(id.toString())) {
            context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putStringSet(KEY_IDS, known).apply()
        }
    }

    private fun pendingIntent(context: Context, reminder: Reminder): PendingIntent {
        val intent = Intent(context, EffectCheckinAlarmReceiver::class.java).apply {
            action = ACTION_ALARM
            putExtra(EXTRA_ID, reminder.id)
            putExtra(EXTRA_TITLE, reminder.title)
            putExtra(EXTRA_BODY, reminder.body)
        }
        return PendingIntent.getBroadcast(
            context,
            reminder.id,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun scheduledIds(context: Context): Set<String> =
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getStringSet(KEY_IDS, emptySet()) ?: emptySet()
}
