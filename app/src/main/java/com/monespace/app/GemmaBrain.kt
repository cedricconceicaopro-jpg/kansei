package com.monespace.app

import android.util.Log
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.Message
import com.google.ai.edge.litertlm.SamplerConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.random.Random

/** Gemma 4 E4B, exécuté sur la tablette avec LiteRT-LM. */
class GemmaBrain(private val model: File, private val cache: File) : Brain {
    // Le moteur ne doit jamais être fermé pendant qu'il écrit.
    private val lock = Mutex()
    private var engine: Engine? = null

    override fun reply(instructions: String, history: List<Line>, message: String): Flow<String> = flow {
        lock.withLock {
            val engine = engine ?: load().also { engine = it }
            currentCoroutineContext().ensureActive()
            val config = ConversationConfig(
                systemInstruction = Contents.of(instructions),
                initialMessages = history.map { if (it.fromUser) Message.user(it.text) else Message.model(it.text) },
                // Moins de hasard que le réglage de Google (1.0), qui ajoutait des fautes. Mais sans tirage au hasard, « Idées » répondrait toujours pareil.
                samplerConfig = SamplerConfig(topK = 64, topP = 0.95, temperature = 0.6, seed = Random.nextInt(1, Int.MAX_VALUE)),
            )
            engine.createConversation(config).use { conversation ->
                var finished = false
                try {
                    conversation.sendMessageStream(message, maxOutputToken = MAX_ANSWER_TOKENS)
                        .collect { emit(it.toString()) }
                    finished = true
                } finally {
                    if (!finished) conversation.cancelProcess()
                }
            }
        }
    }.flowOn(Dispatchers.IO)

    private fun load(): Engine = try {
        start(Backend.GPU())
    } catch (e: Exception) {
        Log.w("GemmaBrain", "GPU indisponible, passage au processeur", e)
        start(Backend.CPU())
    }

    private fun start(backend: Backend): Engine {
        val engine = Engine(
            EngineConfig(
                modelPath = model.path,
                backend = backend,
                maxNumTokens = MAX_TOKENS,
                cacheDir = cache.path,
            ),
        )
        try {
            engine.initialize()
        } catch (e: Exception) {
            runCatching { engine.close() }
            throw e
        }
        return engine
    }

    override suspend fun close() = withContext(NonCancellable + Dispatchers.IO) {
        lock.withLock {
            engine?.close()
            engine = null
        }
    }

    private companion object {
        const val MAX_TOKENS = 4096
        const val MAX_ANSWER_TOKENS = 1024
    }
}
