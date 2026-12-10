// SilverTape — https://github.com/jeronimofs/silvertape-app-android
// Copyright 2026 Jerônimo Fagundes da Silva
// Licensed under the PolyForm Noncommercial License 1.0.0
// (see LICENSE). Required Notice: Copyright 2026 Jerônimo Fagundes da Silva.

package br.dev.jeronimo.silvertape.content

import org.junit.Assert.assertEquals
import org.junit.Test

class ContentKitTest {
    @Test
    fun specVersionMatches() {
        assertEquals("1.0.0", ContentKit.SPEC_VERSION)
    }
}
