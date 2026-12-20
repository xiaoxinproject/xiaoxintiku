package com.example.ui.components

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.AppTheme
import com.example.ui.theme.Radius
import com.example.ui.theme.Spacing
import androidx.compose.runtime.getValue

/**
 * iOS 风格分组卡片。
 *
 * 与 Material Card 的区别：**几乎不用阴影**，靠底色与背景的明度差区分层级。
 * iOS 里卡片是「贴在背景上的白纸」，而不是「浮起来的盒子」——
 * 阴影只在真正需要悬浮的元素（tab 栏、弹窗）上才用。
 */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    cornerRadius: androidx.compose.ui.unit.Dp = Radius.lg,
    contentPadding: androidx.compose.ui.unit.Dp = Spacing.md,
    containerColor: Color = MaterialTheme.colorScheme.surface,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(cornerRadius)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(containerColor)
            .then(
                if (onClick != null) {
                    Modifier.clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onClick
                    )
                } else Modifier
            )
            .padding(contentPadding),
        content = content
    )
}

/** 分组区块标题（iOS 的 section header：小号、次要色、全大写风格的克制处理） */
@Composable
fun SectionHeader(
    text: String,
    modifier: Modifier = Modifier
) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = AppTheme.colors.secondaryLabel,
        modifier = modifier.padding(start = Spacing.xxs, bottom = Spacing.xs)
    )
}

/**
 * 胶囊按钮。
 *
 * 三种层级（对应 iOS 的 filled / tinted / plain）：
 * - Primary：主色实心，用于页面唯一的主操作
 * - Tinted：主色 12% 透明底，用于次级操作（iOS 最常用）
 * - Destructive：危险色实心
 */
enum class PillButtonStyle { Primary, Tinted, Destructive, Neutral }

@Composable
fun PillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: PillButtonStyle = PillButtonStyle.Primary,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    horizontalPadding: Dp = Spacing.lg,
    buttonHeight: Dp = 50.dp,
    textStyle: TextStyle = MaterialTheme.typography.labelLarge
) {
    val colors = MaterialTheme.colorScheme
    val app = AppTheme.colors

    val (bg, fg) = when (style) {
        PillButtonStyle.Primary -> colors.primary to colors.onPrimary
        PillButtonStyle.Tinted -> colors.primary.copy(alpha = 0.12f) to colors.primary
        PillButtonStyle.Destructive -> app.danger to Color.White
        PillButtonStyle.Neutral -> app.fill to colors.onSurface
    }

    val alpha = if (enabled) 1f else 0.4f
    val shape = RoundedCornerShape(Radius.pill)

    Row(
        modifier = modifier
            .height(buttonHeight)
            .clip(shape)
            .background(bg.copy(alpha = bg.alpha * alpha))
            .clickable(
                enabled = enabled,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = horizontalPadding),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = fg.copy(alpha = alpha), modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(Spacing.xxs + 2.dp))
        }
        Text(
            text = text,
            style = textStyle,
            fontWeight = FontWeight.SemiBold,
            color = fg.copy(alpha = alpha),
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * iOS 分段控件（Segmented Control）。
 *
 * 选中态是**滑动的白色胶囊**，而 Material 的 TabRow 是下划线——
 * 这是两者观感差异最大的地方，必须实现为滑动胶囊。
 */
@Composable
fun <T> SegmentedControl(
    options: List<T>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    label: (T) -> String
) {
    if (options.isEmpty()) return
    val selectedIndex = options.indexOf(selected).coerceAtLeast(0)
    val colors = MaterialTheme.colorScheme

    // 尺寸按 iOS 分段控件的比例推导：
    // 外层保留 inset 内边距，滑块填满内层；圆角遵循同心规则
    // （内圆角 = 外圆角 − 内边距），否则滑块四角会显得比容器"方"。
    val containerHeight = 36.dp
    val inset = 3.dp
    val containerRadius = 11.dp
    val thumbRadius = containerRadius - inset

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(containerHeight)
            .clip(RoundedCornerShape(containerRadius))
            .background(AppTheme.colors.fillSecondary)
    ) {
        val segmentWidth = maxWidth / options.size
        // 滑块位移用弹簧动画，做出 iOS 那种"滑过去"的手感
        val thumbOffset by animateDpAsState(
            targetValue = segmentWidth * selectedIndex,
            animationSpec = spring(dampingRatio = 0.82f, stiffness = 380f),
            label = "segThumbOffset"
        )

        // 选中滑块（在文字层之下）
        Box(
            modifier = Modifier
                .offset(x = inset + thumbOffset, y = inset)
                .width(segmentWidth - inset * 2)
                .height(containerHeight - inset * 2)
                .shadow(1.dp, RoundedCornerShape(thumbRadius))
                .clip(RoundedCornerShape(thumbRadius))
                .background(colors.surface)
        )

        // 文字与点击层
        Row(Modifier.fillMaxSize()) {
            options.forEachIndexed { index, option ->
                val isSelected = index == selectedIndex
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { onSelect(option) },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label(option),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (isSelected) colors.onSurface else AppTheme.colors.secondaryLabel,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                }
            }
        }
    }
}

