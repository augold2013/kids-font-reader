package com.kidsreader.app.ui.reader

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kidsreader.app.core.layout.AnnotatedDocument
import com.kidsreader.app.core.layout.AnnotatedLayout
import com.kidsreader.app.core.layout.AnnotatedLayoutEngine
import com.kidsreader.app.core.layout.LayoutLine
import com.kidsreader.app.core.layout.LayoutTextMeasurer
import com.kidsreader.app.core.layout.MeasuredText
import com.kidsreader.app.core.layout.TokenKind
import com.kidsreader.app.core.model.ReadingSettings
import com.kidsreader.app.core.tts.TtsHighlight
import com.kidsreader.app.ui.theme.ReadingPalette

/** Compose TextMeasurer 适配：与排版引擎使用同一 density/fontScale，保证测量与绘制一致。 */
private class ComposeLayoutMeasurer(
    private val textMeasurer: TextMeasurer,
    private val density: Density,
) : LayoutTextMeasurer {
    private val cache = HashMap<Triple<String, Float, Boolean>, MeasuredText>()

    override fun measure(text: String, sizeSp: Float, bold: Boolean): MeasuredText {
        val key = Triple(text, sizeSp, bold)
        return cache.getOrPut(key) {
            val result = textMeasurer.measure(
                text = AnnotatedString(text),
                style = TextStyle(
                    fontSize = sizeSp.sp,
                    fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
                    fontFamily = FontFamily.SansSerif,
                ),
                overflow = TextOverflow.Visible,
                softWrap = false,
                maxLines = 1,
                constraints = Constraints(),
                density = density,
            )
            MeasuredText(
                widthPx = result.size.width.toFloat(),
                heightPx = result.size.height.toFloat(),
            )
        }
    }
}

/** 一条已经测好的绘制指令（长文滚动时不再重复测量/排版文字）。 */
private data class DrawItem(
    val layout: TextLayoutResult,
    val x: Float,
    val y: Float,
)

private data class DrawStyleKey(
    val text: String,
    val colorArgb: Int?,
    val isTitle: Boolean,
    val isAnnotation: Boolean,
)

/** 一个可高亮的正文 token 的屏幕矩形与字符区间（仅渲染层使用，不影响排版与导出）。 */
private data class TokenBox(
    val charRange: IntRange,
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val text: String = "",
    val outOfLibrary: Boolean = false,
)

/**
 * 按 [AnnotatedLayoutEngine] 产出的坐标，用 Canvas 绘制标题与正文及其拼音/音标标注。
 * 屏幕与 M5 导出共用同一套布局坐标，因此导出后能保持正上方对齐。
 *
 * 性能：所有 token 的 TextLayoutResult 在 remember 中按唯一 (文本, 样式) 预测量并缓存，
 * 绘制阶段只做 drawText(已测结果, 偏移) 的廉价绘制，长文滚动不重复测量。
 *
 * 朗读高亮：[highlight] 为系统 TTS 回调的字符区间 [start, end)，命中（有交叠）的 token 在正文下方
 * 绘制一层主题色圆角底纹；高亮变化只重算命中矩形，不重建已测量的文字布局，也不改变任何排版坐标。
 *
 * @param onHighlightAnchorChange 高亮首个命中 token 的顶部 y 坐标（相对本视图，像素）；无高亮时为 null。
 *                                供阅读页在长文中自动滚动跟随朗读位置。
 * @param onLongPressOutOfLibrary 长按到「字库外」的汉字/单词时回调其正文文本（不含标注），供调用方弹出「添加到字库」。
 */
