package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import com.example.ui.theme.AppTheme
import com.example.ui.theme.Spacing
import androidx.compose.runtime.getValue

/**
 * iOS 大标题骨架。
 *
 * 核心交互（iOS「Large Title」的标志性行为）：
 * 页面顶部是一行 34sp 的大标题，并随内容滚动；
 * 当大标题滚出视野后，顶部渐显一条带小标题的玻璃横条，保证用户始终知道自己在哪一页。
 *
 * 这里没有用 Material 的 TopAppBar —— 它的折叠行为是「高度收缩」，
 * 而 iOS 是「大标题整体上移 + 行内标题淡入」，观感完全不同。
 *
 * @param listState 传入页面的 LazyListState 以驱动折叠；若页面用 Column 滚动，
 *                  可传 null，此时只显示固定大标题
 */
@Composable
fun LargeTitleScaffold(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    listState: LazyListState? = null,
    actions: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit
) {
    // 大标题是否已经被滚走：超过阈值即认为"收起"
    val collapsed by remember(listState) {
        derivedStateOf {
            (listState?.firstVisibleItemIndex ?: 0) > 0 ||
                (listState?.firstVisibleItemScrollOffset ?: 0) > 24
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        // 顶部行内标题条：仅在收起后显示，带背景以免与内容重叠
        if (collapsed) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.background)
                    .padding(horizontal = Spacing.pageHorizontal, vertical = Spacing.sm),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (actions != null) actions()
            }
        }

        Column(modifier = Modifier.fillMaxSize()) {
            // 大标题区：收起后仍保留高度占位，避免内容跳动
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        start = Spacing.pageHorizontal,
                        end = Spacing.pageHorizontal,
                        top = if (collapsed) Spacing.lg else Spacing.lg,
                        bottom = Spacing.sm
                    )
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.displayLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (actions != null && !collapsed) actions()
                }
                if (subtitle != null) {
                    Spacer(Modifier.height(Spacing.xxs))
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = AppTheme.colors.secondaryLabel
                    )
                }
            }

            content()
        }
    }
}

/**
 * 页面底部留白。
 *
 * 因为 tab 栏是悬浮的（不在布局流内），所有可滚动页面的末尾都要手动加这段空间，
 * 否则最后一条内容会被 tab 栏遮住。
 */
@Composable
fun FloatingTabSpacer() {
    Spacer(Modifier.height(com.example.ui.theme.Spacing.floatingTabClearance))
}