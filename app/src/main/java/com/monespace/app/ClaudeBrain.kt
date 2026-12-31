package com.monespace.app

import com.anthropic.client.AnthropicClient
import com.anthropic.client.okhttp.AnthropicOkHttpClient
import com.anthropic.errors.AnthropicIoException
import com.anthropic.errors.AnthropicServiceException
import com.anthropic.helpers.BetaMessageAccumulator
import com.anthropic.models.beta.AnthropicBeta
import com.anthropic.models.beta.messages.BetaOutputConfig
import com.anthropic.models.beta.messages.BetaStopReason
import com.anthropic.models.beta.messages.MessageCreateParams
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.IOException

enum class ClaudeModel(val id: String, val label: String, val hint: String, val fallback: Boolean) {
    OPUS("claude-opus-5-6", "Opus 5.6", "Le plus capable des trois, et le plus cher", true),
    SONNET("claude-sonnet-5-6", "Sonnet 5.6", "Un bon équilibre", true),

    /** Pas de modèle de secours prévu par Anthropic pour celui-ci. */
    HAIKU("claude-haiku-5-5", "Haiku 5.5", "Le plus rapide, et de loin le moins cher", false),
}

/** Claude, en ligne, avec la clé de l'utilisateur. */
class ClaudeBrain(private val key: String, private val model: ClaudeModel) : OnlineBrain {
    private fun client(): AnthropicClient =
        AnthropicOkHttpClient.builder().apiKey(key).apply { baseUrl?.let { baseUrl(it) } }.build()

    private fun request(instructions: String, history: List<Line>, message: String) = MessageCreateParams.builder()
        .model(model.id)
        // La réflexion compte aussi : trop bas, la réponse serait coupée.
        .maxTokens(16_000)
        .outputConfig(BetaOutputConfig.builder().effort(BetaOutputConfig.Effort.MEDIUM).build())
        .system(instructions)
        .apply {
            history.forEach { if (it.fromUser) addUserMessage(it.text) else addAssistantMessage(it.text) }
            addUserMessage(message)
            // Si le modèle refuse à tort, Anthropic essaie avec un autre.
            if (model.fallback) {
                fallbacksDefault()
                addBeta(AnthropicBeta.SERVER_SIDE_FALLBACK_2026_07_01)
            }
        }.build()

    override fun reply(instructions: String, history: List<Line>, message: String): Flow<String> = callbackFlow {
        val client = client()
        // Hors de ce flux : « Arrêter » répond tout de suite, même si le réseau est bloqué.
        val job = CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val whole = BetaMessageAccumulator.create()
                client.beta().messages().createStreaming(request(instructions, history, message)).use { response ->
                    for (event in response.stream()) {
                        if (!this@callbackFlow.isActive) return@launch
                        whole.accumulate(event)
                        event.contentBlockDelta().flatMap { it.delta().text() }.ifPresent { trySend(it.text()) }
                    }
                }
                when (whole.message().stopReason().orElse(null)) {
                    BetaStopReason.REFUSAL -> close(AiRefusal(AiProvider.CLAUDE))
                    BetaStopReason.MAX_TOKENS, BetaStopReason.MODEL_CONTEXT_WINDOW_EXCEEDED ->
                        close(AiProblem("La réponse était trop longue et a été coupée."))
                    else -> close()
                }
            } catch (e: Exception) {
                close(explain(e))
            } finally {
                client.close()
            }
        }
        awaitClose {
            job.cancel()
            // Coupe la réponse en cours : inutile de payer la suite.
            CoroutineScope(Dispatchers.IO).launch { runCatching { client.close() } }
        }
    }.buffer(Channel.UNLIMITED)

    /** On demande seulement la fiche du modèle : c'est gratuit. */
    override fun check() {
        val client = client()
        try {
            client.models().retrieve(model.id)
        } catch (e: Exception) {
            throw explain(e)
        } finally {
            client.close()
        }
    }

    private fun explain(e: Exception): AiProblem = when (e) {
        is AiProblem -> e
        is AnthropicServiceException -> {
            val code = e.statusCode()
            val detail = e.apiMessage().orElse("")
            AiProblem(
                when {
                    code == 401 -> "Claude ne reconnaît pas ta clé. Vérifie-la dans les Réglages."
                    code == 402 || "credit balance" in detail -> "Il n'y a plus de crédit sur ton compte Claude Console."
                    code == 403 -> "Ta clé n'a pas le droit d'utiliser Claude ici."
                    code == 404 -> "Ta clé ne donne pas accès à ${model.label}. Choisis un autre modèle dans les Réglages."
                    code == 429 -> "Tu as atteint la limite de ton compte Claude. Réessaie dans un moment."
                    code >= 500 -> "Claude est surchargé ou en panne. Réessaie dans un moment."
                    else -> "Claude a refusé la demande (code $code). $detail"
                },
                e,
            )
        }
        is AnthropicIoException, is IOException -> AiProblem("Impossible de joindre Claude. Vérifie ta connexion Internet.", e)
        else -> AiProblem("La réponse de Claude n'a pas pu être lue.", e)
    }

    companion object {
        /** Remplace l'adresse d'Anthropic dans les tests. */
        internal var baseUrl: String? = null
    }
}
