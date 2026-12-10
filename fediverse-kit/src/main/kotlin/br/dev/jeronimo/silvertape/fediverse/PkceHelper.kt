// SilverTape — https://github.com/jeronimofs/silvertape-app-android
// Copyright 2026 Jerônimo Fagundes da Silva
// Licensed under the PolyForm Noncommercial License 1.0.0
// (see LICENSE). Required Notice: Copyright 2026 Jerônimo Fagundes da Silva.

package br.dev.jeronimo.silvertape.fediverse

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

data class PkceChallenge(
    val codeVerifier: String,
    val codeChallenge: String,
    val method: String = "S256",
    val state: String,
)

/**
 * RFC 7636 PKCE generator using S256 and cryptographically random verifier/state.
 */
object PkceHelper {
    private val random = SecureRandom()
    private val encoder = Base64.getUrlEncoder().withoutPadding()

    fun generate(): PkceChallenge {
        val verifierBytes = ByteArray(32)
        random.nextBytes(verifierBytes)
        val verifier = encoder.encodeToString(verifierBytes)

        val stateBytes = ByteArray(24)
        random.nextBytes(stateBytes)
        val state = encoder.encodeToString(stateBytes)

        return PkceChallenge(
            codeVerifier = verifier,
            codeChallenge = challengeFor(verifier),
            state = state,
        )
    }

    fun challengeFor(codeVerifier: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(codeVerifier.toByteArray(Charsets.US_ASCII))
        return encoder.encodeToString(digest)
    }
}
