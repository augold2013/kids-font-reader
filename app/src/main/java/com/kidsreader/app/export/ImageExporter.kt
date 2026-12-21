package com.kidsreader.app.export

import android.graphics.Bitmap
import android.graphics.Canvas
import com.kidsreader.app.core.layout.AnnotatedDocument
import com.kidsreader.app.core.layout.AnnotatedLayout
import com.kidsreader.app.core.layout.AnnotatedLayoutEngine
import com.kidsreader.app.core.model.ReadingSettings
import java.io.ByteArrayOutputStream
import kotlin.math.ceil

class ExportException(message: String) : Exception(message)

data class ImageExportResult(
    val bytes: ByteArray,
    val width: Int,
    val height: Int,
    val densityUsed: Float,
)

/**
 * 图片导出：复用 [AnnotatedLayoutEngine] + 与 PDF 相同的 [AnnotatedLayoutDrawer] 坐标绘制到 Bitmap，
 * 输出单张长图 PNG（宽 1080px）。内容过长时自动逐级降低渲染密度；仍超限则明确报错，不截断。
 */
object ImageExporter {

    const val DEFAULT_WIDTH_PX = 1080
    const val MAX_HEIGHT_PX = 10000
    private const val VERTICAL_PADDING_DP = 24f
    private val DENSITIES = listOf(2.0f, 1.8f, 1.6f, 1.4f, 1.2f, 1.0f)

    private data class Candidate(
        val density: Float,
        val cache: ExportPaintCache,
        val layout: AnnotatedLayout,
        val marginPx: Float,
        val topPadPx: Float,
        val totalHeight: Int,
    )

    fun renderPng(
        document: AnnotatedDocument,
        settings: ReadingSettings,
        colors: ExportColors,
        widthPx: Int = DEFAULT_WIDTH_PX,
    ): ImageExportResult {
        if (widthPx <= 0) throw ExportException("图片宽度无效")
        val s = settings.clamped()
        var chosen: Candidate? = null
        for (density in DENSITIES) {
            val cache = ExportPaintCache(density, 1f)
            val marginPx = s.marginHorizontalDp * density
            val contentWidth = (widthPx - 2f * marginPx).coerceAtLeast(1f)
            val layout = AnnotatedLayoutEngine(PaintLayoutMeasurer(cache)).layout(
                document = document,
                contentWidthPx = contentWidth,
                density = density,
                fontScale = 1f,
                settings = s,
            )
            val pad = VERTICAL_PADDING_DP * density
            val totalHeight = ceil(pad + layout.heightPx + pad).toInt().coerceAtLeast(1)
            chosen = Candidate(density, cache, layout, marginPx, pad, totalHeight)
            if (totalHeight <= MAX_HEIGHT_PX) break
        }
        val c = chosen ?: throw ExportException("无法生成图片")
        if (c.totalHeight > MAX_HEIGHT_PX) {
            throw ExportException("内容过长，无法生成单张图片，请改用「导出 PDF」")
        }

        val bitmap = try {
            Bitmap.createBitmap(widthPx, c.totalHeight, Bitmap.Config.ARGB_8888)
        } catch (e: OutOfMemoryError) {
            throw ExportException("内存不足，无法生成图片，请改用「导出 PDF」")
        }
        try {
            val canvas = Canvas(bitmap)
            canvas.drawColor(colors.paper)
            val sink = PaintTextSink(canvas, c.cache)
            AnnotatedLayoutDrawer.drawLayout(
                layout = c.layout,
                leftX = c.marginPx,
                topY = c.topPadPx,
                baseSizeSp = s.fontSizeSp,
                annotationSizeSp = s.annotationFontSizeSp,
                baseTextColor = colors.text,
                titleTextColor = colors.title,
                annotationColor = colors.annotation,
                sink = sink,
            )
            val out = ByteArrayOutputStream()
            if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) {
                throw ExportException("PNG 编码失败")
            }
            return ImageExportResult(
                bytes = out.toByteArray(),
                width = widthPx,
                height = c.totalHeight,
                densityUsed = c.density,
            )
        } finally {
            bitmap.recycle()
        }
    }
}
