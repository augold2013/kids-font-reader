package com.kidsreader.app.core.model

/** 阅读区配色模式。 */
enum class ReadingTheme(val label: String) {
    LIGHT("浅色"),
    EYE_CARE("护眼"),
    NIGHT("夜间"),
}

/** 英文音标口音：生成时写入 Prompt，排版时决定读音来源。 */
enum class IpaAccent(val label: String, val promptDescription: String) {
    AMERICAN("美式", "American English (General American)"),
    BRITISH("英式", "British English (Received Pronunciation)");

    val other: IpaAccent get() = if (this == AMERICAN) BRITISH else AMERICAN
}

/**
 * 阅读排版偏好（同时供屏幕渲染与后续导出复用）。
 *
 * 标注字号默认「随正文等比」：annotationScale = 0.62，实际字号 = fontSizeSp × annotationScale。
 */
data class ReadingSettings(
    val fontSizeSp: Float = DEFAULT_FONT_SIZE_SP,
    val annotationScale: Float = DEFAULT_ANNOTATION_SCALE,
    val lineHeight: Float = DEFAULT_LINE_HEIGHT,
    val letterSpacingSp: Float = DEFAULT_LETTER_SPACING_SP,
    val paragraphSpacingSp: Float = DEFAULT_PARAGRAPH_SPACING_SP,
    val marginHorizontalDp: Float = DEFAULT_MARGIN_DP,
    val theme: ReadingTheme = ReadingTheme.LIGHT,
) {
    /** 拼音/音标标注的等效字号（sp）。 */
    val annotationFontSizeSp: Float get() = fontSizeSp * annotationScale

    /** 约束到可用范围，防止异常值破坏排版。 */
    fun clamped(): ReadingSettings = copy(
        fontSizeSp = fontSizeSp.coerceIn(FONT_SIZE_RANGE),
        annotationScale = annotationScale.coerceIn(ANNOTATION_SCALE_RANGE),
        lineHeight = lineHeight.coerceIn(LINE_HEIGHT_RANGE),
        letterSpacingSp = letterSpacingSp.coerceIn(LETTER_SPACING_RANGE),
        paragraphSpacingSp = paragraphSpacingSp.coerceIn(PARAGRAPH_SPACING_RANGE),
        marginHorizontalDp = marginHorizontalDp.coerceIn(MARGIN_RANGE),
    )

    companion object {
        const val DEFAULT_FONT_SIZE_SP = 18f
        const val DEFAULT_ANNOTATION_SCALE = 0.62f
        const val DEFAULT_LINE_HEIGHT = 1.55f
        const val DEFAULT_LETTER_SPACING_SP = 0.5f
        const val DEFAULT_PARAGRAPH_SPACING_SP = 14f
        const val DEFAULT_MARGIN_DP = 20f

        val FONT_SIZE_RANGE = 14f..30f
        val ANNOTATION_SCALE_RANGE = 0.45f..0.9f
        val LINE_HEIGHT_RANGE = 1.2f..2.2f
        val LETTER_SPACING_RANGE = 0f..6f
        val PARAGRAPH_SPACING_RANGE = 0f..32f
        val MARGIN_RANGE = 8f..40f
    }
}
