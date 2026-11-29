package com.example.ui.components

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.AppTheme
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect
import dev.chrisbanes.haze.hazeSource

/**
 * 能否使用真正的背景模糊。
 *
 * `Modifier.blur()` / RenderEffect 需要 API 31+。
 * 更低版本退化为「半透明 + 高光描边」的材质模拟 —— 观感略逊，但仍保持玻璃质感，
 * 而不是直接变成一块实心色块。
 */
val supportsRealBlur: Boolean
    get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

/**
 * 标记「可被玻璃模糊的背景层」。
 *
 * 用法：把页面滚动内容挂上它，悬浮控件再用 [GlassSurface] 盖在上面，
 * 悬浮控件就会透出并模糊下方真实内容（而不是模糊一层固定颜色）。
 */
fun Modifier.glassBackground(state: HazeState): Modifier =
    if (supportsRealBlur) this.hazeSource(state) else this

/**
 * Liquid Glass 表面。
 *
 * 质感由四层叠加而成（缺一层就会「像塑料」而不像玻璃）：
 * 1. **模糊层** —— 让背后内容变得朦胧，这是液态玻璃的核心；
 * 2. **底色层** —— 低透明度染色，提供对比度基准；
 * 3. **高光层** —— 顶部向下衰减的白色渐变，模拟光掠过的折射；
 * 4. **描边层** —— 上亮下暗的 1dp 渐变边，制造玻璃厚度。
 *
 * @param hazeState 背景模糊状态；传 null 或系统低于 API 31 时自动降级
 * @param shape     形状（胶囊 / 圆角）
 * @param blurRadius 模糊半径，越大越朦胧
 */
@Composable
fun GlassSurface(
    modifier: Modifier = Modifier,
    hazeState: HazeState? = null,
    shape: Shape = RoundedCornerShape(24.dp),
    blurRadius: Dp = 28.dp,
    tint: Color = AppTheme.colors.glassTint,
    content: @Composable BoxScope.() -> Unit
) {
    val colors = AppTheme.colors
    val useBlur = supportsRealBlur && hazeState != null

    Box(
        modifier = modifier
            // 投影让玻璃"浮"在内容之上，而非贴在背景上
            .shadow(
                elevation = 20.dp,
                shape = shape,
                ambientColor = Color.Black.copy(alpha = 0.10f),
                spotColor = Color.Black.copy(alpha = 0.18f)
            )
            .clip(shape)
            .then(
                if (useBlur) {
                    Modifier.hazeEffect(state = hazeState!!) {
                        this.blurRadius = blurRadius
                        // HazeEffectScope 没有单个 tint 属性，染色通过 tints 列表下发
                        this.tints = listOf(HazeTint(tint))
                        this.backgroundColor = Color.Transparent
                        // 轻微噪点可打破纯色渐变的「塑料感」，更接近真实玻璃
                        this.noiseFactor = 0.08f
                    }
                } else {
                    // 降级：没有真模糊时用更高的底不透明度保证可读性
                    Modifier.background(tint)
                }
            )
            // 高光层：顶部 40% 高度处的白色渐变，快速衰减
            .background(
                Brush.verticalGradient(
                    0f to colors.glassHighlight,
                    0.45f to Color.Transparent
                )
            )
            // 描边层：上亮下暗
            .border(
                width = 1.dp,
                brush = Brush.verticalGradient(
                    0f to colors.glassBorderTop,
                    1f to colors.glassBorderBottom
                ),
                shape = shape
            )
    ) {
        content()
    }
}

/**
 * 轻量版玻璃：用于不希望牵连 Haze 状态的小元素（如按钮、徽章）。
 * 只做材质模拟，不做背景模糊。
 */
@Composable
fun GlassChipSurface(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(999.dp),
    tint: Color = AppTheme.colors.fillSecondary,
    content: @Composable BoxScope.() -> Unit
) {
    val colors = AppTheme.colors
    Box(
        modifier = modifier
            .clip(shape)
            .background(tint)
            .border(
                width = 0.5.dp,
                brush = Brush.verticalGradient(
                    0f to colors.glassBorderTop,
                    1f to colors.glassBorderBottom
                ),
                shape = shape
            )
    ) {
        content()
    }
}