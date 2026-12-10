// SilverTape — https://github.com/jeronimofs/silvertape-app-android
// Copyright 2026 Jerônimo Fagundes da Silva
// Licensed under the PolyForm Noncommercial License 1.0.0
// (see LICENSE). Required Notice: Copyright 2026 Jerônimo Fagundes da Silva.

package br.dev.jeronimo.silvertape.summarization

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class SummarizationEngineTest {
    @Test
    fun mockEnginePreservesStatusIdsDeterministically() = runTest {
        val engine = MockSummarizationEngine()
        engine.prepare()
        val summary = engine.summarize(
            ClusterRequest(
                clusterId = "c1",
                languageTag = "en",
                maxSentences = 2,
                posts = listOf(
                    ClusterPost("101", "Alice", "2026-12-10T10:00:00Z", "Hello world"),
                ),
            ),
        )
        assertEquals(listOf("101"), summary.statusIds)
        engine.unload()
    }
}
