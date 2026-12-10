// SilverTape — https://github.com/jeronimofs/silvertape-app-android
// Copyright 2026 Jerônimo Fagundes da Silva
// Licensed under the PolyForm Noncommercial License 1.0.0
// (see LICENSE). Required Notice: Copyright 2026 Jerônimo Fagundes da Silva.

package br.dev.jeronimo.silvertape.fediverse

import org.junit.Assert.assertEquals
import org.junit.Test

class FediverseBackendTest {
    @Test
    fun backendInterfaceContractCompiles() {
        val backend = object : FediverseBackend {
            override val backendId: String = "mastodon-rest"
        }
        assertEquals("mastodon-rest", backend.backendId)
    }
}
