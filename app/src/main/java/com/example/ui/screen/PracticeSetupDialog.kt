package com.example.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.QuizCodec
import com.example.data.QuizDocument
import com.example.ui.PracticeFilter
import com.example.ui.QuizMode
import com.example.ui.QuizViewModel
import com.example.ui.components.PillButton
import com.example.ui.components.PillButtonStyle
import com.example.ui.theme.AppTheme
import com.example.ui.theme.Radius
import com.example.ui.theme.Spacing

/**
 * 练习设置弹窗：选择刷题模式（标准/速刷/背题/随机巩固）与筛选条件，
 * 确认后按条件组卷开始练习。
 */
@Composable
fun PracticeSetupDialog(
    document: QuizDocument,
    viewModel: QuizViewModel,
    onDismiss: () -> Unit,
) {
    val questions = remember(document.questionsJson) {
        QuizCodec.decodeQuestions(document.questionsJson)
    }
    val chapters = remember(questions) {
        questions.map { it.chapter }.filter { it.isNotBlank() }.distinct()
    }
    val hasMultipleTypes = remember(questions) { questions.map { it.type }.distinct().size > 1 }

    var mode by remember { mutableStateOf(QuizMode.STANDARD) }
    var chapter by remember { mutableStateOf<String?>(null) }
    var type by remember { mutableStateOf<String?>(null) }
    var onlyFavorite by remember { mutableStateOf(false) }
    var onlyImportant by remember { mutableStateOf(false) }
    var onlyUnmastered by remember { mutableStateOf(false) }
    var onlySlashed by remember { mutableStateOf(false) }

    val filter = PracticeFilter(
        chapter = chapter,
        type = type,
        onlyFavorite = onlyFavorite,
        onlyImportant = onlyImportant,
        onlyUnmastered = onlyUnmastered,
        onlySlashed = onlySlashed,
    )

    // 实时计算匹配题数
    val slashed by viewModel.slashedQuestions.collectAsStateWithLifecycle()
    val favorite by viewModel.favoriteQuestions.collectAsStateWithLifecycle()
    val important by viewModel.importantQuestions.collectAsStateWithLifecycle()
    val mastered by viewModel.masteredQuestions.collectAsStateWithLifecycle()
    val matchedCount = remember(questions, filter, slashed, favorite, important, mastered, document.id) {
        questions.mapIndexedNotNull { idx, q ->
            val key = "doc_${document.id}_q_$idx"
            val keep = if (filter.onlySlashed) key in slashed else key !in slashed
            if (keep &&
                (chapter == null || q.chapter == chapter) &&
                (type == null || q.type == type) &&
                (!onlyFavorite || key in favorite) &&
                (!onlyImportant || key in important) &&
                (!onlyUnmastered || key !in mastered)
            ) q else null
        }.size
    }

    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(Radius.lg))
                .background(MaterialTheme.colorScheme.surface)
                .padding(Spacing.md)
                .heightIn(max = 560.dp)
                .verticalScroll(rememberScrollState())
        ) {
            Text(
                text = "练习设置",
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(Modifier.height(Spacing.xxs))
            Text(
                text = "《${document.title}》 · 共 ${questions.size} 题",
                style = MaterialTheme.typography.labelSmall,
                color = AppTheme.colors.secondaryLabel
            )

            Spacer(Modifier.height(Spacing.sm))
            Text("刷题模式", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = AppTheme.colors.secondaryLabel)
            Spacer(Modifier.height(Spacing.xxs))
            QuizMode.entries.chunked(2).forEach { rowModes ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.xxs)
                ) {
                    rowModes.forEach { m ->
                        FilterChip(
                            selected = mode == m,
                            onClick = { mode = m },
                            label = { Text(m.label, fontSize = 12.sp) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (rowModes.size == 1) Spacer(Modifier.weight(1f))
                }
            }
            Text(
                text = mode.description,
                style = MaterialTheme.typography.labelSmall,
                color = AppTheme.colors.tertiaryLabel
            )

            if (chapters.isNotEmpty()) {
                Spacer(Modifier.height(Spacing.sm))
                Text("章节", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = AppTheme.colors.secondaryLabel)
                Spacer(Modifier.height(Spacing.xxs))
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.xxs)
                ) {
                    FilterChip(
                        selected = chapter == null,
                        onClick = { chapter = null },
                        label = { Text("全部", fontSize = 12.sp) }
                    )
                    chapters.forEach { ch ->
                        FilterChip(
                            selected = chapter == ch,
                            onClick = { chapter = if (chapter == ch) null else ch },
                            label = { Text(ch.take(12), fontSize = 12.sp, maxLines = 1) }
                        )
                    }
                }
            }

            if (hasMultipleTypes) {
                Spacer(Modifier.height(Spacing.sm))
                Text("题型", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = AppTheme.colors.secondaryLabel)
                Spacer(Modifier.height(Spacing.xxs))
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.xxs)
                ) {
                    val types = listOf(
                        null to "全部",
                        "SINGLE_CHOICE" to "单选",
                        "MULTIPLE_CHOICE" to "多选",
                        "FILL_IN_THE_BLANK" to "填空",
                        "SHORT_ANSWER" to "问答",
                    )
                    types.forEach { (tValue, tLabel) ->
                        FilterChip(
                            selected = type == tValue,
                            onClick = { type = tValue },
                            label = { Text(tLabel, fontSize = 12.sp, maxLines = 1) }
                        )
                    }
                }
            }

            Spacer(Modifier.height(Spacing.sm))
            Text("状态筛选", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = AppTheme.colors.secondaryLabel)
            Spacer(Modifier.height(Spacing.xxs))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Spacing.xxs)
            ) {
                val statusFilters = listOf(
                    Triple(onlyFavorite, { onlyFavorite = !onlyFavorite }, "仅收藏"),
                    Triple(onlyImportant, { onlyImportant = !onlyImportant }, "仅重点"),
                    Triple(onlyUnmastered, { onlyUnmastered = !onlyUnmastered }, "仅未掌握"),
                    Triple(onlySlashed, { onlySlashed = !onlySlashed }, "已斩题"),
                )
                statusFilters.forEach { (selected, onToggle, label) ->
                    FilterChip(
                        selected = selected,
                        onClick = onToggle,
                        label = {
                            Text(
                                text = label,
                                fontSize = 11.sp,
                                maxLines = 1,
                                softWrap = false
                            )
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            Spacer(Modifier.height(Spacing.xxs))
            Text(
                text = "已斩题默认不出现；勾选「已斩题」可专门复习",
                style = MaterialTheme.typography.labelSmall,
                color = AppTheme.colors.tertiaryLabel
            )

            Spacer(Modifier.height(Spacing.md))
            Text(
                text = "符合条件的题目：$matchedCount 道",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(Modifier.height(Spacing.xs))
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                PillButton(
                    text = "取消",
                    style = PillButtonStyle.Neutral,
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f)
                )
                PillButton(
                    text = "开始练习",
                    enabled = matchedCount > 0,
                    style = PillButtonStyle.Primary,
                    onClick = {
                        viewModel.startPractice(document, mode, filter)
                        onDismiss()
                    },
                    modifier = Modifier.weight(1.3f)
                )
            }
        }
    }
}
