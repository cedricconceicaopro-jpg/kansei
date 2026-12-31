package com.monespace.app

import android.app.Application
import android.content.Intent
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
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w1280dp-h1400dp-mdpi")
class ClaudeTest {
    @get:Rule val rule = createEmptyComposeRule()
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val server = MockWebServer()
    private val settings = AiSettings(app)
    private val realVault = AiSettings.vault

    @Before fun start() {
        server.start()
        ClaudeBrain.baseUrl = server.url("/").toString().trimEnd('/')
        // Le coffre d'Android n'existe pas ici.
        AiSettings.vault = object : Vault {
            override fun lock(text: String) = "x" + text.reversed()
            override fun unlock(locked: String) = locked.drop(1).reversed()
        }
    }

    @After fun stop() {
        ClaudeBrain.baseUrl = null
        AiSettings.vault = realVault
        server.shutdown()
    }

    private fun event(type: String, body: String) = "event: $type\ndata: {\"type\":\"$type\"$body}\n\n"
    private fun stream(vararg pieces: String, stop: String = "end_turn") = MockResponse()
        .setHeader("content-type", "text/event-stream").setBody(
            event("message_start", ""","message":{"id":"m","type":"message","role":"assistant","model":"claude-opus-5-6","content":[],"stop_reason":null,"stop_sequence":null,"usage":{"input_tokens":5,"output_tokens":1}}""") +
                event("content_block_start", ""","index":0,"content_block":{"type":"text","text":""}""") +
                pieces.joinToString("") { event("content_block_delta", ""","index":0,"delta":{"type":"text_delta","text":"$it"}""") } +
                event("content_block_stop", ""","index":0""") +
                event("message_delta", ""","delta":{"stop_reason":"$stop","stop_sequence":null},"usage":{"output_tokens":9}""") +
                event("message_stop", ""),
        )
    private fun failure(code: Int, type: String, message: String) = MockResponse().setResponseCode(code)
        .setHeader("content-type", "application/json").setHeader("x-should-retry", "false")
        .setBody("""{"type":"error","error":{"type":"$type","message":"$message"}}""")
    private val modelInfo = MockResponse().setHeader("content-type", "application/json")
        .setBody("""{"type":"model","id":"claude-opus-5-6","display_name":"x","created_at":"2026-12-01T00:00:00Z"}""")

    private fun ask(model: ClaudeModel = ClaudeModel.OPUS) = runBlocking(Dispatchers.IO) {
        withTimeout(20_000) {
            ClaudeBrain("cle", model).reply("Consignes", listOf(Line(true, "A"), Line(false, "B")), "C").toList()
        }
    }

    @Test fun `la demande est complete et la reponse arrive par morceaux`() {
        server.enqueue(stream("Bon", "jour"))
        assertEquals(listOf("Bon", "jour"), ask())
        val sent = server.takeRequest()
        assertEquals("Bearer cle", sent.getHeader("Authorization"))
        assertTrue("server-side-fallback-2026-07-01" in sent.headers.values("anthropic-beta").joinToString())
        val body = JSONObject(sent.body.readUtf8())
        assertEquals("claude-opus-5-6", body.getString("model"))
        assertEquals("Consignes", body.getString("system"))
        assertEquals("default", body.getString("fallbacks"))
        assertEquals("medium", body.getJSONObject("output_config").getString("effort"))
        assertTrue(body.getBoolean("stream"))
        val messages = body.getJSONArray("messages")
        assertEquals(listOf("user", "assistant", "user"), List(3) { messages.getJSONObject(it).getString("role") })

        server.enqueue(stream("Oui"))
        ask(ClaudeModel.HAIKU)
        assertFalse(JSONObject(server.takeRequest().body.readUtf8()).has("fallbacks"))
    }

