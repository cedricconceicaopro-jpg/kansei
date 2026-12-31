package com.monespace.app

import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LibraryTest {
    private val story = storyQuestions.associate { it.id to "x" }
    private val two = Library(listOf(Manga("a", answers = story), Manga("b", answers = story)))

    @Test fun `un seul manga en cours`() {
        val lib = two.start("a", 4).start("b", 1)
        assertEquals("a", lib.current?.id)
        assertEquals(listOf("b"), lib.ideas.map { it.id })
    }

    @Test fun `une histoire incomplete ne commence pas`() {
        assertNull(Library(listOf(Manga("a"))).start("a", 1).current)
    }

    @Test fun `mis de cote, le manga garde ses pages`() {
        val started = two.start("a", 4).let { it.update(it.current!!.movePage(2, 1)) }
        val resumed = started.setAside("a").start("a", 1)
        assertEquals(listOf(0, 0, 1, 0), resumed.current?.pages)
    }

    @Test fun `on finit seulement avec toutes les pages, puis la longueur augmente`() {
        val started = two.start("a", 1)
        assertEquals(started, started.finish("a"))
        val done = started.update(started.current!!.movePage(0, 99)).finish("a")
        assertNull(done.current)
        assertEquals(1, two.advisedLength)
        assertEquals(4, done.advisedLength)
        assertEquals(done, done.delete("a"))
    }

    @Test fun `la prochaine etape fait avancer toutes les pages ensemble`() {
        assertEquals(1, Manga("a", pages = listOf(1, 0, 0)).nextPage)
        assertEquals(0, Manga("a", pages = listOf(1, 1, 1)).nextPage)
        assertNull(Manga("a", pages = listOf(4)).nextPage)
    }

    @Test fun `l'enregistrement garde tout, accents et retours a la ligne compris`() {
        val lib = two.update(Manga("b", answers = mapOf("hero" to "Élo \"dit\"\n起承"))).start("a", 4)
        assertEquals(lib, Library.fromJson(lib.toJson()))
    }
}
