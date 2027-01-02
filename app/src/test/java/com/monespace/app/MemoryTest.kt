package com.monespace.app

import android.app.Application
import android.content.Intent
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.flow
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w1280dp-h800dp-land-mdpi")
class MemoryTest {
    @get:Rule val rule = createEmptyComposeRule()
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val files = SheetFiles(File(app.filesDir, "cours"))
    private val memory = MemoryFiles(app.filesDir)

    private val hands = Sheet(
        "h", "Character Art School", "Hands",
        text = "The palm of the hand is a simple box. You start with the box and then add the fingers as cylinders.",
    )
    private val gesture = Sheet(
        "g", "Character Art School", "Gesture",
        text = "The main idea is to let go of perfect lines. You find the movement of the body and stay rough.",
        summary = "Cherche d'abord le mouvement du corps, avec des traits bruts.",
    )
    private val shadow = Sheet("s", "Character Art School", "Light and shade", text = "The shading follows the light. You keep it simple.")
    private val all = listOf(gesture, shadow, hands)

    private fun first(question: String, before: String = "") = Search.find(all, question, before).firstOrNull()?.sheet?.id

    @After fun reset() { AssistantActivity.brainFactory = null }

    @Test fun `une question en francais retrouve la lecon en anglais`() {
        assertEquals("h", first("Comment simplifier une main ?"))
        assertEquals("h", first("Comment dessiner les doigts ?"))
        assertEquals("s", first("Où placer les ombres ?"))
        assertEquals("g", first("Comment trouver le mouvement ?"))
        assertEquals("h", first("How do I draw hands?"))
        // « main idea » en anglais ne parle pas de la main.
        assertFalse(Search.find(all, "les mains").any { it.sheet.id == "g" })
    }

    @Test fun `hors sujet, rien n'est trouve, et la suite d'une question est comprise`() {
        assertNull(first("Quelle est la recette des crêpes ?"))
        assertNull(first("Comment faire ?"))
        assertEquals("h", first("Et pour les plus simples ?", "Comment dessiner les doigts ?"))
        val long = List(40) { Sheet("$it", text = "The hand is a box. ".repeat(300)) }
        assertTrue(Search.find(long, "la main").sumOf { it.text.length } <= 4_200)
    }

    @Test fun `la memoire vide n'ajoute rien, et tout est relu`() {
        assertEquals("", Memory().prompt())
        val value = Memory("Débutant", "Mangaka", style = "Court")
        memory.save(value)
        memory.saveRework(listOf("Mains trop petites"))
        assertEquals(value.copy(rework = listOf("Mains trop petites")), memory.load())
        assertTrue("Mains trop petites" in memory.load().prompt())
    }

    @Test fun `poser une question cite la fiche et tient compte de la memoire`() {
        all.forEach(files::save)
        memory.saveRework(listOf("Doigts trop raides"))
        val asked = mutableListOf<Triple<String, List<Line>, String>>()
        AssistantActivity.brainFactory = {
            object : Brain {
                override fun reply(instructions: String, history: List<Line>, message: String) = flow {
                    asked += Triple(instructions, history, message)
                    emit("Pars d'une boîte pour la paume ")
                    emit("[1], puis ajoute les doigts [9].")
                }
                override suspend fun close() = Unit
            }
        }
        ModelFile(app).file.writeText("x")
        val intent = Intent(app, CoursesActivity::class.java)
        ActivityScenario.launch<CoursesActivity>(intent).use { scenario ->
            rule.onNodeWithText("Ma mémoire").performClick()
            rule.onNodeWithText("Mon objectif").performTextInput("Devenir mangaka")
            rule.onNodeWithText("Comment me répondre").performTextInput("Avec un exemple")
            rule.onNodeWithText("Doigts trop raides").assertExists()
            rule.waitForIdle()
            scenario.onActivity { it.shot("memoire") }
            rule.onNodeWithText("Mes cours").performClick()
            rule.onNodeWithText("Poser une question").performClick()
            rule.onNode(hasSetTextAction()).performTextInput("Comment simplifier une main ?")
            rule.onNodeWithText("Demander").performClick()
            rule.waitUntil(5_000) { rule.onAllNodesWithText("Fiche : Hands").fetchSemanticsNodes().isNotEmpty() }
            rule.onNodeWithText("Pars d'une boîte pour la paume (Hands), puis ajoute les doigts.").assertExists()
            rule.onNode(hasSetTextAction()).performTextInput("La recette des crêpes ?")
            rule.waitForIdle()
            scenario.onActivity { it.shot("question_cours") }
            rule.onNodeWithText("Fiche : Hands").performClick()
            rule.onNodeWithText("Supprimer").assertExists()
        }
        assertEquals(1, asked.size)
        assertTrue("Devenir mangaka" in asked[0].first && "Doigts trop raides" in asked[0].first)
        assertTrue("[1] Hands" in asked[0].third)
        assertEquals(listOf("h"), memory.answers().single().sheets)

        // La mémoire sert aussi à l'assistant des mangas.
        ActivityScenario.launch<AssistantActivity>(AssistantActivity.intent(app, Manga("m"), "")).use {
            rule.onNodeWithText("Critique").performClick()
            rule.waitForIdle()
        }
        assertTrue("Devenir mangaka" in asked[1].first)

        ActivityScenario.launch<CoursesActivity>(intent).use {
            rule.onNodeWithText("Ma mémoire").performClick()
            rule.onNodeWithText("Devenir mangaka").assertExists()
            rule.onNodeWithText("Tout effacer").performClick()
            rule.onNodeWithText("Annuler").performClick()
            rule.onNodeWithText("Devenir mangaka").assertExists()
            rule.onNodeWithText("Tout effacer").performClick()
            rule.onNodeWithText("Effacer").performClick()
        }
        assertEquals(Memory(rework = listOf("Doigts trop raides")), memory.load())
    }
}
