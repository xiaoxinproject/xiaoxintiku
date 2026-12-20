package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.ui.theme.AppTheme
import com.example.ui.theme.Radius
import com.example.ui.theme.Spacing

/**
 * iOS 风格弹窗。
 *
 * 与 Material AlertDialog 的差异：
 * - 圆角更大（24dp）、标题居中加粗、正文可滚动
 * - 按钮区是**水平并排的等宽文字按钮**，中间有一条竖直分隔线，
 *   而不是 Material 那种右对齐的堆叠按钮
 * - 弹窗本体是纯白卡片 + 极淡背景遮罩（iOS 遮罩约 20% 黑，Material 是 32%+）
 */
@Composable
fun IOSDialog(
    title: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    message: String? = null,
    confirmText: String = "确定",
    onConfirm: (() -> Unit)? = null,
    dismissText: String? = "取消",
    onDismissAction: (() -> Unit)? = null,
    isDestructive: Boolean = false,
    content: (@Composable ColumnScope.() -> Unit)? = null
) {
    Dialog(
        onDismissRequest = onDismiss,
        // decorFitsSystemWindows=false 后配合 imePadding，软键盘弹起时弹窗自动上移，
        // 避免底部按钮（如「保存」）被键盘遮挡而点不到。
        properties = DialogProperties(decorFitsSystemWindows = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.20f))
                .imePadding()
                // 点击遮罩关闭
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss
                ),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = modifier
                    .fillMaxWidth(0.88f)
                    .clip(RoundedCornerShape(Radius.xl))
                    .background(MaterialTheme.colorScheme.surface)
                    // 吃掉卡片内的点击，避免穿透到遮罩导致误关闭
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {}
            ) {
                Column(
                    modifier = Modifier
                        // 键盘弹起时剩余空间变小：内容区按可用高度收缩并内部滚动，
                        // 按钮区始终留在屏幕内（避免「保存」被键盘顶出可见区）
                        .weight(1f, fill = false)
                        .padding(horizontal = Spacing.lg, vertical = Spacing.lg)
                        .then(
                            // 内容过长时内部滚动，避免弹窗超出屏幕
                            if (content != null) Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())
                            else Modifier
                        ),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.headlineLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center
                    )
                    if (message != null) {
                        Spacer(Modifier.height(Spacing.xs))
                        Text(
                            text = message,
                            style = MaterialTheme.typography.labelSmall,
                            color = AppTheme.colors.secondaryLabel,
                            textAlign = TextAlign.Center
                        )
                    }
                    if (content != null) {
                        Spacer(Modifier.height(Spacing.md))
                        content()
                    }
                }

                // 顶部细线，与内容区分隔
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(0.5.dp)
                        .background(AppTheme.colors.separator)
                )

                // 按钮区：水平并排 + 竖直分隔线
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                ) {
                    if (dismissText != null) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxSize()
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null
                                ) {
                                    onDismissAction?.invoke() ?: onDismiss()
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = dismissText,
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Box(
                            modifier = Modifier
                                .width(0.5.dp)
                                .fillMaxSize()
                                .background(AppTheme.colors.separator)
                        )
                    }
                    if (onConfirm != null) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxSize()
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null
                                ) { onConfirm() },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = confirmText,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = if (isDestructive) AppTheme.colors.danger
                                else MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
        }
    }
}
