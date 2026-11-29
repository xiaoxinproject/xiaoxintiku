package com.example.ui.theme

import androidx.compose.ui.unit.dp

/**
 * 间距系统 —— 4pt 网格。
 *
 * iOS 布局的呼吸感来自「大间距 + 少层级」，
 * 因此区块间距（section）给到 32dp，比 Material 默认值大得多。
 */
object Spacing {
    val xxs = 4.dp      // 图标与文字之间
    val xs = 8.dp       // 紧凑元素
    val sm = 12.dp      // 行内间距
    val md = 16.dp      // 卡片内边距（标准）
    val lg = 20.dp      // 卡片内边距（宽松）
    val xl = 24.dp      // 页面横向留白
    val xxl = 32.dp     // 区块之间

    /** 页面横向留白，所有 Screen 统一使用 */
    val pageHorizontal = 20.dp

    /** 底部内容需要为悬浮 tab 栏让出的空间 */
    val floatingTabClearance = 108.dp
}

/**
 * 圆角系统（iOS 连续曲率圆角的近似值）。
 *
 * 用固定几档而非任意值，保证全 App 观感统一。
 */
object Radius {
    val xs = 8.dp       // 小徽标、标签
    val sm = 10.dp      // 输入框、小按钮
    val md = 14.dp      // 列表分组容器
    val lg = 18.dp      // 标准卡片
    val xl = 24.dp      // 大卡片、弹窗
    val xxl = 28.dp     // 底部浮层
    val pill = 999.dp   // 胶囊（按钮、tab 栏）
}

/** 悬浮 tab 栏的几何参数 */
object TabBarMetrics {
    val height = 64.dp
    val horizontalMargin = 20.dp
    val bottomMargin = 20.dp
    val contentPadding = 6.dp
    val itemCornerRadius = 999.dp
    /** 玻璃模糊半径，越大越朦胧 */
    val blurRadius = 28.dp
}