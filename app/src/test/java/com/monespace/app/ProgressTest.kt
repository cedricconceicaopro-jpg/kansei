package com.monespace.app

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class ProgressTest {
    private val list = Program.exercises

    @Test fun `le programme est valide`() {
        assertEquals(list.size, list.map { it.id }.toSet().size)
        assertTrue(list.all { it.steps.size >= 3 && it.minutes > 0 })
    }

    @Test fun `chaque exercice d'observation a ses images et sa lecon`() {
        val guided = Program.construction.filter { it.id != "mosha1" }
        assertTrue(guided.all { Guides[it]?.video?.id?.length == 11 })
        assertNull(Guides[Program.manga[0]])
    }

    @Test fun `impossible de finir avant d'avoir tout coche`() {
        val p = Progress().let { it.update(it.attempt(Part.MANGA)!!.toggle(0)) }
        assertFalse(p.attempt(Part.MANGA)!!.canFinish)
        assertEquals(p, p.finish(Part.MANGA))
    }

    @Test fun `finir avance un parcours sans toucher l'autre`() {
        val (first, second) = Program.construction
        val other = Attempt(Program.manga[0], setOf(0), 60)
        val p = Progress().update(other).update(Attempt(first, first.steps.indices.toSet(), 90)).finish(Part.CONSTRUCTION)
        assertEquals(Attempt(second), p.attempt(Part.CONSTRUCTION))
        assertEquals(other, p.attempt(Part.MANGA))
        assertEquals(listOf(first), p.finished)
    }

    @Test fun `tout finir termine les parcours`() {
        val p = Progress(done = list.map { it.id }.toSet())
        assertNull(p.attempt(Part.MANGA))
        assertEquals(p, p.finish(Part.CONSTRUCTION))
        assertEquals(list, p.finished)
    }

    @Test fun `l'echauffement change chaque jour pendant 60 jours`() {
        val start = LocalDate.of(2026, 12, 31)
        assertEquals(60, (0L until 60).map { Warmup.of(start.plusDays(it)).steps }.toSet().size)
    }

    @Test fun `le temps s'additionne avec un plafond`() {
        assertEquals(100, Attempt(list[0], seconds = 40).addDrawing(0, 60_000).seconds)
        assertEquals(0, Attempt(list[0]).addDrawing(5_000, 0).seconds)
        assertEquals(Attempt.MAX_RUN_SECONDS, Attempt(list[0]).addDrawing(0, 36_000_000).seconds)
    }
}
