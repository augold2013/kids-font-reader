package com.kidsreader.app.core.layout

import com.kidsreader.app.core.model.ReadingSettings

/** 测量结果（像素）。 */
data class MeasuredText(
    val widthPx: Float,
    val heightPx: Float,
)

/**
 * 排版测量抽象：屏幕用 Compose TextMeasurer 实现，M5 导出用 android.graphics.Paint 实现，
 * 两边共用同一套 [AnnotatedLayoutEngine] 产出完全一致的排版坐标。
 */
fun interface LayoutTextMeasurer {
    fun measure(text: String, sizeSp: Float, bold: Boolean): MeasuredText
}

/** 已完成定位的 token：槽位、正文、标注的横坐标均为相对排版区左侧的像素值。 */
data class PositionedToken(
    val text: String,
    val annotation: String?,
    val kind: TokenKind,
    /** 为正文与标注共同分配的槽位（宽度取二者较大值，保证互不重叠/挤压）。 */
    val slotLeft: Float,
    val slotWidth: Float,
    /** 正文绘制起点（在槽位内居中）。 */
    val baseLeft: Float,
    val baseWidth: Float,
    /** 标注绘制起点（在槽位内居中，位于正文正上方）。 */
    val annotationLeft: Float,
    val annotationWidth: Float,
    /** 对应正文 token 在朗读文本中的字符区间（供 TTS 高亮映射，不参与排版/导出绘制）。 */
    val charRange: IntRange = IntRange.EMPTY,
    /** 来源字库自定义颜色（ARGB）；null 表示使用阅读主题默认正文/标题颜色。 */
    val colorArgb: Int? = null,
    /** 是否字库外条目（供阅读页长按添加字库）。 */
    val outOfLibrary: Boolean = false,
) {
    val slotRight: Float get() = slotLeft + slotWidth
}

/**
 * 一行排版结果。坐标为相对整篇文档顶部的绝对像素值：
 * 正文绘制在 (token.baseLeft, line.bodyTop)，标注绘制在 (token.annotationLeft, line.annotationTop)。
 */
data class LayoutLine(
    val top: Float,
    val height: Float,
    val bodyTop: Float,
    val annotationTop: Float,
    val hasAnnotation: Boolean,
    val tokens: List<PositionedToken>,
    val width: Float,
) {
    val bottom: Float get() = top + height
}

data class ParagraphLayout(
    val top: Float,
    val bottom: Float,
    val hasAnnotations: Boolean,
    val lines: List<LayoutLine>,
)

data class LayoutMetrics(
    val baseFontPx: Float,
    val annotationFontPx: Float,
    val titleFontPx: Float,
    /** 正文单行行高（不含标注带）。 */
    val bodyLineHeightPx: Float,
    /** 标注带与正文之间的间距。 */
    val annotationGapPx: Float,
    val letterSpacingPx: Float,
    val paragraphSpacingPx: Float,
)

/** 一篇完整文档的排版结果（标题 + 段落），可直接交给屏幕 Canvas 或导出层绘制。 */
data class AnnotatedLayout(
    val widthPx: Float,
    val heightPx: Float,
    val titleLines: List<LayoutLine>,
    val paragraphs: List<ParagraphLayout>,
    val metrics: LayoutMetrics,
) {
    fun allLines(): List<LayoutLine> = titleLines + paragraphs.flatMap { it.lines }

    companion object {
        /** 标题相对正文字号的放大倍数。 */
        const val TITLE_SCALE = 1.35f
        const val TITLE_LINE_HEIGHT = 1.35f
        /** 标题与正文之间的额外间距（dp）。 */
        const val TITLE_EXTRA_GAP_DP = 6f
        /** 标注与正文之间的间距（sp）。 */
        const val ANNOTATION_GAP_SP = 2f

        /** 只依赖排版偏好即可确定的字号（px），便于渲染层直接使用。 */
        fun baseFontPx(settings: ReadingSettings, density: Float, fontScale: Float): Float =
            settings.clamped().fontSizeSp * density * fontScale
    }
}

internal fun ReadingSettings.titleFontSizeSp(): Float = fontSizeSp * AnnotatedLayout.TITLE_SCALE
