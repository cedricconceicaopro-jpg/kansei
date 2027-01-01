package com.monespace.app

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

data class Line(val fromUser: Boolean, val text: String)

/** Le modèle d'IA, séparé de l'écran pour pouvoir le remplacer dans les tests. */
interface Brain {
    /** Émet la réponse par morceaux. Charge le modèle si besoin. */
    fun reply(instructions: String, history: List<Line>, message: String): Flow<String>
    suspend fun close()
}

/** Une demande toute prête. [needsText] : elle porte sur le texte écrit par l'utilisateur. */
data class Request(val label: String, val prompt: String, val needsText: Boolean = false)

object Mentor {
    const val MAX_INPUT = 2_000
    private const val MAX_STORY = 4_000
    private const val MAX_HISTORY = 3_000

    val requests = listOf(
        Request("Pose-moi des questions", "Pose-moi 3 questions pour améliorer mon histoire."),
        Request("Critique", "Critique mon histoire : un point fort, un point faible, et un conseil pour l'améliorer."),
        Request("Idées", "Propose-moi 3 pistes différentes pour la suite de mon histoire, en une phrase chacune."),
        Request(
            "Dialogues",
            "Réécris cette réplique en 3 versions, avec des mots différents à chaque fois, en respectant le " +
                "caractère de mon personnage. Pour chaque version, donne la réplique entre guillemets, " +
                "le ton de la voix et l'expression du visage. Réponds directement, sans me demander de précision. Réplique :",
            needsText = true,
        ),
        Request(
            "Corrige",
            "Corrige les fautes de ce texte sans changer son style, puis explique chaque correction. Texte :",
            needsText = true,
        ),
    )

    fun instructions(story: String) = """
        Tu es l'assistant d'un débutant qui apprend à créer des mangas. Tu le tutoies et tu réponds en français simple.
        Tu l'aides à trouver ses propres idées : tu questionnes, tu proposes plusieurs pistes, tu critiques avec franchise et bienveillance.
        Tu n'écris jamais l'histoire entière à sa place.
        Tes réponses sont courtes : 150 mots au maximum, sauf pour une correction. Tu écris sans mise en forme Markdown.
        Tu t'appuies seulement sur la fiche ci-dessous. S'il manque une information, tu la demandes au lieu de l'inventer.

        Fiche du manga :
    """.trimIndent() + "\n" + story.take(MAX_STORY)

    fun story(manga: Manga): String = storyQuestions.joinToString("\n") { q ->
        "${q.title} ${manga.answers[q.id].orEmpty().ifBlank { "(pas encore de réponse)" }}"
    } + if (manga.pages.isEmpty()) "" else "\nLongueur : ${manga.pages.size} page(s)."

    /** Garde les derniers échanges : la mémoire de travail du modèle est limitée. */
    fun recent(lines: List<Line>): List<Line> {
        var size = 0
        return lines.takeLastWhile { size += it.text.length; size <= MAX_HISTORY }
            .dropWhile { !it.fromUser }
    }

    fun clean(text: String) = text.replace("**", "").trim()

    fun toJson(lines: List<Line>): String =
        JSONArray(lines.map { JSONObject().put("u", it.fromUser).put("t", it.text) }).toString()

    fun fromJson(text: String): List<Line> {
        val array = JSONArray(text)
        return List(array.length()) { array.getJSONObject(it).run { Line(getBoolean("u"), getString("t")) } }
    }
}

data class ChatState(
    val lines: List<Line> = emptyList(),
    /** Réponse en cours d'écriture ; null si l'IA ne travaille pas. */
    val writing: String? = null,
    val error: String? = null,
)

/** Conversation avec l'IA. Chaque échange fini est enregistré par [save]. */
class Chat(
    private val brain: Brain,
    private val scope: CoroutineScope,
    private val instructions: String,
    saved: List<Line>,
    private val save: (List<Line>) -> Unit,
) {
    private val mutable = MutableStateFlow(ChatState(saved))
    val state: StateFlow<ChatState> = mutable
    private var job: Job? = null

    fun send(message: String) {
        if (state.value.writing != null || message.isBlank()) return
        val history = Mentor.recent(state.value.lines)
        mutable.update { ChatState(it.lines + Line(true, message), writing = "") }
        job = scope.launch {
            var error: String? = null
            try {
                brain.reply(instructions, history, message).collect { piece ->
                    mutable.update { it.copy(writing = it.writing.orEmpty() + piece) }
                }
                if (state.value.writing.isNullOrBlank()) error = "L'IA n'a rien répondu. Réessaie."
            } catch (e: CancellationException) {
                throw e
            } catch (e: AiRefusal) {
                mutable.update { it.copy(writing = "") }
                error = e.message
            } catch (e: Exception) {
                error = "L'IA a rencontré un problème : ${e.message ?: e.javaClass.simpleName}"
            } finally {
                // Même arrêtée au milieu, la réponse déjà écrite est gardée.
                val text = Mentor.clean(state.value.writing.orEmpty())
                mutable.update {
                    ChatState(if (text.isEmpty()) it.lines else it.lines + Line(false, text), null, error)
                }
                save(state.value.lines)
            }
        }
    }

    fun stop() {
        job?.cancel()
    }

    fun clear() {
        if (state.value.writing != null) return
        mutable.value = ChatState()
        save(emptyList())
    }

    /** Libère la mémoire pour l'appli de dessin. L'IA se rechargera à la prochaine demande. */
    fun release() {
        stop()
        scope.launch { brain.close() }
    }
}
