// SilverTape — https://github.com/jeronimofs/silvertape-app-android
// Copyright 2026 Jerônimo Fagundes da Silva
// Licensed under the PolyForm Noncommercial License 1.0.0
// (see LICENSE). Required Notice: Copyright 2026 Jerônimo Fagundes da Silva.

package br.dev.jeronimo.silvertape.fediverse

import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Instant
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

/**
 * Per-host rate limiter honoring RFC 6585 (429 + Retry-After) and Mastodon's
 * `X-RateLimit-Remaining` / `X-RateLimit-Reset` headers.
 */
class RateLimiter(
    private val nowMs: () -> Long = { System.currentTimeMillis() },
    private val sleeper: suspend (Long) -> Unit = { delay(it) },
) {
    private val mutex = Mutex()
    private val blockedUntilByHost = mutableMapOf<String, Long>()

    suspend fun awaitPermit(host: String) {
        val waitMs = mutex.withLock {
            val until = blockedUntilByHost[host] ?: 0L
            (until - nowMs()).coerceAtLeast(0L)
        }
        if (waitMs > 0L) {
            sleeper(waitMs)
        }
    }

    suspend fun recordHeaders(
        host: String,
        statusCode: Int,
        retryAfterHeader: String?,
        remainingHeader: String?,
        resetHeader: String?,
    ) {
        val now = nowMs()
        val retryUntil = parseRetryAfterMs(retryAfterHeader, now)
        val resetUntil = parseResetMs(resetHeader)
        val remaining = remainingHeader?.trim()?.toIntOrNull()

        val blockUntil = when {
            statusCode == 429 || statusCode == 503 -> {
                retryUntil ?: resetUntil ?: (now + DEFAULT_BACKOFF_MS)
            }
            remaining != null && remaining <= 1 && resetUntil != null && resetUntil > now -> {
                resetUntil
            }
            else -> null
        }

        if (blockUntil != null && blockUntil > now) {
            mutex.withLock {
                val existing = blockedUntilByHost[host] ?: 0L
                if (blockUntil > existing) {
                    blockedUntilByHost[host] = blockUntil
                }
            }
        }
    }

    private fun parseRetryAfterMs(header: String?, now: Long): Long? {
        if (header.isNullOrBlank()) return null
        val trimmed = header.trim()
        trimmed.toLongOrNull()?.let { seconds ->
            return now + (seconds.coerceAtLeast(0L) * 1000L)
        }
        return runCatching {
            ZonedDateTime.parse(trimmed, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli()
        }.getOrNull()
    }

    private fun parseResetMs(header: String?): Long? {
        if (header.isNullOrBlank()) return null
        val trimmed = header.trim()
        trimmed.toLongOrNull()?.let { epochSeconds ->
            return epochSeconds * 1000L
        }
        return runCatching {
            Instant.parse(trimmed).toEpochMilli()
        }.getOrNull()
    }

    private companion object {
        const val DEFAULT_BACKOFF_MS = 5_000L
    }
}
