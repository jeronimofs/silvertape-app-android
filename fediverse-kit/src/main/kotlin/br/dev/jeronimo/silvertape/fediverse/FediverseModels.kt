// SilverTape — https://github.com/jeronimofs/silvertape-app-android
// Copyright 2026 Jerônimo Fagundes da Silva
// Licensed under the PolyForm Noncommercial License 1.0.0
// (see LICENSE). Required Notice: Copyright 2026 Jerônimo Fagundes da Silva.

package br.dev.jeronimo.silvertape.fediverse

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class AccountKey(
    val serverHost: String,
    val accountId: String,
)

@Serializable
data class InstanceConfigSnapshot(
    val maxCharacters: Int = 500,
    val maxMediaAttachments: Int = 4,
    val charactersReservedPerUrl: Int = 23,
    val supportsQuotePosts: Boolean = false,
)

data class AccountContext(
    val serverHost: String,
    val accountId: String,
    val accessToken: String,
    val clientId: String,
    val clientSecret: String,
    val handle: String,
    val displayName: String,
    val avatarUrl: String? = null,
    val instanceConfig: InstanceConfigSnapshot = InstanceConfigSnapshot(),
    val lastVerifiedAtEpochMs: Long = 0L,
    val needsRelogin: Boolean = false,
) {
    val key: AccountKey get() = AccountKey(serverHost, accountId)
}

@Serializable
data class NodeInfoIndex(
    val links: List<NodeInfoLink> = emptyList(),
)

@Serializable
data class NodeInfoLink(
    val rel: String = "",
    val href: String = "",
)

@Serializable
data class NodeInfo(
    val version: String = "",
    val software: NodeInfoSoftware = NodeInfoSoftware(),
)

@Serializable
data class NodeInfoSoftware(
    val name: String = "unknown",
    val version: String = "",
)

@Serializable
data class InstanceInfo(
    val domain: String = "",
    val title: String = "",
    val version: String = "",
    val configuration: InstanceConfiguration = InstanceConfiguration(),
    @SerialName("max_toot_chars") val legacyMaxTootChars: Int? = null,
) {
    fun toSnapshot(): InstanceConfigSnapshot {
        val maxChars = configuration.statuses.maxCharacters
            ?: legacyMaxTootChars
            ?: 500
        return InstanceConfigSnapshot(
            maxCharacters = maxChars,
            maxMediaAttachments = configuration.statuses.maxMediaAttachments ?: 4,
            charactersReservedPerUrl = configuration.statuses.charactersReservedPerUrl ?: 23,
        )
    }
}

@Serializable
data class InstanceConfiguration(
    val statuses: StatusesConfiguration = StatusesConfiguration(),
)

@Serializable
data class StatusesConfiguration(
    @SerialName("max_characters") val maxCharacters: Int? = null,
    @SerialName("max_media_attachments") val maxMediaAttachments: Int? = null,
    @SerialName("characters_reserved_per_url") val charactersReservedPerUrl: Int? = null,
)

@Serializable
data class OAuthServerMetadata(
    val issuer: String? = null,
    @SerialName("authorization_endpoint") val authorizationEndpoint: String? = null,
    @SerialName("token_endpoint") val tokenEndpoint: String? = null,
    @SerialName("revocation_endpoint") val revocationEndpoint: String? = null,
    @SerialName("code_challenge_methods_supported") val codeChallengeMethodsSupported: List<String> = emptyList(),
) {
    fun supportsPkceS256(): Boolean = codeChallengeMethodsSupported.any { it.equals("S256", ignoreCase = true) }
}

@Serializable
data class OAuthApp(
    val id: String = "",
    @SerialName("client_id") val clientId: String,
    @SerialName("client_secret") val clientSecret: String = "",
)

@Serializable
data class OAuthToken(
    @SerialName("access_token") val accessToken: String,
    @SerialName("token_type") val tokenType: String = "Bearer",
    val scope: String = "",
    @SerialName("created_at") val createdAt: Long? = null,
)

@Serializable
data class Account(
    val id: String,
    val username: String = "",
    val acct: String = "",
    @SerialName("display_name") val displayName: String = "",
    val note: String? = null,
    val url: String = "",
    val avatar: String? = null,
    val bot: Boolean = false,
    val locked: Boolean = false,
    val suspended: Boolean = false,
    val limited: Boolean = false,
    val moved: Account? = null,
    val fields: List<AccountField> = emptyList(),
)

