package com.monespace.app

import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

@RunWith(RobolectricTestRunner::class)
class ScheduleTest {
    private val monday = LocalDate.of(2027, 1, 4)
    private fun t(h: Int, m: Int = 0) = LocalTime.of(h, m)
    private fun at(day: Int, h: Int, m: Int = 0): LocalDateTime = monday.plusDays(day.toLong()).atTime(h, m)
    private val evening = Slot("a", t(18), t(19, 30), setOf(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY))

    @Test fun `sans seance, aucun blocage`() {
        assertNull(Schedule().active(at(0, 18)))
        assertNull(Schedule().next(at(0, 18)))
        assertNull(Schedule(listOf(evening.copy(enabled = false))).active(at(0, 18)))
    }

    @Test fun `commence et finit a l'heure pile, les bons jours`() {
        val s = Schedule(listOf(evening))
        assertNull(s.active(at(0, 17, 59)))
        assertEquals(Session(at(0, 18), at(0, 19, 30)), s.active(at(0, 18)))
        assertNotNull(s.active(at(0, 19, 29)))
        assertNull(s.active(at(0, 19, 30)))
        assertNull(s.active(at(1, 18)))
        assertEquals(at(2, 18), s.next(at(0, 18))?.start)
        assertEquals(at(7, 18), s.next(at(2, 20))?.start)
    }

    @Test fun `une seance peut passer minuit`() {
        val s = Schedule(listOf(Slot("n", t(23), t(1), setOf(DayOfWeek.SUNDAY))))
        assertNotNull(s.active(at(6, 23, 30)))
        assertNotNull(s.active(at(7, 0, 30)))
        assertNotNull(s.active(at(0, 0, 30)))
        assertNull(s.active(at(0, 1)))
        assertNull(s.active(at(0, 23, 30)))
    }

    @Test fun `une seance unique n'a lieu qu'une fois puis disparait`() {
        val s = Schedule(listOf(Slot("u", t(9), t(10), date = monday), evening))
        assertNotNull(s.active(at(0, 9)))
        assertNull(s.active(at(7, 9)))
        assertEquals(2, s.clean(at(0, 9, 59)).slots.size)
        assertEquals(listOf(evening), s.clean(at(0, 10)).slots)
    }

    @Test fun `deux seances qui se chevauchent, la plus longue gagne`() {
        val s = Schedule(listOf(evening, evening.copy(id = "b", start = t(19), end = t(20))))
        assertEquals(at(0, 20), s.active(at(0, 19, 10))?.end)
    }

    @Test fun `une duree nulle ou trop longue est refusee`() {
        assertFalse(evening.copy(end = t(18)).valid)
        assertTrue(evening.copy(start = t(8), end = t(20)).valid)
        assertFalse(evening.copy(start = t(8), end = t(20, 1)).valid)
        assertNull(Schedule(listOf(evening.copy(start = t(8), end = t(20, 1)))).active(at(0, 9)))
    }

    @Test fun `le programme est garde tel quel`() {
        val s = Schedule(listOf(evening, Slot("u", t(9), t(10), date = monday, enabled = false)))
        assertEquals(s, Schedule.fromJson(s.toJson()))
    }

    @Test fun `l'accueil annonce la seance`() {
        val now = at(0, 17)
        val s = Schedule(listOf(evening))
        assertEquals("Aucun blocage programmé", blockStatus(null, null, now))
        assertEquals("Prochain blocage : aujourd'hui à 18:00", blockStatus(null, s.next(now), now))
        assertEquals("Blocage en cours jusqu'à 19:30", blockStatus(s.active(at(0, 18)), null, at(0, 18)))
        assertEquals("Blocage en cours jusqu'à demain 01:00", blockStatus(Session(at(0, 23), at(1, 1)), null, at(0, 23)))
    }

    @Test fun `les poses defilent, se mettent en pause et s'arretent`() {
        var run = GestureRun(2, 30).tick(29_900)
        assertEquals(0, run.index)
        assertEquals(run.toggle(), run.toggle().tick(5_000))
        run = run.tick(100)
        assertEquals(GestureRun(2, 30, 1), run)
        run = run.tick(30_000)
        assertTrue(run.done)
        assertEquals(run, run.tick(1_000).next())
    }
}
