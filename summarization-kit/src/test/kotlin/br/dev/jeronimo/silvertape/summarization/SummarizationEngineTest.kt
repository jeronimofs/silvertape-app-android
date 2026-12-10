// SilverTape — https://github.com/jeronimofs/silvertape-app-android
// Copyright 2026 Jerônimo Fagundes da Silva
// Licensed under the PolyForm Noncommercial License 1.0.0
// (see LICENSE). Required Notice: Copyright 2026 Jerônimo Fagundes da Silva.

package br.dev.jeronimo.silvertape.summarization

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class SummarizationEngineTest {
    @Test
    fun mockEnginePreservesStatusIDsDeterministically() = runTest {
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

    @Test
    fun promptBuilderStripsThinkingBlocksAndHandlesMalformedOutput() = runTest {
        val cleaned = PromptBuilder.stripThinkingBlocks("<think>internal reasoning</think>\nAlice went hiking.")
        assertEquals("Alice went hiking.", cleaned)

        var calls = 0
        val flakyEngine = object : SummarizationEngine {
            override val id = EngineId.LLAMA_CPP
            override val contextTokenBudget = 4096
            override suspend fun prepare() = Unit
            override suspend fun unload() = Unit
            override suspend fun summarize(request: ClusterRequest): ClusterSummary {
                calls++
                val text = if (calls == 1) "" else "Alice shared photos from her hike."
                return ClusterSummary(request.clusterId, text, request.posts.map { it.id })
            }
        }
        val summarizer = MapReduceSummarizer(flakyEngine)
        val res = summarizer.summarizeCluster(
            ClusterRequest(
                clusterId = "c2",
                languageTag = "en",
                maxSentences = 2,
                posts = listOf(ClusterPost("1", "Alice", "2026-12-10T10:00:00Z", "Hiking photos!")),
            ),
        )
        assertEquals(2, calls)
        assertEquals("Alice shared photos from her hike.", res.text)
    }

    @Test
    fun mapReduceSplitsOversizedClusterAndFallsBackOnPersistentFailure() = runTest {
        val alwaysBadEngine = object : SummarizationEngine {
            override val id = EngineId.LLAMA_CPP
            override val contextTokenBudget = 1000 // usable = 300 tokens
            var callCount = 0
            override suspend fun prepare() = Unit
            override suspend fun unload() = Unit
            override suspend fun summarize(request: ClusterRequest): ClusterSummary {
                callCount++
                return ClusterSummary(request.clusterId, "word ".repeat(10).trim(), request.posts.map { it.id })
            }
        }
        val longBody = "Sentence about hiking in the mountains. ".repeat(35)
        val posts = (1..4).map { idx ->
            ClusterPost("$idx", "Alice", "2026-12-10T10:0$idx:00Z", longBody)
        }
        val summarizer = MapReduceSummarizer(alwaysBadEngine)
        val result = summarizer.summarizeCluster(ClusterRequest("c3", "en", 2, posts))
        assertTrue(alwaysBadEngine.callCount > 2)
        assertEquals(OutputValidator.FALLBACK_UNSUMMARIZABLE, result.text)
        assertEquals(listOf("1", "2", "3", "4"), result.statusIds)
    }

    @Test
    fun llamaCppEngineLifecycleLoadsGeneratesAndUnloads() = runTest {
        val tmpModel = File.createTempFile("test-model", ".gguf").apply {
            writeBytes(byteArrayOf(1, 2, 3, 4))
            deleteOnExit()
        }
        var freedHandle = 0L
        val fakeBridge = object : LlamaNativeBridge {
            override fun isAvailable() = true
            override fun loadModel(modelPath: String, nCtx: Int, nThreads: Int): Long {
                assertEquals(4096, nCtx)
                return 99L
            }
            override fun generate(handle: Long, systemPrompt: String, userMessage: String, maxTokens: Int, temperature: Float, seed: Int): String {
                assertTrue(userMessage.contains("/no_think"))
                return "<think>hmm</think>Summary text."
            }
            override fun freeModel(handle: Long) {
                freedHandle = handle
            }
        }
        val engine = LlamaCppEngine(modelFile = tmpModel, bridge = fakeBridge)
        engine.prepare()
        val out = engine.summarize(
            ClusterRequest("c4", "en", 2, listOf(ClusterPost("1", "Alice", "2026-12-10T10:00:00Z", "Post"))),
        )
        assertEquals("Summary text.", out.text)
        engine.unload()
        assertEquals(99L, freedHandle)
    }

    @Test
    fun geminiNanoHandlesSafetyBlockWithoutRetryingAndFlagsUnsupportedLocale() = runTest {
        var generateCalls = 0
        val adapter = object : GeminiNanoAdapter {
            override suspend fun checkStatus() = GeminiNanoStatus.AVAILABLE
            override suspend fun isLanguageSupported(languageTag: String) = languageTag.startsWith("en")
            override suspend fun generate(systemPrompt: String, userMessage: String): String {
                generateCalls++
                throw GeminiNanoException.SafetyBlocked("Blocked by guardrail")
            }
        }
        val engine = GeminiNanoEngine(adapter)
        engine.prepare()

        val blocked = engine.summarize(
            ClusterRequest("c5", "en", 2, listOf(ClusterPost("1", "Alice", "2026-12-10T10:00:00Z", "Post"))),
        )
        assertEquals(1, generateCalls)
        assertEquals(OutputValidator.FALLBACK_UNSUMMARIZABLE, blocked.text)

        var threwUnsupported = false
        try {
            engine.summarize(
                ClusterRequest("c6", "pt-BR", 2, listOf(ClusterPost("2", "Bob", "2026-12-10T10:00:00Z", "Olá"))),
            )
        } catch (_: GeminiNanoException.UnsupportedLanguage) {
            threwUnsupported = true
        }
        assertTrue(threwUnsupported)
    }
}
