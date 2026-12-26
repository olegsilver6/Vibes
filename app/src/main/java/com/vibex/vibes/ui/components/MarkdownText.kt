package com.vibex.vibes.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vibex.vibes.ui.theme.VibesColors

sealed interface MarkdownBlock {
    data class Heading(val level: Int, val text: String) : MarkdownBlock
    data class BulletItem(val text: String, val indentLevel: Int = 0) : MarkdownBlock
    data class NumberedItem(val number: String, val text: String) : MarkdownBlock
    data class Quote(val text: String) : MarkdownBlock
    data class CodeBlock(val code: String) : MarkdownBlock
    data object Divider : MarkdownBlock
    data class Paragraph(val text: String) : MarkdownBlock
}

object MarkdownParser {
    private val HTML_COMMENT_REGEX = Regex("<!--.*?-->", RegexOption.DOT_MATCHES_ALL)
    private val HEADING_REGEX = Regex("""^(#{1,4})\s+(.+?)\s*#*$""")
    private val DIVIDER_REGEX = Regex("""^(?:[-*_]\s*){3,}$""")
    private val BULLET_REGEX = Regex("""^(\s*)[-*+]\s+(.+)$""")
    private val NUMBERED_REGEX = Regex("""^\s*(\d+[.)])\s+(.+)$""")
    private val QUOTE_REGEX = Regex("""^\s*>\s?(.*)$""")
    private val FENCE_REGEX = Regex("""^\s*```""")

    fun parseBlocks(raw: String): List<MarkdownBlock> {
        val normalized = HTML_COMMENT_REGEX.replace(
            raw.replace("\r\n", "\n").replace('\r', '\n'),
            ""
        )
        val lines = normalized.split('\n')
        val blocks = mutableListOf<MarkdownBlock>()
        val paragraphBuf = mutableListOf<String>()
        var i = 0

        fun flushParagraph() {
            if (paragraphBuf.isNotEmpty()) {
                val joined = paragraphBuf.joinToString(" ").trim()
                if (joined.isNotEmpty()) blocks.add(MarkdownBlock.Paragraph(joined))
                paragraphBuf.clear()
            }
        }

        while (i < lines.size) {
            val line = lines[i]
            val trimmed = line.trim()

            if (FENCE_REGEX.containsMatchIn(line)) {
                flushParagraph()
                val codeLines = mutableListOf<String>()
                i++
                while (i < lines.size && !FENCE_REGEX.containsMatchIn(lines[i])) {
                    codeLines.add(lines[i])
                    i++
                }
                if (i < lines.size) i++ // consume closing fence
                val code = codeLines.joinToString("\n").trimEnd()
                if (code.isNotEmpty()) blocks.add(MarkdownBlock.CodeBlock(code))
                continue
            }

            if (trimmed.isEmpty()) {
                flushParagraph()
                i++
                continue
            }

            if (DIVIDER_REGEX.matches(trimmed)) {
                flushParagraph()
                blocks.add(MarkdownBlock.Divider)
                i++
                continue
            }

            val headingMatch = HEADING_REGEX.matchEntire(trimmed)
            if (headingMatch != null) {
                flushParagraph()
                blocks.add(
                    MarkdownBlock.Heading(
                        level = headingMatch.groupValues[1].length.coerceIn(1, 4),
                        text = headingMatch.groupValues[2].trim()
                    )
                )
                i++
                continue
            }

            val quoteMatch = QUOTE_REGEX.matchEntire(line)
            if (quoteMatch != null) {
                flushParagraph()
                val quoteLines = mutableListOf(quoteMatch.groupValues[1].trim())
                i++
                while (i < lines.size) {
                    val nextQuote = QUOTE_REGEX.matchEntire(lines[i]) ?: break
                    quoteLines.add(nextQuote.groupValues[1].trim())
                    i++
                }
                val joined = quoteLines.filter { it.isNotEmpty() }.joinToString(" ")
                if (joined.isNotEmpty()) blocks.add(MarkdownBlock.Quote(joined))
                continue
            }

            val bulletMatch = BULLET_REGEX.matchEntire(line)
            if (bulletMatch != null) {
                flushParagraph()
                val indentSpaces = bulletMatch.groupValues[1].replace("\t", "  ").length
                blocks.add(
                    MarkdownBlock.BulletItem(
                        text = bulletMatch.groupValues[2].trim(),
                        indentLevel = if (indentSpaces >= 2) 1 else 0
                    )
                )
                i++
                continue
            }

            val numMatch = NUMBERED_REGEX.matchEntire(line)
            if (numMatch != null) {
                flushParagraph()
                blocks.add(
                    MarkdownBlock.NumberedItem(
                        number = numMatch.groupValues[1],
                        text = numMatch.groupValues[2].trim()
                    )
                )
                i++
                continue
            }

            paragraphBuf.add(trimmed)
            i++
        }

        flushParagraph()
        return blocks
    }

