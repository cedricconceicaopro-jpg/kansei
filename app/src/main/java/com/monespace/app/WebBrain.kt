package com.monespace.app

import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.callbackFlow
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Partie commune aux services joints sans bibliothèque : envoyer la demande, puis lire la réponse au fil de l'eau. */
abstract class WebBrain(private val who: AiProvider, protected val model: AiModel, private val home: String) : OnlineBrain {
    protected abstract val auth: Pair<String, String>
    protected abstract val askPath: String
    protected abstract val checkPath: String
    protected abstract fun body(instructions: String, history: List<Line>, message: String): JSONObject

    /** Lit un morceau. Renvoie vrai quand la réponse est complète. */
    protected abstract fun read(event: JSONObject, emit: (String) -> Unit): Boolean

    private fun request(path: String) = Request.Builder().url((baseUrl ?: home) + path).header(auth.first, auth.second)

    override fun reply(instructions: String, history: List<Line>, message: String): Flow<String> = callbackFlow {
        val content = body(instructions, history, message).toString().toRequestBody("application/json".toMediaType())
        val call = client.newCall(request(askPath).post(content).build())
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                close(offline(e))
            }

            override fun onResponse(call: Call, response: Response) {
                val problem = try {
                    response.use {
                        if (!it.isSuccessful) throw refused(it)
                        var done = false
                        val source = it.body!!.source()
                        while (!done) {
                            val line = source.readUtf8Line() ?: break
                            val data = line.takeIf { l -> l.startsWith("data:") }?.drop(5)?.trim() ?: continue
                            if (data.startsWith("{")) done = read(JSONObject(data)) { piece -> trySend(piece) }
                        }
                        if (done) null else AiProblem("La réponse de ${who.label} a été interrompue. Réessaie.")
                    }
                } catch (e: AiProblem) {
                    e
                } catch (e: IOException) {
                    offline(e)
                } catch (e: JSONException) {
                    AiProblem("La réponse de ${who.label} n'a pas pu être lue.", e)
                }
                close(problem)
            }
        })
        // « Arrêter » coupe la réponse : inutile de payer la suite.
        awaitClose { call.cancel() }
    }.buffer(Channel.UNLIMITED)

    override fun check() {
        try {
            client.newCall(request(checkPath).build()).execute().use { if (!it.isSuccessful) throw refused(it) }
        } catch (e: AiProblem) {
            throw e
        } catch (e: IOException) {
            throw offline(e)
        }
    }

    private fun offline(e: IOException) = AiProblem("Impossible de joindre ${who.label}. Vérifie ta connexion Internet.", e)

    private fun refused(response: Response): AiProblem {
        val error = runCatching { JSONObject(response.body!!.string()).getJSONObject("error") }.getOrNull()
        return problem(response.code, error)
    }

    protected fun problem(code: Int, error: JSONObject?): AiProblem {
        val detail = error?.optString("message").orEmpty()
        val all = error?.toString().orEmpty()
        return AiProblem(
            when {
                code == 401 -> "${who.label} ne reconnaît pas ta clé. Vérifie-la dans les Réglages."
                code == 402 || "insufficient_quota" in all || "billing" in detail.lowercase() ->
                    "Ton compte ${who.company} n'a plus de crédit, ou la facturation n'y est pas activée."
                code == 403 -> "Ta clé n'a pas le droit d'utiliser ${who.label} ici."
                code == 404 -> "Ta clé ne donne pas accès à ${model.label}. Choisis un autre modèle dans les Réglages."
                code == 429 -> "Tu as atteint la limite de ton compte ${who.company}. Réessaie dans un moment."
                code >= 500 -> "${who.label} est surchargé ou en panne. Réessaie dans un moment."
                else -> "${who.label} a refusé la demande (code $code). ${detail.take(200)}"
            },
        )
    }

    protected fun tooLong() = AiProblem("La réponse était trop longue et a été coupée.")

    companion object {
        /** La réflexion compte aussi : trop bas, la réponse serait coupée. */
        const val MAX_ANSWER = 16_000

        private val client by lazy {
            // Un modèle peut réfléchir longtemps avant d'écrire.
            OkHttpClient.Builder().connectTimeout(20, TimeUnit.SECONDS).readTimeout(3, TimeUnit.MINUTES).build()
        }

        /** Remplace l'adresse du service dans les tests. */
        internal var baseUrl: String? = null
    }
}

class OpenAiBrain(key: String, model: AiModel) : WebBrain(AiProvider.CHATGPT, model, "https://api.openai.com") {
    override val auth = "Authorization" to "Bearer $key"
    override val checkPath = "/v1/models/${model.id}"
    override val askPath = "/v1/responses"

    override fun body(instructions: String, history: List<Line>, message: String): JSONObject = JSONObject()
        .put("model", model.id)
        .put("instructions", instructions)
        .put("input", JSONArray((history + Line(true, message)).map {
            JSONObject().put("role", if (it.fromUser) "user" else "assistant").put("content", it.text)
        }))
        .put("max_output_tokens", MAX_ANSWER)
        // Sans cela, OpenAI garde la conversation pour la retrouver plus tard.
        .put("store", false)
        .put("stream", true)

    override fun read(event: JSONObject, emit: (String) -> Unit): Boolean {
        val response = event.optJSONObject("response")
        when (event.optString("type")) {
            "response.output_text.delta" -> emit(event.getString("delta"))
            "response.refusal.delta" -> throw AiRefusal(AiProvider.CHATGPT)
            "response.completed" -> return true
            "response.incomplete" ->
                throw if (response?.optJSONObject("incomplete_details")?.optString("reason") == "content_filter") AiRefusal(AiProvider.CHATGPT)
                else tooLong()
            "response.failed" -> throw failed(response?.optJSONObject("error"))
            "error" -> throw failed(event.optJSONObject("error") ?: event)
        }
        return false
    }

    private fun failed(error: JSONObject?) = problem(if (error?.optString("code") == "rate_limit_exceeded") 429 else 500, error)
}
