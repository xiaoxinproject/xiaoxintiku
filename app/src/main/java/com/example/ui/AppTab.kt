package com.example.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Settings
import androidx.compose.ui.graphics.vector.ImageVector

/**
 * 底部导航项。
 *
 * 从 6 个合并为 5 个：原「统计」与「历史」合并为「学习」页内的分段控件，
 * 这样悬浮胶囊里每个 tab 才有足够宽度容纳图标 + 中文标签（iOS 标准是 5 个以内）。
 */
enum class AppTab(
    val displayName: String,
    val icon: ImageVector
) {
    IMPORT("导入", Icons.Default.CloudUpload),
    DOCS("题库", Icons.Default.Description),
    WRONG_QUESTIONS("错题本", Icons.Default.BookmarkBorder),
    STUDY("学习", Icons.Default.BarChart),
    SETTINGS("设置", Icons.Default.Settings)
}