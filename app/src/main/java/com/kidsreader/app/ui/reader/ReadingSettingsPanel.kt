package com.kidsreader.app.ui.reader

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kidsreader.app.core.model.ReadingSettings
import com.kidsreader.app.core.model.ReadingTheme
import com.kidsreader.app.ui.components.rememberPressScale
import com.kidsreader.app.ui.theme.Motion
import com.kidsreader.app.ui.theme.ReadingPalette
import com.kidsreader.app.ui.theme.readingPalette
import java.util.Locale
import kotlin.math.roundToInt

/**
 * 阅读设置面板（结果页右上角「Aa」展开）：
 * 字号、标注字号（随正文等比）、行高、字距、段距、页边距与浅色/护眼/夜间模式，所有修改实时生效。
 */
@Composable
fun ReadingSettingsPanel(
    settings: ReadingSettings,
    palette: ReadingPalette,
    onChange: (ReadingSettings) -> Unit,
    onReset: () -> Unit,
    modifier: Modifier = Modifier,
    maxHeight: Dp? = 430.dp,
    scrollable: Boolean = true,
) {
    val s = settings.clamped()
    val baseModifier = modifier.fillMaxWidth()
    val sizedModifier = if (maxHeight != null) baseModifier.heightIn(max = maxHeight) else baseModifier
    Column(
        modifier = sizedModifier
            .then(if (scrollable) Modifier.verticalScroll(rememberScrollState()) else Modifier)
            .padding(horizontal = 16.dp)
            .padding(top = 4.dp, bottom = 10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "阅读设置",
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.text,
                modifier = Modifier.weight(1f),
            )
            TextButton(
                onClick = onReset,
                colors = ButtonDefaults.textButtonColors(contentColor = palette.annotation),
            ) { Text("恢复默认", fontSize = 13.sp) }
        }

        Text("阅读模式", fontSize = 12.sp, color = palette.muted)
        Spacer(Modifier.padding(top = 4.dp))
        Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
            ReadingTheme.entries.forEach { theme ->
                // 小色卡点：让主题选择更直观
                PaletteChip(
                    text = theme.label,
                    selected = s.theme == theme,
                    palette = palette,
                    dotColor = readingPalette(theme).paper,
                    onClick = { onChange(s.copy(theme = theme)) },
                )
            }
        }

        Spacer(Modifier.padding(top = 6.dp))
        SettingSlider(
            label = "字号",
            valueText = "${s.fontSizeSp.roundToInt()} sp",
            value = s.fontSizeSp,
            range = ReadingSettings.FONT_SIZE_RANGE,
            steps = 15,
            palette = palette,
            onChange = { onChange(s.copy(fontSizeSp = it.roundToInt().toFloat())) },
        )
        SettingSlider(
            label = "标注字号（随正文等比）",
            valueText = "≈ ${s.annotationFontSizeSp.roundToInt()} sp（× ${fmt2(s.annotationScale)}）",
            value = s.annotationScale,
            range = ReadingSettings.ANNOTATION_SCALE_RANGE,
            steps = 8,
            palette = palette,
            onChange = { onChange(s.copy(annotationScale = (it * 20f).roundToInt() / 20f)) },
        )
        SettingSlider(
            label = "行高",
            valueText = "${fmt2(s.lineHeight)} 倍",
            value = s.lineHeight,
            range = ReadingSettings.LINE_HEIGHT_RANGE,
            steps = 9,
            palette = palette,
            onChange = { onChange(s.copy(lineHeight = (it * 10f).roundToInt() / 10f)) },
        )
        SettingSlider(
            label = "字距",
            valueText = "${fmt1(s.letterSpacingSp)} sp",
            value = s.letterSpacingSp,
            range = ReadingSettings.LETTER_SPACING_RANGE,
            steps = 11,
            palette = palette,
            onChange = { onChange(s.copy(letterSpacingSp = (it * 2f).roundToInt() / 2f)) },
        )
        SettingSlider(
            label = "段距",
            valueText = "${s.paragraphSpacingSp.roundToInt()} sp",
            value = s.paragraphSpacingSp,
            range = ReadingSettings.PARAGRAPH_SPACING_RANGE,
            steps = 15,
            palette = palette,
            onChange = { onChange(s.copy(paragraphSpacingSp = (it / 2f).roundToInt() * 2f)) },
        )
        SettingSlider(
            label = "页边距",
            valueText = "${s.marginHorizontalDp.roundToInt()} dp",
            value = s.marginHorizontalDp,
            range = ReadingSettings.MARGIN_RANGE,
            steps = 15,
            palette = palette,
            onChange = { onChange(s.copy(marginHorizontalDp = (it / 2f).roundToInt() * 2f)) },
        )
    }
}

@Composable
private fun SettingSlider(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    steps: Int,
    palette: ReadingPalette,
    onChange: (Float) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(label, fontSize = 13.sp, color = palette.text, modifier = Modifier.weight(1f))
            Text(valueText, fontSize = 12.sp, color = palette.muted)
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onChange,
            valueRange = range,
            steps = steps,
            colors = SliderDefaults.colors(
                thumbColor = palette.button,
                activeTrackColor = palette.button,
                inactiveTrackColor = palette.cardBorder,
                activeTickColor = palette.onButton.copy(alpha = 0.35f),
                inactiveTickColor = palette.muted.copy(alpha = 0.35f),
            ),
        )
    }
}

@Composable
private fun PaletteChip(
    text: String,
    selected: Boolean,
    palette: ReadingPalette,
    dotColor: androidx.compose.ui.graphics.Color,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(50)
    val interaction = remember { MutableInteractionSource() }
    val scale = rememberPressScale(interaction, pressedScale = 0.93f)
    val bg by animateColorAsState(
        targetValue = if (selected) palette.accentSoft else palette.chip,
        animationSpec = tween(Motion.Fast),
        label = "paletteChipBg",
    )
    val fg by animateColorAsState(
        targetValue = if (selected) palette.onAccentSoft else palette.text,
        animationSpec = tween(Motion.Fast),
        label = "paletteChipFg",
    )
    val borderColor by animateColorAsState(
        targetValue = if (selected) palette.annotation else palette.cardBorder,
        animationSpec = tween(Motion.Fast),
        label = "paletteChipBorder",
    )
    Row(
        modifier = Modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .background(bg)
            .border(1.dp, borderColor, shape)
            .clickable(
                interactionSource = interaction,
                indication = LocalIndication.current,
                onClick = onClick,
            )
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .padding(end = 6.dp)
                .clip(shape)
                .background(dotColor)
                .border(1.dp, borderColor, shape)
                .padding(3.dp),
        )
        Text(
            text = text,
            fontSize = 13.sp,
            color = fg,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
        )
    }
}

private fun fmt2(v: Float): String = String.format(Locale.US, "%.2f", v)
private fun fmt1(v: Float): String = String.format(Locale.US, "%.1f", v)
