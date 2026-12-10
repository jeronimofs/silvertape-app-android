// SilverTape — https://github.com/jeronimofs/silvertape-app-android
// Copyright 2026 Jerônimo Fagundes da Silva
// Licensed under the PolyForm Noncommercial License 1.0.0
// (see LICENSE). Required Notice: Copyright 2026 Jerônimo Fagundes da Silva.

package br.dev.jeronimo.silvertape.summarization

import br.dev.jeronimo.silvertape.content.ClusterBuilder
import br.dev.jeronimo.silvertape.content.DigestSourcePost
import br.dev.jeronimo.silvertape.content.HtmlContentConverter
import br.dev.jeronimo.silvertape.content.OptOutMatcher
import br.dev.jeronimo.silvertape.content.OptOutProfileInput
import br.dev.jeronimo.silvertape.content.OptOutResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.asFlow
import kotlinx.coroutines.flow.flatMapMerge
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import java.time.Instant

data class PipelineAccount(
    val id: String,
    val acct: String,
    val displayName: String,
    val avatarUrl: String? = null,
    val noteHtml: String? = null,
    val fieldPairs: List<Pair<String, String>> = emptyList(),
    val moved: Boolean = false,
    val suspended: Boolean = false,
) {
    fun toOptOutInput(): OptOutProfileInput = OptOutProfileInput(
        displayName = displayName,
        noteHtml = noteHtml,
        acct = acct,
        fieldPairs = fieldPairs,
    )
}

data class PipelineMedia(
    val type: String,
    val description: String? = null,
)

data class PipelinePoll(
    val options: List<String>,
)

data class PipelineStatus(
    val id: String,
    val uri: String,
    val createdAtIso: String,
    val contentHtml: String,
    val spoilerText: String = "",
    val visibility: String = "public",
    val inReplyToId: String? = null,
    val author: PipelineAccount?,
    val reblogAuthor: PipelineAccount? = null,
    val reblogStatus: PipelineStatus? = null,
    val media: List<PipelineMedia> = emptyList(),
    val poll: PipelinePoll? = null,
    val isServerFiltered: Boolean = false,
)

data class EvaluatedAccount(
    val account: PipelineAccount,
    val optOut: OptOutResult,
    val isMutedOrBlocked: Boolean,
    val isManuallyExcluded: Boolean,
) {
    val isEligible: Boolean
        get() = optOut.eligible && !isMutedOrBlocked && !isManuallyExcluded && !account.moved && !account.suspended

    val exclusionReason: String?
        get() = when {
            !optOut.eligible -> optOut.reason ?: "Not summarized: AI opt-out"
            account.suspended -> "Not summarized: account suspended"
            account.moved -> "Not summarized: account moved"
            isMutedOrBlocked -> "Not summarized: muted or blocked"
            isManuallyExcluded -> "Not summarized: manually excluded"
            else -> null
        }
}

data class DigestPipelineConfig(
    val languageTag: String = "en",
    val maxSentencesPerCluster: Int = 3,
    val lookbackHours: Int = 24,
    val includeBoosts: Boolean = false,
    val includeCwBody: Boolean = false,
    val maxPostsPerAccount: Int = 100,
    val maxPostsPerRun: Int = 1000,
    val fetchConcurrency: Int = 4,
)

data class ProducedDigestItem(
    val clusterId: String,
    val summaryText: String,
    val engineId: EngineId,
    val languageTag: String,
    val authorNames: List<String>,
    val statusIds: List<String>,
    val newestPostEpochMs: Long,
    val maxStatusIdByAuthor: Map<String, String>,
)

data class DigestProgress(
    val phase: String,
    val completed: Int,
    val total: Int,
)

/**
 * Pure abstraction implemented by the app layer over FediverseBackend + Room/SwiftData
 * so `summarization-kit` never imports networking types (§6.1).
 */
