// SilverTape — https://github.com/jeronimofs/silvertape-app-android
// Copyright 2026 Jerônimo Fagundes da Silva
// Licensed under the PolyForm Noncommercial License 1.0.0
// (see LICENSE). Required Notice: Copyright 2026 Jerônimo Fagundes da Silva.

package br.dev.jeronimo.silvertape.content

import java.text.BreakIterator
import java.util.Locale

data class ThreadPart(
    val index: Int,
    val total: Int,
    val text: String,
    val countedLength: Int,
)

/**
 * Pure Kotlin thread splitter (§10):
 * - Mastodon counting rules: URLs count as [urlReservedChars] (23), remote mentions count
 *   only the local `@user` part, custom `:emoji:` counts as its full shortcode.
 * - Iterative `" (i/n)"` suffix stabilization.
 * - Split preference: paragraph -> sentence -> word -> grapheme cluster.
 * - Never splits inside URLs, mentions, hashtags, custom-emoji shortcodes, or grapheme clusters.
 */
object ThreadSplitter {
    private val URL_REGEX = Regex("""https?://[^\s<>\]\)]+""")
    private val REMOTE_MENTION_REGEX = Regex("""(^|\s)@([A-Za-z0-9_.-]+)@[A-Za-z0-9.-]+\.[A-Za-z]{2,}""")
    private val PROTECTED_TOKEN_REGEX = Regex(
        """https?://[^\s<>\]\)]+|(?:^|\s)@[A-Za-z0-9_.-]+(?:@[A-Za-z0-9.-]+\.[A-Za-z]{2,})?|#[A-Za-z0-9_]+|:[A-Za-z0-9_]+:""",
    )

    fun countCharacters(
        text: String,
        urlReservedChars: Int = 23,
    ): Int {
        var normalized = URL_REGEX.replace(text) { "x".repeat(urlReservedChars) }
        normalized = REMOTE_MENTION_REGEX.replace(normalized) { m -> "${m.groupValues[1]}@${m.groupValues[2]}" }
        return graphemeCount(normalized)
    }

    fun split(
        text: String,
        maxCharacters: Int = 500,
        urlReservedChars: Int = 23,
        includeNumbering: Boolean = true,
        locale: Locale = Locale.getDefault(),
    ): List<ThreadPart> {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return emptyList()
        if (countCharacters(trimmed, urlReservedChars) <= maxCharacters) {
            return listOf(
                ThreadPart(
                    index = 1,
                    total = 1,
                    text = trimmed,
                    countedLength = countCharacters(trimmed, urlReservedChars),
                ),
            )
        }

        var estimatedTotal = 2
        var parts: List<String>
        while (true) {
            val suffixBudget = if (includeNumbering) " ($estimatedTotal/$estimatedTotal)".length else 0
            val partBudget = (maxCharacters - suffixBudget).coerceAtLeast(10)
            parts = splitWithBudget(trimmed, partBudget, urlReservedChars, locale)
            if (!includeNumbering || parts.size <= estimatedTotal) {
                val maxDigitsChanged = parts.size.toString().length != estimatedTotal.toString().length
                if (!maxDigitsChanged || !includeNumbering) break
            }
            if (parts.size == estimatedTotal) break
            estimatedTotal = parts.size
        }

        val total = parts.size
        return parts.mapIndexed { idx, body ->
            val finalText = if (includeNumbering && total > 1) "$body (${idx + 1}/$total)" else body
            ThreadPart(
                index = idx + 1,
                total = total,
                text = finalText,
                countedLength = countCharacters(finalText, urlReservedChars),
            )
        }
    }

    private fun splitWithBudget(
        text: String,
        budget: Int,
        urlReservedChars: Int,
        locale: Locale,
    ): List<String> {
        val result = mutableListOf<String>()
        var remaining = text.trim()
        while (remaining.isNotEmpty()) {
            if (countCharacters(remaining, urlReservedChars) <= budget) {
                result.add(remaining)
                break
            }
            val cut = findBestCutIndex(remaining, budget, urlReservedChars, locale)
            val head = remaining.substring(0, cut).trimEnd()
            if (head.isNotEmpty()) result.add(head)
            remaining = remaining.substring(cut).trimStart()
        }
        return result
    }

    private fun findBestCutIndex(
        text: String,
        budget: Int,
        urlReservedChars: Int,
        locale: Locale,
    ): Int {
        // Binary search max UTF-16 index whose prefix fits budget
        var lo = 1
        var hi = text.length
        while (lo < hi) {
            val mid = (lo + hi + 1) / 2
            if (countCharacters(text.substring(0, mid), urlReservedChars) <= budget) {
                lo = mid
            } else {
                hi = mid - 1
            }
        }
        var maxIdx = snapOutOfProtectedToken(text, lo)
        if (maxIdx <= 0) {
            // Single token longer than budget: fall back to grapheme boundary inside lo
            return snapToGraphemeBoundary(text, lo).coerceAtLeast(1)
        }

        // 1. Paragraph boundary
        val para = text.lastIndexOf("\n\n", maxIdx)
        if (para > 0) return para + 2

        // 2. Sentence boundary
        val sentenceCut = lastBoundaryBefore(BreakIterator.getSentenceInstance(locale), text, maxIdx)
        if (sentenceCut > 0) return sentenceCut

        // 3. Word boundary
        val wordCut = lastWhitespaceBefore(text, maxIdx)
        if (wordCut > 0) return wordCut

        // 4. Grapheme cluster boundary
        return snapToGraphemeBoundary(text, maxIdx).coerceAtLeast(1)
    }

    private fun snapOutOfProtectedToken(text: String, idx: Int): Int {
        for (m in PROTECTED_TOKEN_REGEX.findAll(text)) {
            val start = if (m.value.firstOrNull()?.isWhitespace() == true) m.range.first + 1 else m.range.first
            val end = m.range.last + 1
            if (idx in (start + 1) until end) {
                return start
            }
        }
        return idx
    }

    private fun lastBoundaryBefore(iterator: BreakIterator, text: String, maxIdx: Int): Int {
        iterator.setText(text)
        var best = -1
        var boundary = iterator.first()
        while (boundary != BreakIterator.DONE && boundary <= maxIdx) {
            if (boundary in 1..maxIdx && boundary < text.length && text[boundary - 1].isWhitespace()) {
                best = boundary
            }
            boundary = iterator.next()
        }
        return best
    }

    private fun lastWhitespaceBefore(text: String, maxIdx: Int): Int {
        var i = maxIdx.coerceAtMost(text.length)
        while (i > 0) {
            if (text[i - 1].isWhitespace()) return i
            i--
        }
        return -1
    }

    private fun snapToGraphemeBoundary(text: String, maxIdx: Int): Int {
        val iter = BreakIterator.getCharacterInstance(Locale.ROOT)
        iter.setText(text)
        var last = 0
        var curr = iter.first()
        while (curr != BreakIterator.DONE && curr <= maxIdx) {
            last = curr
            curr = iter.next()
        }
        return last
    }

    private fun graphemeCount(text: String): Int {
        val iter = BreakIterator.getCharacterInstance(Locale.ROOT)
        iter.setText(text)
        var count = 0
        while (iter.next() != BreakIterator.DONE) {
            count++
        }
        return count
    }
}
