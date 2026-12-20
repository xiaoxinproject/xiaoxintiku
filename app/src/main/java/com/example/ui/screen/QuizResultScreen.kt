package com.example.ui.screen

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FactCheck
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.QuizAttempt
import com.example.data.QuizCodec
import com.example.ui.ActiveQuizSession
import com.example.ui.QuizViewModel
import com.example.ui.components.GlassCard
import com.example.ui.theme.AppTheme
import com.example.ui.theme.Spacing
import com.example.util.StudyStats

/**
 * 测验完成后的独立结果界面。
 *
 * 交卷（[QuizViewModel.submitQuiz]）后由 MainAppScreen 直接切换到本界面，不再叠在答题页内部：
 * - 顶部：分数环形进度 + 评语
 * - 中部：答对 / 答错 / 总题数 / 用时 / 正确率
 * - 底部：查看逐题解析、再练一次、导出 PDF、完成并退出
 *
 * 逐题解析仍在 [QuizPlayScreen]（已交卷态）中查看，点「查看逐题解析」进入。
 */
@Composable
fun QuizResultScreen(session: ActiveQuizSession, viewModel: QuizViewModel) {
    val context = androidx.compose.ui.platform.LocalContext.current
    // 系统返回键：结束测验并回到列表
    BackHandler { viewModel.exitQuiz() }

    val totalQ = session.questions.size
    val correct = session.score.coerceIn(0, totalQ)
    val wrong = (totalQ - correct).coerceAtLeast(0)
    val scorePercent = if (totalQ > 0) (correct.toFloat() / totalQ * 100).toInt() else 0
    val elapsedSeconds = ((session.submittedAt.takeIf { it > 0 } ?: System.currentTimeMillis()) - session.startedAt)
        .coerceAtLeast(0L) / 1000L

    val isPass = scorePercent >= 60
    val accent = if (isPass) AppTheme.colors.success else AppTheme.colors.danger

    val verdict = when {
        scorePercent >= 90 -> "太棒了，几乎全对！"
        scorePercent >= 80 -> "表现优异，继续保持"
        scorePercent >= 60 -> "已经及格，再巩固一下"
        else -> "别灰心，把错题过一遍"
    }

    val exportScope = rememberCoroutineScope()
    val exportLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        exportScope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    val mappedAnswers = if (session.sourceIndices.isNotEmpty() && session.sourceWrongQuestions == null) {
                        buildMap {
                            session.questions.indices.forEach { sessionIdx ->
                                put(session.originalIndexOf(sessionIdx), session.userAnswers[sessionIdx] ?: com.example.ui.UserQuizAnswer())
                            }
                        }
                    } else {
                        session.userAnswers
                    }
                    val answersJson = QuizCodec.encodeAnswers(mappedAnswers)
                    val attempt = QuizAttempt(
                        documentId = session.document.id,
                        quizTitle = session.document.title,
                        score = session.score,
                        totalQuestions = session.questions.size,
                        answersJson = answersJson,
                    )
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        viewModel.exportQuizToPdf(session.document, attempt, out)
                    } ?: false
                }.getOrDefault(false)
            }
            android.widget.Toast.makeText(
                context,
                if (ok) "PDF 测试报告生成成功！" else "导出 PDF 失败",
                android.widget.Toast.LENGTH_SHORT
            ).show()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Spacing.pageHorizontal)
            .padding(top = Spacing.sm, bottom = Spacing.lg)
    ) {
        // ===== 顶部栏 =====
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "测验结果",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = { viewModel.exitQuiz() }) {
                Icon(
                    Icons.Default.Close,
                    contentDescription = "关闭",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        // 题库标题 + 模式
        Text(
            text = session.document.title,
            style = MaterialTheme.typography.bodyMedium,
            color = AppTheme.colors.secondaryLabel,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = "模式：${session.mode.label}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary
        )

        Spacer(Modifier.height(Spacing.lg))

        // ===== 分数环 =====
        Box(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier.size(168.dp),
                contentAlignment = Alignment.Center
            ) {
                androidx.compose.foundation.Canvas(modifier = Modifier.fillMaxSize()) {
                    val strokeWidth = 16.dp.toPx()
                    drawArc(
                        color = androidx.compose.ui.graphics.Color(0xFFE6E8EC),
                        startAngle = -90f,
                        sweepAngle = 360f,
                        useCenter = false,
                        style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                    )
                    drawArc(
                        color = accent,
                        startAngle = -90f,
                        sweepAngle = if (totalQ > 0) 360f * (correct.toFloat() / totalQ) else 0f,
                        useCenter = false,
                        style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                    )
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "$scorePercent",
                        fontSize = 46.sp,
                        fontWeight = FontWeight.Bold,
                        color = accent
                    )
                    Text(
                        text = "分",
                        style = MaterialTheme.typography.labelMedium,
                        color = AppTheme.colors.secondaryLabel
                    )
                }
            }
        }

        Spacer(Modifier.height(Spacing.sm))
        Text(
            text = verdict,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = accent,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(Modifier.height(Spacing.md))

        // ===== 指标卡 =====
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(Spacing.xs)
        ) {
            ResultStatCard(
                title = "答对",
                value = "$correct",
                hint = "共 $totalQ 题",
                icon = Icons.Default.CheckCircle,
                accent = AppTheme.colors.success,
                modifier = Modifier.weight(1f)
            )
            ResultStatCard(
                title = "答错",
                value = "$wrong",
                hint = "待复习",
                icon = Icons.Default.Cancel,
                accent = AppTheme.colors.danger,
                modifier = Modifier.weight(1f)
            )
        }
        Spacer(Modifier.height(Spacing.xs))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(Spacing.xs)
        ) {
            ResultStatCard(
                title = "正确率",
                value = "$scorePercent%",
                hint = if (isPass) "已达及格" else "继续加油",
                icon = Icons.Default.FactCheck,
                accent = accent,
                modifier = Modifier.weight(1f)
            )
            ResultStatCard(
                title = "用时",
                value = StudyStats.formatDuration(elapsedSeconds),
                hint = "本次练习",
                icon = Icons.Default.Refresh,
                accent = MaterialTheme.colorScheme.primary,
                modifier = Modifier.weight(1f)
            )
        }

        Spacer(Modifier.height(Spacing.md))

        // ===== 错题一览（题号 + 题干前若干字） =====
        val wrongItems = remember(session, viewModel) {
            session.questions.mapIndexedNotNull { idx, q ->
                val ans = session.userAnswers[idx] ?: com.example.ui.UserQuizAnswer()
                if (viewModel.isQuestionAnswerCorrect(q, ans)) null else (idx to q)
            }
        }
        if (wrongItems.isNotEmpty()) {
            GlassCard(contentPadding = Spacing.md, cornerRadius = com.example.ui.theme.Radius.lg) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "本次错题（${wrongItems.size} 道）",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(Modifier.height(Spacing.xs))
                    wrongItems.forEach { (idx, q) ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 3.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(22.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(AppTheme.colors.danger.copy(alpha = 0.12f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "${idx + 1}",
                                    fontSize = 11.sp,
                                    color = AppTheme.colors.danger,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Spacer(Modifier.width(Spacing.xs))
                            Text(
                                text = q.question,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(Spacing.md))
        }

        // ===== 操作按钮 =====
        Button(
            onClick = { viewModel.openQuizReview() },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
        ) {
            Icon(Icons.Default.FactCheck, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("查看逐题解析", fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(Spacing.xs))
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
            OutlinedButton(
                onClick = { viewModel.restartQuiz() },
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(14.dp)
            ) {
                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("再练一次", fontSize = 13.sp)
            }
            OutlinedButton(
                onClick = {
                    exportLauncher.launch("评测报告_${session.document.title}_${session.score}分.pdf")
                },
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(14.dp)
            ) {
                Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("导出 PDF", fontSize = 13.sp)
            }
        }
        Spacer(Modifier.height(Spacing.xs))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .clickable { viewModel.exitQuiz() }
                .padding(vertical = 12.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "完成并返回",
                style = MaterialTheme.typography.bodyMedium,
                color = AppTheme.colors.secondaryLabel
            )
        }
    }
}

@Composable
private fun ResultStatCard(
    title: String,
    value: String,
    hint: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    GlassCard(
        modifier = modifier,
        contentPadding = Spacing.md,
        cornerRadius = com.example.ui.theme.Radius.lg,
    ) {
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
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(16.dp)
            )
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1
        )
        Text(
            text = hint,
            style = MaterialTheme.typography.labelSmall,
            color = AppTheme.colors.tertiaryLabel
        )
    }
}
