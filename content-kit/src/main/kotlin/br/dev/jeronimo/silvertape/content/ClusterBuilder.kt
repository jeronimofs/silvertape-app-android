// SilverTape — https://github.com/jeronimofs/silvertape-app-android
// Copyright 2026 Jerônimo Fagundes da Silva
// Licensed under the PolyForm Noncommercial License 1.0.0
// (see LICENSE). Required Notice: Copyright 2026 Jerônimo Fagundes da Silva.

package br.dev.jeronimo.silvertape.content

data class DigestSourcePost(
    val id: String,
    val authorId: String,
    val authorDisplay: String,
    val createdAtEpochMs: Long,
    val plainText: String,
    val inReplyToId: String? = null,
)

enum class ClusterKind {
    THREAD,
    AUTHOR_BUNDLE,
}

data class PostCluster(
    val clusterId: String,
    val kind: ClusterKind,
    val posts: List<DigestSourcePost>,
    val newestPostEpochMs: Long,
) {
    val statusIds: List<String> get() = posts.map { it.id }
}

/**
 * Deterministic clustering (§7.6): no LLM, no embeddings, no relevance ranking.
 * 1. Connected components of fetched posts linked by `inReplyToId` (threads).
 * 2. Remaining standalone posts grouped by author and split to fit [maxTokensPerBundle].
 * 3. Ordered chronologically by newest post in each cluster (newest first).
 */
object ClusterBuilder {
    fun build(
        posts: List<DigestSourcePost>,
        maxTokensPerBundle: Int = TokenBudget.usableInputBudget(),
    ): List<PostCluster> {
        if (posts.isEmpty()) return emptyList()

        val byId = posts.associateBy { it.id }
        val adj = mutableMapOf<String, MutableList<String>>()
        for (post in posts) {
            val parent = post.inReplyToId
            if (parent != null && parent in byId) {
                adj.getOrPut(post.id) { mutableListOf() }.add(parent)
                adj.getOrPut(parent) { mutableListOf() }.add(post.id)
            }
        }

        val visited = mutableSetOf<String>()
        val clusters = mutableListOf<PostCluster>()
        val standalone = mutableListOf<DigestSourcePost>()

        for (post in posts) {
            if (post.id in visited) continue
            if (post.id !in adj) {
                standalone.add(post)
                visited.add(post.id)
                continue
            }

            // BFS connected component
            val component = mutableListOf<DigestSourcePost>()
            val queue = ArrayDeque<String>()
            queue.add(post.id)
            visited.add(post.id)
            while (queue.isNotEmpty()) {
                val curr = queue.removeFirst()
                byId[curr]?.let { component.add(it) }
                for (nbr in adj[curr].orEmpty()) {
                    if (visited.add(nbr)) queue.add(nbr)
                }
            }
            val sorted = component.sortedWith(compareBy<DigestSourcePost> { it.createdAtEpochMs }.thenBy { it.id })
            clusters.add(
                PostCluster(
                    clusterId = "thread-${sorted.first().id}",
                    kind = ClusterKind.THREAD,
                    posts = sorted,
                    newestPostEpochMs = sorted.maxOf { it.createdAtEpochMs },
                ),
            )
        }

        val byAuthor = standalone
            .sortedWith(compareBy<DigestSourcePost> { it.createdAtEpochMs }.thenBy { it.id })
            .groupBy { it.authorId }

        for ((authorId, authorPosts) in byAuthor) {
            var currentBatch = mutableListOf<DigestSourcePost>()
            var currentTokens = 0
            var batchIndex = 0

            for (p in authorPosts) {
                val cost = TokenBudget.estimateTokens(p.plainText) + 20
                if (currentBatch.isNotEmpty() && currentTokens + cost > maxTokensPerBundle) {
                    clusters.add(
                        PostCluster(
                            clusterId = "author-$authorId-$batchIndex",
                            kind = ClusterKind.AUTHOR_BUNDLE,
                            posts = currentBatch,
                            newestPostEpochMs = currentBatch.maxOf { it.createdAtEpochMs },
                        ),
                    )
                    batchIndex++
                    currentBatch = mutableListOf()
                    currentTokens = 0
                }
                currentBatch.add(p)
                currentTokens += cost
            }
            if (currentBatch.isNotEmpty()) {
                clusters.add(
                    PostCluster(
                        clusterId = "author-$authorId-$batchIndex",
                        kind = ClusterKind.AUTHOR_BUNDLE,
                        posts = currentBatch,
                        newestPostEpochMs = currentBatch.maxOf { it.createdAtEpochMs },
                    ),
                )
            }
        }

        return clusters.sortedWith(compareByDescending<PostCluster> { it.newestPostEpochMs }.thenBy { it.clusterId })
    }
}