interface DigestDataSource {
    suspend fun fetchAllFollowing(): List<PipelineAccount>
    suspend fun fetchMutedAndBlockedIds(): Set<String>
    suspend fun getManualExclusions(): Set<String>
    suspend fun getLastSeenStatusId(followedAccountId: String): String?
    suspend fun fetchNewStatuses(
        followedAccountId: String,
        minId: String?,
        includeBoosts: Boolean,
        cutoffEpochMs: Long,
        maxPosts: Int,
    ): List<PipelineStatus>
}

class DigestPipeline(
    private val optOutMatcher: OptOutMatcher,
    private val engine: SummarizationEngine,
) {
    suspend fun evaluateFollowing(dataSource: DigestDataSource): List<EvaluatedAccount> {
        val following = dataSource.fetchAllFollowing()
        val mutedOrBlocked = dataSource.fetchMutedAndBlockedIds()
        val manualExclusions = dataSource.getManualExclusions()

        return following.map { account ->
            EvaluatedAccount(
                account = account,
                optOut = optOutMatcher.evaluate(account.toOptOutInput()),
                isMutedOrBlocked = account.id in mutedOrBlocked,
                isManuallyExcluded = account.id in manualExclusions,
            )
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    suspend fun run(
        dataSource: DigestDataSource,
        config: DigestPipelineConfig = DigestPipelineConfig(),
        nowEpochMs: Long = System.currentTimeMillis(),
        onProgress: suspend (DigestProgress) -> Unit = {},
        onItemProduced: suspend (ProducedDigestItem) -> Unit = {},
    ): List<ProducedDigestItem> {
        // Steps 1-3: load followed accounts, evaluate opt-out, drop ineligible
        val evaluated = evaluateFollowing(dataSource)
        val eligible = evaluated.filter { it.isEligible }
        val cutoffEpochMs = nowEpochMs - (config.lookbackHours * 3_600_000L)

        // Step 4: fetch NEW posts ONLY for eligible accounts (bounded concurrency)
        var fetchedCount = 0
        val totalAccounts = eligible.size
        val fetchedStatuses = eligible.asFlow()
            .flatMapMerge(concurrency = config.fetchConcurrency.coerceIn(1, 4)) { item ->
                flow {
                    currentCoroutineContext().ensureActive()
                    val minId = dataSource.getLastSeenStatusId(item.account.id)
                    val statuses = dataSource.fetchNewStatuses(
                        followedAccountId = item.account.id,
                        minId = minId,
                        includeBoosts = config.includeBoosts,
                        cutoffEpochMs = cutoffEpochMs,
                        maxPosts = config.maxPostsPerAccount,
                    )
                    fetchedCount++
                    onProgress(DigestProgress("Checking $fetchedCount of $totalAccounts accounts…", fetchedCount, totalAccounts))
                    emit(statuses)
                }
            }
            .toList()
            .flatten()
            .take(config.maxPostsPerRun)

        // Step 5: post filtering and defense in depth
        val seenKeys = mutableSetOf<String>()
        val sourcePosts = mutableListOf<DigestSourcePost>()
        val statusToAuthorId = mutableMapOf<String, String>()

        for (rawStatus in fetchedStatuses) {
            val effective = rawStatus.reblogStatus ?: rawStatus
            if (rawStatus.reblogStatus != null && !config.includeBoosts) continue
            if (effective.visibility.equals("direct", ignoreCase = true)) continue
            if (effective.isServerFiltered || rawStatus.isServerFiltered) continue

            val dedupeKey = "${effective.uri}|${effective.id}"
            if (!seenKeys.add(dedupeKey)) continue

            // Re-run opt-out matcher on embedded status author (and boost author)
            val authorCheck = optOutMatcher.evaluate(effective.author?.toOptOutInput())
            if (!authorCheck.eligible) continue
            if (rawStatus.reblogStatus != null && rawStatus.author != null) {
                if (!optOutMatcher.evaluate(rawStatus.author.toOptOutInput()).eligible) continue
            }

            val createdMs = parseEpochMs(effective.createdAtIso) ?: nowEpochMs
            if (createdMs < cutoffEpochMs) continue

            val author = effective.author ?: continue
            val plainText = formatPostForLlm(effective, config.includeCwBody)
            if (plainText.isBlank()) continue

            sourcePosts.add(
                DigestSourcePost(
                    id = effective.id,
                    authorId = author.id,
                    authorDisplay = author.displayName.ifBlank { author.acct },
                    createdAtEpochMs = createdMs,
                    plainText = plainText,
                    inReplyToId = effective.inReplyToId,
                ),
            )
            statusToAuthorId[effective.id] = author.id
        }

        if (sourcePosts.isEmpty()) return emptyList()

        // Step 6: deterministic clustering
        val clusters = ClusterBuilder.build(
            posts = sourcePosts,
            maxTokensPerBundle = (engine.contextTokenBudget - 700).coerceAtLeast(256),
        )

        // Steps 7-8: summarize each cluster and emit completed items
        val produced = mutableListOf<ProducedDigestItem>()
        val summarizer = MapReduceSummarizer(engine)
        engine.prepare()
        try {
            for ((idx, cluster) in clusters.withIndex()) {
                currentCoroutineContext().ensureActive()
                onProgress(DigestProgress("Summarizing ${idx + 1} of ${clusters.size}…", idx + 1, clusters.size))

                val request = ClusterRequest(
                    clusterId = cluster.clusterId,
                    languageTag = config.languageTag,
                    maxSentences = config.maxSentencesPerCluster,
                    posts = cluster.posts.map {
                        ClusterPost(
                            id = it.id,
                            authorDisplay = it.authorDisplay,
                            timestampIso = Instant.ofEpochMilli(it.createdAtEpochMs).toString(),
                            plainText = it.plainText,
                        )
                    },
                )
                val summary = summarizer.summarizeCluster(request)
                val maxByAuthor = mutableMapOf<String, String>()
                for (post in cluster.posts) {
                    val existing = maxByAuthor[post.authorId]
                    if (existing == null || post.id > existing) {
                        maxByAuthor[post.authorId] = post.id
                    }
                }
                val item = ProducedDigestItem(
                    clusterId = cluster.clusterId,
                    summaryText = summary.text,
                    engineId = engine.id,
                    languageTag = config.languageTag,
                    authorNames = cluster.posts.map { it.authorDisplay }.distinct(),
                    statusIds = cluster.statusIds,
                    newestPostEpochMs = cluster.newestPostEpochMs,
                    maxStatusIdByAuthor = maxByAuthor,
                )
                produced.add(item)
                onItemProduced(item)
            }
        } catch (ce: CancellationException) {
            throw ce
        } finally {
            engine.unload()
        }
        return produced
    }

    private fun formatPostForLlm(status: PipelineStatus, includeCwBody: Boolean): String {
        val parts = mutableListOf<String>()
        if (status.spoilerText.isNotBlank()) {
            parts.add("CW: ${status.spoilerText}")
            if (includeCwBody) {
                val body = HtmlContentConverter.toPlainText(status.contentHtml)
                if (body.isNotBlank()) parts.add(body)
            }
            return parts.joinToString("\n")
        }

        val body = HtmlContentConverter.toPlainText(status.contentHtml)
        if (body.isNotBlank()) parts.add(body)

        status.poll?.let { poll ->
            if (poll.options.isNotEmpty()) {
                parts.add("Poll: ${poll.options.joinToString(" | ")}")
            }
        }

        if (status.media.isNotEmpty()) {
            val mediaLabels = status.media.map { m ->
                val desc = m.description?.trim().orEmpty()
                if (desc.isNotEmpty()) "[${m.type}: $desc]" else "[${m.type}]"
            }
            parts.add(mediaLabels.joinToString(" "))
        }
        return parts.joinToString("\n")
    }

    private fun parseEpochMs(iso: String): Long? =
        runCatching { Instant.parse(iso).toEpochMilli() }.getOrNull()
}
