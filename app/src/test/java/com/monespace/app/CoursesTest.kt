package com.monespace.app

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w1280dp-h800dp-land-mdpi")
class CoursesTest {
    @get:Rule val rule = createEmptyComposeRule()
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val files = SheetFiles(File(app.filesDir, "cours"))
    private val quiz = "Question : Que faut-il lâcher ?\nRéponse : L'envie de dessins parfaits.\n\n" +
        "Question 2 : Comment commencer ?\nRéponse 2 : Par des traits bruts."

    private inner class FakeBrain(var stopAt: Int = -1) : Brain {
        val asked = mutableListOf<String>()
        override fun reply(instructions: String, history: List<Line>, message: String): Flow<String> = flow {
            asked += message
            if (asked.size == stopAt) awaitCancellation()
            emit(
                when {
                    "5 questions" in message -> quiz
                    "exercice pratique" in message -> "Gestes bruts\n1. Trace 10 poses.\nC'est fini quand tu as 10 poses."
                    "la partie" in message -> "Notes ${asked.size}"
                    else -> "**Commence** par des traits bruts."
                },
            )
        }
        override suspend fun close() = Unit
    }

    private fun open(brain: Brain): ActivityScenario<CoursesActivity> {
        AssistantActivity.brainFactory = { brain }
        ModelFile(app).file.writeText("x")
        return ActivityScenario.launch(Intent(app, CoursesActivity::class.java))
    }

    private fun copy(text: String) = app.getSystemService(ClipboardManager::class.java)
        .setPrimaryClip(ClipData.newPlainText("", text))

    @After fun reset() { AssistantActivity.brainFactory = null }

    @Test fun `coller, resumer, quiz et exercice, tout est garde`() {
        open(FakeBrain()).use { scenario ->
            rule.onNodeWithText("Nouvelle fiche").performClick()
            rule.onNodeWithText("Résumer").assertIsNotEnabled()
            rule.onNodeWithText("Coller").performClick()
            rule.onNodeWithText("Rien à coller", substring = true).assertExists()
            copy("Start letting go of trying to make perfect drawings.")
            rule.onNodeWithText("Coller").performClick()
            copy("Be rough.")
            rule.onNodeWithText("Coller").performClick()
            rule.onNodeWithText("Cours").performTextInput("Character Art School")
            rule.onNodeWithText("Leçon").performTextInput("Introduction")
            rule.waitForIdle()
            scenario.onActivity { it.shot("cours_texte") }
            rule.onNodeWithText("Résumer").performClick()
            rule.onNodeWithText("Commence par des traits bruts.").assertExists()
            rule.onNodeWithText("Quiz").performClick()
            rule.onNodeWithText("Faire un quiz").performClick()
            rule.onNodeWithText("L'envie de dessins parfaits.").assertDoesNotExist()
            rule.onAllNodesWithText("Voir la réponse")[0].performClick()
            rule.onNodeWithText("L'envie de dessins parfaits.").assertExists()
            rule.waitForIdle()
            scenario.onActivity { it.shot("cours_quiz") }
            rule.onNodeWithText("Exercice").performClick()
            rule.onNodeWithText("Faire un exercice").performClick()
            rule.onNodeWithText("Gestes bruts", substring = true).assertExists()
            rule.onNodeWithText("Mes cours").performClick()
            rule.onNodeWithText("Résumé, Quiz, Exercice").assertExists()
            rule.waitForIdle()
            scenario.onActivity { it.shot("cours_liste") }
        }
        val saved = files.all().single()
        assertEquals("Start letting go of trying to make perfect drawings.\nBe rough.", saved.text)
        assertEquals("Character Art School", saved.course)
        assertEquals(quiz, saved.quiz)
        open(FakeBrain()).use { rule.onNodeWithText("Introduction").assertExists() }
    }

