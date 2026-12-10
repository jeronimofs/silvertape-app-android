// SilverTape — https://github.com/jeronimofs/silvertape-app-android
// Copyright 2026 Jerônimo Fagundes da Silva
// Licensed under the PolyForm Noncommercial License 1.0.0
// (see LICENSE). Required Notice: Copyright 2026 Jerônimo Fagundes da Silva.

package br.dev.jeronimo.silvertape.content

import kotlin.math.ceil

/**
 * Conservative token estimator and budget calculator (§6.6).
 * 1 token ≈ 3.5 Latin characters; ≈ 1 token per CJK character.
 */
object TokenBudget {
    const val DEFAULT_CONTEXT_LIMIT = 4096
    const val DEFAULT_RESERVED_TOKENS = 700

    fun usableInputBudget(
        contextLimit: Int = DEFAULT_CONTEXT_LIMIT,
        reservedForPromptAndOutput: Int = DEFAULT_RESERVED_TOKENS,
    ): Int = (contextLimit - reservedForPromptAndOutput).coerceAtLeast(256)

    fun estimateTokens(text: String): Int {
        if (text.isEmpty()) return 0
        var cjkCount = 0
        var otherCount = 0
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            if (isCjk(cp)) cjkCount++ else otherCount++
            i += Character.charCount(cp)
        }
        val otherTokens = ceil(otherCount / 3.5).toInt()
        return (cjkCount + otherTokens).coerceAtLeast(1)
    }

    private fun isCjk(cp: Int): Boolean =
        (cp in 0x4E00..0x9FFF) ||
            (cp in 0x3400..0x4DBF) ||
            (cp in 0x3040..0x30FF) ||
            (cp in 0xAC00..0xD7AF)
}
