// SilverTape — https://github.com/jeronimofs/silvertape-app-android
// Copyright 2026 Jerônimo Fagundes da Silva
// Licensed under the PolyForm Noncommercial License 1.0.0
// (see LICENSE). Required Notice: Copyright 2026 Jerônimo Fagundes da Silva.

package br.dev.jeronimo.silvertape.summarization

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

enum class GeminiNanoStatus {
    AVAILABLE,
    DOWNLOADABLE,
    UNAVAILABLE,
}

sealed class GeminiNanoException(message: String) : Exception(message) {
    class SafetyBlocked(message: String) : GeminiNanoException(message)
    class QuotaExceeded(message: String) : GeminiNanoException(message)
    class UnsupportedLanguage(message: String) : GeminiNanoException(message)
    class BusyOrUnavailable(message: String) : GeminiNanoException(message)
}

/**
 * Adapter around ML Kit GenAI Prompt API (AICore).
 * Kept behind an interface so summarization-kit stays free of unverified closed-source
 * telemetry SDKs until the §3.2 audit is signed off (§6.2, docs/DECISIONS.md).
 */
interface GeminiNanoAdapter {
    suspend fun checkStatus(): GeminiNanoStatus
    suspend fun isLanguageSupported(languageTag: String): Boolean
    suspend fun generate(systemPrompt: String, userMessage: String): String
}

/**
 * System LLM engine for Tier C devices with Gemini Nano via AICore (§6.2).
 * Uses a fresh request per cluster, no tool calling, and degrades gracefully on safety/quota errors.
 */
class GeminiNanoEngine(
    private val adapter: GeminiNanoAdapter,
) : SummarizationEngine {
    override val id: EngineId = EngineId.GEMINI_NANO
    override val contextTokenBudget: Int = 4096

    private val mutex = Mutex()

    override suspend fun prepare() {
        val status = adapter.checkStatus()
        check(status == GeminiNanoStatus.AVAILABLE) {
            "Gemini Nano is not available (status=$status)."
        }
    }

    override suspend fun summarize(request: ClusterRequest): ClusterSummary = mutex.withLock {
        if (!adapter.isLanguageSupported(request.languageTag)) {
            throw GeminiNanoException.UnsupportedLanguage("Unsupported locale: ${request.languageTag}")
        }

        val sys = PromptBuilder.systemPrompt(request.languageTag, request.maxSentences)
        val usr = PromptBuilder.userMessage(request.posts, disableThinking = false)

        return try {
            val raw = adapter.generate(sys, usr)
            ClusterSummary(
                clusterId = request.clusterId,
                text = raw.trim(),
                statusIds = request.posts.map { it.id },
            )
        } catch (_: GeminiNanoException.SafetyBlocked) {
            // §6.2: never crash, never retry in a loop on safety refusal
            ClusterSummary(
                clusterId = request.clusterId,
                text = OutputValidator.FALLBACK_UNSUMMARIZABLE,
                statusIds = request.posts.map { it.id },
            )
        }
    }

    override suspend fun unload() = Unit
}
