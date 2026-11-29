package com.example.ui.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.ui.unit.IntOffset

/**
 * 动效规范。
 *
 * iOS 交互的"高级感"主要来自两点：
 * 1. **弹簧而非线性** —— 元素到位时有轻微回弹，而非机械减速；
 * 2. **时长偏短** —— 90% 的交互动效在 200-350ms 之间完成，超过 400ms 就显拖沓。
 *
 * 这里统一收敛成几个预设，避免各页面各写一套。
 */
object Motion {

    /** 标准弹簧：用于 tab 切换、选中胶囊滑动等「位置」动画 */
    fun <T> springy(): FiniteAnimationSpec<T> = spring(
        dampingRatio = 0.78f,
        stiffness = 420f
    )

    /** 更软的弹簧：用于大面积浮层进出（如答题页、弹窗） */
    fun <T> softSpring(): FiniteAnimationSpec<T> = spring(
        dampingRatio = 0.85f,
        stiffness = 260f
    )

    /** 无回弹的快速收敛：用于透明度、颜色等需要"干净结束"的动画 */
    fun <T> quick(): FiniteAnimationSpec<T> = tween(
        durationMillis = 200,
        easing = CubicBezierEasing(0.4f, 0f, 0.2f, 1f)
    )

    /** 强调动效：大标题收缩、页面进入 */
    fun <T> emphasized(): FiniteAnimationSpec<T> = tween(
        durationMillis = 320,
        easing = CubicBezierEasing(0.32f, 0.72f, 0f, 1f)
    )

    /** 页面内容切换时的淡入淡出 */
    fun <T> contentFade(): FiniteAnimationSpec<T> = tween(
        durationMillis = 180,
        easing = CubicBezierEasing(0.4f, 0f, 0.6f, 1f)
    )

    /** 弹簧常量，供 spring 直接使用 */
    val springDamping = Spring.DampingRatioMediumBouncy
    val springStiffness = Spring.StiffnessMediumLow
}

/** 供 AnimatedVisibility 使用的位移偏移占位，避免各处重复写 lambda */
val NoOffset: (fullHeight: Int) -> IntOffset get() = { IntOffset(0, it) }