    @Test fun `un long resume interrompu reprend ou il en etait`() {
        val text = List(1_200) { "phrase $it." }.joinToString(" ")
        val parts = Tutor.split(text)
        assertEquals(3, parts.size)
        assertEquals(text, parts.joinToString(" "))
        files.save(Sheet("a", title = "Longue", text = text))
        val brain = FakeBrain(stopAt = 2)
        open(brain).use {
            rule.onNodeWithText("Longue").performClick()
            rule.onNodeWithText("Résumer").performClick()
            rule.onNodeWithText("Lecture de la partie 2 sur 3").assertExists()
            rule.onNodeWithText("Arrêter").performClick()
            rule.onNodeWithText("interrompu", substring = true).assertExists()
            rule.onNodeWithText("Résumer").performClick()
            rule.onNodeWithText("Commence par des traits bruts.").assertExists()
        }
        // Partie 1, partie 2 coupée, puis 2, 3 et le résumé : la première n'est pas relue.
        assertEquals(5, brain.asked.size)
        assertTrue(brain.asked[2].startsWith("Voici la partie 2 sur 3"))
        assertTrue("Notes 1" in brain.asked[4])
        assertEquals(3, files.all().single().parts.size)
    }

    @Test fun `le plus long texte tient dans la memoire de l'IA`() {
        val parts = Tutor.split("mot ".repeat(Tutor.MAX_TEXT / 4))
        assertTrue(parts.all { it.length <= Tutor.PART })
        val last = Tutor.summary(parts.map { "x".repeat(2_000) })
        // Environ 3 caractères par jeton en français ; 4096 jetons, dont 1024 pour la réponse.
        val full = "x".repeat(Memory.MAX_FIELD)
        val about = Memory(full, full, full, full, List(5) { full }).prompt()
        assertTrue("${last.length}", (last.length + Tutor.instructions.length + about.length) / 3 < 4096 - 1024)
        val found = List(6) { Passage(Sheet("$it", title = "x".repeat(60)), "x".repeat(700)) }
        val ask = Asker.message("x".repeat(Asker.MAX_QUESTION), found, found.map { it.sheet })
        assertTrue((ask.length + 1_200 + Tutor.instructions.length + about.length) / 3 < 4096 - 1024)
        assertTrue((Tutor.notes(parts[0], 0, 9).length + Tutor.instructions.length) / 3 < 4096 - 1024)
        assertEquals(listOf("a".repeat(Tutor.PART), "a"), Tutor.split("a".repeat(Tutor.PART + 1)))
        assertEquals(emptyList<String>(), Sheet("a", text = "x", parts = listOf("n")).write("y").parts)
    }

    @Test fun `un quiz direct, sans resume, lit aussi un long texte`() {
        files.save(Sheet("a", title = "Longue", text = List(1_200) { "phrase $it." }.joinToString(" ")))
        val brain = FakeBrain()
        open(brain).use {
            rule.onNodeWithText("Longue").performClick()
            rule.onNodeWithText("Faire un quiz").performClick()
            rule.onAllNodesWithText("Voir la réponse").assertCountEquals(2)
            rule.onNodeWithText("Résumé").performClick()
            rule.onNodeWithText("Résumer").performClick()
            rule.onNodeWithText("Commence par des traits bruts.").assertExists()
        }
        // 3 lectures, le quiz et le résumé : le texte n'est lu qu'une fois.
        assertEquals(5, brain.asked.size)
        assertTrue("Notes 1" in brain.asked[3])
    }

    @Test fun `un quiz mal presente est montre tel quel`() {
        assertEquals(2, Tutor.items(quiz).size)
        assertEquals("Par des traits bruts.", Tutor.items(quiz)[1].answer)
        assertTrue(Tutor.items("Voici des questions en vrac").isEmpty())
    }

    @Test fun `supprimer demande confirmation, et Udemy s'ouvre depuis la fiche`() {
        files.save(Sheet("a", title = "Test", text = "x"))
        open(FakeBrain()).use {
            rule.onNodeWithText("Test").performClick()
            rule.onNodeWithText("Ouvrir Udemy").performClick()
            assertEquals(UdemyActivity::class.java.name, shadowOf(app).nextStartedActivity.component?.className)
            rule.onNodeWithText("Supprimer").performClick()
            assertEquals(1, files.all().size)
            rule.onNodeWithText("Supprimer la fiche").performClick()
            rule.waitForIdle()
            assertTrue(files.all().isEmpty())
        }
        assertTrue(files.all().isEmpty())
    }
}
