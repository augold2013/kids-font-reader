package com.kidsreader.app.ui.theme

import androidx.compose.ui.graphics.Color
import com.kidsreader.app.core.model.ReadingTheme

/** 结果页/阅读区的整套配色（浅色、护眼、夜间）。 */
data class ReadingPalette(
    val isDark: Boolean,
    val background: Color,
    val paper: Color,
    val title: Color,
    val text: Color,
    val annotation: Color,
    val muted: Color,
    val card: Color,
    val cardBorder: Color,
    val accentSoft: Color,
    val onAccentSoft: Color,
    val chip: Color,
    val errorSoft: Color,
    val onErrorSoft: Color,
    val error: Color,
    val button: Color,
    val onButton: Color,
)

fun readingPalette(theme: ReadingTheme): ReadingPalette = when (theme) {
    ReadingTheme.LIGHT -> ReadingPalette(
        isDark = false,
        background = Color(0xFFFBF8F1),
        paper = Color(0xFFFFFFFF),
        title = Color(0xFF1F2A22),
        text = Color(0xFF2C2C2C),
        annotation = Color(0xFF2F6B45),
        muted = Color(0xFF6B6B63),
        card = Color(0xFFF0EEE6),
        cardBorder = Color(0xFFE2DED2),
        accentSoft = Color(0xFFD7EBD9),
        onAccentSoft = Color(0xFF17321F),
        chip = Color(0xFFF4F1E8),
        errorSoft = Color(0xFFF9DEDC),
        onErrorSoft = Color(0xFF410E0B),
        error = Color(0xFFB3261E),
        button = Color(0xFF3E6B48),
        onButton = Color.White,
    )

    ReadingTheme.EYE_CARE -> ReadingPalette(
        isDark = false,
        background = Color(0xFFE6EDD8),
        paper = Color(0xFFF0F4E6),
        title = Color(0xFF22301B),
        text = Color(0xFF2F3A2A),
        annotation = Color(0xFF3F6A3A),
        muted = Color(0xFF5C6B50),
        card = Color(0xFFDAE5CC),
        cardBorder = Color(0xFFC2D2B0),
        accentSoft = Color(0xFFC5DEB3),
        onAccentSoft = Color(0xFF1E3514),
        chip = Color(0xFFE1EAD4),
        errorSoft = Color(0xFFF0D6CE),
        onErrorSoft = Color(0xFF4A1A10),
        error = Color(0xFFA83A2A),
        button = Color(0xFF3E6B48),
        onButton = Color.White,
    )

    ReadingTheme.NIGHT -> ReadingPalette(
        isDark = true,
        background = Color(0xFF121619),
        paper = Color(0xFF1B2126),
        title = Color(0xFFF2F6F8),
        text = Color(0xFFDCE3E8),
        annotation = Color(0xFF9FD1AC),
        muted = Color(0xFF9AA7B1),
        card = Color(0xFF222A30),
        cardBorder = Color(0xFF34414A),
        accentSoft = Color(0xFF274236),
        onAccentSoft = Color(0xFFD7F2DF),
        chip = Color(0xFF263038),
        errorSoft = Color(0xFF4A2626),
        onErrorSoft = Color(0xFFFFDAD6),
        error = Color(0xFFFFB4AB),
        button = Color(0xFF7FC091),
        onButton = Color(0xFF10251A),
    )
}
