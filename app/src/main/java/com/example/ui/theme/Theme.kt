package com.example.ui.theme

import android.app.Activity
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.example.data.model.AppTheme

val LocalPagetalkColors = staticCompositionLocalOf { NightPagetalkColors }

val PagetalkShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun PagetalkTheme(
    appTheme: AppTheme = AppTheme.NIGHT,
    content: @Composable () -> Unit
) {
    val palette = when (appTheme) {
        AppTheme.NIGHT -> NightPagetalkColors
        AppTheme.PAPER -> PaperPagetalkColors
        AppTheme.SEPIA -> SepiaPagetalkColors
    }

    val colorScheme = if (palette.isDark) {
        darkColorScheme(
            primary = palette.accent,
            onPrimary = palette.onAccent,
            primaryContainer = palette.sentenceHighlight,
            onPrimaryContainer = palette.mainText,
            secondary = palette.accent,
            onSecondary = palette.onAccent,
            secondaryContainer = palette.elevatedCard,
            onSecondaryContainer = palette.mainText,
            background = palette.background,
            onBackground = palette.mainText,
            surface = palette.card,
            onSurface = palette.mainText,
            surfaceVariant = palette.elevatedCard,
            onSurfaceVariant = palette.softText,
            outline = palette.line,
            outlineVariant = palette.line,
            error = palette.error,
            onError = palette.onAccent
        )
    } else {
        lightColorScheme(
            primary = palette.accent,
            onPrimary = palette.onAccent,
            primaryContainer = palette.sentenceHighlight,
            onPrimaryContainer = palette.mainText,
            secondary = palette.accent,
            onSecondary = palette.onAccent,
            secondaryContainer = palette.elevatedCard,
            onSecondaryContainer = palette.mainText,
            background = palette.background,
            onBackground = palette.mainText,
            surface = palette.card,
            onSurface = palette.mainText,
            surfaceVariant = palette.elevatedCard,
            onSurfaceVariant = palette.softText,
            outline = palette.line,
            outlineVariant = palette.line,
            error = palette.error,
            onError = palette.onAccent
        )
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val insetsController = WindowCompat.getInsetsController(window, view)
            insetsController.isAppearanceLightStatusBars = !palette.isDark
            insetsController.isAppearanceLightNavigationBars = !palette.isDark
        }
    }

    CompositionLocalProvider(LocalPagetalkColors provides palette) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = PagetalkTypography,
            shapes = PagetalkShapes,
            content = content
        )
    }
}
