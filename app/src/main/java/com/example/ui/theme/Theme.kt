package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * 浅色主题。
 *
 * 刻意关闭 dynamicColor：动态取色会让"液态玻璃"的半透明层失去稳定的对比基准，
 * 玻璃片在深浅不一的背景上观感会失控。设计系统需要确定的底色。
 */
private val LightColors = lightColorScheme(
    primary = IOSBlue,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE5F1FF),
    onPrimaryContainer = Color(0xFF003A66),

    secondary = IOSGreen,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE4F7EA),
    onSecondaryContainer = Color(0xFF0B3D1D),

    tertiary = IOSOrange,
    onTertiary = Color.White,

    error = IOSRed,
    onError = Color.White,

    background = LightBackground,
    onBackground = LightLabel,
    surface = LightSurface,
    onSurface = LightLabel,
    surfaceVariant = LightSurfaceSecondary,
    onSurfaceVariant = LightSecondaryLabel,

    outline = LightSeparator,
    outlineVariant = Color(0xFFE5E5EA)
)

private val DarkColors = darkColorScheme(
    primary = IOSBlueDark,
    onPrimary = Color.White,
    primaryContainer = Color(0xFF00325C),
    onPrimaryContainer = Color(0xFFCFE4FF),

    secondary = IOSGreenDark,
    onSecondary = Color.Black,
    secondaryContainer = Color(0xFF0B3D1D),
    onSecondaryContainer = Color(0xFFB6F1C6),

    tertiary = IOSOrangeDark,
    onTertiary = Color.Black,

    error = IOSRedDark,
    onError = Color.Black,

    background = DarkBackground,
    onBackground = DarkLabel,
    surface = DarkSurface,
    onSurface = DarkLabel,
    surfaceVariant = DarkSurfaceSecondary,
    onSurfaceVariant = DarkSecondaryLabel,

    outline = DarkSeparator,
    outlineVariant = Color(0xFF38383A)
)

/**
 * 设计系统扩展色。
 *
 * Material3 的 ColorScheme 没有「文字三级层级」「玻璃材质」这些概念，
 * 通过 CompositionLocal 额外提供，避免各处硬编码色值。
 */
data class AppColors(
    val secondaryLabel: Color,
    val tertiaryLabel: Color,
    val fill: Color,
    val fillSecondary: Color,
    val separator: Color,
    val success: Color,
    val warning: Color,
    val danger: Color,
    val purple: Color,
    val teal: Color,
    val indigo: Color,
    // 玻璃材质
    val glassTint: Color,
    val glassHighlight: Color,
    val glassEdgeShadow: Color,
    val glassBorderTop: Color,
    val glassBorderBottom: Color
)

private val LightAppColors = AppColors(
    secondaryLabel = LightSecondaryLabel,
    tertiaryLabel = LightTertiaryLabel,
    fill = LightFill,
    fillSecondary = LightFillSecondary,
    separator = LightSeparator,
    success = IOSGreen,
    warning = IOSOrange,
    danger = IOSRed,
    purple = IOSPurple,
    teal = IOSTeal,
    indigo = IOSIndigo,
    glassTint = GlassTintLight,
    glassHighlight = GlassHighlightLight,
    glassEdgeShadow = GlassEdgeShadowLight,
    glassBorderTop = GlassBorderTopLight,
    glassBorderBottom = GlassBorderBottomLight
)

private val DarkAppColors = AppColors(
    secondaryLabel = DarkSecondaryLabel,
    tertiaryLabel = DarkTertiaryLabel,
    fill = DarkFill,
    fillSecondary = DarkFillSecondary,
    separator = DarkSeparator,
    success = IOSGreenDark,
    warning = IOSOrangeDark,
    danger = IOSRedDark,
    purple = IOSPurpleDark,
    teal = IOSTeal,
    indigo = IOSIndigo,
    glassTint = GlassTintDark,
    glassHighlight = GlassHighlightDark,
    glassEdgeShadow = GlassEdgeShadowDark,
    glassBorderTop = GlassBorderTopDark,
    glassBorderBottom = GlassBorderBottomDark
)

val LocalAppColors = staticCompositionLocalOf { LightAppColors }

/** 便捷访问：`AppTheme.colors.secondaryLabel` */
object AppTheme {
    val colors: AppColors
        @Composable @ReadOnlyComposable
        get() = LocalAppColors.current
}

@Composable
fun MyApplicationTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colorScheme = if (darkTheme) DarkColors else LightColors
    val appColors = if (darkTheme) DarkAppColors else LightAppColors

    CompositionLocalProvider(LocalAppColors provides appColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            content = content
        )
    }
}