    fun parseInline(
        text: String,
        primaryColor: Color = VibesColors.TextPrimary,
        secondaryColor: Color = VibesColors.TextEmphasis,
        codeBg: Color = VibesColors.InlineCodeSurface
    ): AnnotatedString = buildAnnotatedString {
        appendInlineInto(
            builder = this,
            text = text,
            primaryColor = primaryColor,
            secondaryColor = secondaryColor,
            codeBg = codeBg
        )
    }

    fun toPreviewAnnotatedString(
        raw: String,
        primaryColor: Color = VibesColors.TextPrimary,
        bodyColor: Color = VibesColors.TextBodySoft,
        codeBg: Color = VibesColors.InlineCodeSurface
    ): AnnotatedString {
        val blocks = parseBlocks(raw)
        return buildAnnotatedString {
            var emittedAny = false
            for (block in blocks) {
                if (block is MarkdownBlock.Divider) continue
                if (emittedAny) append('\n')
                emittedAny = true
                when (block) {
                    is MarkdownBlock.Heading -> {
                        val start = length
                        appendInlineInto(this, block.text, primaryColor, primaryColor, codeBg)
                        addStyle(
                            SpanStyle(fontWeight = FontWeight.SemiBold, color = primaryColor),
                            start,
                            length
                        )
                    }
                    is MarkdownBlock.BulletItem -> {
                        if (block.indentLevel > 0) append("  ◦ ") else append("• ")
                        appendInlineInto(this, block.text, primaryColor, bodyColor, codeBg)
                    }
                    is MarkdownBlock.NumberedItem -> {
                        append("${block.number} ")
                        appendInlineInto(this, block.text, primaryColor, bodyColor, codeBg)
                    }
                    is MarkdownBlock.Quote -> {
                        val start = length
                        appendInlineInto(this, block.text, primaryColor, bodyColor, codeBg)
                        addStyle(SpanStyle(fontStyle = FontStyle.Italic), start, length)
                    }
                    is MarkdownBlock.CodeBlock -> {
                        val start = length
                        append(block.code.replace('\n', ' '))
                        addStyle(
                            SpanStyle(fontFamily = FontFamily.Monospace, background = codeBg),
                            start,
                            length
                        )
                    }
                    is MarkdownBlock.Paragraph -> {
                        appendInlineInto(this, block.text, primaryColor, bodyColor, codeBg)
                    }
                    MarkdownBlock.Divider -> Unit
                }
            }
        }
    }

    private fun appendInlineInto(
        builder: AnnotatedString.Builder,
        text: String,
        primaryColor: Color,
        secondaryColor: Color,
        codeBg: Color
    ) {
        var i = 0
        val n = text.length
        while (i < n) {
            val ch = text[i]

            // Inline code: `...`
            if (ch == '`') {
                val close = text.indexOf('`', i + 1)
                if (close > i + 1) {
                    val start = builder.length
                    builder.append(text.substring(i + 1, close))
                    builder.addStyle(
                        SpanStyle(
                            fontFamily = FontFamily.Monospace,
                            background = codeBg,
                            color = primaryColor
                        ),
                        start,
                        builder.length
                    )
                    i = close + 1
                    continue
                }
            }

            // Link: [label](url)
            if (ch == '[') {
                val closeBracket = text.indexOf(']', i + 1)
                if (closeBracket > i + 1 && closeBracket + 1 < n && text[closeBracket + 1] == '(') {
                    val closeParen = text.indexOf(')', closeBracket + 2)
                    if (closeParen > closeBracket + 2) {
                        val label = text.substring(i + 1, closeBracket)
                        val start = builder.length
                        appendInlineInto(builder, label, primaryColor, secondaryColor, codeBg)
                        builder.addStyle(
                            SpanStyle(
                                color = primaryColor,
                                textDecoration = TextDecoration.Underline
                            ),
                            start,
                            builder.length
                        )
                        i = closeParen + 1
                        continue
                    }
                }
            }

            // Strikethrough: ~~...~~
            if (ch == '~' && i + 1 < n && text[i + 1] == '~') {
                val close = text.indexOf("~~", i + 2)
                if (close > i + 2) {
                    val start = builder.length
                    appendInlineInto(builder, text.substring(i + 2, close), primaryColor, secondaryColor, codeBg)
                    builder.addStyle(
                        SpanStyle(textDecoration = TextDecoration.LineThrough),
                        start,
                        builder.length
                    )
                    i = close + 2
                    continue
                }
            }

            // Bold: **...** or __...__
            if ((ch == '*' || ch == '_') && i + 1 < n && text[i + 1] == ch) {
                val marker = if (ch == '*') "**" else "__"
                val close = text.indexOf(marker, i + 2)
                if (close > i + 2) {
                    val start = builder.length
                    appendInlineInto(builder, text.substring(i + 2, close), primaryColor, primaryColor, codeBg)
                    builder.addStyle(
                        SpanStyle(fontWeight = FontWeight.SemiBold, color = primaryColor),
                        start,
                        builder.length
                    )
                    i = close + 2
                    continue
                }
            }

            // Italic: *...* or boundary-aware _..._ (leaves snake_case untouched)
            if (ch == '*' || ch == '_') {
                val validOpen = if (ch == '_') {
                    val prevIsWord = i > 0 && text[i - 1].isLetterOrDigit()
                    val nextIsSpace = i + 1 >= n || text[i + 1].isWhitespace()
                    !prevIsWord && !nextIsSpace
                } else {
                    i + 1 < n && !text[i + 1].isWhitespace()
                }
                if (validOpen) {
                    val close = findClosingItalic(text, i + 1, ch)
                    if (close > i + 1) {
                        val start = builder.length
                        appendInlineInto(builder, text.substring(i + 1, close), primaryColor, secondaryColor, codeBg)
                        builder.addStyle(
                            SpanStyle(fontStyle = FontStyle.Italic),
                            start,
                            builder.length
                        )
                        i = close + 1
                        continue
                    }
                }
            }

            builder.append(ch)
            i++
        }
    }

