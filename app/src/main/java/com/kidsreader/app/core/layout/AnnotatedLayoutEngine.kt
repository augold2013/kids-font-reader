package com.kidsreader.app.core.layout

import com.kidsreader.app.core.model.ReadingSettings
import kotlin.math.max

/**
 * 两遍排版引擎（屏幕与导出共用）：
 * 1. 逐 token 测量宽度并断行（支持字距、英文按词换行、简单标点避头尾）；
 * 2. 为每个 token 分配「正文/标注共同槽位」：槽位宽度取两者较大值，正文与标注各自在槽位内居中，
 *    有标注的段落统一预留顶部标注带，保证标注在正文正上方且不重叠、不被上一行裁切。
 *
 * 引擎不依赖 Compose/Android 图形类，宽度由 [LayoutTextMeasurer] 提供，因此可在 JVM 单测中验证，
 * 并在 M5 导出时换用 android.graphics.Paint 测量后复用同一套布局结果。
 */
class AnnotatedLayoutEngine(private val measurer: LayoutTextMeasurer) {

    fun layout(
        document: AnnotatedDocument,
        contentWidthPx: Float,
        density: Float,
        fontScale: Float,
        settings: ReadingSettings,
    ): AnnotatedLayout {
        val s = settings.clamped()
        val contentWidth = contentWidthPx.coerceAtLeast(1f)
        val spPx = density * fontScale
        val dpPx = density
        val baseFontPx = s.fontSizeSp * spPx
        val annFontPx = s.annotationFontSizeSp * spPx
        val titleFontPx = s.titleFontSizeSp() * spPx
        val annGapPx = AnnotatedLayout.ANNOTATION_GAP_SP * spPx
        val letterSpacingPx = s.letterSpacingSp * spPx
        val paragraphSpacingPx = s.paragraphSpacingSp * spPx
        val titleExtraGapPx = AnnotatedLayout.TITLE_EXTRA_GAP_DP * dpPx
        val cache = HashMap<MeasureKey, MeasuredText>()

        val titleTokens = document.title
        val nonEmptyParagraphs = document.paragraphs.filter { p -> p.any { it.kind != TokenKind.SPACE } }

        var y = 0f
        val titleLines: List<LayoutLine> = if (titleTokens.isNotEmpty()) {
            val block = layoutBlock(
                tokens = titleTokens,
                startY = 0f,
                contentWidth = contentWidth,
                baseSizeSp = s.fontSizeSp * AnnotatedLayout.TITLE_SCALE,
                baseFontPx = titleFontPx,
                bold = true,
                lineHeightMultiplier = AnnotatedLayout.TITLE_LINE_HEIGHT,
                annSizeSp = s.annotationFontSizeSp,
                annGapPx = annGapPx,
                letterSpacingPx = letterSpacingPx,
                cache = cache,
            )
            y = block.endY
            block.lines
        } else {
            emptyList()
        }

        if (titleLines.isNotEmpty() && nonEmptyParagraphs.isNotEmpty()) {
            y += paragraphSpacingPx + titleExtraGapPx
        }

        val paragraphsOut = ArrayList<ParagraphLayout>(nonEmptyParagraphs.size)
        for ((index, paragraph) in nonEmptyParagraphs.withIndex()) {
            val top = y
            val block = layoutBlock(
                tokens = paragraph,
                startY = top,
                contentWidth = contentWidth,
                baseSizeSp = s.fontSizeSp,
                baseFontPx = baseFontPx,
                bold = false,
                lineHeightMultiplier = s.lineHeight,
                annSizeSp = s.annotationFontSizeSp,
                annGapPx = annGapPx,
                letterSpacingPx = letterSpacingPx,
                cache = cache,
            )
            if (block.lines.isEmpty()) continue
            paragraphsOut += ParagraphLayout(
                top = top,
                bottom = block.endY,
                hasAnnotations = block.hasAnnotations,
                lines = block.lines,
            )
            y = block.endY
            if (index < nonEmptyParagraphs.lastIndex) y += paragraphSpacingPx
        }

        val allLines = titleLines + paragraphsOut.flatMap { it.lines }
        val maxLineWidth = allLines.maxOfOrNull { it.width } ?: 0f
        return AnnotatedLayout(
            widthPx = max(contentWidth, maxLineWidth),
            heightPx = y,
            titleLines = titleLines,
            paragraphs = paragraphsOut,
            metrics = LayoutMetrics(
                baseFontPx = baseFontPx,
                annotationFontPx = annFontPx,
                titleFontPx = titleFontPx,
                bodyLineHeightPx = max(baseFontPx * s.lineHeight, 0f),
                annotationGapPx = annGapPx,
                letterSpacingPx = letterSpacingPx,
                paragraphSpacingPx = paragraphSpacingPx,
            ),
        )
    }

