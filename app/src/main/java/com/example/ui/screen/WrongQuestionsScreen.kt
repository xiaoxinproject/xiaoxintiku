package com.example.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.QuizDocument
import java.util.*
import com.example.ui.QuizViewModel
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.ui.text.style.TextOverflow
import com.example.ui.components.EmptyState
import com.example.ui.components.FloatingTabSpacer
import com.example.ui.components.GlassCard
import com.example.ui.components.LargeTitleScaffold
import com.example.ui.components.PillButton
import com.example.ui.components.PillButtonStyle
import com.example.ui.theme.AppTheme
import com.example.ui.theme.Radius
import com.example.ui.theme.Spacing
import com.example.ui.WrongQuestion

// ==================== 5. WRONG QUESTIONS SCREEN (错题本) ====================
@Composable
fun WrongQuestionsScreen(viewModel: QuizViewModel) {
    val documents by viewModel.documents.collectAsStateWithLifecycle()
    val attempts by viewModel.attempts.collectAsStateWithLifecycle()
    val masteredQuestions by viewModel.masteredQuestions.collectAsStateWithLifecycle()

    var hideMastered by remember { mutableStateOf(true) }
    var detailHit by remember { mutableStateOf<SearchHit?>(null) }
    val favoriteKeys by viewModel.favoriteQuestions.collectAsStateWithLifecycle()
    val importantKeys by viewModel.importantQuestions.collectAsStateWithLifecycle()

    val allWrongQuestions = remember(documents, attempts) {
        viewModel.getWrongQuestionsList(documents, attempts)
    }

    val displayedWrongQuestions = remember(allWrongQuestions, masteredQuestions, hideMastered) {
        if (hideMastered) {
            allWrongQuestions.filter { wrongQ ->
                val key = "doc_${wrongQ.documentId}_q_${wrongQ.originalQuestionIndex}"
                !masteredQuestions.contains(key)
            }
        } else {
            allWrongQuestions
        }
    }

    val listState = rememberLazyListState()

    LargeTitleScaffold(
        title = "错题本",
        subtitle = if (allWrongQuestions.isEmpty()) "暂无错题"
        else "共 ${allWrongQuestions.size} 道，待攻克 ${displayedWrongQuestions.size} 道",
        listState = listState
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = Spacing.pageHorizontal)
        ) {
            // 顶部操作条：隐藏已掌握 + 错题重练
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = Spacing.xs),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(RoundedCornerShape(Radius.pill))
                        .clickable { hideMastered = !hideMastered }
                        .padding(end = Spacing.xs)
                ) {
                    Checkbox(
                        checked = hideMastered,
                        onCheckedChange = { hideMastered = it },
                        colors = CheckboxDefaults.colors(
                            checkedColor = MaterialTheme.colorScheme.primary
                        )
                    )
                    Text(
                        text = "隐藏已掌握",
                        style = MaterialTheme.typography.labelMedium,
                        color = AppTheme.colors.secondaryLabel
                    )
                }

                if (displayedWrongQuestions.isNotEmpty()) {
                    PillButton(
                        text = "重练 ${displayedWrongQuestions.size} 题",
                        icon = Icons.Default.PlayArrow,
                        style = PillButtonStyle.Tinted,
                        onClick = {
                            val dummyDoc = QuizDocument(
                                id = -1,
                                title = "错题专项巩固练习",
                                fileName = "",
                                extractedText = "",
                                summary = "根据您的错题本动态生成的练习，共 ${displayedWrongQuestions.size} 道错题。",
                                questionsJson = ""
                            )
                            viewModel.startCustomQuiz(
                                dummyDoc,
                                displayedWrongQuestions.map { it.question },
                                sourceWrongQuestions = displayedWrongQuestions
                            )
                        },
                        modifier = Modifier.height(38.dp)
                    )
                }
            }

            if (displayedWrongQuestions.isEmpty()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.TopCenter
                ) {
                    EmptyState(
                        icon = Icons.Default.CheckCircle,
                        title = if (allWrongQuestions.isEmpty()) "没有错题" else "全部已掌握",
                        description = if (allWrongQuestions.isEmpty())
                            "做错的题目会自动收录到这里"
                        else "取消勾选「隐藏已掌握」可查看历史错题",
                        modifier = Modifier.padding(top = Spacing.lg)
                    )
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                    contentPadding = PaddingValues(bottom = Spacing.lg)
                ) {
                    items(
                        items = displayedWrongQuestions,
                        key = { "${it.documentId}_${it.originalQuestionIndex}_${it.attemptId}" }
                    ) { wrongQ ->
                        val key = "doc_${wrongQ.documentId}_q_${wrongQ.originalQuestionIndex}"
                        WrongQuestionCard(
                            wrongQuestion = wrongQ,
                            isMastered = masteredQuestions.contains(key),
                            isFavorite = key in favoriteKeys,
                            isImportant = key in importantKeys,
                            onToggleMastered = { viewModel.toggleQuestionMastered(key) },
                            onToggleFavorite = { viewModel.toggleFavorite(key) },
                            onToggleImportant = { viewModel.toggleImportant(key) },
                            onClick = {
                                detailHit = SearchHit(
                                    documentId = wrongQ.documentId,
                                    documentTitle = wrongQ.docTitle,
                                    index = wrongQ.originalQuestionIndex,
                                    question = wrongQ.question,
                                )
                            }
                        )
                    }
                    item { FloatingTabSpacer() }
                }
            }
        }
    }

    detailHit?.let { hit ->
        QuestionDetailDialog(hit = hit, onDismiss = { detailHit = null })
    }
}

