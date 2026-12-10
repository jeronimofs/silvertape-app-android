// SilverTape — https://github.com/jeronimofs/silvertape-app-android
// Copyright 2026 Jerônimo Fagundes da Silva
// Licensed under the PolyForm Noncommercial License 1.0.0
// (see LICENSE). Required Notice: Copyright 2026 Jerônimo Fagundes da Silva.

package br.dev.jeronimo.silvertape.fediverse

import java.net.IDN
import java.net.URI
import java.util.Locale

/**
 * Normalizes user-entered instance hosts or handles (`@user@domain`, `https://domain/`,
 * IDN domains) into canonical ASCII punycode hostnames (RFC 3986 / IDNA).
 */
object InstanceNormalizer {
    fun normalizeHost(rawInput: String): String {
        val trimmed = rawInput.trim()
        require(trimmed.isNotEmpty()) { "Instance host cannot be blank." }

        val withoutScheme = if (trimmed.contains("://")) {
            val uri = URI(trimmed)
            require(uri.scheme.equals("https", ignoreCase = true) || uri.scheme.equals("http", ignoreCase = true)) {
                "Unsupported URI scheme: ${uri.scheme}"
            }
            uri.host ?: throw IllegalArgumentException("Missing host in URI: $trimmed")
        } else {
            val candidate = trimmed
                .substringBefore('/')
                .substringBefore('?')
                .substringBefore('#')
            if (candidate.contains('@')) {
                val afterAt = candidate.substringAfterLast('@')
                require(afterAt.isNotEmpty()) { "Missing host in handle: $trimmed" }
                afterAt
            } else {
                candidate
            }
        }

        val hostWithoutPort = withoutScheme.substringBefore(':')
        val ascii = IDN.toASCII(hostWithoutPort.lowercase(Locale.ROOT), IDN.ALLOW_UNASSIGNED)
            .trimEnd('.')
        require(ascii.isNotEmpty() && ascii.contains('.')) {
            "Invalid instance host: $rawInput"
        }
        return ascii
    }

    fun normalizeBaseUrl(rawInput: String): String = "https://${normalizeHost(rawInput)}"
}