@Serializable
data class AccountField(
    val name: String = "",
    val value: String = "",
)

@Serializable
data class MediaAttachment(
    val id: String = "",
    val type: String = "unknown",
    val url: String? = null,
    @SerialName("preview_url") val previewUrl: String? = null,
    val description: String? = null,
)

@Serializable
data class PollOption(
    val title: String = "",
    @SerialName("votes_count") val votesCount: Int? = null,
)

@Serializable
data class Poll(
    val id: String = "",
    val expired: Boolean = false,
    val multiple: Boolean = false,
    @SerialName("votes_count") val votesCount: Int = 0,
    val options: List<PollOption> = emptyList(),
)

@Serializable
data class FilterSummary(
    val id: String = "",
    val title: String = "",
    @SerialName("filter_action") val filterAction: String = "warn",
)

@Serializable
data class FilterResult(
    val filter: FilterSummary = FilterSummary(),
)

@Serializable
data class Status(
    val id: String,
    val uri: String = "",
    @SerialName("created_at") val createdAt: String = "",
    val content: String = "",
    @SerialName("spoiler_text") val spoilerText: String = "",
    val sensitive: Boolean = false,
    val visibility: String = "public",
    @SerialName("in_reply_to_id") val inReplyToId: String? = null,
    val account: Account? = null,
    val reblog: Status? = null,
    @SerialName("media_attachments") val mediaAttachments: List<MediaAttachment> = emptyList(),
    val poll: Poll? = null,
    val filtered: List<FilterResult> = emptyList(),
    val favourited: Boolean? = null,
    val reblogged: Boolean? = null,
    val bookmarked: Boolean? = null,
    @SerialName("favourites_count") val favouritesCount: Int = 0,
    @SerialName("reblogs_count") val reblogsCount: Int = 0,
    @SerialName("replies_count") val repliesCount: Int = 0,
)

@Serializable
data class StatusContext(
    val ancestors: List<Status> = emptyList(),
    val descendants: List<Status> = emptyList(),
)

@Serializable
data class NotificationItem(
    val id: String,
    val type: String = "",
    @SerialName("created_at") val createdAt: String = "",
    val account: Account? = null,
    val status: Status? = null,
)

@Serializable
data class TagItem(
    val name: String = "",
    val url: String = "",
)

@Serializable
data class SearchResults(
    val accounts: List<Account> = emptyList(),
    val statuses: List<Status> = emptyList(),
    val hashtags: List<TagItem> = emptyList(),
)

@Serializable
data class UploadedMedia(
    val id: String,
    val type: String = "unknown",
    val url: String? = null,
    @SerialName("preview_url") val previewUrl: String? = null,
    val description: String? = null,
)

data class CreateStatusRequest(
    val status: String,
    val idempotencyKey: String,
    val inReplyToId: String? = null,
    val mediaIds: List<String> = emptyList(),
    val pollOptions: List<String> = emptyList(),
    val pollExpiresInSeconds: Int = 86_400,
    val sensitive: Boolean = false,
    val spoilerText: String? = null,
    val visibility: String = "public",
    val language: String? = null,
    val scheduledAt: String? = null,
)

@Serializable
data class WebFingerResponse(
    val subject: String = "",
    val links: List<WebFingerLink> = emptyList(),
)

@Serializable
data class WebFingerLink(
    val rel: String = "",
    val type: String? = null,
    val href: String? = null,
)

@Serializable
data class MastodonErrorBody(
    val error: String? = null,
    @SerialName("error_description") val errorDescription: String? = null,
    val detail: String? = null,
)

data class LinkHeader(
    val nextUrl: String? = null,
    val prevUrl: String? = null,
) {
    companion object {
        private val LINK_REGEX = Regex("""<([^>]+)>\s*;\s*rel="([^"]+)"""")

        fun parse(headerValue: String?): LinkHeader {
            if (headerValue.isNullOrBlank()) return LinkHeader()
            var next: String? = null
            var prev: String? = null
            for (match in LINK_REGEX.findAll(headerValue)) {
                val url = match.groupValues[1]
                val rels = match.groupValues[2].split(Regex("\\s+"))
                if ("next" in rels && next == null) next = url
                if ("prev" in rels && prev == null) prev = url
            }
            return LinkHeader(nextUrl = next, prevUrl = prev)
        }
    }
}

data class PagedResult<T>(
    val items: List<T>,
    val links: LinkHeader,
)
