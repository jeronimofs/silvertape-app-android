// SilverTape — https://github.com/jeronimofs/silvertape-app-android
// Copyright 2026 Jerônimo Fagundes da Silva
// Licensed under the PolyForm Noncommercial License 1.0.0
// (see LICENSE). Required Notice: Copyright 2026 Jerônimo Fagundes da Silva.

package br.dev.jeronimo.silvertape.data

import br.dev.jeronimo.silvertape.fediverse.Account
import br.dev.jeronimo.silvertape.fediverse.AccountContext
import br.dev.jeronimo.silvertape.fediverse.FediverseBackend
import br.dev.jeronimo.silvertape.fediverse.Status
import br.dev.jeronimo.silvertape.summarization.DigestDataSource
import br.dev.jeronimo.silvertape.summarization.PipelineAccount
import br.dev.jeronimo.silvertape.summarization.PipelineMedia
import br.dev.jeronimo.silvertape.summarization.PipelinePoll
import br.dev.jeronimo.silvertape.summarization.PipelineStatus
import java.time.Instant

class BackendDigestDataSource(
    private val context: AccountContext,
    private val backend: FediverseBackend,
    private val dao: DigestDao,
) : DigestDataSource {
    override suspend fun fetchAllFollowing(): List<PipelineAccount> {
        val all = mutableListOf<PipelineAccount>()
        var nextUrl: String? = null
        do {
            val page = backend.fetchFollowing(context, context.accountId, nextUrl)
            all.addAll(page.items.map { it.toPipelineAccount() })
            nextUrl = page.links.nextUrl
        } while (nextUrl != null)
        return all
    }

    override suspend fun fetchMutedAndBlockedIds(): Set<String> {
        val ids = mutableSetOf<String>()
        var muteNext: String? = null
        do {
            val page = backend.fetchMutes(context, muteNext)
            page.items.forEach { ids.add(it.id) }
            muteNext = page.links.nextUrl
        } while (muteNext != null)

        var blockNext: String? = null
        do {
            val page = backend.fetchBlocks(context, blockNext)
            page.items.forEach { ids.add(it.id) }
            blockNext = page.links.nextUrl
        } while (blockNext != null)
        return ids
    }

    override suspend fun getManualExclusions(): Set<String> =
        dao.getManualExclusions(context.serverHost, context.accountId).toSet()

    override suspend fun getLastSeenStatusId(followedAccountId: String): String? =
        dao.getLastSeenStatusId(context.serverHost, context.accountId, followedAccountId)

    override suspend fun fetchNewStatuses(
        followedAccountId: String,
        minId: String?,
        includeBoosts: Boolean,
        cutoffEpochMs: Long,
        maxPosts: Int,
    ): List<PipelineStatus> {
        val collected = mutableListOf<PipelineStatus>()
        var nextUrl: String? = null
        while (collected.size < maxPosts) {
            val page = backend.fetchAccountStatuses(
                context = context,
                accountId = followedAccountId,
                minId = minId,
                excludeReplies = true,
                excludeReblogs = !includeBoosts,
                pageUrl = nextUrl,
            )
            if (page.items.isEmpty()) break
            var hitCutoff = false
            for (status in page.items) {
                val epoch = runCatching { Instant.parse(status.createdAt).toEpochMilli() }.getOrNull()
                if (minId == null && epoch != null && epoch < cutoffEpochMs) {
                    hitCutoff = true
                    break
                }
                collected.add(status.toPipelineStatus())
                if (collected.size >= maxPosts) break
            }
            nextUrl = if (hitCutoff) null else page.links.nextUrl
            if (nextUrl == null) break
        }
        return collected
    }

    private fun Account.toPipelineAccount(): PipelineAccount = PipelineAccount(
        id = id,
        acct = acct.ifBlank { username },
        displayName = displayName.ifBlank { username },
        avatarUrl = avatar,
        noteHtml = note,
        fieldPairs = fields.map { it.name to it.value },
        moved = moved != null,
        suspended = suspended,
    )

    private fun Status.toPipelineStatus(): PipelineStatus = PipelineStatus(
        id = id,
        uri = uri,
        createdAtIso = createdAt,
        contentHtml = content,
        spoilerText = spoilerText,
        visibility = visibility,
        inReplyToId = inReplyToId,
        author = account?.toPipelineAccount(),
        reblogAuthor = reblog?.account?.toPipelineAccount(),
        reblogStatus = reblog?.toPipelineStatus(),
        media = mediaAttachments.map { PipelineMedia(it.type, it.description) },
        poll = poll?.let { p -> PipelinePoll(p.options.map { it.title }) },
        isServerFiltered = filtered.any {
            it.filter.filterAction.equals("hide", ignoreCase = true) ||
                it.filter.filterAction.equals("warn", ignoreCase = true)
        },
    )
}