@Composable
fun WrongQuestionCard(
    wrongQuestion: WrongQuestion,
    isMastered: Boolean,
    onToggleMastered: () -> Unit,
    isFavorite: Boolean = false,
    isImportant: Boolean = false,
    onToggleFavorite: () -> Unit = {},
    onToggleImportant: () -> Unit = {},
    onClick: () -> Unit = {}
) {
    val q = wrongQuestion.question
    val success = AppTheme.colors.success
    val danger = AppTheme.colors.danger

    GlassCard(contentPadding = Spacing.md, cornerRadius = Radius.lg, onClick = onClick) {
        // 顶部：科目标签 + 掌握切换
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = wrongQuestion.docTitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f, fill = false)
                    .clip(RoundedCornerShape(Radius.xs))
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.10f))
                    .padding(horizontal = Spacing.xs, vertical = 3.dp)
            )

            // 收藏 / 重点标记
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(Radius.pill))
                        .clickable(onClick = onToggleFavorite)
                        .padding(horizontal = Spacing.xxs, vertical = Spacing.xxs),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isFavorite) Icons.Default.Star else Icons.Default.StarBorder,
                        contentDescription = "收藏",
                        tint = if (isFavorite) Color(0xFFF5A623) else AppTheme.colors.tertiaryLabel,
                        modifier = Modifier.size(16.dp)
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(Radius.pill))
                        .clickable(onClick = onToggleImportant)
                        .padding(horizontal = Spacing.xxs, vertical = Spacing.xxs),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Flag,
                        contentDescription = "重点",
                        tint = if (isImportant) AppTheme.colors.danger else AppTheme.colors.tertiaryLabel,
                        modifier = Modifier.size(16.dp)
                    )
                }
                Spacer(Modifier.width(Spacing.xxs))

                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(Radius.pill))
                        .clickable(onClick = onToggleMastered)
                        .padding(horizontal = Spacing.xs, vertical = Spacing.xxs),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Delete,
                        contentDescription = "从错题本移除",
                        tint = if (isMastered) AppTheme.colors.danger else AppTheme.colors.tertiaryLabel,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        Spacer(Modifier.height(Spacing.xs))

        // 题干
        val typeLabel = when (q.type) {
            "MULTIPLE_CHOICE" -> "多选"
            "FILL_IN_THE_BLANK" -> "填空"
            "SHORT_ANSWER" -> "问答"
            else -> "单选"
        }
        Text(
            text = "【$typeLabel】${q.question}",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface
        )

        // 题干配图（如有）：点击可放大查看
        com.example.ui.components.QuestionImageStrip(imageNames = q.images)

        Spacer(Modifier.height(Spacing.sm))

        // 选项
        if (q.type == "SINGLE_CHOICE" || q.type == "MULTIPLE_CHOICE" || q.options.isNotEmpty()) {
            q.options.forEachIndexed { optIdx, option ->
                val optLetter = when (optIdx) {
                    0 -> "A"; 1 -> "B"; 2 -> "C"; 3 -> "D"
                    else -> "${(optIdx + 65).toChar()}"
                }
                val isCorrect = if (q.type == "MULTIPLE_CHOICE") {
                    q.correctOptionIndices.contains(optIdx)
                } else {
                    q.correctOptionIndex == optIdx
                }
                val userSelected = if (q.type == "MULTIPLE_CHOICE") {
                    wrongQuestion.userAnswer?.selectedIndices?.contains(optIdx) == true
                } else {
                    wrongQuestion.userAnswer?.selectedIndex == optIdx
                }

                val bg = when {
                    isCorrect -> success.copy(alpha = 0.10f)
                    userSelected -> danger.copy(alpha = 0.10f)
                    else -> AppTheme.colors.fillSecondary
                }
                val fg = when {
                    isCorrect -> success
                    userSelected -> danger
                    else -> MaterialTheme.colorScheme.onSurface
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 2.dp)
                        .clip(RoundedCornerShape(Radius.xs))
                        .background(bg)
                        .padding(horizontal = Spacing.xs, vertical = Spacing.xs),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "$optLetter. $option",
                        style = MaterialTheme.typography.labelMedium,
                        color = fg,
                        fontWeight = if (isCorrect || userSelected) FontWeight.SemiBold else FontWeight.Normal,
                        modifier = Modifier.weight(1f)
                    )
                    if (isCorrect || userSelected) {
                        Icon(
                            imageVector = if (isCorrect) Icons.Default.CheckCircle else Icons.Default.Cancel,
                            contentDescription = null,
                            tint = fg,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }
            }
        } else {
            // 填空 / 问答题
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(Radius.xs))
                    .background(AppTheme.colors.fillSecondary)
                    .padding(Spacing.xs)
            ) {
                Text(
                    text = "你的回答：${wrongQuestion.userAnswer?.textAnswer?.ifBlank { "（未作答）" } ?: "（未作答）"}",
                    style = MaterialTheme.typography.labelMedium,
                    color = danger
                )
                Spacer(Modifier.height(3.dp))
                val refLabel = if (q.type == "FILL_IN_THE_BLANK") "参考答案" else "参考要点"
                Text(
                    text = "$refLabel：${q.correctAnswers.joinToString(" / ")}",
                    style = MaterialTheme.typography.labelMedium,
                    color = success
                )
            }
        }

        // 解析
        if (q.explanation.isNotBlank()) {
            Spacer(Modifier.height(Spacing.xs))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(Radius.xs))
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.06f))
                    .padding(Spacing.xs)
            ) {
                Text(
                    text = "解析",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = q.explanation,
                    style = MaterialTheme.typography.labelSmall,
                    color = AppTheme.colors.secondaryLabel
                )
            }
        }
    }
}
