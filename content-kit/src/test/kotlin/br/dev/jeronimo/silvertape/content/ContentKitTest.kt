// SilverTape — https://github.com/jeronimofs/silvertape-app-android
// Copyright 2026 Jerônimo Fagundes da Silva
// Licensed under the PolyForm Noncommercial License 1.0.0
// (see LICENSE). Required Notice: Copyright 2026 Jerônimo Fagundes da Silva.

package br.dev.jeronimo.silvertape.content

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.random.Random

@Serializable
private data class CorpusEntry(val lang: String, val text: String)

@Serializable
private data class CorpusFile(val positives: List<CorpusEntry>, val negatives: List<CorpusEntry>)

class ContentKitTest {
    private val json = Json { ignoreUnknownKeys = true }

    private fun sharedFile(name: String): File {
        val candidates = listOf(
            File("../shared/$name"),
            File("shared/$name"),
        )
        return candidates.first { it.exists() }
    }

    @Test
    fun htmlConverterStripsInvisibleSpansAndExtractsLinks() {
        val html = """
            <p>Hello <strong>world</strong> &amp; <a href="https://example.social/tags/ai">#<span>ai</span></a></p>
            <p><a href="https://example.org/very/long/path"><span class="invisible">https://</span><span class="ellipsis">example.org/very/lo</span><span class="invisible">ng/path</span></a></p>
            <ul><li>One</li><li>Two</li></ul>
        """.trimIndent()
        val converted = HtmlContentConverter.convert(html)
        assertTrue(converted.plainText.contains("Hello world & #ai"))
        assertTrue(converted.plainText.contains("example.org/very/lo"))
        assertFalse(converted.plainText.contains("https://"))
        assertTrue(converted.plainText.contains("• One"))
        assertTrue(converted.spans.any { it.kind == SpanKind.BOLD })
        assertTrue(converted.spans.any { it.kind == SpanKind.LINK && it.url == "https://example.org/very/long/path" })
    }

    @Test
    fun optOutMatcherPassesFullMultilingualCorpusAndFailClosed() {
        val patternsJson = sharedFile("OptOutPatterns.json").readText()
        val corpusJson = sharedFile("OptOutCorpus.json").readText()
        val corpus = json.decodeFromString<CorpusFile>(corpusJson)
        val matcher = OptOutMatcher.fromJson(patternsJson, includeConfigurableBotRules = true)

        assertTrue("Expected >= 150 positives", corpus.positives.size >= 150)
        assertTrue("Expected >= 150 negatives", corpus.negatives.size >= 150)
        assertTrue("Expected >= 6 languages", corpus.positives.map { it.lang }.distinct().size >= 6)

        for (entry in corpus.positives) {
            val res = matcher.evaluate(OptOutProfileInput(noteHtml = "<p>${entry.text}</p>"))
            assertFalse("Positive should be excluded (${entry.lang}): ${entry.text}", res.eligible)
            assertNotNull(res.ruleId)
        }
        for (entry in corpus.negatives) {
            val res = matcher.evaluate(OptOutProfileInput(noteHtml = "<p>${entry.text}</p>"))
            assertTrue("Negative should be eligible (${entry.lang}): ${entry.text} -> ${res.ruleId} (${res.matchedText})", res.eligible)
        }

        // Fail-closed on null profile or null noteHtml
        assertFalse(matcher.evaluate(null).eligible)
        assertFalse(matcher.evaluate(OptOutProfileInput(displayName = "Alice", noteHtml = null)).eligible)

        // Matches profile fields too
        val fieldMatch = matcher.evaluate(
            OptOutProfileInput(
                displayName = "Alice",
                noteHtml = "<p>Photographer</p>",
                fieldPairs = listOf("AI Policy" to "No-AI please"),
            ),
        )
        assertFalse(fieldMatch.eligible)
    }

    @Test
    fun clusterBuilderGroupsThreadsAndSplitsAuthorBundlesNewestFirst() {
        val posts = listOf(
            DigestSourcePost("1", "a1", "Alice", 100L, "Thread root"),
            DigestSourcePost("2", "a1", "Alice", 200L, "Thread reply", inReplyToId = "1"),
            DigestSourcePost("3", "b1", "Bob", 150L, "Bob standalone 1"),
            DigestSourcePost("4", "b1", "Bob", 300L, "Bob standalone 2"),
        )
        val clusters = ClusterBuilder.build(posts, maxTokensPerBundle = 500)
        assertEquals(2, clusters.size)
        // Newest cluster first (Bob has post at 300L, Alice thread newest is 200L)
        assertEquals(ClusterKind.AUTHOR_BUNDLE, clusters[0].kind)
        assertEquals(listOf("3", "4"), clusters[0].statusIds)
        assertEquals(ClusterKind.THREAD, clusters[1].kind)
        assertEquals(listOf("1", "2"), clusters[1].statusIds)
    }

    @Test
    fun threadSplitterRespectsMastodonCountingAndPropertyInvariants() {
        val url = "https://example.social/users/alice/statuses/123456789012345678901234567890"
        val mention = "@alice@mastodon.example.social"
        val counted = ThreadSplitter.countCharacters("Hi $mention check $url :blobcat:")
        // "Hi " (3) + "@alice" (6) + " check " (7) + 23 + " " (1) + ":blobcat:" (9) = 49
        assertEquals(49, counted)

        val rng = Random(42)
        val tokens = listOf(
            "Hello",
            "world.",
            "Olá!",
            "👨‍👩‍👧‍👦",
            "café\u0301",
            "日本語テスト",
            "مرحبا",
            "https://example.org/a/very/long/url/that/counts/as/23/chars",
            "@bob@remote.social",
            "#fediverse",
            ":rainbow_flag:",
        )

        repeat(40) {
            val raw = buildString {
                repeat(45) { idx ->
                    append(tokens[rng.nextInt(tokens.size)])
                    append(if (idx % 9 == 8) "\n\n" else " ")
                }
            }.trim()

            val parts = ThreadSplitter.split(raw, maxCharacters = 140, urlReservedChars = 23, includeNumbering = true)
            assertTrue(parts.isNotEmpty())
            for (part in parts) {
                assertTrue("Part exceeded limit: ${part.countedLength}", part.countedLength <= 140)
            }
            val rejoined = parts.joinToString(" ") { p ->
                if (parts.size > 1) p.text.replace(Regex(""" \(\d+/\d+\)$"""), "") else p.text
            }
            val normOriginal = raw.replace(Regex("""\s+"""), " ")
            val normRejoined = rejoined.replace(Regex("""\s+"""), " ")
            assertEquals(normOriginal, normRejoined)
        }
    }
}
