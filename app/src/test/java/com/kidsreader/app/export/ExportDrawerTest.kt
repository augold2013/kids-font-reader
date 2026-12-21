package com.kidsreader.app.export

import com.kidsreader.app.core.layout.AnnotatedDocument
import com.kidsreader.app.core.layout.AnnotatedLayout
import com.kidsreader.app.core.layout.AnnotatedLayoutEngine
import com.kidsreader.app.core.layout.DocToken
import com.kidsreader.app.core.layout.LayoutTextMeasurer
import com.kidsreader.app.core.layout.MeasuredText
import com.kidsreader.app.core.layout.TokenKind
import com.kidsreader.app.core.model.ReadingSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExportDrawerTest {

    private data class Draw(
        val text: String,
        val x: Float,
        val topY: Float,
        val sizeSp: Float,
        val bold: Boolean,
        val color: Int,
    )

    private class RecordingSink : ExportTextSink {
        val draws = ArrayList<Draw>()
        override fun drawText(text: String, x: Float, topY: Float, sizeSp: Float, bold: Boolean, color: Int) {
            draws += Draw(text, x, topY, sizeSp, bold, color)
        }
    }

    /** 与排版测试相同的假测量：每字符宽度 = sizeSp × 0.6（粗体 ×1.05），高度 = sizeSp × 1.2。 */
    private val fakeMeasurer = LayoutTextMeasurer { text, sizeSp, bold ->
        val factor = if (bold) 0.63f else 0.6f
        MeasuredText(widthPx = text.length * sizeSp * factor, heightPx = sizeSp * 1.2f)
    }
    private val engine = AnnotatedLayoutEngine(fakeMeasurer)

    private val settings = ReadingSettings(
        fontSizeSp = 20f,
        annotationScale = 0.5f,
        lineHeight = 1.5f,
        letterSpacingSp = 0f,
        paragraphSpacingSp = 10f,
        marginHorizontalDp = 0f,
    )

    private fun token(text: String, annotation: String? = null, kind: TokenKind = TokenKind.CJK) =
        DocToken(text, annotation, kind)

    private val BASE = 0xFF111111.toInt()
    private val TITLE = 0xFF222222.toInt()
    private val ANNOT = 0xFF333333.toInt()

    private fun layoutOf(doc: AnnotatedDocument): AnnotatedLayout = engine.layout(doc, 500f, 1f, 1f, settings)

    @Test
    fun drawLayoutUsesLayoutCoordinatesForBodyAnnotationAndTitle() {
        val doc = AnnotatedDocument(
            title = listOf(token("小"), token("鸟")),
            paragraphs = listOf(listOf(token("花", "huā"), token("开"))),
        )
        val layout = layoutOf(doc)
        val sink = RecordingSink()
        val leftX = 20f
        val topY = 10f
        AnnotatedLayoutDrawer.drawLayout(
            layout = layout,
            leftX = leftX,
            topY = topY,
            baseSizeSp = 20f,
            annotationSizeSp = 10f,
            baseTextColor = BASE,
            titleTextColor = TITLE,
            annotationColor = ANNOT,
            sink = sink,
        )

        val titleLine = layout.titleLines.single()
        val bodyLine = layout.paragraphs.single().lines.single()
        val hua = bodyLine.tokens[0]
        val kai = bodyLine.tokens[1]

        // 期望 2(标题) + 2(正文) + 1(标注) = 5 条
        assertEquals(5, sink.draws.size)

        // 标题：字号放大 1.35 倍且加粗，使用标题颜色，y 按 titleLine.bodyTop 平移
        val title0 = sink.draws[0]
        assertEquals("小", title0.text)
        assertEquals(leftX + titleLine.tokens[0].baseLeft, title0.x, 0.01f)
        assertEquals(topY + titleLine.bodyTop, title0.topY, 0.01f)
        assertEquals(20f * AnnotatedLayout.TITLE_SCALE, title0.sizeSp, 0.01f)
        assertTrue(title0.bold)
        assertEquals(TITLE, title0.color)

        // 正文「花」
        val baseHua = sink.draws[2]
        assertEquals("花", baseHua.text)
        assertEquals(leftX + hua.baseLeft, baseHua.x, 0.01f)
        assertEquals(topY + bodyLine.bodyTop, baseHua.topY, 0.01f)
        assertEquals(20f, baseHua.sizeSp, 0.01f)
        assertFalse(baseHua.bold)
        assertEquals(BASE, baseHua.color)

        // 标注「huā」：正上方，字号为标注字号，标注颜色，x 使用 annotationLeft
        val annHua = sink.draws[3]
        assertEquals("huā", annHua.text)
        assertEquals(leftX + hua.annotationLeft, annHua.x, 0.01f)
        assertEquals(topY + bodyLine.annotationTop, annHua.topY, 0.01f)
        assertEquals(10f, annHua.sizeSp, 0.01f)
        assertFalse(annHua.bold)
        assertEquals(ANNOT, annHua.color)
        assertTrue("标注应位于正文上方", annHua.topY < baseHua.topY)

        // 水平居中于同一槽位：标注中心 ≈ 正文中心
        val baseCenter = baseHua.x + hua.baseWidth / 2f
        val annCenter = annHua.x + hua.annotationWidth / 2f
        assertEquals(baseCenter, annCenter, 0.01f)

        // 无标注的「开」只绘制一次正文
        val baseKai = sink.draws[4]
        assertEquals("开", baseKai.text)
        assertEquals(leftX + kai.baseLeft, baseKai.x, 0.01f)
        assertEquals(topY + bodyLine.bodyTop, baseKai.topY, 0.01f)
        assertTrue(sink.draws.none { it.text == "开" && it.color == ANNOT })
    }

    @Test
    fun drawLineSkipsSpacesAndTranslatesRelativeOffsetsToPageTop() {
        val doc = AnnotatedDocument(
            title = emptyList(),
            paragraphs = listOf(
                listOf(
                    token("cat", "kæt", TokenKind.WORD),
                    token(" ", kind = TokenKind.SPACE),
                    token("dog", null, TokenKind.WORD),
                    token(" ", kind = TokenKind.SPACE),
                    token("hat", "hæt", TokenKind.WORD),
                ),
            ),
        )
        val layout = layoutOf(doc)
        val line = layout.paragraphs.single().lines.single()
        val sink = RecordingSink()
        val pageTopY = 123f
        val leftX = 7f
        AnnotatedLayoutDrawer.drawLine(
            line = line,
            pageTopY = pageTopY,
            leftX = leftX,
            baseSizeSp = 20f,
            baseBold = false,
            annotationSizeSp = 10f,
            baseColor = BASE,
            annotationColor = ANNOT,
            sink = sink,
        )

        // cat(正文+标注) + dog(正文) + hat(正文+标注) = 5；空格不绘制
        assertEquals(5, sink.draws.size)
        assertTrue(sink.draws.none { it.text.isBlank() })
        assertEquals(listOf("cat", "kæt", "dog", "hat", "hæt"), sink.draws.map { it.text })

        val deltaY = pageTopY - line.top
        val catBase = sink.draws[0]
        val catAnn = sink.draws[1]
        assertEquals(leftX + line.tokens[0].baseLeft, catBase.x, 0.01f)
        assertEquals(line.bodyTop + deltaY, catBase.topY, 0.01f)
        assertEquals(pageTopY + (line.bodyTop - line.top), catBase.topY, 0.01f)
        assertEquals(leftX + line.tokens[0].annotationLeft, catAnn.x, 0.01f)
        assertEquals(line.annotationTop + deltaY, catAnn.topY, 0.01f)
        assertTrue(catAnn.topY < catBase.topY)

        // 每个带标注的正文/标注横向中心对齐于其槽位中心
        val tokensWithAnnotation = line.tokens.filter { !it.annotation.isNullOrBlank() }
        for (t in tokensWithAnnotation) {
            val baseDraw = sink.draws.first { it.text == t.text && it.color == BASE }
            val annDraw = sink.draws.first { it.text == t.annotation && it.color == ANNOT }
            val center = leftX + t.slotLeft + t.slotWidth / 2f
            assertEquals(center, baseDraw.x + t.baseWidth / 2f, 0.01f)
            assertEquals(center, annDraw.x + t.annotationWidth / 2f, 0.01f)
        }
    }

    @Test
    fun annotationNeverOverlapsNeighbouringTokenText() {
        val doc = AnnotatedDocument(
            title = emptyList(),
            paragraphs = listOf(listOf(token("花", "huā"), token("开", "kāi"), token("了"))),
        )
        val layout = layoutOf(doc)
        val line = layout.paragraphs.single().lines.single()
        // 相邻槽位不重叠（槽位宽取正文/标注较大者）
        for (i in 1 until line.tokens.size) {
            assertTrue(line.tokens[i].slotLeft >= line.tokens[i - 1].slotRight - 0.01f)
        }
        val sink = RecordingSink()
        AnnotatedLayoutDrawer.drawLine(
            line, 0f, 0f, 20f, false, 10f, BASE, ANNOT, sink,
        )
        // 同一行内所有绘制命令的横向范围不超出其槽位
        val hua = line.tokens[0]
        val huaAnn = sink.draws.first { it.text == "huā" }
        assertTrue(huaAnn.x >= hua.slotLeft - 0.01f)
        assertTrue(huaAnn.x + hua.annotationWidth <= hua.slotRight + 0.01f)
    }
}