    private fun findClosingItalic(text: String, start: Int, marker: Char): Int {
        var idx = start
        val n = text.length
        while (idx < n) {
            if (text[idx] == marker) {
                val prevNotSpace = idx > start && !text[idx - 1].isWhitespace()
                val nextOk = if (marker == '_') {
                    idx + 1 >= n || !text[idx + 1].isLetterOrDigit()
                } else {
                    true
                }
                // Avoid matching inside ** or __
                val notDouble = !(idx + 1 < n && text[idx + 1] == marker)
                if (prevNotSpace && nextOk && notDouble) {
                    return idx
                }
            }
            idx++
        }
        return -1
    }
}

@Composable
fun MarkdownBlocksView(
    blocks: List<MarkdownBlock>,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        blocks.forEachIndexed { index, block ->
            when (block) {
                is MarkdownBlock.Heading -> {
                    val fontSize = when (block.level) {
                        1 -> 16.sp
                        2 -> 14.5.sp
                        else -> 13.5.sp
                    }
                    val inlineText = remember(block.text) {
                        MarkdownParser.parseInline(
                            text = block.text,
                            primaryColor = VibesColors.TextPrimary,
                            secondaryColor = VibesColors.TextPrimary
                        )
                    }
                    Text(
                        text = inlineText,
                        color = VibesColors.TextPrimary,
                        fontSize = fontSize,
                        fontWeight = FontWeight.SemiBold,
                        lineHeight = fontSize * 1.4f,
                        modifier = Modifier.padding(top = if (index == 0) 0.dp else 8.dp)
                    )
                }
                is MarkdownBlock.BulletItem -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = if (block.indentLevel > 0) 18.dp else 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = if (block.indentLevel > 0) "◦" else "•",
                            color = VibesColors.TextSecondary,
                            fontSize = 13.5.sp,
                            lineHeight = 21.sp,
                            modifier = Modifier.width(12.dp)
                        )
                        val inlineText = remember(block.text) { MarkdownParser.parseInline(block.text) }
                        Text(
                            text = inlineText,
                            color = VibesColors.TextEmphasis,
                            fontSize = 13.5.sp,
                            lineHeight = 21.sp,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                is MarkdownBlock.NumberedItem -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = block.number,
                            color = VibesColors.TextSecondary,
                            fontSize = 13.5.sp,
                            lineHeight = 21.sp
                        )
                        val inlineText = remember(block.text) { MarkdownParser.parseInline(block.text) }
                        Text(
                            text = inlineText,
                            color = VibesColors.TextEmphasis,
                            fontSize = 13.5.sp,
                            lineHeight = 21.sp,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                is MarkdownBlock.Quote -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .width(2.dp)
                                .height(20.dp)
                                .background(VibesColors.QuoteBar, RoundedCornerShape(1.dp))
                        )
                        val inlineText = remember(block.text) {
                            MarkdownParser.parseInline(
                                text = block.text,
                                primaryColor = VibesColors.TextEmphasis,
                                secondaryColor = VibesColors.TextSecondary
                            )
                        }
                        Text(
                            text = inlineText,
                            color = VibesColors.TextSecondary,
                            fontSize = 13.sp,
                            fontStyle = FontStyle.Italic,
                            lineHeight = 20.sp,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                is MarkdownBlock.CodeBlock -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(VibesColors.CodeBlockSurface, RoundedCornerShape(10.dp))
                            .padding(12.dp)
                    ) {
                        Text(
                            text = block.code,
                            color = VibesColors.TextEmphasis,
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace,
                            lineHeight = 18.sp
                        )
                    }
                }
                MarkdownBlock.Divider -> {
                    HorizontalDivider(
                        thickness = 0.5.dp,
                        color = VibesColors.GlassBorder,
                        modifier = Modifier.padding(vertical = 4.dp)
                    )
                }
                is MarkdownBlock.Paragraph -> {
                    val inlineText = remember(block.text) { MarkdownParser.parseInline(block.text) }
                    Text(
                        text = inlineText,
                        color = VibesColors.TextEmphasis,
                        fontSize = 13.5.sp,
                        lineHeight = 21.sp
                    )
                }
            }
        }
    }
}
