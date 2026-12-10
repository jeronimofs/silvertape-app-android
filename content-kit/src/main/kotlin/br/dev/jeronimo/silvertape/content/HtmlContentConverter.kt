// SilverTape — https://github.com/jeronimofs/silvertape-app-android
// Copyright 2026 Jerônimo Fagundes da Silva
// Licensed under the PolyForm Noncommercial License 1.0.0
// (see LICENSE). Required Notice: Copyright 2026 Jerônimo Fagundes da Silva.

package br.dev.jeronimo.silvertape.content

enum class SpanKind {
    LINK,
    BOLD,
    ITALIC,
    CODE,
    STRIKE,
}

data class TextSpan(
    val start: Int,
    val end: Int,
    val kind: SpanKind,
    val url: String? = null,
)

data class ConvertedHtml(
    val plainText: String,
    val spans: List<TextSpan>,
)

/**
 * Tolerant HTML-subset converter for fediverse post bodies and profile notes (§2.2).
 * Does not use WebView or android.text.Html.fromHtml.
 */
object HtmlContentConverter {
    private val TAG_OR_TEXT = Regex("""<([^>]+)>|([^<]+)""")
    private val HREF_REGEX = Regex("""href\s*=\s*(?:"([^"]*)"|'([^']*)')""", RegexOption.IGNORE_CASE)
    private val CLASS_REGEX = Regex("""class\s*=\s*(?:"([^"]*)"|'([^']*)')""", RegexOption.IGNORE_CASE)
    private val NUMERIC_ENTITY = Regex("""&#(x?[0-9a-fA-F]+);""")

    fun convert(html: String): ConvertedHtml {
        if (html.isBlank()) return ConvertedHtml("", emptyList())

        val out = StringBuilder()
        val spans = mutableListOf<TextSpan>()
        val activeStarts = mutableListOf<Triple<String, Int, String?>>()
        var invisibleDepth = 0
        var listDepth = 0

        for (match in TAG_OR_TEXT.findAll(html)) {
            val tagContent = match.groups[1]?.value
            val textChunk = match.groups[2]?.value

            if (textChunk != null) {
                if (invisibleDepth == 0) {
                    out.append(decodeEntities(textChunk))
                }
                continue
            }

            val rawTag = tagContent?.trim().orEmpty()
            if (rawTag.isEmpty()) continue
            val isClosing = rawTag.startsWith("/")
            val tagName = rawTag
                .removePrefix("/")
                .trimStart()
                .substringBefore(' ')
                .substringBefore('/')
                .lowercase()

            if (!isClosing) {
                when (tagName) {
                    "br" -> if (invisibleDepth == 0) out.append('\n')
                    "p", "div", "blockquote" -> {
                        if (out.isNotEmpty() && !out.endsWith("\n\n")) {
                            if (!out.endsWith('\n')) out.append('\n')
                            out.append('\n')
                        }
                    }
                    "ul", "ol" -> listDepth++
                    "li" -> {
                        if (out.isNotEmpty() && !out.endsWith('\n')) out.append('\n')
                        out.append("• ")
                    }
                    "span" -> {
                        val cls = extractAttr(rawTag, CLASS_REGEX).orEmpty()
                        if (cls.split(Regex("\\s+")).any { it == "invisible" }) {
                            invisibleDepth++
                        } else {
                            activeStarts.add(Triple("span_visible", out.length, null))
                        }
                    }
                    "a" -> {
                        val href = extractAttr(rawTag, HREF_REGEX)?.let(::decodeEntities)
                        activeStarts.add(Triple("a", out.length, href))
                    }
                    "strong", "b", "em", "i", "code", "pre", "del", "s" -> {
                        activeStarts.add(Triple(tagName, out.length, null))
                    }
                }
            } else {
                when (tagName) {
                    "p", "div", "blockquote" -> {
                        if (out.isNotEmpty() && !out.endsWith('\n')) out.append('\n')
                    }
                    "ul", "ol" -> {
                        if (listDepth > 0) listDepth--
                        if (out.isNotEmpty() && !out.endsWith('\n')) out.append('\n')
                    }
                    "span" -> {
                        val lastSpan = activeStarts.lastOrNull()
                        if (lastSpan?.first == "span_visible") {
                            activeStarts.removeAt(activeStarts.lastIndex)
                        } else if (invisibleDepth > 0) {
                            invisibleDepth--
                        }
                    }
                    "a", "strong", "b", "em", "i", "code", "pre", "del", "s" -> {
                        val idx = activeStarts.indexOfLast { it.first == tagName }
                        if (idx >= 0) {
                            val (_, start, url) = activeStarts.removeAt(idx)
                            val end = out.length
                            if (end > start) {
                                val kind = when (tagName) {
                                    "a" -> SpanKind.LINK
                                    "strong", "b" -> SpanKind.BOLD
                                    "em", "i" -> SpanKind.ITALIC
                                    "code", "pre" -> SpanKind.CODE
                                    else -> SpanKind.STRIKE
                                }
                                spans.add(TextSpan(start, end, kind, url))
                            }
                        }
                    }
                }
            }
        }

        val normalized = out.toString()
            .replace(Regex("\n{3,}"), "\n\n")
            .trim()
        return ConvertedHtml(normalized, spans)
    }

    fun toPlainText(html: String): String = convert(html).plainText

    private fun extractAttr(rawTag: String, regex: Regex): String? {
        val m = regex.find(rawTag) ?: return null
        return m.groups[1]?.value ?: m.groups[2]?.value
    }

    private fun decodeEntities(input: String): String {
        val named = input
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
            .replace("&nbsp;", " ")
        return NUMERIC_ENTITY.replace(named) { m ->
            val code = m.groupValues[1]
            val cp = if (code.startsWith("x", ignoreCase = true)) {
                code.substring(1).toIntOrNull(16)
            } else {
                code.toIntOrNull(10)
            }
            if (cp != null && Character.isValidCodePoint(cp)) String(Character.toChars(cp)) else m.value
        }
    }
}
