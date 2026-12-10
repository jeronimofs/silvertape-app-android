// SilverTape — https://github.com/jeronimofs/silvertape-app-android
// Copyright 2026 Jerônimo Fagundes da Silva
// Licensed under the PolyForm Noncommercial License 1.0.0
// (see LICENSE). Required Notice: Copyright 2026 Jerônimo Fagundes da Silva.

package br.dev.jeronimo.silvertape.summarization

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

interface LlamaNativeBridge {
    fun isAvailable(): Boolean
    fun loadModel(modelPath: String, nCtx: Int, nThreads: Int): Long
    fun generate(handle: Long, systemPrompt: String, userMessage: String, maxTokens: Int, temperature: Float, seed: Int): String
    fun freeModel(handle: Long)
}

object JniLlamaBridge : LlamaNativeBridge {
    private val loaded: Boolean = runCatching {
        System.loadLibrary("silvertape_llm")
        true
    }.getOrDefault(false)

    override fun isAvailable(): Boolean = loaded

    override fun loadModel(modelPath: String, nCtx: Int, nThreads: Int): Long {
        check(loaded) { "Native library silvertape_llm is not available on this build." }
        return nativeLoadModel(modelPath, nCtx, nThreads)
    }

    override fun generate(
        handle: Long,
        systemPrompt: String,
        userMessage: String,
        maxTokens: Int,
        temperature: Float,
        seed: Int,
    ): String {
        check(loaded) { "Native library silvertape_llm is not available on this build." }
        return nativeGenerate(handle, systemPrompt, userMessage, maxTokens, temperature, seed)
    }

    override fun freeModel(handle: Long) {
        if (loaded && handle != 0L) nativeFreeModel(handle)
    }

    private external fun nativeLoadModel(modelPath: String, nCtx: Int, nThreads: Int): Long
    private external fun nativeGenerate(
        handle: Long,
        systemPrompt: String,
        userMessage: String,
        maxTokens: Int,
        temperature: Float,
        seed: Int,
    ): String
    private external fun nativeFreeModel(handle: Long)
}

/**
 * Self-hosted llama.cpp summarization engine (§6.3).
 * Uses mmap, n_ctx = 4096, Mutex-confined single instance, and explicit unload().
 */
class LlamaCppEngine(
    private val modelFile: File,
    private val bridge: LlamaNativeBridge = JniLlamaBridge,
    private val nThreads: Int = (Runtime.getRuntime().availableProcessors() / 2).coerceIn(2, 6),
    private val temperature: Float = 0.3f,
    private val maxTokens: Int = 160,
    private val seed: Int = 42,
) : SummarizationEngine {
    override val id: EngineId = EngineId.LLAMA_CPP
    override val contextTokenBudget: Int = 4096

    private val mutex = Mutex()
    private var nativeHandle: Long = 0L

    override suspend fun prepare() = mutex.withLock {
        if (nativeHandle != 0L) return@withLock
        require(modelFile.exists() && modelFile.length() > 0L) {
            "Model file not downloaded: ${modelFile.absolutePath}"
        }
        nativeHandle = withContext(Dispatchers.IO) {
            bridge.loadModel(modelFile.absolutePath, contextTokenBudget, nThreads)
        }
    }

    override suspend fun summarize(request: ClusterRequest): ClusterSummary = mutex.withLock {
        val handle = nativeHandle
        check(handle != 0L) { "LlamaCppEngine.prepare() must be called before summarize()." }

        val sys = PromptBuilder.systemPrompt(request.languageTag, request.maxSentences)
        val usr = PromptBuilder.userMessage(request.posts, disableThinking = true)
        val raw = withContext(Dispatchers.Default) {
            bridge.generate(handle, sys, usr, maxTokens, temperature, seed)
        }
        return ClusterSummary(
            clusterId = request.clusterId,
            text = PromptBuilder.stripThinkingBlocks(raw),
            statusIds = request.posts.map { it.id },
        )
    }

    override suspend fun unload() = mutex.withLock {
        if (nativeHandle != 0L) {
            val handle = nativeHandle
            nativeHandle = 0L
            withContext(Dispatchers.IO) {
                bridge.freeModel(handle)
            }
        }
    }
}
