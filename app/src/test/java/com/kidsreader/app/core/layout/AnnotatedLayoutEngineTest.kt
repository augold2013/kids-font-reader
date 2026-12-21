package com.kidsreader.app.core.layout

import com.kidsreader.app.core.model.ReadingSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.max

class AnnotatedLayoutEngineTest {

    /** 假测量器：每字符宽度 = sizeSp × 0.6（粗体 ×1.05），高度 = sizeSp × 1.2。 */
    private val fakeMeasurer = LayoutTextMeasurer { text, sizeSp, bold ->
        val factor = if (bold) 0.63f else 0.6f
        MeasuredText(
            widthPx = text.length * sizeSp * factor,
            heightPx = sizeSp * 1.2f,
        )
    }
    private val engine = AnnotatedLayoutEngine(fakeMeasurer)

    private fun settings(
        fontSizeSp: Float = 20f,
        annotationScale: Float = 0.5f,
        lineHeight: Float = 1.5f,
        letterSpacingSp: Float = 0f,
        paragraphSpacingSp: Float = 10f,
    ) = ReadingSettings(
        fontSizeSp = fontSizeSp,
        annotationScale = annotationScale,
        lineHeight = lineHeight,
        letterSpacingSp = letterSpacingSp,
        paragraphSpacingSp = paragraphSpacingSp,
        marginHorizontalDp = 0f,
    )

    private fun token(text: String, annotation: String? = null, kind: TokenKind = TokenKind.CJK) =
        DocToken(text, annotation, kind)

    @Test
    fun annotationSlotIsWiderAndBothBaseAndAnnotationAreCentered() {
        val doc = AnnotatedDocument(
            title = emptyList(),
            paragraphs = listOf(listOf(token("花", "zhuāng"), token("开"))),
        )
        val layout = engine.layout(doc, 300f, 1f, 1f, settings())
        val line = layout.paragraphs[0].lines.single()
        val hua = line.tokens[0]
        val kai = line.tokens[1]

        // 假测量：正文 20sp×0.6=12px；标注 10sp×0.6×6 字符=36px
        assertEquals(12f, hua.baseWidth, 0.01f)
        assertEquals(36f, hua.annotationWidth, 0.01f)
        assertEquals(36f, hua.slotWidth, 0.01f)
        assertEquals(0f, hua.slotLeft, 0.01f)
        assertEquals(12f, hua.baseLeft, 0.01f)
        assertEquals(0f, hua.annotationLeft, 0.01f)
        val slotCenter = hua.slotLeft + hua.slotWidth / 2f
        assertEquals(slotCenter, hua.baseLeft + hua.baseWidth / 2f, 0.01f)
        assertEquals(slotCenter, hua.annotationLeft + hua.annotationWidth / 2f, 0.01f)
        assertEquals(36f, kai.slotLeft, 0.01f)
        assertEquals(kai.slotLeft, hua.slotRight, 0.01f)

        // 标注带 = 12 + 2 = 14；正文行高 = max(20×1.5, 20×1.2) = 30
        assertTrue(line.hasAnnotation)
        assertEquals(44f, line.height, 0.01f)
        assertEquals(0f, line.annotationTop, 0.01f)
        assertEquals(14f + (30f - 24f) / 2f, line.bodyTop, 0.01f)
    }

    @Test
    fun wrapsWithinWidthPreservesOrderAndAppliesLetterSpacing() {
        val chars = "小鸟在草地上".map { token(it.toString()) }
        val doc = AnnotatedDocument(emptyList(), listOf(chars))
        val layout = engine.layout(doc, 50f, 1f, 1f, settings(letterSpacingSp = 2f))
        val paragraph = layout.paragraphs.single()
        val lines = paragraph.lines

        assertEquals(2, lines.size)
        assertEquals(listOf("小", "鸟", "在"), lines[0].tokens.map { it.text })
        assertEquals(listOf("草", "地", "上"), lines[1].tokens.map { it.text })
        assertFalse(paragraph.hasAnnotations)
        for (line in lines) {
            assertEquals(30f, line.height, 0.01f)
            assertTrue(line.tokens.all { it.slotLeft >= 0f })
            assertTrue(line.width <= 50f + 0.01f)
            for (i in 1 until line.tokens.size) {
                val gap = line.tokens[i].slotLeft - line.tokens[i - 1].slotRight
                assertEquals(2f, gap, 0.01f)
            }
        }
        assertEquals(0f, lines[0].top, 0.01f)
        assertEquals(30f, lines[1].top, 0.01f)
        assertEquals(60f, layout.heightPx, 0.01f)
    }

