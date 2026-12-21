package com.kidsreader.app.export

import com.kidsreader.app.core.layout.AnnotatedLayout
import com.kidsreader.app.core.layout.AnnotatedLayoutEngine
import com.kidsreader.app.core.layout.AnnotatedDocument
import com.kidsreader.app.core.layout.DocToken
import com.kidsreader.app.core.layout.LayoutLine
import com.kidsreader.app.core.layout.LayoutTextMeasurer
import com.kidsreader.app.core.layout.MeasuredText
import com.kidsreader.app.core.layout.TokenKind
import com.kidsreader.app.core.model.ReadingSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExportPaginationTest {

    private fun line(
        top: Float,
        height: Float,
        text: String = "x",
    ): LayoutLine = LayoutLine(
        top = top,
        height = height,
        bodyTop = top + height - 20f,
        annotationTop = top,
        hasAnnotation = false,
        tokens = listOf(
            com.kidsreader.app.core.layout.PositionedToken(
                text = text,
                annotation = null,
                kind = TokenKind.CJK,
                slotLeft = 0f,
                slotWidth = 10f,
                baseLeft = 0f,
                baseWidth = 10f,
                annotationLeft = 0f,
                annotationWidth = 0f,
            ),
        ),
        width = 10f,
    )

    @Test
    fun emptyInputProducesNoPages() {
        assertTrue(ExportPaginator.paginateLines(emptyList(), 500f).isEmpty())
    }

    @Test
    fun keepsLinesWholeOnSamePageWhenTheyFit() {
        val lines = listOf(
            line(0f, 30f, "a") to true,
            line(30f, 30f, "b") to false,
            line(90f, 44f, "c") to false, // 中间 30 的段距
        )
        val pages = ExportPaginator.paginateLines(lines, 200f)
        assertEquals(1, pages.size)
        val placed = pages.single()
        assertEquals(listOf("a", "b", "c"), placed.map { it.line.tokens.single().text })
        assertEquals(listOf(0f, 30f, 90f), placed.map { it.top })
        assertEquals(listOf(true, false, false), placed.map { it.isTitle })
    }

    @Test
    fun overflowingLineMovesToNextPageAndDropsGap() {
        // 第一段两行：0..30、30..60；段距后第二段 90..134
        val lines = listOf(
            line(0f, 30f, "a") to false,
            line(30f, 30f, "b") to false,
            line(90f, 44f, "c") to false,
            line(134f, 30f, "d") to false,
        )
        // 内容区高 100：c 底部 134 放不下 → 换页并从 0 开始
        val pages = ExportPaginator.paginateLines(lines, 100f)
        assertEquals(2, pages.size)
        assertEquals(listOf("a", "b"), pages[0].map { it.line.tokens.single().text })
        assertEquals(listOf(0f, 30f), pages[0].map { it.top })

        assertEquals(listOf("c", "d"), pages[1].map { it.line.tokens.single().text })
        // 新页首行贴顶（丢弃页尾段距与行间距），同页相对距离保留
        assertEquals(listOf(0f, 44f), pages[1].map { it.top })
    }

    @Test
    fun lineExactlyFillingPageStaysOnCurrentPage() {
        val lines = listOf(
            line(0f, 50f, "a") to false,
            line(50f, 50f, "b") to false,
        )
        val pages = ExportPaginator.paginateLines(lines, 100f)
        assertEquals(1, pages.size)
        assertEquals(listOf(0f, 50f), pages.single().map { it.top })
    }

    @Test
    fun oversizedLineGetsOwnPageInsteadOfLooping() {
        val lines = listOf(
            line(0f, 300f, "big") to false,
            line(300f, 30f, "next") to false,
        )
        val pages = ExportPaginator.paginateLines(lines, 100f)
        assertEquals(2, pages.size)
        assertEquals(0f, pages[0].single().top, 0f)
        assertEquals(0f, pages[1].single().top, 0f)
    }

    private val fakeMeasurer = LayoutTextMeasurer { text, sizeSp, bold ->
        val factor = if (bold) 0.63f else 0.6f
        MeasuredText(widthPx = text.length * sizeSp * factor, heightPx = sizeSp * 1.2f)
    }
    private val engine = AnnotatedLayoutEngine(fakeMeasurer)

    private fun token(text: String, annotation: String? = null, kind: TokenKind = TokenKind.CJK) =
        DocToken(text, annotation, kind)

    @Test
    fun paginateLayoutKeepsTitleThenParagraphsInOrder() {
        val doc = AnnotatedDocument(
            title = listOf(token("小"), token("鸟")),
            paragraphs = listOf(
                listOf(token("花", "huā"), token("开"), token("了")),
                listOf(token("猫", "māo")),
            ),
        )
        val layout: AnnotatedLayout = engine.layout(
            doc,
            300f,
            1f,
            1f,
            ReadingSettings(
                fontSizeSp = 20f,
                annotationScale = 0.5f,
                lineHeight = 1.5f,
                letterSpacingSp = 0f,
                paragraphSpacingSp = 10f,
                marginHorizontalDp = 0f,
            ),
        )
        val none = ExportPaginator.paginate(layout, layout.heightPx + 100f)
        assertEquals(1, none.size)
        val placed = none.single()
        // 标题两字一行 + 第一段三个 token 一行 + 第二段一个 token 一行
        assertEquals(3, placed.size)
        assertEquals(listOf(true, false, false), placed.map { it.isTitle })
        assertEquals(listOf("小", "花", "猫"), placed.map { it.line.tokens.first().text })
        assertEquals(0f, placed.first().top, 0f)
        // 页内坐标与整篇布局一致
        layout.titleLines.forEachIndexed { i, l ->
            assertEquals(l.top, placed[0].top, 0.01f)
        }

        // 内容区只够放 1 行时，每行分页且每页首行 top=0
        val tight = ExportPaginator.paginate(layout, placed.first().line.height + 0.5f)
        assertTrue(tight.size >= 2)
        assertTrue(tight.all { page -> page.first().top == 0f })
        assertFalse(tight.any { it.isEmpty() })
        val total = tight.sumOf { it.size }
        assertEquals(placed.size, total)
    }
}
