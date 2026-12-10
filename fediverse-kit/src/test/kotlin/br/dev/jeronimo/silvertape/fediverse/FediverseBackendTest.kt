// SilverTape — https://github.com/jeronimofs/silvertape-app-android
// Copyright 2026 Jerônimo Fagundes da Silva
// Licensed under the PolyForm Noncommercial License 1.0.0
// (see LICENSE). Required Notice: Copyright 2026 Jerônimo Fagundes da Silva.

package br.dev.jeronimo.silvertape.fediverse

import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class FediverseBackendTest {
    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun backend(rateLimiter: RateLimiter = RateLimiter()): MastodonApiBackend {
        val base = server.url("").toString().trimEnd('/')
        return MastodonApiBackend(
            rateLimiter = rateLimiter,
            baseUrlForHost = { base },
        )
    }

    @Test
    fun normalizesHandlesUrlsAndIdnDomains() {
        assertEquals("mastodon.social", InstanceNormalizer.normalizeHost("https://mastodon.social/"))
        assertEquals("mastodon.social", InstanceNormalizer.normalizeHost("@alice@Mastodon.Social"))
        assertEquals("xn--bcher-kva.example", InstanceNormalizer.normalizeHost("bücher.example"))
    }

    @Test
    fun pkceProducesValidS256Challenge() {
        val pkce = PkceHelper.generate()
        assertTrue(pkce.codeVerifier.length >= 43)
        assertEquals("S256", pkce.method)
        assertEquals(pkce.codeChallenge, PkceHelper.challengeFor(pkce.codeVerifier))
    }

    @Test
    fun oauthDiscoveryPkceTokenExchangeAndRevoke() = runTest {
        val base = server.url("").toString().trimEnd('/')
        server.enqueue(
            MockResponse().setBody(
                """
                {
                  "issuer": "$base",
                  "authorization_endpoint": "$base/oauth/authorize",
                  "token_endpoint": "$base/oauth/token",
                  "revocation_endpoint": "$base/oauth/revoke",
                  "code_challenge_methods_supported": ["S256"]
                }
                """.trimIndent(),
            ),
        )
        server.enqueue(MockResponse().setBody("""{"id":"1","client_id":"cid","client_secret":"csec"}"""))
        server.enqueue(MockResponse().setBody("""{"access_token":"tok123","token_type":"Bearer","scope":"read write"}"""))
        server.enqueue(MockResponse().setResponseCode(200).setBody("{}"))

        val api = backend()
        val meta = api.discoverOAuthMetadata("example.social")
        assertTrue(meta.supportsPkceS256())

        val app = api.registerApp("example.social", "SilverTape", "br.dev.jeronimo.silvertape://oauth/callback")
        val pkce = PkceHelper.generate()
        val authUrl = api.buildAuthorizeUrl(
            host = "example.social",
            metadata = meta,
            clientId = app.clientId,
            redirectUri = "br.dev.jeronimo.silvertape://oauth/callback",
            scopes = "read write",
            pkce = pkce,
        )
        assertTrue(authUrl.contains("code_challenge=${pkce.codeChallenge}"))
        assertTrue(authUrl.contains("code_challenge_method=S256"))
        assertTrue(authUrl.contains("state=${pkce.state}"))

        val token = api.exchangeCodeForToken(
            host = "example.social",
            metadata = meta,
            clientId = app.clientId,
            clientSecret = app.clientSecret,
            redirectUri = "br.dev.jeronimo.silvertape://oauth/callback",
            code = "authcode",
            codeVerifier = pkce.codeVerifier,
        )
        assertEquals("tok123", token.accessToken)

        api.revokeToken("example.social", meta, app.clientId, app.clientSecret, token.accessToken)
        assertEquals(4, server.requestCount)
    }

    @Test
    fun parsesLinkPaginationAndTolerantJson() = runTest {
        val base = server.url("").toString().trimEnd('/')
        server.enqueue(
            MockResponse()
                .addHeader("Link", """<$base/api/v1/accounts/1/following?max_id=50>; rel="next", <$base/api/v1/accounts/1/following?min_id=99>; rel="prev"""")
                .setBody(
                    """
                    [
                      {"id": "10", "acct": "alice", "display_name": "Alice", "unknown_server_field": true},
                      {"id": "11", "acct": "bob", "fields": [{"name": "AI", "value": "no AI"}]}
                    ]
                    """.trimIndent(),
                ),
        )

        val ctx = AccountContext(
            serverHost = "example.social",
            accountId = "1",
            accessToken = "tok",
            clientId = "cid",
            clientSecret = "csec",
            handle = "me@example.social",
            displayName = "Me",
        )
        val page = backend().fetchFollowing(ctx)
        assertEquals(2, page.items.size)
        assertEquals("Alice", page.items[0].displayName)
        assertEquals("no AI", page.items[1].fields[0].value)
        assertEquals("$base/api/v1/accounts/1/following?max_id=50", page.links.nextUrl)
        assertEquals("$base/api/v1/accounts/1/following?min_id=99", page.links.prevUrl)
    }

    @Test
    fun backsOffOn429WithRetryAfter() = runTest {
        val sleptMs = mutableListOf<Long>()
        val limiter = RateLimiter(
            nowMs = { 1_000L },
            sleeper = { sleptMs.add(it) },
        )
        server.enqueue(MockResponse().setResponseCode(429).addHeader("Retry-After", "3").setBody("""{"error":"rate limited"}"""))
        server.enqueue(MockResponse().setBody("""{"domain":"example.social","configuration":{"statuses":{"max_characters":500}}}"""))

        val info = backend(limiter).fetchInstanceInfo("example.social")
        assertEquals(500, info.toSnapshot().maxCharacters)
        assertEquals(listOf(3_000L), sleptMs)
    }

    @Test
    fun surfaces401AsUnauthorized() = runTest {
        server.enqueue(MockResponse().setResponseCode(401).setBody("""{"error":"The access token is invalid"}"""))
        val ctx = AccountContext("example.social", "1", "bad", "cid", "csec", "me@example.social", "Me")
        var caught: FediverseApiException.Unauthorized? = null
        try {
            backend().verifyCredentials(ctx)
        } catch (e: FediverseApiException.Unauthorized) {
            caught = e
        }
        assertNotNull(caught)
        assertEquals(401, caught?.statusCode)
    }

    @Test
    fun createStatusSendsIdempotencyKeyAndUploadMediaPolls202() = runTest {
        server.enqueue(MockResponse().setResponseCode(202).setBody("""{"id":"m1","type":"image","url":null}"""))
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"id":"m1","type":"image","url":"https://cdn.example/m1.jpg"}"""))
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"id":"st1","content":"Hello"}"""))

        val ctx = AccountContext("example.social", "1", "tok", "cid", "csec", "me@example.social", "Me")
        val api = backend()
        val media = api.uploadMedia(ctx, byteArrayOf(1, 2, 3), "image/jpeg", "pic.jpg", "Alt text")
        assertEquals("https://cdn.example/m1.jpg", media.url)

        val st = api.createStatus(
            ctx,
            CreateStatusRequest(
                status = "Hello",
                idempotencyKey = "idem-123",
                mediaIds = listOf(media.id),
            ),
        )
        assertEquals("st1", st.id)

        val r1 = server.takeRequest()
        val r2 = server.takeRequest()
        val r3 = server.takeRequest()
        assertEquals("/api/v2/media", r1.path)
        assertEquals("/api/v1/media/m1", r2.path)
        assertEquals("idem-123", r3.getHeader("Idempotency-Key"))
    }
}