    private fun layoutBlock(
        tokens: List<DocToken>,
        startY: Float,
        contentWidth: Float,
        baseSizeSp: Float,
        baseFontPx: Float,
        bold: Boolean,
        lineHeightMultiplier: Float,
        annSizeSp: Float,
        annGapPx: Float,
        letterSpacingPx: Float,
        cache: MutableMap<MeasureKey, MeasuredText>,
    ): BlockResult {
        if (tokens.isEmpty()) return BlockResult(emptyList(), startY, false)

        val slots = ArrayList<TokenSlot>(tokens.size)
        var hasAnyAnnotation = false
        for (t in tokens) {
            val base = measureCached(cache, t.text, baseSizeSp, bold)
            val ann = t.annotation?.takeIf { it.isNotBlank() }
            val annMeasured = ann?.let { measureCached(cache, it, annSizeSp, false) }
            if (annMeasured != null) hasAnyAnnotation = true
            slots += TokenSlot(
                token = t,
                baseWidth = base.widthPx,
                baseHeight = base.heightPx,
                annotationWidth = annMeasured?.widthPx ?: 0f,
                annotationHeight = annMeasured?.heightPx ?: 0f,
            )
        }
        if (slots.isEmpty()) return BlockResult(emptyList(), startY, false)

        val maxBaseHeight = slots.maxOf { it.baseHeight }
        val bodyLineHeight = max(baseFontPx * lineHeightMultiplier, maxBaseHeight)
        val maxAnnHeight = slots.maxOf { it.annotationHeight }
        val annotationBand = if (hasAnyAnnotation) maxAnnHeight + annGapPx else 0f
        val lineHeight = annotationBand + bodyLineHeight

        val wrapped = wrap(slots, contentWidth, letterSpacingPx)
        if (wrapped.isEmpty()) return BlockResult(emptyList(), startY, false)

        val baseInset = ((bodyLineHeight - maxBaseHeight) / 2f).coerceAtLeast(0f)
        val result = ArrayList<LayoutLine>(wrapped.size)
        var y = startY
        for (lineSlots in wrapped) {
            val lineTop = y
            val bodyTop = lineTop + annotationBand + baseInset
            val annotationTop = lineTop
            var x = 0f
            val positioned = ArrayList<PositionedToken>(lineSlots.size)
            lineSlots.forEachIndexed { index, slot ->
                if (index > 0) x += letterSpacingPx
                val slotLeft = x
                val baseLeft = slotLeft + (slot.width - slot.baseWidth) / 2f
                val annotation = slot.token.annotation?.takeIf { it.isNotBlank() }
                val annWidth = if (annotation != null) slot.annotationWidth else 0f
                val annLeft = if (annotation != null) slotLeft + (slot.width - annWidth) / 2f else 0f
                positioned += PositionedToken(
                    text = slot.token.text,
                    annotation = annotation,
                    kind = slot.token.kind,
                    slotLeft = slotLeft,
                    slotWidth = slot.width,
                    baseLeft = baseLeft,
                    baseWidth = slot.baseWidth,
                    annotationLeft = annLeft,
                    annotationWidth = annWidth,
                    charRange = slot.token.charRange,
                    colorArgb = slot.token.colorArgb,
                    outOfLibrary = slot.token.outOfLibrary,
                )
                x += slot.width
            }
            val lineWidth = positioned.last().slotRight
            result += LayoutLine(
                top = lineTop,
                height = lineHeight,
                bodyTop = bodyTop,
                annotationTop = annotationTop,
                hasAnnotation = hasAnyAnnotation,
                tokens = positioned,
                width = lineWidth,
            )
            y += lineHeight
        }
        return BlockResult(result, y, hasAnyAnnotation)
    }

