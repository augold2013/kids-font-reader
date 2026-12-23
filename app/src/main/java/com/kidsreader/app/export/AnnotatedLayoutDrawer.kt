package com.kidsreader.app.export

import com.kidsreader.app.core.layout.AnnotatedLayout
import com.kidsreader.app.core.layout.LayoutLine
import com.kidsreader.app.core.layout.TokenKind

/**
 * 导出绘制接收端：屏幕外 PDF/图片用 Android Paint 实现；JVM 单测用记录命令的假实现验证坐标。
 * topY 为文字排版盒顶部（不是基线），具体接收端负责换算基线。
 */
fun interface ExportTextSink {
    fun drawText(text: String, x: Float, topY: Float, sizeSp: Float, bold: Boolean, color: Int)
}

/**
 * 屏幕与导出共用的坐标绘制逻辑：
 * 直接使用 [AnnotatedLayout] 中每个 token 的 baseLeft/annotationLeft 与行内相对纵向偏移，
 * 不再重新排版，因此导出后的拼音/音标仍位于对应正文正上方。
 */
object AnnotatedLayoutDrawer {

    /** 绘制整篇文档（图片导出用；PDF/打印按页调用 [drawLine]）。 */
    fun drawLayout(
        layout: AnnotatedLayout,
        leftX: Float,
        topY: Float,
        baseSizeSp: Float,
        annotationSizeSp: Float,
        baseTextColor: Int,
        titleTextColor: Int,
        annotationColor: Int,
        sink: ExportTextSink,
    ) {
        for (line in layout.titleLines) {
            drawLine(
                line = line,
                pageTopY = topY + line.top,
                leftX = leftX,
                baseSizeSp = baseSizeSp * AnnotatedLayout.TITLE_SCALE,
                baseBold = true,
                annotationSizeSp = annotationSizeSp,
                baseColor = titleTextColor,
                annotationColor = annotationColor,
                sink = sink,
            )
        }
        for (paragraph in layout.paragraphs) {
            for (line in paragraph.lines) {
                drawLine(
                    line = line,
                    pageTopY = topY + line.top,
                    leftX = leftX,
                    baseSizeSp = baseSizeSp,
                    baseBold = false,
                    annotationSizeSp = annotationSizeSp,
                    baseColor = baseTextColor,
                    annotationColor = annotationColor,
                    sink = sink,
                )
            }
        }
    }

    /**
     * 绘制一行：line 内部的相对距离（bodyTop - top、annotationTop - top）保持不变，
     * 仅按目标页/画布上的 [pageTopY] 平移。
     */
    fun drawLine(
        line: LayoutLine,
        pageTopY: Float,
        leftX: Float,
        baseSizeSp: Float,
        baseBold: Boolean,
        annotationSizeSp: Float,
        baseColor: Int,
        annotationColor: Int,
        sink: ExportTextSink,
    ) {
        val deltaY = pageTopY - line.top
        for (token in line.tokens) {
            if (token.kind == TokenKind.SPACE) continue
            sink.drawText(
                text = token.text,
                x = leftX + token.baseLeft,
                topY = line.bodyTop + deltaY,
                sizeSp = baseSizeSp,
                bold = baseBold,
                color = token.colorArgb ?: baseColor,
            )
            val annotation = token.annotation
            if (!annotation.isNullOrBlank()) {
                sink.drawText(
                    text = annotation,
                    x = leftX + token.annotationLeft,
                    topY = line.annotationTop + deltaY,
                    sizeSp = annotationSizeSp,
                    bold = false,
                    color = annotationColor,
                )
            }
        }
    }
}
