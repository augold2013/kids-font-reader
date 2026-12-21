package com.kidsreader.app.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * 暖米白 + 森林绿配色：把 M3 里原本默认的淡紫色系（secondaryContainer / surfaceContainer /
 * errorContainer 等）补齐为同一套奶油绿，让筛选 chip、弹窗、下拉菜单、输入框等控件保持一致风格。
 */
private val KidsColors = lightColorScheme(
    primary = Color(0xFF3E6B48),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD7EBD9),
    onPrimaryContainer = Color(0xFF17321F),
    secondary = Color(0xFF6B7A5E),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE1ECD8),
    onSecondaryContainer = Color(0xFF1C2A17),
    tertiary = Color(0xFF8A6A3B),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFF3E4C6),
    onTertiaryContainer = Color(0xFF32220A),
    background = Color(0xFFFBF8F1),
    onBackground = Color(0xFF2C2C2C),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF2C2C2C),
    surfaceVariant = Color(0xFFF0EEE6),
    onSurfaceVariant = Color(0xFF5A5A52),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFDFBF6),
    surfaceContainer = Color(0xFFF7F4EC),
    surfaceContainerHigh = Color(0xFFF1EEE5),
    surfaceContainerHighest = Color(0xFFEAE6DB),
    outline = Color(0xFFC9C4B8),
    outlineVariant = Color(0xFFE4E0D4),
    error = Color(0xFFB3261E),
    onError = Color.White,
    errorContainer = Color(0xFFF9DEDC),
    onErrorContainer = Color(0xFF410E0B),
    inverseSurface = Color(0xFF30322D),
    inverseOnSurface = Color(0xFFF3F1EC),
    inversePrimary = Color(0xFFA5D2AD),
    surfaceTint = Color(0xFF3E6B48),
    scrim = Color(0xFF000000),
)

/** 统一圆角：小控件 8dp，卡片/按钮 14~18dp，弹窗 24dp。 */
private val KidsShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp),
)

@Composable
fun KidsReaderTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = KidsColors,
        shapes = KidsShapes,
        content = content,
    )
}
