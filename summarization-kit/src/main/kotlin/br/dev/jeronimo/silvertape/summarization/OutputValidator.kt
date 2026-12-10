// SilverTape — https://github.com/jeronimofs/silvertape-app-android
// Copyright 2026 Jerônimo Fagundes da Silva
// Licensed under the PolyForm Noncommercial License 1.0.0
// (see LICENSE). Required Notice: Copyright 2026 Jerônimo Fagundes da Silva.

package br.dev.jeronimo.silvertape.summarization

/**
 * Validates LLM output (§6.7): non-empty, length-bounded, not an echo of input,
 * and free of runaway token repetition.
 */
object OutputValidator {
    const val FALLBACK_UNSUMMARIZABLE = "Could not be summarized; tap to read the originals."
    private const val MAX_OUTPUT_CHARS = 1200

    sealed class ValidationResult {
        data class Valid(val cleanedText: String) : ValidationResult()
        data class Invalid(val reason: String) : ValidationResult()
    }

    fun validate(rawOutput: String, sourcePosts: List<ClusterPost>): ValidationResult {
        val cleaned = PromptBuilder.stripThinkingBlocks(rawOutput)
            .replace(Regex("""\s+"""), " ")
            .trim()

        if (cleaned.isEmpty()) return ValidationResult.Invalid("Empty output")
        if (cleaned.length > MAX_OUTPUT_CHARS) return ValidationResult.Invalid("Output too long")
        if (cleaned.contains("<posts>", ignoreCase = true) || cleaned.contains("</posts>", ignoreCase = true)) {
            return ValidationResult.Invalid("Echoed prompt delimiters")
        }

        val joinedSource = sourcePosts.joinToString(" ") { it.plainText.trim() }
            .replace(Regex("""\s+"""), " ")
            .trim()
        if (joinedSource.length >= 24 && cleaned.equals(joinedSource, ignoreCase = true)) {
            return ValidationResult.Invalid("Copied input verbatim")
        }

        if (hasRunawayRepetition(cleaned)) {
            return ValidationResult.Invalid("Runaway repetition")
        }

        return ValidationResult.Valid(cleaned)
    }

    private fun hasRunawayRepetition(text: String): Boolean {
        val words = text.lowercase().split(Regex("""\s+""")).filter { it.isNotBlank() }
        if (words.size < 8) return false
        var consecutive = 1
        for (i in 1 until words.size) {
            if (words[i] == words[i - 1]) {
                consecutive++
                if (consecutive >= 5) return true
            } else {
                consecutive = 1
            }
        }
        return false
    }
}
