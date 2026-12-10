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

    suspend fun resolveWebFinger(handle: String): WebFingerResponse
}