    @Test
    fun annotationBandIsReservedForWholeParagraphAndParagraphSpacingApplied() {
        val p1 = listOf(token("花", "huā"), token("开"), token("了"))
        val p2 = listOf(token("小"), token("鸟"))
        val layout = engine.layout(AnnotatedDocument(emptyList(), listOf(p1, p2)), 300f, 1f, 1f, settings())
        val para1 = layout.paragraphs[0]
        val para2 = layout.paragraphs[1]
        val l1 = para1.lines.single()
        val l2 = para2.lines.single()

        assertTrue(l1.hasAnnotation)
        assertFalse(l2.hasAnnotation)
        // huā 宽 18 > 正文 12，槽位 18
        assertEquals(18f, l1.tokens[0].slotWidth, 0.01f)
        assertEquals(44f, l1.height, 0.01f)
        assertEquals(30f, l2.height, 0.01f)
        assertEquals(0f, para1.top, 0.01f)
        assertEquals(44f, para1.bottom, 0.01f)
        assertEquals(54f, para2.top, 0.01f)
        assertEquals(84f, layout.heightPx, 0.01f)
    }

    @Test
    fun closingPunctuationNeverStartsALine() {
        val doc = AnnotatedDocument(
            title = emptyList(),
            paragraphs = listOf(listOf(token("小"), token("明"), token("。", kind = TokenKind.PUNCT))),
        )
        // 每字宽 12：26px 只能放 2 字，但“。”必须跟随“明”
        val layout = engine.layout(doc, 26f, 1f, 1f, settings())
        val lines = layout.paragraphs.single().lines
        assertEquals(2, lines.size)
        assertEquals(listOf("小"), lines[0].tokens.map { it.text })
        assertEquals(listOf("明", "。"), lines[1].tokens.map { it.text })
        assertEquals(TokenKind.PUNCT, lines[1].tokens.last().kind)
    }

    @Test
    fun englishWordAnnotationIsCenteredAboveWholeWord() {
        val annotation = "ˌɪntərˈnæʃənəl"
        val doc = AnnotatedDocument(
            title = emptyList(),
            paragraphs = listOf(listOf(token("cat", annotation, TokenKind.WORD))),
        )
        val line = engine.layout(doc, 500f, 1f, 1f, settings()).paragraphs[0].lines.single()
        val t = line.tokens.single()
        assertTrue(t.annotationWidth > t.baseWidth)
        assertEquals(t.annotationWidth, t.slotWidth, 0.01f)
        val center = t.slotLeft + t.slotWidth / 2f
        assertEquals(center, t.baseLeft + t.baseWidth / 2f, 0.01f)
        assertEquals(center, t.annotationLeft + t.annotationWidth / 2f, 0.01f)
        assertEquals(0f, t.slotLeft, 0.01f)
        assertEquals(0f, t.annotationLeft, 0.01f)
        assertEquals((t.slotWidth - t.baseWidth) / 2f, t.baseLeft, 0.01f)
    }

    @Test
    fun titleSitsAboveParagraphsWithConfiguredSpacing() {
        val doc = AnnotatedDocument(
            title = listOf(token("小"), token("鸟")),
            paragraphs = listOf(
                listOf(token("小"), token("鸟")),
                listOf(token("花", "huā")),
            ),
        )
        val layout = engine.layout(doc, 300f, 1f, 1f, settings())
        val titleLine = layout.titleLines.single()
        val titleFont = 20f * AnnotatedLayout.TITLE_SCALE // 27
        val expectedTitleHeight = max(titleFont * AnnotatedLayout.TITLE_LINE_HEIGHT, titleFont * 1.2f)
        assertEquals(expectedTitleHeight, titleLine.height, 0.01f)
        assertFalse(titleLine.hasAnnotation)

        val p1Top = expectedTitleHeight + 10f + AnnotatedLayout.TITLE_EXTRA_GAP_DP
        assertEquals(p1Top, layout.paragraphs[0].top, 0.01f)
        assertEquals(p1Top + 30f, layout.paragraphs[0].bottom, 0.01f)
        assertEquals(p1Top + 30f + 10f, layout.paragraphs[1].top, 0.01f)
        assertTrue(layout.paragraphs[1].hasAnnotations)
        assertEquals(44f, layout.paragraphs[1].lines.single().height, 0.01f)
        assertEquals(layout.paragraphs[1].bottom, layout.heightPx, 0.01f)
    }

