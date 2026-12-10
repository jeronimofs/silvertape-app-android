// SilverTape — https://github.com/jeronimofs/silvertape-app-android
// Copyright 2026 Jerônimo Fagundes da Silva
// Licensed under the PolyForm Noncommercial License 1.0.0
// (see LICENSE). Required Notice: Copyright 2026 Jerônimo Fagundes da Silva.

package br.dev.jeronimo.silvertape.summarization

enum class EngineId {
    GEMINI_NANO,
    LLAMA_CPP,
    MOCK,
}

data class ClusterPost(
    val id: String,
    val authorDisplay: String,
    val timestampIso: String,
    val plainText: String,
)

data class ClusterRequest(
    val clusterId: String,
    val languageTag: String,
    val maxSentences: Int,
    val posts: List<ClusterPost>,
)

data class ClusterSummary(
    val clusterId: String,
    val text: String,
    val statusIds: List<String>,
)

interface SummarizationEngine {
    val id: EngineId
    val contextTokenBudget: Int
    suspend fun prepare()
    suspend fun summarize(request: ClusterRequest): ClusterSummary
    suspend fun unload()
}

class MockSummarizationEngine : SummarizationEngine {
    override val id: EngineId = EngineId.MOCK
    override val contextTokenBudget: Int = 4096

    override suspend fun prepare() = Unit

    override suspend fun summarize(request: ClusterRequest): ClusterSummary {
        val authors = request.posts.map { it.authorDisplay }.distinct().joinToString(", ")
        return ClusterSummary(
            clusterId = request.clusterId,
            text = "Mock summary for ${request.posts.size} post(s) by $authors.",
            statusIds = request.posts.map { it.id },
        )
    }

    override suspend fun unload() = Unit
}
