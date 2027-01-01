package com.monespace.app

import android.app.AlarmManager
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.DayOfWeek
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ReminderTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val notifications = shadowOf(app.getSystemService(NotificationManager::class.java))
    private val alarms = shadowOf(app.getSystemService(AlarmManager::class.java))

    // Vendredi, blocage de 19 h à 21 h.
    private val day = LocalDateTime.of(2027, 1, 1, 0, 0)
    private val evening = Slot("a", LocalTime.of(19, 0), LocalTime.of(21, 0), DayOfWeek.entries.toSet())
    private fun at(hour: Int, minute: Int) = day.withHour(hour).withMinute(minute)
    private fun titles() = notifications.allNotifications.map { it.extras.getCharSequence(Notification.EXTRA_TITLE).toString() }
    private fun alarm() = alarms.peekNextScheduledAlarm()?.triggerAtMs
        ?.let { java.time.Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalDateTime() }

    @Test fun `previent une seule fois, 30 minutes avant`() {
        Store(app).schedule = Schedule(listOf(evening))
        Reminder.update(app, at(18, 29))
        assertTrue(titles().isEmpty())
        assertEquals(at(18, 30), alarm())
        Reminder.update(app, at(18, 30))
        assertEquals(listOf("Blocage dans 30 min"), titles())
        // Fermée par l'utilisateur, elle ne revient pas.
        notifications.allNotifications
        app.getSystemService(NotificationManager::class.java).cancelAll()
        Reminder.update(app, at(18, 31))
        assertTrue(titles().isEmpty())
        // Le rappel du lendemain est déjà prêt.
        assertEquals(at(18, 30).plusDays(1), alarm())
        Reminder.update(app, at(19, 0))
        assertTrue(titles().isEmpty())
        Reminder.update(app, at(18, 30).plusDays(1))
        assertEquals(1, titles().size)
    }

    @Test fun `seance ajoutee tard, puis supprimee`() {
        Store(app).schedule = Schedule(listOf(evening))
        Reminder.update(app, at(18, 48).plusSeconds(20))
        assertEquals(listOf("Blocage dans 12 min"), titles())
        Store(app).schedule = Schedule()
        Reminder.update(app, at(18, 49))
        assertTrue(titles().isEmpty())
        assertNull(alarm())
    }

    @Test fun `rien pendant un blocage`() {
        Store(app).schedule = Schedule(listOf(evening, evening.copy(id = "b", start = LocalTime.of(20, 50), end = LocalTime.of(22, 0))))
        Reminder.update(app, at(20, 30))
        assertTrue(titles().isEmpty())
    }
}