    @Test fun `chaque probleme est explique`() {
        fun problem(response: MockResponse): String {
            server.enqueue(response)
            return assertThrows(AiProblem::class.java) { ask() }.message!!
        }
        assertTrue("clé" in problem(failure(401, "authentication_error", "invalid x-api-key")))
        assertTrue("crédit" in problem(failure(400, "invalid_request_error", "Your credit balance is too low")))
        assertTrue("limite" in problem(failure(429, "rate_limit_error", "x")))
        assertTrue("surchargé" in problem(failure(529, "overloaded_error", "x")))
        assertTrue("coupée" in problem(stream("Début", stop = "max_tokens")))
        server.enqueue(stream("Début", stop = "refusal"))
        assertThrows(AiRefusal::class.java) { ask() }
        server.shutdown()
        assertTrue("connexion" in assertThrows(AiProblem::class.java) { ask() }.message!!)
    }

    @Test fun `arreter n'attend pas le reseau`() {
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
        val start = System.nanoTime()
        runBlocking(Dispatchers.IO) {
            runCatching { withTimeout(1_000) { ClaudeBrain("cle", ClaudeModel.OPUS).reply("", emptyList(), "C").first() } }
        }
        assertTrue(TimeUnit.NANOSECONDS.toSeconds(System.nanoTime() - start) < 5)
    }

    @Test fun `on active Claude dans les reglages, puis il repond`() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            rule.onNodeWithContentDescription("Réglages").performClick()
            assertFalse((settings.load().provider != null))
            rule.onNodeWithText("Claude").performScrollTo().performClick()
            rule.waitForIdle()
            assertFalse("choisir ne suffit pas", (settings.load().provider != null))
            rule.onNodeWithText("est envoyé à Anthropic", substring = true).assertExists()

            server.enqueue(failure(401, "authentication_error", "invalid x-api-key"))
            rule.onNodeWithText("Clé API").performScrollTo().performTextInput("mauvaise")
            rule.onNodeWithText("Vérifier et activer").performScrollTo().performClick()
            rule.waitUntil(10_000) { rule.onAllNodesWithText("ne reconnaît pas", substring = true).fetchSemanticsNodes().isNotEmpty() }
            assertTrue(settings.load().keys.isEmpty())
            rule.waitForIdle()
            scenario.onActivity { it.shot("reglages_claude") }

            server.enqueue(modelInfo)
            rule.onNode(hasSetTextAction()).performTextReplacement("ma cle\n")
            rule.onNodeWithText("Vérifier et activer").performScrollTo().performClick()
            rule.waitUntil(10_000) { rule.onAllNodesWithText("Claude est activé.").fetchSemanticsNodes().isNotEmpty() }
            assertTrue((settings.load().provider != null))
        }
        assertFalse("macle" in File(app.filesDir, AiSettings.FILE).readText())
        val saved = ByteArrayOutputStream().also(Backup(app)::write).toByteArray()
        java.util.zip.ZipInputStream(saved.inputStream()).use { zip ->
            generateSequence { zip.nextEntry }.forEach { assertFalse(it.name, "ia.json" in it.name) }
        }

        // Sans l'IA locale, Mes cours répond avec Claude, et le dit.
        assertFalse(ModelFile(app).file.exists())
        SheetFiles(File(app.filesDir, "cours")).save(Sheet("f", title = "Mains", text = "The hand is a box."))
        repeat(2) { server.takeRequest() }
        server.enqueue(stream("Une boîte."))
        ActivityScenario.launch<CoursesActivity>(Intent(app, CoursesActivity::class.java)).use {
            rule.onNodeWithText("Mains").performClick()
            rule.onNodeWithText("Résumer").performClick()
            rule.waitUntil(10_000) { rule.onAllNodesWithText("Une boîte.").fetchSemanticsNodes().isNotEmpty() }
            rule.onNodeWithText("Claude, en ligne", substring = true).assertExists()
        }
        assertEquals("Bearer macle", server.takeRequest().getHeader("Authorization"))

        // Sans la clé, retour à l'IA locale.
        ActivityScenario.launch(MainActivity::class.java).use {
            rule.onNodeWithContentDescription("Réglages").performClick()
            rule.onNodeWithText("Supprimer la clé").performScrollTo().performClick()
        }
        assertEquals(AiChoice(), settings.load())
        assertEquals(ModelState.Absent, ModelFile(app).state())
    }
}
