package com.example.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

// Night theme (default)
val NightBackground = Color(0xFF0E1116)
val NightCard = Color(0xFF161B22)
val NightMainText = Color(0xFFE8EAED)
val NightSoftText = Color(0xFF9AA3AF)
val NightAccent = Color(0xFF5B8DEF)
val NightLine = Color(0xFF232A33)

// Paper theme
val PaperBackground = Color(0xFFFAF8F4)
val PaperCard = Color(0xFFFFFFFF)
val PaperMainText = Color(0xFF1F2328)
val PaperSoftText = Color(0xFF6B7280)
val PaperAccent = Color(0xFF2F5FD0)
val PaperLine = Color(0xFFE6E1D8)

// Sepia theme
val SepiaBackground = Color(0xFFF3E9D2)
val SepiaCard = Color(0xFFFBF5E6)
val SepiaMainText = Color(0xFF3B2F1E)
val SepiaSoftText = Color(0xFF7A6A52)
val SepiaAccent = Color(0xFF9A5B1F)
val SepiaLine = Color(0xFFE2D5B8)

// Status colours
val StatusSuccess = Color(0xFF3FB67A)
val StatusWarning = Color(0xFFE0A23A)
val StatusError = Color(0xFFE5645A)

@Immutable
data class PagetalkColors(
    val isDark: Boolean,
    val background: Color,
    val card: Color,
    val elevatedCard: Color,
    val mainText: Color,
    val softText: Color,
    val accent: Color,
    val onAccent: Color,
    val line: Color,
    val sentenceHighlight: Color,
    val wordHighlight: Color,
    val success: Color = StatusSuccess,
    val warning: Color = StatusWarning,
    val error: Color = StatusError
)

val NightPagetalkColors = PagetalkColors(
    isDark = true,
    background = NightBackground,
    card = NightCard,
    elevatedCard = Color(0xFF1D242E),
    mainText = NightMainText,
    softText = NightSoftText,
    accent = NightAccent,
    onAccent = Color(0xFF0B111A),
    line = NightLine,
    sentenceHighlight = NightAccent.copy(alpha = 0.28f),
    wordHighlight = NightAccent.copy(alpha = 0.48f)
)

val PaperPagetalkColors = PagetalkColors(
    isDark = false,
    background = PaperBackground,
    card = PaperCard,
    elevatedCard = Color(0xFFF3EFE8),
    mainText = PaperMainText,
    softText = PaperSoftText,
    accent = PaperAccent,
    onAccent = Color(0xFFFFFFFF),
    line = PaperLine,
    sentenceHighlight = PaperAccent.copy(alpha = 0.28f),
    wordHighlight = PaperAccent.copy(alpha = 0.44f)
)

val SepiaPagetalkColors = PagetalkColors(
    isDark = false,
    background = SepiaBackground,
    card = SepiaCard,
    elevatedCard = Color(0xFFECE0C4),
    mainText = SepiaMainText,
    softText = SepiaSoftText,
    accent = SepiaAccent,
    onAccent = Color(0xFFFFFFFF),
    line = SepiaLine,
    sentenceHighlight = SepiaAccent.copy(alpha = 0.28f),
    wordHighlight = SepiaAccent.copy(alpha = 0.44f)
)
