// SilverTape — https://github.com/jeronimofs/silvertape-app-android
// Copyright 2026 Jerônimo Fagundes da Silva
// Licensed under the PolyForm Noncommercial License 1.0.0
// (see LICENSE). Required Notice: Copyright 2026 Jerônimo Fagundes da Silva.

package br.dev.jeronimo.silvertape.fediverse

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response

class MastodonApiBackend(
    private val client: OkHttpClient = OkHttpClient(),
    private val rateLimiter: RateLimiter = RateLimiter(),
    private val baseUrlForHost: (String) -> String = { host -> "https://$host" },
) : FediverseBackend {
    override val backendId: String = "mastodon-rest"

    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        isLenient = true
    }

    override suspend fun fetchNodeInfo(host: String): NodeInfo? {
        val normalized = InstanceNormalizer.normalizeHost(host)
        val index = runCatching {
            getJson<NodeInfoIndex>(normalized, "${baseUrlForHost(normalized)}/.well-known/nodeinfo", token = null)
        }.getOrNull() ?: return null

        val targetHref = index.links
            .firstOrNull { it.rel.contains("nodeinfo.diaspora.software/ns/schema/2.1") }?.href
            ?: index.links.firstOrNull { it.rel.contains("nodeinfo.diaspora.software/ns/schema/2.0") }?.href
            ?: return null

        return runCatching {
            getJson<NodeInfo>(normalized, targetHref, token = null)
        }.getOrNull()
    }

    override suspend fun fetchInstanceInfo(host: String): InstanceInfo {
        val normalized = InstanceNormalizer.normalizeHost(host)
        val base = baseUrlForHost(normalized)
        return try {
            getJson<InstanceInfo>(normalized, "$base/api/v2/instance", token = null)
        } catch (e: FediverseApiException) {
            if (e.statusCode == 404) {
                getJson<InstanceInfo>(normalized, "$base/api/v1/instance", token = null)
            } else {
                throw e
            }
        }
    }

    override suspend fun discoverOAuthMetadata(host: String): OAuthServerMetadata {
        val normalized = InstanceNormalizer.normalizeHost(host)
        val base = baseUrlForHost(normalized)
        val discovered = runCatching {
            getJson<OAuthServerMetadata>(
                normalized,
                "$base/.well-known/oauth-authorization-server",
                token = null,
            )
        }.getOrNull()

        return OAuthServerMetadata(
            issuer = discovered?.issuer ?: base,
            authorizationEndpoint = discovered?.authorizationEndpoint ?: "$base/oauth/authorize",
            tokenEndpoint = discovered?.tokenEndpoint ?: "$base/oauth/token",
            revocationEndpoint = discovered?.revocationEndpoint ?: "$base/oauth/revoke",
            codeChallengeMethodsSupported = discovered?.codeChallengeMethodsSupported.orEmpty(),
        )
    }

    override suspend fun registerApp(
        host: String,
        clientName: String,
        redirectUri: String,
        scopes: String,
        website: String?,
    ): OAuthApp {
        val normalized = InstanceNormalizer.normalizeHost(host)
        val form = FormBody.Builder()
            .add("client_name", clientName)
            .add("redirect_uris", redirectUri)
            .add("scopes", scopes)
            .apply {
                if (!website.isNullOrBlank()) add("website", website)
            }
            .build()

        val url = "${baseUrlForHost(normalized)}/api/v1/apps"
        return postFormJson(normalized, url, form)
    }

    override fun buildAuthorizeUrl(
        host: String,
        metadata: OAuthServerMetadata,
        clientId: String,
        redirectUri: String,
        scopes: String,
        pkce: PkceChallenge,
    ): String {
        val normalized = InstanceNormalizer.normalizeHost(host)
        val authEndpoint = metadata.authorizationEndpoint ?: "${baseUrlForHost(normalized)}/oauth/authorize"
        val builder = authEndpoint.toHttpUrl().newBuilder()
            .addQueryParameter("response_type", "code")
            .addQueryParameter("client_id", clientId)
            .addQueryParameter("redirect_uri", redirectUri)
            .addQueryParameter("scope", scopes)
            .addQueryParameter("state", pkce.state)

        // RFC 7636: always send PKCE S256 when advertised, or when server metadata wasn't present
        // (Mastodon >= 4.3 supports S256 and older servers ignore unknown query params safely).
        if (metadata.supportsPkceS256() || metadata.codeChallengeMethodsSupported.isEmpty()) {
            builder.addQueryParameter("code_challenge", pkce.codeChallenge)
            builder.addQueryParameter("code_challenge_method", pkce.method)
        }
        return builder.build().toString()
    }

    override suspend fun exchangeCodeForToken(
        host: String,
        metadata: OAuthServerMetadata,
        clientId: String,
        clientSecret: String,
        redirectUri: String,
        code: String,
        codeVerifier: String?,
    ): OAuthToken {
        val normalized = InstanceNormalizer.normalizeHost(host)
        val tokenEndpoint = metadata.tokenEndpoint ?: "${baseUrlForHost(normalized)}/oauth/token"
        val form = FormBody.Builder()
            .add("grant_type", "authorization_code")
            .add("code", code)
            .add("client_id", clientId)
            .add("client_secret", clientSecret)
            .add("redirect_uri", redirectUri)
            .apply {
                if (!codeVerifier.isNullOrBlank()) add("code_verifier", codeVerifier)
            }
            .build()

        return postFormJson(normalized, tokenEndpoint, form)
    }

    override suspend fun revokeToken(
        host: String,
        metadata: OAuthServerMetadata,
        clientId: String,
        clientSecret: String,
        token: String,
    ) {
        val normalized = InstanceNormalizer.normalizeHost(host)
        val revokeEndpoint = metadata.revocationEndpoint ?: "${baseUrlForHost(normalized)}/oauth/revoke"
        val form = FormBody.Builder()
            .add("client_id", clientId)
            .add("client_secret", clientSecret)
            .add("token", token)
            .build()

        executeWithRateLimit(normalized) {
            Request.Builder()
                .url(revokeEndpoint)
                .post(form)
                .build()
        }.use { response ->
            if (!response.isSuccessful && response.code != 404) {
                throw toApiException(response)
            }
        }
    }

    override suspend fun verifyCredentials(context: AccountContext): Account {
        val normalized = InstanceNormalizer.normalizeHost(context.serverHost)
        val url = "${baseUrlForHost(normalized)}/api/v1/accounts/verify_credentials"
        return getJson(normalized, url, token = context.accessToken)
    }

    override suspend fun fetchFollowing(
        context: AccountContext,
        accountId: String,
        pageUrl: String?,
    ): PagedResult<Account> {
        val normalized = InstanceNormalizer.normalizeHost(context.serverHost)
        val targetUrl = pageUrl ?: "${baseUrlForHost(normalized)}/api/v1/accounts/$accountId/following?limit=80"
        return fetchPaged(normalized, targetUrl, context.accessToken)
    }

    override suspend fun fetchMutes(
        context: AccountContext,
        pageUrl: String?,
    ): PagedResult<Account> {
        val normalized = InstanceNormalizer.normalizeHost(context.serverHost)
        val targetUrl = pageUrl ?: "${baseUrlForHost(normalized)}/api/v1/mutes?limit=80"
        return fetchPaged(normalized, targetUrl, context.accessToken)
    }

    override suspend fun fetchBlocks(
        context: AccountContext,
        pageUrl: String?,
    ): PagedResult<Account> {
        val normalized = InstanceNormalizer.normalizeHost(context.serverHost)
        val targetUrl = pageUrl ?: "${baseUrlForHost(normalized)}/api/v1/blocks?limit=80"
        return fetchPaged(normalized, targetUrl, context.accessToken)
    }

    override suspend fun fetchAccountStatuses(
        context: AccountContext,
        accountId: String,
        minId: String?,
        excludeReplies: Boolean,
        excludeReblogs: Boolean,
        pageUrl: String?,
    ): PagedResult<Status> {
        val normalized = InstanceNormalizer.normalizeHost(context.serverHost)
        val targetUrl = pageUrl ?: "${baseUrlForHost(normalized)}/api/v1/accounts/$accountId/statuses".toHttpUrl().newBuilder()
            .addQueryParameter("limit", "40")
            .addQueryParameter("exclude_replies", excludeReplies.toString())
            .addQueryParameter("exclude_reblogs", excludeReblogs.toString())
            .apply {
                if (!minId.isNullOrBlank()) addQueryParameter("min_id", minId)
            }
            .build()
            .toString()
        return fetchPaged(normalized, targetUrl, context.accessToken)
    }

    override suspend fun fetchStatus(context: AccountContext, statusId: String): Status {
        val normalized = InstanceNormalizer.normalizeHost(context.serverHost)
        return getJson(normalized, "${baseUrlForHost(normalized)}/api/v1/statuses/$statusId", context.accessToken)
    }

    override suspend fun fetchStatusContext(context: AccountContext, statusId: String): StatusContext {
        val normalized = InstanceNormalizer.normalizeHost(context.serverHost)
        return getJson(normalized, "${baseUrlForHost(normalized)}/api/v1/statuses/$statusId/context", context.accessToken)
    }

    override suspend fun favouriteStatus(context: AccountContext, statusId: String, active: Boolean): Status {
        val action = if (active) "favourite" else "unfavourite"
        return postAuthedJson(context, "/api/v1/statuses/$statusId/$action", FormBody.Builder().build())
    }

    override suspend fun reblogStatus(context: AccountContext, statusId: String, active: Boolean, visibility: String): Status {
        val action = if (active) "reblog" else "unreblog"
        val form = FormBody.Builder().apply {
            if (active) add("visibility", visibility)
        }.build()
        return postAuthedJson(context, "/api/v1/statuses/$statusId/$action", form)
    }

    override suspend fun bookmarkStatus(context: AccountContext, statusId: String, active: Boolean): Status {
        val action = if (active) "bookmark" else "unbookmark"
        return postAuthedJson(context, "/api/v1/statuses/$statusId/$action", FormBody.Builder().build())
    }

    override suspend fun fetchAccount(context: AccountContext, accountId: String): Account {
        val normalized = InstanceNormalizer.normalizeHost(context.serverHost)
        return getJson(normalized, "${baseUrlForHost(normalized)}/api/v1/accounts/$accountId", context.accessToken)
    }

    override suspend fun followAccount(context: AccountContext, accountId: String, follow: Boolean) {
        val action = if (follow) "follow" else "unfollow"
        postAuthedEmpty(context, "/api/v1/accounts/$accountId/$action", FormBody.Builder().build())
    }

    override suspend fun muteAccount(context: AccountContext, accountId: String, mute: Boolean) {
        val action = if (mute) "mute" else "unmute"
        postAuthedEmpty(context, "/api/v1/accounts/$accountId/$action", FormBody.Builder().build())
    }

    override suspend fun blockAccount(context: AccountContext, accountId: String, block: Boolean) {
        val action = if (block) "block" else "unblock"
        postAuthedEmpty(context, "/api/v1/accounts/$accountId/$action", FormBody.Builder().build())
    }

    override suspend fun blockDomain(context: AccountContext, domain: String, block: Boolean) {
        val normalized = InstanceNormalizer.normalizeHost(context.serverHost)
        val url = "${baseUrlForHost(normalized)}/api/v1/domain_blocks"
        val form = FormBody.Builder().add("domain", domain).build()
        executeWithRateLimit(normalized) {
            Request.Builder()
                .url(url)
                .header("Authorization", "Bearer ${context.accessToken}")
                .apply { if (block) post(form) else delete(form) }
                .build()
        }.use { response ->
            if (!response.isSuccessful) throw toApiException(response)
        }
    }

    override suspend fun reportAccount(context: AccountContext, accountId: String, statusIds: List<String>, comment: String) {
        val form = FormBody.Builder()
            .add("account_id", accountId)
            .add("comment", comment)
            .apply {
                statusIds.forEach { add("status_ids[]", it) }
            }
            .build()
        postAuthedEmpty(context, "/api/v1/reports", form)
    }

    override suspend fun fetchNotifications(context: AccountContext, pageUrl: String?): PagedResult<NotificationItem> {
        val normalized = InstanceNormalizer.normalizeHost(context.serverHost)
        val targetUrl = pageUrl ?: "${baseUrlForHost(normalized)}/api/v1/notifications?limit=40"
        return fetchPaged(normalized, targetUrl, context.accessToken)
    }

    override suspend fun search(context: AccountContext, query: String, resolve: Boolean): SearchResults {
        val normalized = InstanceNormalizer.normalizeHost(context.serverHost)
        val url = "${baseUrlForHost(normalized)}/api/v2/search".toHttpUrl().newBuilder()
            .addQueryParameter("q", query)
            .addQueryParameter("resolve", resolve.toString())
            .build()
            .toString()
        return getJson(normalized, url, context.accessToken)
    }

    override suspend fun createStatus(context: AccountContext, request: CreateStatusRequest): Status {
        val normalized = InstanceNormalizer.normalizeHost(context.serverHost)
        val form = FormBody.Builder()
            .add("status", request.status)
            .add("visibility", request.visibility)
            .apply {
                if (request.sensitive) add("sensitive", "true")
                if (!request.spoilerText.isNullOrBlank()) add("spoiler_text", request.spoilerText)
                if (!request.inReplyToId.isNullOrBlank()) add("in_reply_to_id", request.inReplyToId)
                if (!request.language.isNullOrBlank()) add("language", request.language)
                if (!request.scheduledAt.isNullOrBlank()) add("scheduled_at", request.scheduledAt)
                request.mediaIds.forEach { add("media_ids[]", it) }
                if (request.pollOptions.size >= 2) {
                    request.pollOptions.forEach { add("poll[options][]", it) }
                    add("poll[expires_in]", request.pollExpiresInSeconds.toString())
                }
            }
            .build()

        return executeWithRateLimit(normalized) {
            Request.Builder()
                .url("${baseUrlForHost(normalized)}/api/v1/statuses")
                .header("Authorization", "Bearer ${context.accessToken}")
                .header("Idempotency-Key", request.idempotencyKey)
                .post(form)
                .build()
        }.use { response ->
            if (!response.isSuccessful) throw toApiException(response)
            json.decodeFromString<Status>(response.body?.string().orEmpty())
        }
    }

    override suspend fun editStatus(context: AccountContext, statusId: String, status: String, spoilerText: String?): Status {
        val normalized = InstanceNormalizer.normalizeHost(context.serverHost)
        val form = FormBody.Builder()
            .add("status", status)
            .apply { if (!spoilerText.isNullOrBlank()) add("spoiler_text", spoilerText) }
            .build()
        return executeWithRateLimit(normalized) {
            Request.Builder()
                .url("${baseUrlForHost(normalized)}/api/v1/statuses/$statusId")
                .header("Authorization", "Bearer ${context.accessToken}")
                .put(form)
                .build()
        }.use { response ->
            if (!response.isSuccessful) throw toApiException(response)
            json.decodeFromString<Status>(response.body?.string().orEmpty())
        }
    }

    override suspend fun deleteStatus(context: AccountContext, statusId: String) {
        val normalized = InstanceNormalizer.normalizeHost(context.serverHost)
        executeWithRateLimit(normalized) {
            Request.Builder()
                .url("${baseUrlForHost(normalized)}/api/v1/statuses/$statusId")
                .header("Authorization", "Bearer ${context.accessToken}")
                .delete()
                .build()
        }.use { response ->
            if (!response.isSuccessful) throw toApiException(response)
        }
    }

    override suspend fun uploadMedia(
        context: AccountContext,
        bytes: ByteArray,
        mimeType: String,
        fileName: String,
        description: String?,
    ): UploadedMedia {
        val normalized = InstanceNormalizer.normalizeHost(context.serverHost)
        val body = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("file", fileName, bytes.toRequestBody(mimeType.toMediaType()))
            .apply {
                if (!description.isNullOrBlank()) addFormDataPart("description", description)
            }
            .build()

        val initial = executeWithRateLimit(normalized) {
            Request.Builder()
                .url("${baseUrlForHost(normalized)}/api/v2/media")
                .header("Authorization", "Bearer ${context.accessToken}")
                .post(body)
                .build()
        }.use { response ->
            if (!response.isSuccessful) throw toApiException(response)
            response.code to json.decodeFromString<UploadedMedia>(response.body?.string().orEmpty())
        }

        var media = initial.second
        if (initial.first == 202 || media.url == null) {
            repeat(15) {
                delay(1_000L)
                val polled = getJson<UploadedMedia>(
                    normalized,
                    "${baseUrlForHost(normalized)}/api/v1/media/${media.id}",
                    context.accessToken,
                )
                media = polled
                if (polled.url != null) return media
            }
        }
        return media
    }

    private suspend inline fun <reified T> postAuthedJson(
        context: AccountContext,
        path: String,
        form: FormBody,
    ): T {
        val normalized = InstanceNormalizer.normalizeHost(context.serverHost)
        return executeWithRateLimit(normalized) {
            Request.Builder()
                .url("${baseUrlForHost(normalized)}$path")
                .header("Authorization", "Bearer ${context.accessToken}")
                .post(form)
                .build()
        }.use { response ->
            if (!response.isSuccessful) throw toApiException(response)
            json.decodeFromString<T>(response.body?.string().orEmpty())
        }
    }

    private suspend fun postAuthedEmpty(
        context: AccountContext,
        path: String,
        form: FormBody,
    ) {
        val normalized = InstanceNormalizer.normalizeHost(context.serverHost)
        executeWithRateLimit(normalized) {
            Request.Builder()
                .url("${baseUrlForHost(normalized)}$path")
                .header("Authorization", "Bearer ${context.accessToken}")
                .post(form)
                .build()
        }.use { response ->
            if (!response.isSuccessful) throw toApiException(response)
        }
    }

    private suspend inline fun <reified T> fetchPaged(
        host: String,
        url: String,
        token: String,
    ): PagedResult<T> {
        return executeWithRateLimit(host) {
            Request.Builder()
                .url(url)
                .header("Authorization", "Bearer $token")
                .get()
                .build()
        }.use { response ->
            if (!response.isSuccessful) throw toApiException(response)
            val body = response.body?.string().orEmpty()
            val items = json.decodeFromString<List<T>>(body)
            val links = LinkHeader.parse(response.header("Link"))
            PagedResult(items = items, links = links)
        }
    }

    override suspend fun resolveWebFinger(handle: String): WebFingerResponse {
        val clean = handle.trim().removePrefix("@")
        val host = InstanceNormalizer.normalizeHost(clean)
        val url = "${baseUrlForHost(host)}/.well-known/webfinger".toHttpUrl().newBuilder()
            .addQueryParameter("resource", "acct:$clean")
            .build()
            .toString()
        return getJson(host, url, token = null)
    }

    private suspend inline fun <reified T> getJson(
        host: String,
        url: String,
        token: String?,
    ): T {
        return executeWithRateLimit(host) {
            Request.Builder()
                .url(url)
                .apply {
                    if (!token.isNullOrBlank()) header("Authorization", "Bearer $token")
                }
                .get()
                .build()
        }.use { response ->
            if (!response.isSuccessful) throw toApiException(response)
            val body = response.body?.string().orEmpty()
            json.decodeFromString<T>(body)
        }
    }

    private suspend inline fun <reified T> postFormJson(
        host: String,
        url: String,
        form: FormBody,
    ): T {
        return executeWithRateLimit(host) {
            Request.Builder()
                .url(url)
                .post(form)
                .build()
        }.use { response ->
            if (!response.isSuccessful) throw toApiException(response)
            val body = response.body?.string().orEmpty()
            json.decodeFromString<T>(body)
        }
    }

    private suspend fun executeWithRateLimit(
        host: String,
        maxRetries: Int = 2,
        buildRequest: () -> Request,
    ): Response {
        var attempt = 0
        while (true) {
            rateLimiter.awaitPermit(host)
            val response = withContext(Dispatchers.IO) {
                client.newCall(buildRequest()).execute()
            }
            rateLimiter.recordHeaders(
                host = host,
                statusCode = response.code,
                retryAfterHeader = response.header("Retry-After"),
                remainingHeader = response.header("X-RateLimit-Remaining"),
                resetHeader = response.header("X-RateLimit-Reset"),
            )
            if (response.code == 429 && attempt < maxRetries) {
                response.close()
                attempt++
                continue
            }
            return response
        }
    }

    private fun toApiException(response: Response): FediverseApiException {
        val rawBody = response.body?.string().orEmpty()
        val parsed = runCatching { json.decodeFromString<MastodonErrorBody>(rawBody) }.getOrNull()
        val msg = parsed?.errorDescription ?: parsed?.error ?: parsed?.detail ?: "HTTP ${response.code}"
        return if (response.code == 401) {
            FediverseApiException.Unauthorized(msg)
        } else {
            FediverseApiException.HttpError(response.code, msg, parsed?.error)
        }
    }
}
