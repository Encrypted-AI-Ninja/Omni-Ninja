package com.example.claims

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.edit
import com.example.R
import com.example.data.SETTINGS
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Reminds of bills and deadlines: some days before, on the day before, and once more on the day itself. There is one alarm, for whatever comes next.
 * Android may ring it a little late, and in return the app needs no special permission.
 */
object Reminders {
    /** At nine in the morning, wherever the phone is. */
    private const val HOUR = 9
    private const val CHANNEL = "due_soon"
    private const val NOTIFICATION = 7
    private const val LOOKED = "reminders_looked"

    /** @property tag the same for the same bill or step, so that a newer reminder takes the place of an older one */
    private class Alarm(val at: Long, val tag: String, val page: LifePage, val id: String, val title: String, val what: String, val due: Day)

    /** When to ring: first as the user wants it, then again and again, because the first day may be over when the user finds out. */
    private fun daysFor(due: Day, first: Int, vararg later: Int): Set<Day> = (later.filter { it < first } + first + 0).map { due - it }.toSet()

    /** Everything that may ring from this day on, with more than enough of each. */
    private suspend fun alarms(context: Context, from: Day): List<Alarm> {
        val bills = Bills(context).all.first().flatMap { bill ->
            generateSequence(bill.next(from)) { bill.next(it + 1) }.take(4).toList().flatMap { due ->
                daysFor(due, bill.daysBefore, 1).map { Alarm(it.at(HOUR), bill.id, LifePage.Bills, bill.id, "${bill.name}: ${Money.show(bill.cents)}", "", due) }
            }
        }
        val steps = Claims(context).all.first().filterNot { it.status.isOver }.flatMap { claim ->
            claim.steps.filter { it.done == null && it.day != null }.flatMap { step ->
                daysFor(step.day!!, step.daysBefore, 7, 3, 1).map { Alarm(it.at(HOUR), step.id, LifePage.Claims, claim.id, claim.name, "${step.name}. ", step.day) }
            }
        }
        return bills + steps
    }

    /** Sets the alarm for whatever comes next. Called after every change. */
    suspend fun plan(context: Context, now: Long = System.currentTimeMillis()) {
        val saved = context.getSharedPreferences(SETTINGS, Context.MODE_PRIVATE)
        if (!saved.contains(LOOKED)) saved.edit { putLong(LOOKED, now) }
        val next = alarms(context, Day.of(now)).map { it.at }.filter { it > now }.minOrNull()
        val clock = context.getSystemService(AlarmManager::class.java)
        if (next == null) clock.cancel(wake(context)) else clock.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, wake(context))
    }

    /** Shows what has become due since the last look, also when the phone was off in between, and sets the next alarm. */
    suspend fun look(context: Context, now: Long = System.currentTimeMillis()) {
        val saved = context.getSharedPreferences(SETTINGS, Context.MODE_PRIVATE)
        // The clock may have been turned back.
        val last = minOf(saved.getLong(LOOKED, now), now)
        val due = alarms(context, Day.of(last)).filter { it.at in last + 1..now }.groupBy { it.tag }.map { (_, same) -> same.maxBy { it.at } }
        for (alarm in due) show(context, alarm, Day.of(now))
        saved.edit { putLong(LOOKED, now) }
        plan(context, now)
    }

    fun mayShow(context: Context) = NotificationManagerCompat.from(context).areNotificationsEnabled() &&
        (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || ActivityCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)

    private fun show(context: Context, alarm: Alarm, today: Day) {
        if (!mayShow(context)) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(CHANNEL, "Bills and deadlines", NotificationManager.IMPORTANCE_DEFAULT)
            channel.lockscreenVisibility = Notification.VISIBILITY_PRIVATE
            context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
        val open = PendingIntent.getActivity(
            context, alarm.tag.hashCode(), LifeActivity.intent(context, alarm.page, alarm.id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        fun note() = NotificationCompat.Builder(context, CHANNEL).setSmallIcon(R.drawable.ic_steel_star).setContentIntent(open).setAutoCancel(true)
        val text = alarm.what + dueText(alarm.due, today)
        val note = note()
            .setContentTitle(alarm.title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            // This is all that a locked phone shows.
            .setPublicVersion(note().setContentTitle("Omni Ninja").setContentText("Something is due. Unlock the phone to see it.").build())
        try {
            NotificationManagerCompat.from(context).notify(alarm.tag, NOTIFICATION, note.build())
        } catch (_: SecurityException) {
            // The user has just taken the permission back.
        }
    }

    /** "Due on Friday, May 8, 2026, in 3 days." */
    internal fun dueText(due: Day, today: Day): String = when (val days = due - today) {
        0 -> "Due today."
        1 -> "Due tomorrow, ${due.long}."
        -1 -> "Was due yesterday."
        else -> if (days < 0) "Was due on ${due.long}." else "Due on ${due.long}, in $days days."
    }

    private fun wake(context: Context): PendingIntent = PendingIntent.getBroadcast(context, 0, Intent(context, ReminderReceiver::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    /** For Code Red. */
    fun wipe(context: Context) {
        context.getSystemService(AlarmManager::class.java).cancel(wake(context))
        context.getSharedPreferences(SETTINGS, Context.MODE_PRIVATE).edit { remove(LOOKED) }
        val shown = context.getSystemService(NotificationManager::class.java)
        for (one in shown.activeNotifications.orEmpty()) if (one.id == NOTIFICATION) shown.cancel(one.tag, one.id)
    }
}

/** Is woken by the alarm, and by Android after a restart, an update of the app or a change of the clock, which all lose the alarm or move it. */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val result: PendingResult? = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                Reminders.look(context.applicationContext)
            } finally {
                result?.finish()
            }
        }
    }
}
