package com.example.ui.screen

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.example.ui.QuizViewModel
import com.example.ui.components.LargeTitleScaffold
import com.example.ui.components.SegmentedControl
import com.example.ui.theme.Spacing

/** 「学习」页的分段 */
private enum class StudySegment(val label: String) {
    STATS("学习统计"),
    HISTORY("评测历史"),
    KNOWLEDGE("知识库")
}

/**
 * 「学习」聚合页。
 *
 * 把原来的「统计」与「历史」两个 tab 合并为一个页面，用 iOS 分段控件切换。
 * 这样底部胶囊只需容纳 5 个入口，每个都有足够宽度。
 * 进入「知识库」二级页面时隐藏底部 Tab 栏并拦截系统返回键。
 */
@Composable
fun StudyScreen(viewModel: QuizViewModel) {
    var segment by remember { mutableStateOf(StudySegment.STATS) }
    var showKnowledge by remember { mutableStateOf(false) }

    DisposableEffect(showKnowledge) {
        viewModel.setInSubScreen(showKnowledge)
        onDispose { viewModel.setInSubScreen(false) }
    }

    BackHandler(enabled = showKnowledge) {
        showKnowledge = false
    }

    if (showKnowledge) {
        KnowledgeScreen(viewModel = viewModel, onClose = { showKnowledge = false })
        return
    }

    LargeTitleScaffold(
        title = "学习",
        subtitle = "统计你的练习表现与历史记录"
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            SegmentedControl(
                options = listOf(StudySegment.STATS, StudySegment.HISTORY, StudySegment.KNOWLEDGE),
                selected = if (segment == StudySegment.KNOWLEDGE) StudySegment.STATS else segment,
                onSelect = { selected ->
                    if (selected == StudySegment.KNOWLEDGE) {
                        showKnowledge = true
                    } else {
                        segment = selected
                    }
                },
                label = { it.label },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Spacing.pageHorizontal)
                    .padding(bottom = Spacing.sm)
            )

            Box(modifier = Modifier.fillMaxSize()) {
                when (segment) {
                    StudySegment.STATS -> StatsScreen(viewModel)
                    StudySegment.HISTORY -> HistoryScreen(viewModel)
                    StudySegment.KNOWLEDGE -> KnowledgeScreen(viewModel = viewModel, onClose = { showKnowledge = false })
                }
            }
        }
    }
}
