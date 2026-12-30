package com.vibex.vibes.ui.components

import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownParserTest {

    @Test
    fun parseBlocks_parsesGitHubReleaseStructure() {
        val raw = """
            <!-- internal comment -->
            ## Что нового
            - Добавлен **рефреймер** AC-3
              - Поддержка E-AC-3
            * Исправлен выбор источника

            1. Первый шаг
            2. Второй шаг

            > Важное замечание
            > в две строки

            ---

            ```kotlin
            val x = 1
            ```

            Обычный абзац
            с переносом строки.
        """.trimIndent()

        val blocks = MarkdownParser.parseBlocks(raw)
        assertEquals(10, blocks.size)
        assertEquals(MarkdownBlock.Heading(2, "Что нового"), blocks[0])
        assertEquals(MarkdownBlock.BulletItem("Добавлен **рефреймер** AC-3", indentLevel = 0), blocks[1])
        assertEquals(MarkdownBlock.BulletItem("Поддержка E-AC-3", indentLevel = 1), blocks[2])
        assertEquals(MarkdownBlock.BulletItem("Исправлен выбор источника", indentLevel = 0), blocks[3])
        assertEquals(MarkdownBlock.NumberedItem("1.", "Первый шаг"), blocks[4])
        assertEquals(MarkdownBlock.NumberedItem("2.", "Второй шаг"), blocks[5])
        assertEquals(MarkdownBlock.Quote("Важное замечание в две строки"), blocks[6])
        assertEquals(MarkdownBlock.Divider, blocks[7])
        assertEquals(MarkdownBlock.CodeBlock("val x = 1"), blocks[8])
        assertEquals(MarkdownBlock.Paragraph("Обычный абзац с переносом строки."), blocks[9])
    }

    @Test
    fun parseInline_handlesStylesAndProtectsSnakeCaseAndUnclosedMarkers() {
        val parsed = MarkdownParser.parseInline(
            "Use **bold**, *italic*, ~~strike~~, `code_var`, snake_case_name, [Docs](https://example.com) and *unclosed"
        )
        assertEquals(
            "Use bold, italic, strike, code_var, snake_case_name, Docs and *unclosed",
            parsed.text
        )

        fun spanAt(substring: String) = parsed.spanStyles.filter {
            val start = parsed.text.indexOf(substring)
            val end = start + substring.length
            it.start <= start && it.end >= end
        }

        assertTrue(spanAt("bold").any { it.item.fontWeight == FontWeight.SemiBold })
        assertTrue(spanAt("italic").any { it.item.fontStyle == FontStyle.Italic })
        assertTrue(spanAt("strike").any { it.item.textDecoration == TextDecoration.LineThrough })
        assertTrue(spanAt("code_var").any { it.item.fontFamily == FontFamily.Monospace })
        assertFalse(spanAt("snake_case_name").any { it.item.fontStyle == FontStyle.Italic })
        assertTrue(spanAt("Docs").any { it.item.textDecoration == TextDecoration.Underline })
        assertFalse(parsed.text.contains("https://example.com"))
    }

    @Test
    fun toPreviewAnnotatedString_stripsRawSyntaxAndFormatsBullets() {
        val raw = """
            ### Обновление
            - Исправлен **звук** в [AVI](https://example.com/avi)
            ---
            - Улучшен `AutoplayRanker`
        """.trimIndent()

        val preview = MarkdownParser.toPreviewAnnotatedString(raw)
        assertEquals(
            "Обновление\n• Исправлен звук в AVI\n• Улучшен AutoplayRanker",
            preview.text
        )
        assertFalse(preview.text.contains("###"))
        assertFalse(preview.text.contains("**"))
        assertFalse(preview.text.contains("https://"))
        assertTrue(
            preview.spanStyles.any {
                it.start == 0 && it.end == "Обновление".length && it.item.fontWeight == FontWeight.SemiBold
            }
        )
    }
}
