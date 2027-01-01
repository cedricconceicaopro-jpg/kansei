package com.monespace.app

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import java.time.Duration
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Prévient [MINUTES] minutes avant un blocage. */
object Reminder {
    const val MINUTES = 30L
    private const val CHANNEL = "blocage"
    private const val ID = 30
    private val hour = DateTimeFormatter.ofPattern("HH:mm")

    fun enabled(context: Context) = manager(context).areNotificationsEnabled()

    private fun manager(context: Context) = context.getSystemService(NotificationManager::class.java)

    /** Affiche le rappel s'il est l'heure, et prépare le suivant. À appeler souvent, sans risque de doublon. */
    fun update(context: Context, now: LocalDateTime = LocalDateTime.now()) {
        val store = Store(context)
        val schedule = store.schedule
        val next = schedule.next(now)
        if (next == null || now < next.start.minusMinutes(MINUTES) || schedule.active(now) != null) {
            // Plus rien à annoncer : blocage commencé, déplacé ou supprimé.
            manager(context).cancel(ID)
            store.reminded = null
        } else if (store.reminded != next.start.toString() && enabled(context)) {
            store.reminded = next.start.toString()
            show(context, next, now)
        }
        plan(context, due(schedule, now))
    }

    /** Prochain moment où il faudra prévenir, après [now]. */
    fun due(schedule: Schedule, now: LocalDateTime): LocalDateTime? =
        generateSequence(schedule.next(now)) { schedule.next(it.start) }.take(20)
            .map { it.start.minusMinutes(MINUTES) }.firstOrNull { it > now }

    /** Réveille Kansei même si l'écran est éteint. */
    private fun plan(context: Context, at: LocalDateTime?) {
        val alarms = context.getSystemService(AlarmManager::class.java)
        val intent = PendingIntent.getBroadcast(
            context, 0, Intent(context, ReminderReceiver::class.java), PendingIntent.FLAG_IMMUTABLE,
        )
        if (at == null) alarms.cancel(intent)
        else alarms.setAndAllowWhileIdle(
            AlarmManager.RTC_WAKEUP, at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(), intent,
        )
    }

    private fun show(context: Context, session: Session, now: LocalDateTime) {
        val left = Duration.between(now, session.start)
        // 29 min 40 s se lit « 30 min ».
        val minutes = (left.seconds + 59) / 60
        manager(context).createNotificationChannel(
            NotificationChannel(CHANNEL, "Avant un blocage", NotificationManager.IMPORTANCE_HIGH),
        )
        val open = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE,
        )
        manager(context).notify(
            ID,
            Notification.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_monochrome)
                .setContentTitle("Blocage dans $minutes min")
                .setContentText("De ${session.start.format(hour)} à ${session.end.format(hour)}. Termine ce que tu fais et prépare ton dessin.")
                .setContentIntent(open)
                .setAutoCancel(true)
                .setTimeoutAfter(left.toMillis())
                .build(),
        )
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = Reminder.update(context)
}
