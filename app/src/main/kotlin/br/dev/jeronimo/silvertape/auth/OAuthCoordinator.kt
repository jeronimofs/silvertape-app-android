// SilverTape — https://github.com/jeronimofs/silvertape-app-android
// Copyright 2026 Jerônimo Fagundes da Silva
// Licensed under the PolyForm Noncommercial License 1.0.0
// (see LICENSE). Required Notice: Copyright 2026 Jerônimo Fagundes da Silva.

package br.dev.jeronimo.silvertape.auth

import android.content.Context
import android.net.Uri
import androidx.browser.customtabs.CustomTabsIntent
import br.dev.jeronimo.silvertape.fediverse.AccountContext
import br.dev.jeronimo.silvertape.fediverse.AccountKey
import br.dev.jeronimo.silvertape.fediverse.FediverseBackend
import br.dev.jeronimo.silvertape.fediverse.InstanceNormalizer
import br.dev.jeronimo.silvertape.fediverse.OAuthServerMetadata
import br.dev.jeronimo.silvertape.fediverse.PkceChallenge
import br.dev.jeronimo.silvertape.fediverse.PkceHelper

data class PendingOAuthSession(
    val host: String,
    val metadata: OAuthServerMetadata,
    val clientId: String,
    val clientSecret: String,
    val pkce: PkceChallenge,
)

/**
 * Coordinates RFC 8252 Custom Tabs OAuth 2.0 + PKCE login and token revocation.
 */
class OAuthCoordinator(
    private val backend: FediverseBackend,
    private val accountStore: AccountStore,
) {
    private var pending: PendingOAuthSession? = null

    suspend fun startLogin(context: Context, rawHostInput: String) {
        val host = InstanceNormalizer.normalizeHost(rawHostInput)
        val metadata = backend.discoverOAuthMetadata(host)
        val (clientId, clientSecret) = accountStore.getCachedServerApp(host) ?: run {
            val app = backend.registerApp(
                host = host,
                clientName = CLIENT_NAME,
                redirectUri = REDIRECT_URI,
                scopes = DEFAULT_SCOPES,
            )
            accountStore.cacheServerApp(host, app.clientId, app.clientSecret)
            app.clientId to app.clientSecret
        }

        val pkce = PkceHelper.generate()
        pending = PendingOAuthSession(
            host = host,
            metadata = metadata,
            clientId = clientId,
            clientSecret = clientSecret,
            pkce = pkce,
        )

        val authUrl = backend.buildAuthorizeUrl(
            host = host,
            metadata = metadata,
            clientId = clientId,
            redirectUri = REDIRECT_URI,
            scopes = DEFAULT_SCOPES,
            pkce = pkce,
        )

        CustomTabsIntent.Builder()
            .build()
            .launchUrl(context, Uri.parse(authUrl))
    }

    suspend fun handleRedirect(uri: Uri): AccountContext? {
        if (uri.scheme != REDIRECT_SCHEME || uri.host != REDIRECT_HOST) return null
        val session = pending ?: return null
        pending = null

        val error = uri.getQueryParameter("error")
        if (!error.isNullOrBlank()) {
            val desc = uri.getQueryParameter("error_description") ?: error
            throw IllegalStateException("OAuth error: $desc")
        }

        val returnedState = uri.getQueryParameter("state")
        require(returnedState == session.pkce.state) { "OAuth state mismatch." }

        val code = uri.getQueryParameter("code")
        require(!code.isNullOrBlank()) { "Missing OAuth authorization code." }

        val token = backend.exchangeCodeForToken(
            host = session.host,
            metadata = session.metadata,
            clientId = session.clientId,
            clientSecret = session.clientSecret,
            redirectUri = REDIRECT_URI,
            code = code,
            codeVerifier = session.pkce.codeVerifier,
        )

        val tempContext = AccountContext(
            serverHost = session.host,
            accountId = "",
            accessToken = token.accessToken,
            clientId = session.clientId,
            clientSecret = session.clientSecret,
            handle = "",
            displayName = "",
        )
        val account = backend.verifyCredentials(tempContext)
        val instanceInfo = runCatching { backend.fetchInstanceInfo(session.host) }.getOrNull()

        val finalContext = tempContext.copy(
            accountId = account.id,
            handle = if (account.acct.contains('@')) account.acct else "${account.acct}@${session.host}",
            displayName = account.displayName.ifBlank { account.username },
            avatarUrl = account.avatar,
            instanceConfig = instanceInfo?.toSnapshot() ?: tempContext.instanceConfig,
            lastVerifiedAtEpochMs = System.currentTimeMillis(),
            needsRelogin = false,
        )
        accountStore.upsertAccount(finalContext, setActive = true)
        return finalContext
    }

    suspend fun removeAccount(key: AccountKey) {
        val removed = accountStore.removeAccount(key) ?: return
        runCatching {
            val meta = backend.discoverOAuthMetadata(removed.serverHost)
            backend.revokeToken(
                host = removed.serverHost,
                metadata = meta,
                clientId = removed.clientId,
                clientSecret = removed.clientSecret,
                token = removed.accessToken,
            )
        }
    }

    companion object {
        const val REDIRECT_SCHEME = "br.dev.jeronimo.silvertape"
        const val REDIRECT_HOST = "oauth"
        const val REDIRECT_URI = "$REDIRECT_SCHEME://$REDIRECT_HOST/callback"
        const val CLIENT_NAME = "SilverTape"
        const val DEFAULT_SCOPES = "read write follow"
    }
}
