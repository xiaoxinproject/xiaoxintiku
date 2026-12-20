package com.example.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.FilterList
import java.util.*
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.text.style.TextOverflow
import com.example.ui.components.GlassCard
import com.example.ui.components.SectionHeader
import com.example.ui.theme.AppTheme
import com.example.ui.theme.Radius
import com.example.ui.theme.Spacing
import com.example.util.StudyStats
import com.example.ui.QuizViewModel

// ==================== 6. STATS SCREEN (智能学习统计) ====================
@Composable
fun StatsScreen(viewModel: QuizViewModel) {
    val documents by viewModel.documents.collectAsStateWithLifecycle()
    val attempts by viewModel.attempts.collectAsStateWithLifecycle()
    val masteredQuestions by viewModel.masteredQuestions.collectAsStateWithLifecycle()

    var selectedDocId by remember { mutableStateOf<Int?>(null) }
    var expanded by remember { mutableStateOf(false) }

    val filteredDocs = remember(documents, selectedDocId) {
        if (selectedDocId == null) documents else documents.filter { it.id == selectedDocId }
    }
    val filteredAttempts = remember(attempts, selectedDocId) {
        if (selectedDocId == null) attempts else attempts.filter { it.documentId == selectedDocId }
    }

    val totalDocs = documents.size
    val totalAttempts = filteredAttempts.size

    val avgScorePercent = remember(filteredAttempts) {
        if (filteredAttempts.isEmpty()) 0 else {
            val totalPercent = filteredAttempts.sumOf {
                if (it.totalQuestions > 0) (it.score.toFloat() / it.totalQuestions * 100).toInt() else 0
            }
            totalPercent / filteredAttempts.size
        }
    }

    val wrongQuestionsCount = remember(filteredDocs, filteredAttempts) {
        viewModel.getWrongQuestionsList(filteredDocs, filteredAttempts).size
    }

    val masteredCount = remember(masteredQuestions, selectedDocId) {
        if (selectedDocId == null) {
            masteredQuestions.size
        } else {
            masteredQuestions.count { it.startsWith("doc_${selectedDocId}_") }
        }
    }

    val selectedDoc = documents.find { it.id == selectedDocId }
    val recentAttempts = remember(filteredAttempts) {
        filteredAttempts.sortedByDescending { it.completedAt }.take(5).reversed()
    }
    // 学习统计：今日/累计刷题数与时长、连续打卡、热力图
    val todaySummary = remember(filteredAttempts) { StudyStats.todaySummary(filteredAttempts) }
    val totalSummary = remember(filteredAttempts) { StudyStats.totalSummary(filteredAttempts) }
    val streakDays = remember(filteredAttempts) { StudyStats.currentStreak(filteredAttempts) }
    var heatWeeks by remember { mutableStateOf(8) }
    val heatRows = remember(filteredAttempts, heatWeeks) {
        StudyStats.heatmap(filteredAttempts, weeks = heatWeeks)
    }
    val subjectStats = remember(documents, attempts) {
        documents.map { doc ->
            val docAttempts = attempts.filter { it.documentId == doc.id }
            val best = if (docAttempts.isEmpty()) 0 else docAttempts.maxOf {
                if (it.totalQuestions > 0) (it.score.toFloat() / it.totalQuestions * 100).toInt() else 0
            }
            val avg = if (docAttempts.isEmpty()) 0 else docAttempts.sumOf {
                if (it.totalQuestions > 0) (it.score.toFloat() / it.totalQuestions * 100).toInt() else 0
            } / docAttempts.size
            SubjectStat(doc.title, docAttempts.size, best, avg)
        }.sortedByDescending { it.avgScore }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Spacing.pageHorizontal)
    ) {
        // ===== 题库筛选 =====
        Box(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(Radius.sm))
                    .background(AppTheme.colors.fillSecondary)
                    .clickable { expanded = true }
                    .padding(horizontal = Spacing.sm, vertical = Spacing.xs)
                    .testTag("stats_filter_dropdown"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    Icons.Default.FilterList,
                    contentDescription = "筛选",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(Spacing.xs))
                Text(
                    text = selectedDoc?.title ?: "全部题库",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    Icons.Default.ArrowDropDown,
                    contentDescription = "展开",
                    tint = AppTheme.colors.secondaryLabel,
                    modifier = Modifier.size(20.dp)
                )
            }

            DropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
                modifier = Modifier.fillMaxWidth(0.9f)
            ) {
                DropdownMenuItem(
                    text = { Text("全部题库 (${documents.size})") },
                    onClick = { selectedDocId = null; expanded = false },
                    leadingIcon = {
                        Icon(Icons.Default.FolderOpen, contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary)
                    }
                )
                documents.forEach { doc ->
                    DropdownMenuItem(
                        text = {
                            Text(doc.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        },
                        onClick = { selectedDocId = doc.id; expanded = false },
                        leadingIcon = {
                            Icon(Icons.Default.Description, contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary)
                        }
                    )
                }
            }
        }

        Spacer(Modifier.height(Spacing.sm))

        // ===== 2x2 指标卡 =====
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
            StatsCard(
                title = "题库数量",
                value = if (selectedDocId == null) "$totalDocs" else "1",
                subText = if (selectedDocId == null) "全部内容" else "当前筛选",
                icon = Icons.Default.FolderOpen,
                accent = MaterialTheme.colorScheme.primary,
                modifier = Modifier.weight(1f)
            )
            StatsCard(
                title = "练习次数",
                value = "$totalAttempts",
                subText = "累计完成",
                icon = Icons.Default.History,
                accent = AppTheme.colors.indigo,
                modifier = Modifier.weight(1f)
            )
        }

        Spacer(Modifier.height(Spacing.xs))

        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
            StatsCard(
                title = "平均正确率",
                value = "$avgScorePercent%",
                subText = when {
                    avgScorePercent >= 90 -> "非常优秀"
                    avgScorePercent >= 80 -> "表现优异"
                    avgScorePercent >= 60 -> "已达及格"
                    else -> "继续加油"
                },
                icon = Icons.Default.TrendingUp,
                accent = AppTheme.colors.success,
                modifier = Modifier.weight(1f)
            )
            StatsCard(
                title = "错题掌握",
                value = "$masteredCount/$wrongQuestionsCount",
                subText = "已攻克错题",
                icon = Icons.Default.CheckCircle,
                accent = AppTheme.colors.warning,
                modifier = Modifier.weight(1f)
            )
        }

        Spacer(Modifier.height(Spacing.lg))

        // ===== 今日/累计 刷题数与时长 =====
        SectionHeader("刷题时长")
        GlassCard(contentPadding = Spacing.md) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "今日",
                            style = MaterialTheme.typography.labelSmall,
                            color = AppTheme.colors.secondaryLabel
                        )
                        Text(
                            text = "${todaySummary.questions} 题",
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = StudyStats.formatDuration(todaySummary.seconds),
                            style = MaterialTheme.typography.labelSmall,
                            color = AppTheme.colors.tertiaryLabel
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "累计",
                            style = MaterialTheme.typography.labelSmall,
                            color = AppTheme.colors.secondaryLabel
                        )
                        Text(
                            text = "${totalSummary.questions} 题",
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = StudyStats.formatDuration(totalSummary.seconds),
                            style = MaterialTheme.typography.labelSmall,
                            color = AppTheme.colors.tertiaryLabel
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "连续打卡",
                            style = MaterialTheme.typography.labelSmall,
                            color = AppTheme.colors.secondaryLabel
                        )
                        Text(
                            text = "$streakDays 天",
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "保持节奏",
                            style = MaterialTheme.typography.labelSmall,
                            color = AppTheme.colors.tertiaryLabel
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(Spacing.lg))

        // ===== 刷题热力图（8 / 16 / 32 周） =====
        SectionHeader("刷题热力图")
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(Spacing.xxs)
        ) {
            listOf(8, 16, 32).forEach { w ->
                FilterChip(
                    selected = heatWeeks == w,
                    onClick = { heatWeeks = w },
                    label = { Text("$w 周", style = MaterialTheme.typography.labelSmall) }
                )
            }
        }
        Spacer(Modifier.height(Spacing.xs))
        GlassCard(contentPadding = Spacing.sm) {
            Column(modifier = Modifier.fillMaxWidth()) {
                val heatCells = remember(heatRows) {
                    heatRows.map { rowCells ->
                        rowCells.map { cell ->
                            com.example.ui.components.HeatmapCell(
                                dateKey = cell.dateKey,
                                dayOfMonth = cell.dayOfMonth,
                                month = cell.month,
                                year = cell.year,
                                level = when {
                                    cell.inFuture -> 0
                                    cell.attempts <= 0 -> 0
                                    cell.attempts == 1 -> 1
                                    cell.attempts <= 3 -> 2
                                    else -> 3
                                },
                                inFuture = cell.inFuture,
                            )
                        }
                    }
                }
                com.example.ui.components.CalendarHeatmap(rows = heatCells)
                Spacer(Modifier.height(Spacing.xxs))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.End
                ) {
                    com.example.ui.components.HeatmapLegend()
                }
            }
        }

        Spacer(Modifier.height(Spacing.lg))

        // ===== 最近得分走势 =====
        SectionHeader("最近得分走势")

        if (recentAttempts.isEmpty()) {
            GlassCard(contentPadding = Spacing.lg) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(80.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "完成练习后这里会显示成绩走势",
                        style = MaterialTheme.typography.labelSmall,
                        color = AppTheme.colors.tertiaryLabel
                    )
                }
            }
        } else {
            GlassCard(contentPadding = Spacing.md) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(130.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.Bottom
                ) {
                    recentAttempts.forEach { attempt ->
                        val pct = if (attempt.totalQuestions > 0)
                            (attempt.score.toFloat() / attempt.totalQuestions * 100).toInt() else 0
                        val barColor = when {
                            pct >= 80 -> AppTheme.colors.success
                            pct >= 60 -> AppTheme.colors.warning
                            else -> AppTheme.colors.danger
                        }
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Bottom,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = "$pct",
                                style = MaterialTheme.typography.labelSmall,
                                color = barColor,
                                fontWeight = FontWeight.SemiBold
                            )
                            Spacer(Modifier.height(3.dp))
                            // 柱高按百分比缩放，最低留 6% 以免 0 分不可见
                            Box(
                                modifier = Modifier
                                    .width(22.dp)
                                    .fillMaxHeight((pct.coerceAtLeast(6)) / 100f)
                                    .clip(RoundedCornerShape(topStart = Radius.xs, topEnd = Radius.xs))
                                    .background(barColor.copy(alpha = 0.85f))
                            )
                        }
                    }
                }
                Spacer(Modifier.height(Spacing.xs))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    recentAttempts.forEachIndexed { idx, _ ->
                        Text(
                            text = "#${idx + 1}",
                            style = MaterialTheme.typography.labelSmall,
                            color = AppTheme.colors.tertiaryLabel,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(Spacing.lg))

        // ===== 科目排行 =====
        SectionHeader("题库表现排行")

        if (subjectStats.isEmpty()) {
            GlassCard(contentPadding = Spacing.lg) {
                Text(
                    "暂无数据",
                    style = MaterialTheme.typography.labelSmall,
                    color = AppTheme.colors.tertiaryLabel,
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = TextAlign.Center
                )
            }
        } else {
            subjectStats.forEach { stat ->
                GlassCard(contentPadding = Spacing.md, modifier = Modifier.padding(bottom = Spacing.xs)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stat.title,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "已练习 ${stat.timesTaken} 次",
                                style = MaterialTheme.typography.labelSmall,
                                color = AppTheme.colors.tertiaryLabel
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = "${stat.bestScore}%",
                                style = MaterialTheme.typography.headlineSmall,
                                color = if (stat.bestScore >= 60) AppTheme.colors.success
                                else AppTheme.colors.danger
                            )
                            Text(
                                text = "最高",
                                style = MaterialTheme.typography.labelSmall,
                                color = AppTheme.colors.tertiaryLabel
                            )
                        }
                        Spacer(Modifier.width(Spacing.md))
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = "${stat.avgScore}%",
                                style = MaterialTheme.typography.headlineSmall,
                                color = if (stat.avgScore >= 60) AppTheme.colors.success
                                else AppTheme.colors.danger
                            )
                            Text(
                                text = "平均",
                                style = MaterialTheme.typography.labelSmall,
                                color = AppTheme.colors.tertiaryLabel
                            )
                        }
                    }
                }
            }
        }

        // 悬浮 tab 栏会盖住内容层底部，这里留出与 tab 栏等高的空间
        Spacer(Modifier.height(Spacing.floatingTabClearance))
    }
}

data class SubjectStat(
    val title: String,
    val timesTaken: Int,
    val bestScore: Int,
    val avgScore: Int
)

@Composable
fun StatsCard(
    title: String,
    value: String,
    subText: String,
    icon: ImageVector,
    accent: Color,
    modifier: Modifier = Modifier
) {
    GlassCard(modifier = modifier, contentPadding = Spacing.md, cornerRadius = Radius.lg) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelSmall,
                color = AppTheme.colors.secondaryLabel
            )
            Box(
                modifier = Modifier
                    .size(26.dp)
                    .clip(RoundedCornerShape(Radius.xs))
                    .background(accent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(15.dp)
                )
            }
        }
        Spacer(Modifier.height(Spacing.xs))
        Text(
            text = value,
            style = MaterialTheme.typography.displayMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = subText,
            style = MaterialTheme.typography.labelSmall,
            color = AppTheme.colors.tertiaryLabel
        )
    }
}
