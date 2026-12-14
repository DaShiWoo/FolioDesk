package com.example.engine

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import com.example.domain.CodeLanguage
import com.example.ui.theme.JetBrainsMonoFont

sealed interface MdBlock {
    data class Heading(val level: Int, val text: String, val lineIndex: Int) : MdBlock
    data class Paragraph(val text: String, val lineIndex: Int) : MdBlock
    data class CodeFence(val language: CodeLanguage, val rawTag: String, val code: String, val lineIndex: Int) : MdBlock
    data class Quote(val text: String, val lineIndex: Int) : MdBlock
    data class Checklist(val checked: Boolean, val text: String, val lineIndex: Int) : MdBlock
    data class BulletItem(val text: String, val lineIndex: Int) : MdBlock
    data class OrderedItem(val number: String, val text: String, val lineIndex: Int) : MdBlock
    data class Table(val headers: List<String>, val rows: List<List<String>>, val lineIndex: Int) : MdBlock
    data class Divider(val lineIndex: Int) : MdBlock
}

object MarkdownParser {

    fun parse(markdown: String): List<MdBlock> {
        val lines = markdown.replace("\r\n", "\n").split("\n")
        val blocks = mutableListOf<MdBlock>()
        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            val trimmed = line.trim()
            when {
                trimmed.isEmpty() -> i++

                trimmed.startsWith("```") -> {
                    val startLine = i
                    val langTag = trimmed.removePrefix("```").trim()
                    val codeLines = mutableListOf<String>()
                    i++
                    while (i < lines.size && !lines[i].trim().startsWith("```")) {
                        codeLines.add(lines[i])
                        i++
                    }
                    if (i < lines.size) i++ // consume closing ```
                    val codeText = codeLines.joinToString("\n")
                    val lang = if (langTag.isNotEmpty()) {
                        CodeLanguage.fromFenceTag(langTag)
                    } else {
                        CodeLanguage.detect("snippet.txt", codeText)
                    }
                    blocks.add(MdBlock.CodeFence(lang, langTag.ifEmpty { lang.fenceTag }, codeText, startLine))
                }

                trimmed == "---" || trimmed == "***" || trimmed == "___" -> {
                    blocks.add(MdBlock.Divider(i))
                    i++
                }

                trimmed.startsWith("#") && Regex("^#{1,6}\\s+").containsMatchIn(trimmed) -> {
                    val level = trimmed.takeWhile { it == '#' }.length.coerceIn(1, 6)
                    val text = trimmed.drop(level).trim()
                    blocks.add(MdBlock.Heading(level, text, i))
                    i++
                }

                Regex("^[-*+]\\s+\\[( |x|X)]\\s+").containsMatchIn(trimmed) -> {
                    val checked = trimmed.contains("[x]", ignoreCase = true)
                    val text = trimmed.replaceFirst(Regex("^[-*+]\\s+\\[( |x|X)]\\s+"), "")
                    blocks.add(MdBlock.Checklist(checked, text, i))
                    i++
                }

                trimmed.startsWith(">") -> {
                    val startLine = i
                    val quoteLines = mutableListOf<String>()
                    while (i < lines.size && lines[i].trim().startsWith(">")) {
                        quoteLines.add(lines[i].trim().removePrefix(">").trim())
                        i++
                    }
                    blocks.add(MdBlock.Quote(quoteLines.joinToString("\n"), startLine))
                }

                trimmed.contains("|") && i + 1 < lines.size &&
                    lines[i + 1].trim().matches(Regex("^\\|?\\s*:?-{2,}:?\\s*(\\|\\s*:?-{2,}:?\\s*)+\\|?$")) -> {
                    val startLine = i
                    val headers = splitTableRow(trimmed)
                    i += 2
                    val rows = mutableListOf<List<String>>()
                    while (i < lines.size && lines[i].contains("|") && lines[i].trim().isNotEmpty()) {
                        rows.add(splitTableRow(lines[i]))
                        i++
                    }
                    blocks.add(MdBlock.Table(headers, rows, startLine))
                }

                Regex("^[-*+]\\s+").containsMatchIn(trimmed) -> {
                    blocks.add(MdBlock.BulletItem(trimmed.replaceFirst(Regex("^[-*+]\\s+"), ""), i))
                    i++
                }

                Regex("^\\d+\\.\\s+").containsMatchIn(trimmed) -> {
                    val num = trimmed.substringBefore('.')
                    val text = trimmed.substringAfter('.').trim()
                    blocks.add(MdBlock.OrderedItem(num, text, i))
                    i++
                }

                else -> {
                    val startLine = i
                    val paraLines = mutableListOf(trimmed)
                    i++
                    while (i < lines.size) {
                        val next = lines[i].trim()
                        if (next.isEmpty() || next.startsWith("#") || next.startsWith("```") ||
                            next.startsWith(">") || next == "---" ||
                            Regex("^[-*+]\\s+").containsMatchIn(next) ||
                            Regex("^\\d+\\.\\s+").containsMatchIn(next)
                        ) break
                        paraLines.add(next)
                        i++
                    }
                    blocks.add(MdBlock.Paragraph(paraLines.joinToString(" "), startLine))
                }
            }
        }
        return blocks
    }

    fun toggleCheckboxAtLine(markdown: String, lineIndex: Int): String {
        val lines = markdown.replace("\r\n", "\n").split("\n").toMutableList()
        if (lineIndex !in lines.indices) return markdown
        val line = lines[lineIndex]
        lines[lineIndex] = when {
            line.contains("[ ]") -> line.replaceFirst("[ ]", "[x]")
            line.contains("[x]") -> line.replaceFirst("[x]", "[ ]")
            line.contains("[X]") -> line.replaceFirst("[X]", "[ ]")
            else -> line
        }
        return lines.joinToString("\n")
    }

    fun renderInline(
        text: String,
        codeBg: Color,
        codeColor: Color,
        linkColor: Color
    ): AnnotatedString {
        val inlinePattern = Regex(
            """(\*\*[^*]+\*\*|__[^_]+__|~~[^~]+~~|`[^`]+`|\*[^*\n]+\*|_[^_\n]+_|\[[^]]+]\([^)]+\))"""
        )
        return buildAnnotatedString {
            var cursor = 0
            for (match in inlinePattern.findAll(text)) {
                if (match.range.first > cursor) {
                    append(text.substring(cursor, match.range.first))
                }
                val token = match.value
                when {
                    token.startsWith("**") || token.startsWith("__") -> {
                        val inner = token.drop(2).dropLast(2)
                        pushStyle(SpanStyle(fontWeight = FontWeight.Bold))
                        append(inner)
                        pop()
                    }
                    token.startsWith("~~") -> {
                        val inner = token.drop(2).dropLast(2)
                        pushStyle(SpanStyle(textDecoration = TextDecoration.LineThrough))
                        append(inner)
                        pop()
                    }
                    token.startsWith("`") -> {
                        val inner = token.drop(1).dropLast(1)
                        pushStyle(
                            SpanStyle(
                                fontFamily = JetBrainsMonoFont,
                                background = codeBg,
                                color = codeColor
                            )
                        )
                        append(" $inner ")
                        pop()
                    }
                    token.startsWith("*") || token.startsWith("_") -> {
                        val inner = token.drop(1).dropLast(1)
                        pushStyle(SpanStyle(fontStyle = FontStyle.Italic))
                        append(inner)
                        pop()
                    }
                    token.startsWith("[") -> {
                        val label = token.substringAfter("[").substringBefore("]")
                        pushStyle(SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline))
                        append(label)
                        pop()
                    }
                    else -> append(token)
                }
                cursor = match.range.last + 1
            }
            if (cursor < text.length) {
                append(text.substring(cursor))
            }
        }
    }

    fun toHtml(markdown: String, title: String): String {
        val blocks = parse(markdown)
        val body = buildString {
            for (b in blocks) {
                when (b) {
                    is MdBlock.Heading -> append("<h${b.level}>${escapeHtml(b.text)}</h${b.level}>\n")
                    is MdBlock.Paragraph -> append("<p>${escapeHtml(b.text)}</p>\n")
                    is MdBlock.CodeFence -> append("<pre><code class=\"language-${b.rawTag}\">${escapeHtml(b.code)}</code></pre>\n")
                    is MdBlock.Quote -> append("<blockquote>${escapeHtml(b.text)}</blockquote>\n")
                    is MdBlock.Checklist -> append("<p>${if (b.checked) "☑" else "☐"} ${escapeHtml(b.text)}</p>\n")
                    is MdBlock.BulletItem -> append("<ul><li>${escapeHtml(b.text)}</li></ul>\n")
                    is MdBlock.OrderedItem -> append("<p>${b.number}. ${escapeHtml(b.text)}</p>\n")
                    is MdBlock.Table -> {
                        append("<table border=\"1\"><tr>")
                        b.headers.forEach { append("<th>${escapeHtml(it)}</th>") }
                        append("</tr>")
                        b.rows.forEach { r ->
                            append("<tr>")
                            r.forEach { append("<td>${escapeHtml(it)}</td>") }
                            append("</tr>")
                        }
                        append("</table>\n")
                    }
                    is MdBlock.Divider -> append("<hr/>\n")
                }
            }
        }
        return """<!DOCTYPE html>
<html lang="uk"><head><meta charset="utf-8"><title>${escapeHtml(title)}</title>
<style>body{font-family:Georgia,serif;max-width:740px;margin:2rem auto;padding:0 1rem;background:#FAF7F2;color:#1E1B18;line-height:1.65;}pre{background:#F0EAE0;padding:12px;border-radius:8px;overflow:auto;}</style>
</head><body>$body</body></html>"""
    }

    private fun splitTableRow(line: String): List<String> =
        line.trim().removePrefix("|").removeSuffix("|").split("|").map { it.trim() }

    private fun escapeHtml(text: String): String =
        text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
}
