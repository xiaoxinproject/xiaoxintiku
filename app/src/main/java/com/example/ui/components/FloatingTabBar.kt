package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ui.theme.AppTheme
import com.example.ui.theme.Motion
import com.example.ui.theme.Radius
import com.example.ui.theme.TabBarMetrics
import dev.chrisbanes.haze.HazeState
import androidx.compose.runtime.getValue

/** tab 项的数据载体，避免让组件依赖具体业务枚举 */
data class TabItem(
    val label: String,
    val icon: ImageVector
)

/**
 * 悬浮式胶囊 Tab 栏（Liquid Glass）。
 *
 * 与 Material NavigationBar 的根本差异：
 * - **不在布局流内**：悬浮在内容之上，内容可以透到它下方并被模糊
 * - **整体是一个胶囊**，而非铺满宽度的矩形贴底栏
 * - 选中态是一枚**玻璃高亮胶囊**，配合图标/文字的颜色与缩放变化
 *
 * 交互细节（决定"像不像 iOS"）：
 * - 未选中图标略小且用次要色，选中放大到 1.0 并变为主色
 * - 文字从 11sp 轻微放大，用 spring 而非线性动画
 */
@Composable
fun FloatingGlassTabBar(
    items: List<TabItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    hazeState: HazeState? = null
) {
    if (items.isEmpty()) return

    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(
                horizontal = TabBarMetrics.horizontalMargin,
                vertical = TabBarMetrics.bottomMargin
            )
    ) {
        GlassSurface(
            hazeState = hazeState,
            shape = RoundedCornerShape(Radius.pill),
            blurRadius = TabBarMetrics.blurRadius,
            modifier = Modifier
                .fillMaxWidth()
                .height(TabBarMetrics.height)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = TabBarMetrics.contentPadding, vertical = TabBarMetrics.contentPadding),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                items.forEachIndexed { index, item ->
                    TabBarItem(
                        item = item,
                        selected = index == selectedIndex,
                        onClick = { onSelect(index) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun TabBarItem(
    item: TabItem,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme

    // 选中：主色；未选中：次要标签色
    val contentColor by animateColorAsState(
        targetValue = if (selected) colors.primary else AppTheme.colors.secondaryLabel,
        animationSpec = Motion.quick(),
        label = "tabColor"
    )
    // 选中图标轻微放大，制造"被点亮"的感觉
    val iconScale by animateFloatAsState(
        targetValue = if (selected) 1f else 0.92f,
        animationSpec = Motion.springy(),
        label = "tabScale"
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(Radius.pill))
            .then(
                if (selected) {
                    Modifier.background(colors.primary.copy(alpha = 0.12f))
                } else Modifier
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = item.icon,
                contentDescription = item.label,
                tint = contentColor,
                modifier = Modifier.size((20 * iconScale).dp)
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = item.label,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = contentColor,
                maxLines = 1
            )
        }
    }
}