    @Test
    fun englishSpacesWrapLinesAndAreDroppedAtLineBoundaries() {
        val doc = AnnotatedDocument(
            title = emptyList(),
            paragraphs = listOf(
                listOf(
                    token("cat", kind = TokenKind.WORD),
                    token(" ", kind = TokenKind.SPACE),
                    token("dog", kind = TokenKind.WORD),
                    token(" ", kind = TokenKind.SPACE),
                    token("cat", kind = TokenKind.WORD),
                ),
            ),
        )
        // cat=36, space=12；50px 一行只能放一个单词
        val lines = engine.layout(doc, 50f, 1f, 1f, settings()).paragraphs.single().lines
        assertEquals(3, lines.size)
        assertEquals(listOf("cat", "dog", "cat"), lines.map { it.tokens.single().text })
        for (line in lines) {
            assertTrue(line.tokens.none { it.kind == TokenKind.SPACE })
            assertTrue(line.width <= 50f + 0.01f)
        }
    }

    @Test
    fun longText1500CharsLayoutsCompletelyAndQuickly() {
        val text = "小明在草地上跑小鸟在天上飞".repeat(1500 / 12 + 1).take(1500)
        val tokens = text.mapIndexed { i, ch ->
            token(ch.toString(), if (i % 5 == 0) "zhuāng" else null)
        }
        val doc = AnnotatedDocument(
            title = listOf(token("长"), token("文")),
            paragraphs = listOf(tokens),
        )
        val started = System.nanoTime()
        val layout = engine.layout(doc, 360f, 3f, 1f, settings())
        val elapsedMs = (System.nanoTime() - started) / 1_000_000

        val lines = layout.paragraphs.single().lines
        assertTrue("应产生大量行：${lines.size}", lines.size > 50)
        assertEquals(tokens.size, lines.sumOf { line -> line.tokens.size })
        assertEquals(lines.last().bottom, layout.heightPx, 0.01f)
        for (line in lines) {
            assertTrue(line.width <= 360f + 0.01f)
            for (i in 1 until line.tokens.size) {
                assertTrue(line.tokens[i].slotLeft >= line.tokens[i - 1].slotRight - 0.01f)
            }
        }
        // 纯 Kotlin 排版 1500 字（1/5 带标注）应在 2 秒内完成（实测通常几十毫秒）
        assertTrue("1500 字排版耗时 ${elapsedMs}ms 过长", elapsedMs < 2000)
    }

    @Test
    fun settingsAreClampedBeforeLayout() {
        val s = ReadingSettings(
            fontSizeSp = 100f,
            annotationScale = 0.1f,
            lineHeight = 0.5f,
            letterSpacingSp = 99f,
            paragraphSpacingSp = -5f,
            marginHorizontalDp = 999f,
        ).clamped()
        assertEquals(30f, s.fontSizeSp, 0.001f)
        assertEquals(0.45f, s.annotationScale, 0.001f)
        assertEquals(1.2f, s.lineHeight, 0.001f)
        assertEquals(6f, s.letterSpacingSp, 0.001f)
        assertEquals(0f, s.paragraphSpacingSp, 0.001f)
        assertEquals(40f, s.marginHorizontalDp, 0.001f)
        assertEquals(30f * 0.45f, s.annotationFontSizeSp, 0.001f)

        val doc = AnnotatedDocument(emptyList(), listOf(listOf(token("小"), token("鸟"))))
        val layout = engine.layout(doc, 200f, 1f, 1f, s)
        assertEquals(30f, layout.metrics.baseFontPx, 0.01f)
        assertEquals(13.5f, layout.metrics.annotationFontPx, 0.01f)
        assertEquals(6f, layout.metrics.letterSpacingPx, 0.01f)
    }

    @Test
    fun positionedTokensCarryCharRangesForTtsHighlight() {
        val doc = AnnotatedDocument(
            title = listOf(DocToken("鸟", null, TokenKind.CJK, 0..0)),
            paragraphs = listOf(
                listOf(
                    DocToken("小", null, TokenKind.CJK, 2..2),
                    DocToken(" ", null, TokenKind.SPACE, 3..3),
                    DocToken("hello", null, TokenKind.WORD, 4..8),
                ),
            ),
        )
        val layout = engine.layout(doc, 400f, 1f, 1f, settings())
        val titleToken = layout.titleLines.single().tokens.single()
        assertEquals(0..0, titleToken.charRange)

        val bodyTokens = layout.paragraphs.single().lines.single().tokens
        assertEquals(2..2, bodyTokens.first { it.text == "小" }.charRange)
        assertEquals(4..8, bodyTokens.first { it.text == "hello" }.charRange)
        // 排版坐标不因新增字段发生偏移
        assertEquals(listOf("小", " ", "hello"), bodyTokens.map { it.text })
    }
}
