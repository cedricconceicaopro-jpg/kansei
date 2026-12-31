package com.monespace.app

import android.app.Application
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w1280dp-h1500dp-mdpi")
class WebBrainTest {
    @get:Rule val rule = createEmptyComposeRule()
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val server = MockWebServer()
    private val realVault = AiSettings.vault

    @Before fun start() {
        server.start()
        WebBrain.baseUrl = server.url("/").toString().trimEnd('/')
        AiSettings.vault = object : Vault {
            override fun lock(text: String) = "x" + text.reversed()
            override fun unlock(locked: String) = locked.drop(1).reversed()
        }
    }

    @After fun stop() {
        WebBrain.baseUrl = null
        AiSettings.vault = realVault
        server.shutdown()
    }

    private fun stream(vararg data: String) = MockResponse().setHeader("content-type", "text/event-stream")
        .setBody(data.joinToString("") { "event: x\ndata: $it\n\n" })
    private fun gpt(text: String) = """{"type":"response.output_text.delta","delta":"$text"}"""
    private val gptEnd = """{"type":"response.completed","response":{}}"""

    private fun ask(who: AiProvider, response: MockResponse): List<String> {
        server.enqueue(response)
        return runBlocking(Dispatchers.IO) {
            withTimeout(20_000) { who.brain("cle", who.models.first()).reply("Consignes", listOf(Line(true, "A"), Line(false, "B")), "C").toList() }
        }
    }
    private fun problem(who: AiProvider, response: MockResponse) = assertThrows(AiProblem::class.java) { ask(who, response) }

    @Test fun `ChatGPT recoit toute la conversation et repond`() {
        assertEquals(listOf("Bon", "jour"), ask(AiProvider.CHATGPT, stream("""{"type":"response.created","response":{}}""", gpt("Bon"), gpt("jour"), gptEnd)))
        val sent = server.takeRequest()
        assertEquals("/v1/responses", sent.path)
        assertEquals("Bearer cle", sent.getHeader("Authorization"))
        val body = JSONObject(sent.body.readUtf8())
        assertFalse(body.getBoolean("store"))
        assertEquals("Consignes", body.getString("instructions"))
        assertEquals(listOf("user", "assistant", "user"), List(3) { body.getJSONArray("input").getJSONObject(it).getString("role") })
    }

    @Test fun `chaque probleme est explique`() {
        fun failure(code: Int, error: String) = MockResponse().setResponseCode(code).setBody("""{"error":$error}""")
        val o = AiProvider.CHATGPT
        assertTrue("ChatGPT ne reconnaît pas" in problem(o, failure(401, """{"message":"x"}""")).message!!)
        assertTrue("limite" in problem(o, failure(429, """{"message":"x"}""")).message!!)
        assertTrue("interrompue" in problem(o, stream(gpt("Déb"))).message!!)
        assertTrue("crédit" in problem(o, failure(429, """{"message":"x","code":"insufficient_quota"}""")).message!!)
        assertTrue(problem(o, stream("""{"type":"response.refusal.delta","delta":"Non"}""")) is AiRefusal)
        assertTrue("coupée" in problem(o, stream("""{"type":"response.incomplete","response":{"incomplete_details":{"reason":"max_output_tokens"}}}""")).message!!)
        assertTrue("panne" in problem(o, stream("""{"type":"error","code":"server_error","message":"x"}""")).message!!)
    }

    @Test fun `arreter n'attend pas le reseau`() {
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
        val start = System.nanoTime()
        runBlocking(Dispatchers.IO) {
            runCatching { withTimeout(1_000) { AiProvider.CHATGPT.brain("cle", AiProvider.CHATGPT.models.first()).reply("", emptyList(), "C").first() } }
        }
        assertTrue((System.nanoTime() - start) / 1_000_000_000 < 5)
    }

    @Test fun `la cle Claude de la version precedente est gardee`() {
        File(app.filesDir, AiSettings.FILE).writeText("""{"online":true,"model":"HAIKU","key":"xabc"}""")
        val choice = AiSettings(app).load()
        assertEquals(AiProvider.CLAUDE, choice.provider)
        assertEquals("claude-haiku-5-5", choice.model(AiProvider.CLAUDE).id)
        assertEquals("xabc", choice.keys[AiProvider.CLAUDE])
        AiSettings(app).save(choice)
        assertEquals(choice, AiSettings(app).load())
    }

    @Test fun `un service retire laisse la place a l'IA locale`() {
        File(app.filesDir, AiSettings.FILE).writeText("""{"provider":"GEMINI","keys":{"GEMINI":"x1","CHATGPT":"x2"},"models":{"GEMINI":"a"}}""")
        val choice = AiSettings(app).load()
        assertNull(choice.provider)
        assertEquals(mapOf(AiProvider.CHATGPT to "x2"), choice.keys)
    }

    @Test fun `la cle ChatGPT se verifie et se supprime`() {
        val settings = AiSettings(app)
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            rule.onNodeWithContentDescription("Réglages").performClick()
            rule.onNodeWithText("Gemini").assertDoesNotExist()
            rule.onNodeWithText("ChatGPT").performScrollTo().performClick()
            assertNull("regarder ne change rien", settings.load().provider)
            server.enqueue(MockResponse().setBody("{}"))
            rule.onNode(hasSetTextAction()).performScrollTo().performTextInput("cle2")
            rule.waitForIdle()
            scenario.onActivity { it.shot("reglages_chatgpt") }
            rule.onNodeWithText("Vérifier et activer").performScrollTo().performClick()
            rule.waitUntil(10_000) { rule.onAllNodesWithText("ChatGPT est activé.").fetchSemanticsNodes().isNotEmpty() }
            assertEquals(AiProvider.CHATGPT, settings.load().provider)
            rule.onNodeWithText("Supprimer la clé").performScrollTo().performClick()
            assertTrue(settings.load().keys.isEmpty())
            rule.onNodeWithText("IA locale").performScrollTo().performClick()
            assertNull(settings.load().provider)
        }
        assertEquals("/v1/models/gpt-6.1-terra", server.takeRequest().path)
    }
}
