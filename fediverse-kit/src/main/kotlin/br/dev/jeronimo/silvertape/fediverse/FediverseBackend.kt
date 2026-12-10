// SilverTape — https://github.com/jeronimofs/silvertape-app-android
// Copyright 2026 Jerônimo Fagundes da Silva
// Licensed under the PolyForm Noncommercial License 1.0.0
// (see LICENSE). Required Notice: Copyright 2026 Jerônimo Fagundes da Silva.

package br.dev.jeronimo.silvertape.fediverse

sealed class FediverseApiException(
    val statusCode: Int,
    override val message: String,
    val errorCode: String? = null,
) : Exception(message) {
    class Unauthorized(message: String) : FediverseApiException(401, message, "unauthorized")
    class HttpError(statusCode: Int, message: String, errorCode: String? = null) :
        FediverseApiException(statusCode, message, errorCode)
}

/**
 * Transport abstraction for fediverse servers (Mastodon REST API v1/v2 primary,
 * ActivityPub C2S optional stretch goal).
 * All authenticated methods take an explicit [AccountContext] (no global singleton).
 */
interface FediverseBackend {
    val backendId: String

    suspend fun fetchNodeInfo(host: String): NodeInfo?
    suspend fun fetchInstanceInfo(host: String): InstanceInfo
    suspend fun discoverOAuthMetadata(host: String): OAuthServerMetadata

    suspend fun registerApp(
        host: String,
        clientName: String,
        redirectUri: String,
        scopes: String = "read write follow",
        website: String? = null,
    ): OAuthApp

    fun buildAuthorizeUrl(
        host: String,
        metadata: OAuthServerMetadata,
        clientId: String,
        redirectUri: String,
        scopes: String,
        pkce: PkceChallenge,
    ): String

    suspend fun exchangeCodeForToken(
        host: String,
        metadata: OAuthServerMetadata,
        clientId: String,
        clientSecret: String,
        redirectUri: String,
        code: String,
        codeVerifier: String?,
    ): OAuthToken

    suspend fun revokeToken(
        host: String,
        metadata: OAuthServerMetadata,
        clientId: String,
        clientSecret: String,
        token: String,
    )

    suspend fun verifyCredentials(context: AccountContext): Account

    suspend fun fetchFollowing(
        context: AccountContext,
        accountId: String = context.accountId,
        pageUrl: String? = null,
    ): PagedResult<Account>

    suspend fun fetchMutes(
        context: AccountContext,
        pageUrl: String? = null,
    ): PagedResult<Account>

    suspend fun fetchBlocks(
        context: AccountContext,
        pageUrl: String? = null,
    ): PagedResult<Account>

    suspend fun fetchAccountStatuses(
        context: AccountContext,
        accountId: String,
        minId: String? = null,
        excludeReplies: Boolean = true,
        excludeReblogs: Boolean = true,
        pageUrl: String? = null,
    ): PagedResult<Status>

    suspend fun fetchStatus(context: AccountContext, statusId: String): Status
    suspend fun fetchStatusContext(context: AccountContext, statusId: String): StatusContext
    suspend fun favouriteStatus(context: AccountContext, statusId: String, active: Boolean): Status
    suspend fun reblogStatus(context: AccountContext, statusId: String, active: Boolean, visibility: String = "public"): Status
    suspend fun bookmarkStatus(context: AccountContext, statusId: String, active: Boolean): Status

    suspend fun fetchAccount(context: AccountContext, accountId: String): Account
    suspend fun followAccount(context: AccountContext, accountId: String, follow: Boolean)
    suspend fun muteAccount(context: AccountContext, accountId: String, mute: Boolean)
    suspend fun blockAccount(context: AccountContext, accountId: String, block: Boolean)
    suspend fun blockDomain(context: AccountContext, domain: String, block: Boolean)
    suspend fun reportAccount(context: AccountContext, accountId: String, statusIds: List<String>, comment: String)

    suspend fun fetchNotifications(context: AccountContext, pageUrl: String? = null): PagedResult<NotificationItem>
    suspend fun search(context: AccountContext, query: String, resolve: Boolean = true): SearchResults

    suspend fun createStatus(context: AccountContext, request: CreateStatusRequest): Status
    suspend fun editStatus(context: AccountContext, statusId: String, status: String, spoilerText: String? = null): Status
    suspend fun deleteStatus(context: AccountContext, statusId: String)
    suspend fun uploadMedia(
        context: AccountContext,
        bytes: ByteArray,
        mimeType: String,
        fileName: String,
        description: String? = null,
    ): UploadedMedia

    suspend fun resolveWebFinger(handle: String): WebFingerResponse
}