    /** 第一遍：按可用宽度装箱，空格处可断行，简单避头尾（行首不出现收尾标点，行尾不出现开头标点）。 */
    private fun wrap(
        slots: List<TokenSlot>,
        contentWidth: Float,
        letterSpacingPx: Float,
    ): List<List<TokenSlot>> {
        val lines = ArrayList<MutableList<TokenSlot>>()
        var current = ArrayList<TokenSlot>()
        var cursor = 0f

        fun trailingSpacesTrimmed(list: MutableList<TokenSlot>) {
            while (list.isNotEmpty() && list.last().token.kind == TokenKind.SPACE) {
                list.removeAt(list.lastIndex)
            }
        }

        fun leadingSpacesTrimmed(list: MutableList<TokenSlot>) {
            while (list.isNotEmpty() && list.first().token.kind == TokenKind.SPACE) {
                list.removeAt(0)
            }
        }

        fun widthOf(list: List<TokenSlot>): Float {
            if (list.isEmpty()) return 0f
            var w = 0f
            list.forEachIndexed { i, slot ->
                if (i > 0) w += letterSpacingPx
                w += slot.width
            }
            return w
        }

        for (slot in slots) {
            val token = slot.token
            if (token.kind == TokenKind.SPACE && current.isEmpty()) continue
            val gap = if (current.isEmpty()) 0f else letterSpacingPx
            if (cursor + gap + slot.width <= contentWidth + EPS) {
                current.add(slot)
                cursor += gap + slot.width
                continue
            }

            // 放不下：空格处直接断行并丢弃该空格
            if (token.kind == TokenKind.SPACE) {
                trailingSpacesTrimmed(current)
                if (current.isNotEmpty()) lines.add(current)
                current = ArrayList()
                cursor = 0f
                continue
            }

            val noStart = isNoLineStart(token)
            val carry = ArrayList<TokenSlot>()
            trailingSpacesTrimmed(current)
            if (noStart && current.isNotEmpty()) {
                // 收尾标点不能在行首：把上一行最后一个 token 一起带到下一行
                carry.add(0, current.removeAt(current.lastIndex))
            }
            // 行尾不能是开头标点
            while (current.size > 1 && isNoLineEnd(current.last().token)) {
                carry.add(0, current.removeAt(current.lastIndex))
            }
            trailingSpacesTrimmed(current)
            if (current.isNotEmpty()) lines.add(current)

            current = ArrayList(carry)
            leadingSpacesTrimmed(current)
            cursor = widthOf(current)
            val gap2 = if (current.isEmpty()) 0f else letterSpacingPx
            val fitsWithCarry = cursor + gap2 + slot.width <= contentWidth + EPS
            if (current.isEmpty() || fitsWithCarry) {
                current.add(slot)
                cursor += gap2 + slot.width
            } else if (current.size == 1 && (noStart || isNoLineEnd(current.last().token))) {
                // 极窄行：宁可略微溢出也不让标点落在错误位置
                current.add(slot)
                cursor += gap2 + slot.width
            } else {
                lines.add(current)
                current = ArrayList<TokenSlot>().apply { add(slot) }
                cursor = slot.width
            }
        }
        trailingSpacesTrimmed(current)
        if (current.isNotEmpty()) lines.add(current)
        return lines
    }

    private fun measureCached(
        cache: MutableMap<MeasureKey, MeasuredText>,
        text: String,
        sizeSp: Float,
        bold: Boolean,
    ): MeasuredText {
        val key = MeasureKey(text, sizeSp, bold)
        return cache.getOrPut(key) {
            val m = measurer.measure(text, sizeSp, bold)
            MeasuredText(max(0f, m.widthPx), max(0f, m.heightPx))
        }
    }

    private data class MeasureKey(val text: String, val sizeSp: Float, val bold: Boolean)

    private class TokenSlot(
        val token: DocToken,
        val baseWidth: Float,
        val baseHeight: Float,
        val annotationWidth: Float,
        val annotationHeight: Float,
    ) {
        val width: Float = max(baseWidth, annotationWidth)
    }

    private data class BlockResult(
        val lines: List<LayoutLine>,
        val endY: Float,
        val hasAnnotations: Boolean,
    )

    private companion object {
        const val EPS = 0.01f
        const val NO_LINE_START = "，。！？；：、）》」』】〕〉…—～·,.!?;:)]}%”’"
        const val NO_LINE_END = "（《「『【〔〈([{“‘"

        fun isNoLineStart(token: DocToken): Boolean =
            token.kind == TokenKind.PUNCT && token.text.length == 1 && token.text[0] in NO_LINE_START

        fun isNoLineEnd(token: DocToken): Boolean =
            token.kind == TokenKind.PUNCT && token.text.length == 1 && token.text[0] in NO_LINE_END
    }
}
