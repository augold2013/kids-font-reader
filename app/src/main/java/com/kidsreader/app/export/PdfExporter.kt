package com.kidsreader.app.export

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import com.kidsreader.app.core.layout.AnnotatedDocument
import com.kidsreader.app.core.layout.AnnotatedLayout
import com.kidsreader.app.core.layout.AnnotatedLayoutEngine
import com.kidsreader.app.core.model.ReadingSettings
import java.io.ByteArrayOutputStream

data class PdfExportResult(
    val bytes: ByteArray,
    val pageCount: Int,
)

/**
 * PDF 导出（A4，矢量文字）：
 * 排版由 [AnnotatedLayoutEngine] 完成（Paint 测量），分页由 [ExportPaginator] 完成，
 * 绘制坐标与图片导出/屏幕共用 [AnnotatedLayoutDrawer]。屏幕/历史页与系统打印都复用本类。
 */
object PdfExporter {

    const val PAGE_WIDTH_PT = 595
    const val PAGE_HEIGHT_PT = 842
    const val MARGIN_X_PT = 42f
    const val MARGIN_TOP_PT = 48f
    const val MARGIN_BOTTOM_PT = 46f
    const val FOOTER_AREA_PT = 18f
    const val EXPORT_DENSITY = 1.35f
    private const val FOOTER_SIZE_SP = 9f

    val CONTENT_WIDTH_PT: Float get() = PAGE_WIDTH_PT - 2f * MARGIN_X_PT
    val CONTENT_HEIGHT_PT: Float get() = PAGE_HEIGHT_PT - MARGIN_TOP_PT - MARGIN_BOTTOM_PT - FOOTER_AREA_PT

    fun exportBytes(
        document: AnnotatedDocument,
        settings: ReadingSettings,
        colors: ExportColors,
    ): PdfExportResult {
        val s = settings.clamped()
        val cache = ExportPaintCache(EXPORT_DENSITY, 1f)
        val layout = AnnotatedLayoutEngine(PaintLayoutMeasurer(cache)).layout(
            document = document,
            contentWidthPx = CONTENT_WIDTH_PT,
            density = EXPORT_DENSITY,
            fontScale = 1f,
            settings = s,
        )
        val paginated = ExportPaginator.paginate(layout, CONTENT_HEIGHT_PT)
        val pages = if (paginated.isEmpty()) listOf(emptyList()) else paginated

        val pdf = PdfDocument()
        val out = ByteArrayOutputStream()
        try {
            for ((index, lines) in pages.withIndex()) {
                val pageInfo = PdfDocument.PageInfo.Builder(
                    PAGE_WIDTH_PT,
                    PAGE_HEIGHT_PT,
                    index + 1,
                ).create()
                val page = pdf.startPage(pageInfo)
                try {
                    val canvas = page.canvas
                    canvas.drawColor(colors.paper)
                    val sink = PaintTextSink(canvas, cache)
                    drawPageLines(lines, layout, s, colors, sink)
                    drawFooter(canvas, cache, colors, index + 1, pages.size)
                } finally {
                    pdf.finishPage(page)
                }
            }
            pdf.writeTo(out)
        } finally {
            pdf.close()
        }
        return PdfExportResult(out.toByteArray(), pages.size)
    }

    private fun drawPageLines(
        lines: List<PlacedLine>,
        layout: AnnotatedLayout,
        settings: ReadingSettings,
        colors: ExportColors,
        sink: ExportTextSink,
    ) {
        for (placed in lines) {
            AnnotatedLayoutDrawer.drawLine(
                line = placed.line,
                pageTopY = MARGIN_TOP_PT + placed.top,
                leftX = MARGIN_X_PT,
                baseSizeSp = if (placed.isTitle) {
                    settings.fontSizeSp * AnnotatedLayout.TITLE_SCALE
                } else {
                    settings.fontSizeSp
                },
                baseBold = placed.isTitle,
                annotationSizeSp = settings.annotationFontSizeSp,
                baseColor = if (placed.isTitle) colors.title else colors.text,
                annotationColor = colors.annotation,
                sink = sink,
            )
        }
    }

    private fun drawFooter(
        canvas: Canvas,
        cache: ExportPaintCache,
        colors: ExportColors,
        page: Int,
        total: Int,
    ) {
        val paint = cache.paint(FOOTER_SIZE_SP, false)
        paint.color = colors.muted
        paint.textAlign = Paint.Align.CENTER
        canvas.drawText(
            "第 $page / $total 页",
            PAGE_WIDTH_PT / 2f,
            PAGE_HEIGHT_PT - 26f,
            paint,
        )
        paint.textAlign = Paint.Align.LEFT
    }
}
