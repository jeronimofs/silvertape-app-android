// SilverTape — https://github.com/jeronimofs/silvertape-app-android
// Copyright 2026 Jerônimo Fagundes da Silva
// Licensed under the PolyForm Noncommercial License 1.0.0
// (see LICENSE). Required Notice: Copyright 2026 Jerônimo Fagundes da Silva.

package br.dev.jeronimo.silvertape.content

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.text.Normalizer
import java.util.Locale

@Serializable
data class OptOutPatternFile(
    val version: Int = 1,
    val patterns: List<OptOutPatternEntry> = emptyList(),
)

@Serializable
data class OptOutPatternEntry(
    val id: String,
    val lang: String,
    val regex: String,
    val configurable: Boolean = false,
)

data class OptOutProfileInput(
    val displayName: String? = null,
    val noteHtml: String? = null,
    val acct: String? = null,
    val fieldPairs: List<Pair<String, String>> = emptyList(),
)

data class OptOutResult(
    val eligible: Boolean,
    val ruleId: String? = null,
    val matchedText: String? = null,
    val reason: String? = null,
)

/**
 * Deterministic, fail-closed AI opt-out detector (§7.2).
 */
class OptOutMatcher(
    patterns: List<OptOutPatternEntry>,
    private val includeConfigurableBotRules: Boolean = true,
) {
    private val compiled: List<Pair<OptOutPatternEntry, Regex>> = patterns
        .filter { includeConfigurableBotRules || !it.configurable }
        .map { it to Regex(it.regex, setOf(RegexOption.DOT_MATCHES_ALL)) }

    fun evaluate(profile: OptOutProfileInput?): OptOutResult {
        if (profile == null || profile.noteHtml == null) {
            return OptOutResult(
                eligible = false,
                ruleId = "fail-closed-missing-profile",
                reason = "Profile bio could not be evaluated",
            )
        }

        return try {
            val segments = buildList {
                profile.displayName?.let { add(it) }
                profile.acct?.let { add(it) }
                add(HtmlContentConverter.toPlainText(profile.noteHtml))
                profile.fieldPairs.forEach { (k, v) ->
                    add(HtmlContentConverter.toPlainText(k))
                    add(HtmlContentConverter.toPlainText(v))
                }
            }

            for (segment in segments) {
                val normalized = normalize(segment)
                if (normalized.isEmpty()) continue
                for ((entry, regex) in compiled) {
                    val match = regex.find(normalized)
                    if (match != null) {
                        return OptOutResult(
                            eligible = false,
                            ruleId = entry.id,
                            matchedText = match.value,
                            reason = "Profile mentions AI opt-out (${entry.id})",
                        )
                    }
                }
            }
            OptOutResult(eligible = true)
        } catch (_: Throwable) {
            OptOutResult(
                eligible = false,
                ruleId = "fail-closed-error",
                reason = "Profile evaluation error",
            )
        }
    }

    companion object {
        private val COMBINING_MARKS = Regex("""\p{Mn}+""")
        private val APOSTROPHES = Regex("""['’`]""")
        private val PUNCT_OR_UNDERSCORE = Regex("""[^\p{L}\p{N}\s]""")
        private val WHITESPACE = Regex("""\s+""")

        fun fromJson(jsonString: String, includeConfigurableBotRules: Boolean = true): OptOutMatcher {
            val json = Json { ignoreUnknownKeys = true }
            val parsed = json.decodeFromString<OptOutPatternFile>(jsonString)
            return OptOutMatcher(parsed.patterns, includeConfigurableBotRules)
        }

        fun normalize(raw: String): String {
            val plain = HtmlContentConverter.toPlainText(raw)
            val nfkc = Normalizer.normalize(plain, Normalizer.Form.NFKC)
            val nfd = Normalizer.normalize(nfkc, Normalizer.Form.NFD)
            val noMarks = COMBINING_MARKS.replace(nfd, "")
            val lowered = noMarks.lowercase(Locale.ROOT)
            val noApostrophes = APOSTROPHES.replace(lowered, "")
            val spaced = PUNCT_OR_UNDERSCORE.replace(noApostrophes, " ")
            return WHITESPACE.replace(spaced, " ").trim()
        }
    }
}
