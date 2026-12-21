package com.kidsreader.app.export

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import com.kidsreader.app.core.layout.LayoutTextMeasurer
import com.kidsreader.app.core.layout.MeasuredText
import kotlin.math.max

/** 导出用 Paint 缓存：同一个 (字号, 粗细) 的测量与绘制共用同一把 Paint，保证宽度一致。 */
internal class ExportPaintCache(
    val density: Float,
    val fontScale: Float = 1f,
) {
    private val paints = HashMap<PaintKey, Paint>()

    fun paint(sizeSp: Float, bold: Boolean): Paint = paints.getOrPut(PaintKey(sizeSp, bold)) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = sizeSp * density * fontScale
            typeface = Typeface.create(
                Typeface.SANS_SERIF,
                if (bold) Typeface.BOLD else Typeface.NORMAL,
            )
        }
    }

    private data class PaintKey(val sizeSp: Float, val bold: Boolean)
}

/** 用 android.graphics.Paint 实现排版测量（与屏幕 Compose TextMeasurer 接口相同）。 */
internal class PaintLayoutMeasurer(private val cache: ExportPaintCache) : LayoutTextMeasurer {
    override fun measure(text: String, sizeSp: Float, bold: Boolean): MeasuredText {
        val paint = cache.paint(sizeSp, bold)
        val fm = paint.fontMetrics
        return MeasuredText(
            widthPx = max(0f, paint.measureText(text)),
            heightPx = max(0f, fm.descent - fm.ascent),
        )
    }
}

/** 把排版坐标绘制到 android.graphics.Canvas（PDF 页或 Bitmap 均可用）。 */
internal class PaintTextSink(
    private val canvas: Canvas,
    private val cache: ExportPaintCache,
) : ExportTextSink {
    override fun drawText(text: String, x: Float, topY: Float, sizeSp: Float, bold: Boolean, color: Int) {
        val paint = cache.paint(sizeSp, bold)
        paint.color = color
        // topY 是排版盒顶部；Paint.drawText 的 y 是基线
        canvas.drawText(text, x, topY - paint.fontMetrics.ascent, paint)
    }
}
