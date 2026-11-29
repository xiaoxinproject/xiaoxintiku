package com.example.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * iOS 风格语义色板。
 *
 * 设计原则：**用层次而非颜色区分信息**。
 * 除主色与状态色外，其余层级通过「同色不同不透明度」表达（fill1/fill2…），
 * 避免 Material 默认那种到处加新颜色的做法。
 */

// ===== 主色（iOS System Blue，深色模式略提亮以保证对比度）=====
val IOSBlue = Color(0xFF007AFF)
val IOSBlueDark = Color(0xFF0A84FF)

// ===== 状态色 =====
val IOSGreen = Color(0xFF34C759)
val IOSGreenDark = Color(0xFF30D158)
val IOSOrange = Color(0xFFFF9500)
val IOSOrangeDark = Color(0xFFFF9F0A)
val IOSRed = Color(0xFFFF3B30)
val IOSRedDark = Color(0xFFFF453A)
val IOSYellow = Color(0xFFFFCC00)
val IOSYellowDark = Color(0xFFFFD60A)
val IOSPurple = Color(0xFFAF52DE)
val IOSPurpleDark = Color(0xFFBF5AF2)
val IOSTeal = Color(0xFF5AC8FA)
val IOSIndigo = Color(0xFF5856D6)

// ===== 浅色模式基底 =====
/** 分组列表背景（iOS systemGroupedBackground） */
val LightBackground = Color(0xFFF2F2F7)
/** 卡片 / 列表行背景（iOS secondarySystemGroupedBackground） */
val LightSurface = Color(0xFFFFFFFF)
/** 圆角容器内的次层背景 */
val LightSurfaceSecondary = Color(0xFFF9F9FB)
val LightLabel = Color(0xFF000000)
val LightSecondaryLabel = Color(0x993C3C43)   // 60%
val LightTertiaryLabel = Color(0x4D3C3C43)    // 30%
val LightSeparator = Color(0x4A3C3C43)        // 29%
val LightFill = Color(0x1F787880)             // 12%
val LightFillSecondary = Color(0x14787880)    // 8%

// ===== 深色模式基底 =====
val DarkBackground = Color(0xFF000000)
val DarkSurface = Color(0xFF1C1C1E)
val DarkSurfaceSecondary = Color(0xFF2C2C2E)
val DarkLabel = Color(0xFFFFFFFF)
val DarkSecondaryLabel = Color(0x99EBEBF5)    // 60%
val DarkTertiaryLabel = Color(0x4DEBEBF5)     // 30%
val DarkSeparator = Color(0x4A545458)         // 29%
val DarkFill = Color(0x3D767680)              // 24%
val DarkFillSecondary = Color(0x28767680)     // 16%

// ===== Liquid Glass 专用 =====
/**
 * 玻璃底色。alpha 刻意压低，让下方内容透出并参与模糊，
 * 这是「液态玻璃」与普通半透明卡片的关键区别。
 */
val GlassTintLight = Color(0xB3FFFFFF)        // 70% 白
val GlassTintDark = Color(0x8C1C1C1E)         // 55% 深灰

/** 玻璃顶部高光 —— 模拟光从上方掠过的折射边缘 */
val GlassHighlightLight = Color(0x99FFFFFF)
val GlassHighlightDark = Color(0x1AFFFFFF)

/** 玻璃底部收边阴影，制造厚度感 */
val GlassEdgeShadowLight = Color(0x14000000)
val GlassEdgeShadowDark = Color(0x66000000)

/** 玻璃描边（1dp），顶部亮底部暗的渐变两端色 */
val GlassBorderTopLight = Color(0xCCFFFFFF)
val GlassBorderBottomLight = Color(0x33FFFFFF)
val GlassBorderTopDark = Color(0x33FFFFFF)
val GlassBorderBottomDark = Color(0x0DFFFFFF)