// SilverTape — https://github.com/jeronimofs/silvertape-app-android
// Copyright 2026 Jerônimo Fagundes da Silva
// Licensed under the PolyForm Noncommercial License 1.0.0
// (see LICENSE). Required Notice: Copyright 2026 Jerônimo Fagundes da Silva.

package br.dev.jeronimo.silvertape.summarization

import br.dev.jeronimo.silvertape.content.OptOutMatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class DigestPipelineTest {
    private fun loadMatcher(): OptOutMatcher {
        val candidates = listOf(
            File("../shared/OptOutPatterns.json"),
            File("shared/OptOutPatterns.json"),
        )
        return OptOutMatcher.fromJson(candidates.first { it.exists() }.readText())
    }

    private class RecordingEngine : SummarizationEngine {
        override val id: EngineId = EngineId.MOCK
        override val contextTokenBudget: Int = 4096
        val receivedRequests = mutableListOf<ClusterRequest>()

        override suspend fun prepare() = Unit

        override suspend fun summarize(request: ClusterRequest): ClusterSummary {
            receivedRequests.add(request)
            return ClusterSummary(
                clusterId = request.clusterId,
                text = "Summary of ${request.posts.size} post(s)",
                statusIds = request.posts.map { it.id },
            )
        }

        override suspend fun unload() = Unit
    }

    @Test
    fun optedOutAccountIsNeverQueriedAndNeverReachesEngine() = runTest {
        val optedOutAuthor = PipelineAccount(
            id = "opted-out-1",
            acct = "artist@example.social",
            displayName = "Artist",
            noteHtml = "<p>Illustrator. No AI please!</p>",
        )
        val eligibleAuthor = PipelineAccount(
            id = "eligible-1",
            acct = "alice@example.social",
            displayName = "Alice",
            noteHtml = "<p>Hiking and coffee.</p>",
        )

        val queriedAccountIds = mutableListOf<String>()
        val dataSource = object : DigestDataSource {
            override suspend fun fetchAllFollowing() = listOf(optedOutAuthor, eligibleAuthor)
            override suspend fun fetchMutedAndBlockedIds() = emptySet<String>()
            override suspend fun getManualExclusions() = emptySet<String>()
            override suspend fun getLastSeenStatusId(followedAccountId: String): String? = null
            override suspend fun fetchNewStatuses(
                followedAccountId: String,
                minId: String?,
                includeBoosts: Boolean,
                cutoffEpochMs: Long,
                maxPosts: Int,
            ): List<PipelineStatus> {
                queriedAccountIds.add(followedAccountId)
                return listOf(
                    PipelineStatus(
                        id = "s1",
                        uri = "https://example.social/s1",
                        createdAtIso = "2026-12-10T10:00:00Z",
                        contentHtml = "<p>Normal eligible post</p>",
                        author = eligibleAuthor,
                    ),
                    // Boost of an opted-out author's post by an eligible account
                    PipelineStatus(
                        id = "s2-boost",
                        uri = "https://example.social/s2",
                        createdAtIso = "2026-12-10T10:05:00Z",
                        contentHtml = "",
                        author = eligibleAuthor,
                        reblogStatus = PipelineStatus(
                            id = "orig-99",
                            uri = "https://example.social/orig-99",
                            createdAtIso = "2026-12-10T09:50:00Z",
                            contentHtml = "<p>SECRET_OPTED_OUT_TEXT</p>",
                            author = optedOutAuthor,
                        ),
                    ),
                )
            }
        }

        val engine = RecordingEngine()
        val pipeline = DigestPipeline(loadMatcher(), engine)
        val items = pipeline.run(
            dataSource = dataSource,
            config = DigestPipelineConfig(includeBoosts = true, lookbackHours = 48),
            nowEpochMs = 1796900000_000L, // > 2026-12-10T10:05Z
        )

        assertFalse("Opted-out account must never be queried", "opted-out-1" in queriedAccountIds)
        assertEquals(listOf("eligible-1"), queriedAccountIds)
        assertEquals(1, items.size)
        val allSentText = engine.receivedRequests.flatMap { it.posts }.joinToString("\n") { it.plainText }
        assertTrue(allSentText.contains("Normal eligible post"))
        assertFalse("Opted-out boost text must never reach engine", allSentText.contains("SECRET_OPTED_OUT_TEXT"))
    }
}
