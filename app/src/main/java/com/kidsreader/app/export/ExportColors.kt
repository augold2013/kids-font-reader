package com.kidsreader.app.export

import androidx.compose.ui.graphics.toArgb
import com.kidsreader.app.ui.theme.ReadingPalette

/** 导出层使用的 ARGB 颜色（纯数值，不依赖 Compose 绘制）。 */
data class ExportColors(
    val paper: Int,
    val title: Int,
    val text: Int,
    val annotation: Int,
    val muted: Int,
)

fun ReadingPalette.toExportColors(): ExportColors = ExportColors(
    paper = paper.toArgb(),
    title = title.toArgb(),
    text = text.toArgb(),
    annotation = annotation.toArgb(),
    muted = muted.toArgb(),
)