@Composable
fun AnnotatedReadingView(
    document: AnnotatedDocument,
    settings: ReadingSettings,
    palette: ReadingPalette,
    modifier: Modifier = Modifier,
    highlight: TtsHighlight? = null,
    onHighlightAnchorChange: ((Float?) -> Unit)? = null,
    onLongPressOutOfLibrary: ((String) -> Unit)? = null,
) {
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val safeSettings = remember(settings) { settings.clamped() }
    val textStyle = remember(safeSettings.fontSizeSp, palette.text) {
        TextStyle(
            fontSize = safeSettings.fontSizeSp.sp,
            color = palette.text,
            fontFamily = FontFamily.SansSerif,
        )
    }
    val titleStyle = remember(safeSettings.fontSizeSp, palette.title) {
        TextStyle(
            fontSize = (safeSettings.fontSizeSp * AnnotatedLayout.TITLE_SCALE).sp,
            fontWeight = FontWeight.Bold,
            color = palette.title,
            fontFamily = FontFamily.SansSerif,
        )
    }
    val annotationStyle = remember(safeSettings.annotationFontSizeSp, palette.annotation) {
        TextStyle(
            fontSize = safeSettings.annotationFontSizeSp.sp,
            color = palette.annotation,
            fontFamily = FontFamily.SansSerif,
        )
    }

    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val widthPx = constraints.maxWidth.toFloat()
        val layout = remember(document, safeSettings, widthPx, density.density, density.fontScale) {
            val measurer = ComposeLayoutMeasurer(textMeasurer, density)
            AnnotatedLayoutEngine(measurer).layout(
                document = document,
                contentWidthPx = widthPx,
                density = density.density,
                fontScale = density.fontScale,
                settings = safeSettings,
            )
        }
        if (layout.heightPx <= 0f) {
            val clearAnchor by rememberUpdatedState(onHighlightAnchorChange)
            LaunchedEffect(Unit) { clearAnchor?.invoke(null) }
            return@BoxWithConstraints
        }

        val drawItems = remember(
            layout,
            textStyle,
            titleStyle,
            annotationStyle,
            density.density,
            density.fontScale,
        ) {
            buildDrawItems(
                layout = layout,
                textStyle = textStyle,
                titleStyle = titleStyle,
                annotationStyle = annotationStyle,
                textMeasurer = textMeasurer,
                density = density,
            )
        }

        // token 的屏幕矩形只依赖排版结果；高亮变化时只做一次线性过滤，不重建文字布局
        val padX = with(density) { 2.dp.toPx() }
        val padY = with(density) { 1.5f.dp.toPx() }
        val cornerPx = with(density) { 4.dp.toPx() }
        val tokenBoxes = remember(layout, padX, padY) {
            buildTokenBoxes(layout, padX, padY)
        }
        val hitBoxes = remember(tokenBoxes, highlight) {
            if (highlight == null) emptyList() else tokenBoxes.filter { highlight.overlaps(it.charRange) }
        }
        val highlightColor = palette.annotation.copy(alpha = 0.28f)

        val anchor = hitBoxes.firstOrNull()?.top
        val currentOnAnchor by rememberUpdatedState(onHighlightAnchorChange)
        LaunchedEffect(anchor) {
            currentOnAnchor?.invoke(anchor)
        }
        val currentOnLongPress by rememberUpdatedState(onLongPressOutOfLibrary)

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(with(density) { layout.heightPx.toDp() })
                .pointerInput(tokenBoxes) {
                    detectTapGestures(
                        onLongPress = { pos ->
                            val hit = tokenBoxes.firstOrNull { box ->
                                box.outOfLibrary &&
                                    pos.x >= box.left && pos.x <= box.right &&
                                    pos.y >= box.top && pos.y <= box.bottom
                            }
                            if (hit != null) {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                currentOnLongPress?.invoke(hit.text)
                            }
                        },
                    )
                },
        ) {
            for (box in hitBoxes) {
                drawRoundRect(
                    color = highlightColor,
                    topLeft = Offset(box.left, box.top),
                    size = Size(box.right - box.left, box.bottom - box.top),
                    cornerRadius = CornerRadius(cornerPx, cornerPx),
                )
            }
            for (item in drawItems) {
                drawText(
                    textLayoutResult = item.layout,
                    topLeft = Offset(item.x, item.y),
                )
            }
        }
    }
}

private fun buildTokenBoxes(
    layout: AnnotatedLayout,
    padX: Float,
    padY: Float,
): List<TokenBox> {
    val boxes = ArrayList<TokenBox>()
    fun addLine(line: LayoutLine, isTitle: Boolean) {
        val fontPx = if (isTitle) layout.metrics.titleFontPx else layout.metrics.baseFontPx
        val top = line.bodyTop - padY
        val bottom = line.bodyTop + fontPx * 1.18f + padY
        for (token in line.tokens) {
            if (token.kind == TokenKind.SPACE) continue
            if (token.charRange.isEmpty()) continue
            boxes += TokenBox(
                charRange = token.charRange,
                left = token.baseLeft - padX,
                top = top,
                right = token.baseLeft + token.baseWidth + padX,
                bottom = bottom,
                text = token.text,
                outOfLibrary = token.outOfLibrary,
            )
        }
    }
    layout.titleLines.forEach { addLine(it, true) }
    layout.paragraphs.forEach { paragraph ->
        paragraph.lines.forEach { addLine(it, false) }
    }
    return boxes
}

private fun buildDrawItems(
    layout: AnnotatedLayout,
    textStyle: TextStyle,
    titleStyle: TextStyle,
    annotationStyle: TextStyle,
    textMeasurer: TextMeasurer,
    density: Density,
): List<DrawItem> {
    val cache = HashMap<DrawStyleKey, TextLayoutResult>()

    fun layoutOf(
        text: String,
        style: TextStyle,
        isTitle: Boolean,
        isAnnotation: Boolean,
        colorArgb: Int?,
    ): TextLayoutResult =
        cache.getOrPut(DrawStyleKey(text, colorArgb, isTitle, isAnnotation)) {
            textMeasurer.measure(
                text = AnnotatedString(text),
                style = if (colorArgb != null) style.copy(color = Color(colorArgb)) else style,
                overflow = TextOverflow.Visible,
                softWrap = false,
                maxLines = 1,
                constraints = Constraints(),
                density = density,
            )
        }

    val items = ArrayList<DrawItem>()
    fun addLine(line: LayoutLine, isTitle: Boolean) {
        val baseStyle = if (isTitle) titleStyle else textStyle
        for (token in line.tokens) {
            if (token.kind == TokenKind.SPACE) continue
            items += DrawItem(
                layout = layoutOf(token.text, baseStyle, isTitle, false, token.colorArgb),
                x = token.baseLeft,
                y = line.bodyTop,
            )
            val annotation = token.annotation
            if (!annotation.isNullOrBlank()) {
                items += DrawItem(
                    layout = layoutOf(annotation, annotationStyle, false, true, null),
                    x = token.annotationLeft,
                    y = line.annotationTop,
                )
            }
        }
    }
    for (line in layout.titleLines) addLine(line, true)
    for (paragraph in layout.paragraphs) {
        for (line in paragraph.lines) addLine(line, false)
    }
    return items
}
