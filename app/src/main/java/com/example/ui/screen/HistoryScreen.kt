package com.example.ui.screen

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.material.icons.filled.PictureAsPdf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.*
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.filled.QueryStats
import androidx.compose.ui.text.style.TextOverflow
import com.example.ui.components.EmptyState
import com.example.ui.components.FloatingTabSpacer
import com.example.ui.components.GlassCard
import com.example.ui.theme.AppTheme
import com.example.ui.theme.Radius
import com.example.ui.theme.Spacing
import com.example.ui.QuizViewModel

// ==================== 3. ATTEMPTS HISTORY SCREEN ====================
@Composable
fun HistoryScreen(viewModel: QuizViewModel) {
    val attempts by viewModel.attempts.collectAsStateWithLifecycle()
    val documents by viewModel.documents.collectAsStateWithLifecycle()
    val context = LocalContext.current

    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var pendingPdfTarget by remember { mutableStateOf<Pair<com.example.data.QuizDocument, com.example.data.QuizAttempt>?>(null) }

    val historyPdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri: Uri? ->
        val target = pendingPdfTarget
        pendingPdfTarget = null
        if (uri == null) return@rememberLauncherForActivityResult
        if (target == null) {
            Toast.makeText(context, "无法导出：源文档已被删除", Toast.LENGTH_SHORT).show()
            return@rememberLauncherForActivityResult
        }
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        viewModel.exportQuizToPdf(target.first, target.second, out)
                    } ?: false
                }.getOrDefault(false)
            }
            Toast.makeText(
                context,
                if (ok) "PDF 报告导出成功" else "PDF 导出失败",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    if (attempts.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = Spacing.pageHorizontal),
            contentAlignment = Alignment.TopCenter
        ) {
            EmptyState(
                icon = Icons.Default.QueryStats,
                title = "暂无记录",
                description = "完成一次练习后，成绩会显示在这里",
                modifier = Modifier.padding(top = Spacing.lg)
            )
        }
        return
    }

    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = Spacing.pageHorizontal),
        verticalArrangement = Arrangement.spacedBy(Spacing.xs),
        contentPadding = PaddingValues(bottom = Spacing.lg)
    ) {
        items(attempts, key = { it.id }) { att ->
            val relatedDoc = remember(documents, att.documentId) {
                documents.find { it.id == att.documentId }
            }
            val scorePercent = if (att.totalQuestions > 0)
                (att.score.toFloat() / att.totalQuestions * 100).toInt() else 0
            val scoreColor = when {
                scorePercent >= 80 -> AppTheme.colors.success
                scorePercent >= 60 -> AppTheme.colors.warning
                else -> AppTheme.colors.danger
            }

            GlassCard(
                onClick = { relatedDoc?.let { viewModel.startQuiz(it) } },
                contentPadding = Spacing.md
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // 圆形分数
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(Radius.pill))
                            .background(scoreColor.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "$scorePercent",
                            style = MaterialTheme.typography.headlineSmall,
                            color = scoreColor,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Spacer(Modifier.width(Spacing.sm))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = att.quizTitle,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${att.score}/${att.totalQuestions} 分 · " +
                                SimpleDateFormat("MM-dd HH:mm", Locale.getDefault())
                                    .format(Date(att.completedAt)),
                            style = MaterialTheme.typography.labelSmall,
                            color = AppTheme.colors.secondaryLabel
                        )
                    }

                    if (relatedDoc != null) {
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(RoundedCornerShape(Radius.pill))
                                .clickable {
                                    pendingPdfTarget = relatedDoc to att
                                    historyPdfLauncher.launch("学习报告_${relatedDoc.title}_${att.score}分.pdf")
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Default.PictureAsPdf,
                                contentDescription = "导出 PDF",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                if (relatedDoc == null) {
                    Spacer(Modifier.height(Spacing.xxs))
                    Text(
                        text = "源文档已删除",
                        style = MaterialTheme.typography.labelSmall,
                        color = AppTheme.colors.danger
                    )
                }
            }
        }
        item { FloatingTabSpacer() }
    }
}
