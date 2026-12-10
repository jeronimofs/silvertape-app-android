// SilverTape — https://github.com/jeronimofs/silvertape-app-android
// Copyright 2026 Jerônimo Fagundes da Silva
// Licensed under the PolyForm Noncommercial License 1.0.0
// (see LICENSE). Required Notice: Copyright 2026 Jerônimo Fagundes da Silva.

package br.dev.jeronimo.silvertape.summarization

import br.dev.jeronimo.silvertape.content.TokenBudget

/**
 * Handles §6.6 map-reduce chunking inside a cluster and §6.7 validation + single retry.
 */
class MapReduceSummarizer(
    private val engine: SummarizationEngine,
) {
    suspend fun summarizeCluster(request: ClusterRequest): ClusterSummary {
        val usableBudget = (engine.contextTokenBudget - TokenBudget.DEFAULT_RESERVED_TOKENS).coerceAtLeast(256)
        val totalTokens = request.posts.sumOf { TokenBudget.estimateTokens(it.plainText) + 20 }

        if (totalTokens <= usableBudget) {
            return summarizeWithRetry(request)
        }

        // Split at post boundaries; truncate a single oversized post at the tail
        val chunks = mutableListOf<List<ClusterPost>>()
        var current = mutableListOf<ClusterPost>()
        var currentTokens = 0

        for (post in request.posts) {
            val normalizedPost = truncateIfOversized(post, usableBudget)
            val cost = TokenBudget.estimateTokens(normalizedPost.plainText) + 20
            if (current.isNotEmpty() && currentTokens + cost > usableBudget) {
                chunks.add(current)
                current = mutableListOf()
                currentTokens = 0
            }
            current.add(normalizedPost)
            currentTokens += cost
        }
        if (current.isNotEmpty()) chunks.add(current)

        if (chunks.size == 1) {
            return summarizeWithRetry(request.copy(posts = chunks.first()))
        }

        val intermediatePosts = chunks.mapIndexed { idx, chunk ->
            val subRequest = request.copy(
                clusterId = "${request.clusterId}-chunk-$idx",
                posts = chunk,
            )
            val subSummary = summarizeWithRetry(subRequest)
            ClusterPost(
                id = chunk.last().id,
                authorDisplay = chunk.map { it.authorDisplay }.distinct().joinToString(", "),
                timestampIso = chunk.last().timestampIso,
                plainText = subSummary.text,
            )
        }

        val finalSummary = summarizeWithRetry(request.copy(posts = intermediatePosts))
        return finalSummary.copy(statusIds = request.posts.map { it.id })
    }

    private suspend fun summarizeWithRetry(request: ClusterRequest): ClusterSummary {
        val first = engine.summarize(request)
        when (val check = OutputValidator.validate(first.text, request.posts)) {
            is OutputValidator.ValidationResult.Valid -> return first.copy(text = check.cleanedText)
            is OutputValidator.ValidationResult.Invalid -> {
                val second = engine.summarize(request)
                return when (val retryCheck = OutputValidator.validate(second.text, request.posts)) {
                    is OutputValidator.ValidationResult.Valid -> second.copy(text = retryCheck.cleanedText)
                    is OutputValidator.ValidationResult.Invalid -> second.copy(text = OutputValidator.FALLBACK_UNSUMMARIZABLE)
                }
            }
        }
    }

    private fun truncateIfOversized(post: ClusterPost, usableBudget: Int): ClusterPost {
        if (TokenBudget.estimateTokens(post.plainText) + 20 <= usableBudget) return post
        val approxMaxChars = ((usableBudget - 40) * 3.0).toInt().coerceAtLeast(100)
        val truncated = if (post.plainText.length > approxMaxChars) {
            post.plainText.take(approxMaxChars).trimEnd() + " [truncated]"
        } else {
            post.plainText
        }
        return post.copy(plainText = truncated)
    }
}
