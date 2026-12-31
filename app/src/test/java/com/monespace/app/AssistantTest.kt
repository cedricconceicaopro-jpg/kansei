package com.monespace.app

import android.app.Application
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
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w1024dp-h640dp-land-mdpi")
class AssistantTest {
    @get:Rule val rule = createEmptyComposeRule()
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val manga = Manga("a", answers = mapOf("hero" to "Kenji", "title" to "Le mensonge"))

    private class FakeBrain(private val answer: suspend (String) -> Flow<String>) : Brain {
        val calls = mutableListOf<Triple<String, List<Line>, String>>()
        var closed = 0
        override fun reply(instructions: String, history: List<Line>, message: String) = flow {
            calls += Triple(instructions, history, message)
            answer(message).collect { emit(it) }
        }
        override suspend fun close() { closed++ }
    }

    private fun open(brain: Brain, draft: String = "", withModel: Boolean = true): ActivityScenario<AssistantActivity> {
        AssistantActivity.brainFactory = { brain }
        if (withModel) ModelFile(app).file.writeText("x")
        return ActivityScenario.launch(AssistantActivity.intent(app, manga, draft))
    }

    @After fun reset() { AssistantActivity.brainFactory = null }

    @Test fun `une demande recoit une reponse, gardee pour la prochaine fois`() {
        val brain = FakeBrain { flow { emit("Pourquoi **Kenji** "); emit("ment-il ?") } }
        open(brain).use {
            rule.onNodeWithText("Corrige").assertIsNotEnabled()
            rule.onNodeWithText("Pose-moi des questions").performClick()
            rule.onNodeWithText("Pourquoi Kenji ment-il ?").assertExists()
            rule.onNode(hasSetTextAction()).performTextInput("il a pas vu")
            rule.onNodeWithText("Corrige").performClick()
            rule.waitForIdle()
            it.onActivity { a -> a.shot("assistant") }
        }
        assertTrue("Kenji" in brain.calls[0].first)
        assertTrue(brain.calls[0].second.isEmpty())
        assertEquals(2, brain.calls[1].second.size)
        assertTrue(brain.calls[1].third.endsWith("il a pas vu"))
        assertTrue("fermer l'écran libère la mémoire", brain.closed > 0)

        open(brain).use { assertTrue(rule.onAllNodesWithText("Pourquoi Kenji ment-il ?").fetchSemanticsNodes().isNotEmpty()) }
    }

    @Test fun `arreter garde le debut de la reponse`() {
        open(FakeBrain { flow { emit("Début"); awaitCancellation() } }, draft = "Bonjour").use {
            rule.onNodeWithText("Envoyer").performClick()
            rule.onNodeWithText("Arrêter").performClick()
            rule.onNodeWithText("Début").assertExists()
            rule.onNodeWithText("Envoyer").assertExists()
        }
    }

    @Test fun `une panne est expliquee`() {
        open(FakeBrain { error("mémoire pleine") }).use {
            rule.onNodeWithText("Critique").performClick()
            rule.onNodeWithText("mémoire pleine", substring = true).assertExists()
            rule.onNodeWithText("Critique").assertIsEnabled()
        }
    }

    @Test fun `sans modele, l'ecran propose le telechargement`() {
        open(FakeBrain { flow { } }, withModel = false).use {
            rule.onNodeWithText("Télécharger").assertExists()
        }
    }

    @Test fun `l'historique envoye reste court et commence par l'utilisateur`() {
        val lines = List(20) { Line(it % 2 == 0, "x".repeat(500)) }
        val recent = Mentor.recent(lines)
        assertTrue(recent.sumOf { it.text.length } <= 4_000)
        assertTrue(recent.first().fromUser)
        assertEquals(lines.last(), recent.last())
    }
}