/**
 * iOS 风格分组列表行。
 *
 * 结构固定：可选前置图标 → 标题/副标题 → 尾部内容 → 可选箭头。
 * 分组内的行之间用 1px 内缩分隔线（而非每行加边框），这是 iOS 列表的标志性细节。
 */
@Composable
fun IOSListRow(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    icon: ImageVector? = null,
    iconTint: Color? = null,
    trailing: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null,
    showChevron: Boolean = false,
    showDivider: Boolean = true
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (onClick != null) {
                        Modifier.clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onClick
                        )
                    } else Modifier
                )
                .padding(horizontal = Spacing.md, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (icon != null) {
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(RoundedCornerShape(Radius.xs))
                        .background((iconTint ?: MaterialTheme.colorScheme.primary).copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        icon,
                        contentDescription = null,
                        tint = iconTint ?: MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Spacer(Modifier.width(Spacing.sm))
            }

            Column(Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (subtitle != null) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = AppTheme.colors.secondaryLabel,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (trailing != null) {
                Spacer(Modifier.width(Spacing.xs))
                trailing()
            }
            if (showChevron) {
                Spacer(Modifier.width(Spacing.xxs))
                Icon(
                    Icons.Default.KeyboardArrowRight,
                    contentDescription = null,
                    tint = AppTheme.colors.tertiaryLabel,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        if (showDivider) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = if (icon != null) 58.dp else Spacing.md)
                    .height(0.5.dp)
                    .background(AppTheme.colors.separator.copy(alpha = 0.5f))
            )
        }
    }
}

/**
 * iOS 开关。
 *
 * Material 的 Switch 有明显的拇指位移与轨道配色逻辑，
 * 这里直接用 Switch 但覆盖配色 —— 重写整个手势逻辑收益不大且容易出 bug。
 */
@Composable
fun IOSToggle(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    androidx.compose.material3.Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        enabled = enabled,
        modifier = modifier,
        colors = androidx.compose.material3.SwitchDefaults.colors(
            checkedThumbColor = Color.White,
            checkedTrackColor = AppTheme.colors.success,
            checkedBorderColor = Color.Transparent,
            uncheckedThumbColor = Color.White,
            uncheckedTrackColor = AppTheme.colors.fill,
            uncheckedBorderColor = Color.Transparent
        )
    )
}

/**
 * 空状态占位。
 *
 * iOS 的空状态习惯：一个淡色图标 + 一句主文案 + 一句辅助说明，居中对齐，大量留白。
 */
@Composable
fun EmptyState(
    icon: ImageVector,
    title: String,
    description: String,
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.xxl, vertical = Spacing.xxl * 2),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = AppTheme.colors.tertiaryLabel,
            modifier = Modifier.size(52.dp)
        )
        Spacer(Modifier.height(Spacing.md))
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(Modifier.height(Spacing.xxs))
        Text(
            text = description,
            style = MaterialTheme.typography.bodySmall,
            color = AppTheme.colors.secondaryLabel,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center
        )
        if (action != null) {
            Spacer(Modifier.height(Spacing.lg))
            action()
        }
    }
}