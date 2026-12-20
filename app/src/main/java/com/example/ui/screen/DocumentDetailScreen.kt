package com.example.ui.screen

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.QuizDocument
import com.example.model.QuizQuestion
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.PictureAsPdf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.*
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.text.style.TextOverflow
import com.example.ui.components.EmptyState
import com.example.ui.components.FloatingTabSpacer
import com.example.ui.components.GlassCard
import com.example.ui.components.PillButton
import com.example.ui.components.PillButtonStyle
import com.example.ui.components.SegmentedControl
import com.example.ui.theme.AppTheme
import com.example.ui.theme.Radius
import com.example.ui.theme.Spacing
import com.example.ui.QuizViewModel

@Composable
fun DocumentDetailView(document: QuizDocument, viewModel: QuizViewModel, onBack: () -> Unit) {
    val context = LocalContext.current
    // 系统返回键：回到题库列表，而不是退出应用
    BackHandler { onBack() }
    val attempts by viewModel.attempts.collectAsStateWithLifecycle()
    val docAttempts = remember(attempts, document.id) {
        attempts.filter { it.documentId == document.id }
    }
    var detailTab by remember { mutableStateOf(0) } // 0 = 关键总结, 1 = 编辑题库, 2 = 测试历史
    var showSourceTextDialog by remember { mutableStateOf(false) }
    var showPracticeSetup by remember { mutableStateOf(false) }
    val aiTaskMessage by viewModel.aiTaskMessage.collectAsStateWithLifecycle()
    val exportScope = rememberCoroutineScope()
    var pendingAttemptForPdf by remember { mutableStateOf<com.example.data.QuizAttempt?>(null) }

    val recordPdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri: Uri? ->
        val att = pendingAttemptForPdf
        pendingAttemptForPdf = null
        if (uri == null || att == null) return@rememberLauncherForActivityResult
        exportScope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        viewModel.exportQuizToPdf(document, att, out)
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

    val pdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        exportScope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        viewModel.exportQuizToPdf(document, docAttempts.firstOrNull(), out)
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

    // D1：导出单个题库为 .xxt 标准题库包（不含作答历史，可被导入页直接识别；含题干配图）
    val xxtExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        exportScope.launch {
            try {
                val (imageCount, bytes) = withContext(Dispatchers.IO) {
                    val imageNames = com.example.data.QuizCodec.decodeQuestions(document.questionsJson)
                        .flatMap { q -> q.images }
                        .filter { com.example.util.QuestionImageStore.isSafeName(it) }
                        .toSet()
                    val images = HashMap<String, ByteArray>()
                    for (name in imageNames) {
                        val f = runCatching { com.example.util.QuestionImageStore.fileOf(context, name) }.getOrNull() ?: continue
                        if (f.isFile && f.length() in 1..(5L * 1024 * 1024)) {
                            runCatching { images[name] = f.readBytes() }
                        }
                    }
                    images.size to com.example.importer.XxtMerger.buildBankPackage(document, images)
                }
                val written = withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(bytes)
                        true
                    } ?: false
                }
                if (written) {
                    Toast.makeText(
                        context,
                        "已导出题库包: ${document.title}.xxt（含 $imageCount 张配图）",
                        Toast.LENGTH_SHORT
                    ).show()
                } else {
                    Toast.makeText(context, "无法创建输出流", Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                Toast.makeText(context, "导出题库包失败: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    val listState = rememberLazyListState()
    val detailTabs = listOf("总结", "题目", "记录")

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // ===== 顶部：返回 + 标题 =====
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.pageHorizontal)
                .padding(top = Spacing.sm),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(Radius.pill))
                    .background(AppTheme.colors.fillSecondary)
                    .clickable(onClick = onBack),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Default.ArrowBack,
                    contentDescription = "返回",
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(Modifier.width(Spacing.sm))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = document.title,
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = document.fileName,
                    style = MaterialTheme.typography.labelSmall,
                    color = AppTheme.colors.secondaryLabel,
                    maxLines = 1
                )
            }
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(Radius.pill))
                    .background(AppTheme.colors.fillSecondary)
                    .clickable { showSourceTextDialog = true },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Default.Visibility,
                    contentDescription = "查看原文",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        Spacer(Modifier.height(Spacing.md))

        // ===== 分段控件切换三个视图 =====
        SegmentedControl(
            options = detailTabs,
            selected = detailTabs[detailTab],
            onSelect = { detailTab = detailTabs.indexOf(it) },
            label = { it },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.pageHorizontal)
        )

        Spacer(Modifier.height(Spacing.sm))

        // ===== 内容区 =====
        Box(modifier = Modifier.weight(1f)) {
            when (detailTab) {
                0 -> {
                    // 核心总结
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = Spacing.pageHorizontal)
                    ) {
                        MarkdownRenderer(text = document.summary)
                    }
                }
                1 -> QuestionBankEditorView(document = document, viewModel = viewModel)
                else -> {
                    if (docAttempts.isEmpty()) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                            EmptyState(
                                icon = Icons.Default.History,
                                title = "还没有记录",
                                description = "完成一次练习后，成绩会出现在这里",
                                modifier = Modifier.padding(top = Spacing.lg)
                            )
                        }
                    } else {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = Spacing.pageHorizontal),
                            verticalArrangement = Arrangement.spacedBy(Spacing.xs)
                        ) {
                            items(docAttempts, key = { it.id }) { att ->
                                val percent = if (att.totalQuestions > 0)
                                    (att.score.toFloat() / att.totalQuestions * 100).toInt() else 0
                                val scoreColor = when {
                                    percent >= 80 -> AppTheme.colors.success
                                    percent >= 60 -> AppTheme.colors.warning
                                    else -> AppTheme.colors.danger
                                }
                                GlassCard(contentPadding = Spacing.md) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        // 左侧圆形分数
                                        Box(
                                            modifier = Modifier
                                                .size(46.dp)
                                                .clip(RoundedCornerShape(Radius.pill))
                                                .background(scoreColor.copy(alpha = 0.14f)),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = "$percent",
                                                style = MaterialTheme.typography.headlineSmall,
                                                color = scoreColor,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                        Spacer(Modifier.width(Spacing.sm))
                                        Column(Modifier.weight(1f)) {
                                            Text(
                                                text = "${att.score} / ${att.totalQuestions} 分",
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            Text(
                                                text = SimpleDateFormat(
                                                    "yyyy-MM-dd HH:mm", Locale.getDefault()
                                                ).format(Date(att.completedAt)),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = AppTheme.colors.secondaryLabel
                                            )
                                        }

                                        Box(
                                            modifier = Modifier
                                                .size(32.dp)
                                                .clip(RoundedCornerShape(Radius.pill))
                                                .clickable {
                                                    pendingAttemptForPdf = att
                                                    recordPdfLauncher.launch("学习报告_${document.title}_${att.score}分.pdf")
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
                                        Box(
                                            modifier = Modifier
                                                .size(32.dp)
                                                .clip(RoundedCornerShape(Radius.pill))
                                                .clickable {
                                                    viewModel.deleteAttempt(att.id)
                                                    Toast.makeText(context, "已删除该次测验记录", Toast.LENGTH_SHORT).show()
                                                },
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                Icons.Default.Delete,
                                                contentDescription = "删除记录",
                                                tint = AppTheme.colors.danger,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }
                            }
                            item { FloatingTabSpacer() }
                        }
                    }
                }
            }
        }

        // ===== 底部主操作（仅“总结”页显示；题目/记录页各有自己的操作区） =====
        // 注意：悬浮 tab 栏不在布局流内，二级页面已隐藏 tab 栏，这里保留底部安全留白。
        if (detailTab == 0) {
            if (aiTaskMessage.isNotBlank()) {
                Text(
                    text = aiTaskMessage,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = Spacing.pageHorizontal, vertical = 2.dp)
                )
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Spacing.pageHorizontal)
                    .padding(top = 4.dp, bottom = Spacing.md)
                    .navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(Spacing.xs)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.xs)
                ) {
                    PillButton(
                        text = "AI 补全答案",
                        icon = Icons.Default.AutoAwesome,
                        style = PillButtonStyle.Tinted,
                        horizontalPadding = Spacing.sm,
                        buttonHeight = 44.dp,
                        textStyle = MaterialTheme.typography.labelMedium,
                        onClick = { viewModel.batchFillAnswers(document) },
                        modifier = Modifier.weight(1f)
                    )
                    PillButton(
                        text = "交叉验证",
                        icon = Icons.Default.FactCheck,
                        style = PillButtonStyle.Neutral,
                        horizontalPadding = Spacing.sm,
                        buttonHeight = 44.dp,
                        textStyle = MaterialTheme.typography.labelMedium,
                        onClick = { viewModel.crossValidateDocument(document) },
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.xs)
                ) {
                    PillButton(
                        text = "导出题库包",
                        icon = Icons.Default.Share,
                        style = PillButtonStyle.Neutral,
                        horizontalPadding = Spacing.sm,
                        buttonHeight = 44.dp,
                        textStyle = MaterialTheme.typography.labelMedium,
                        onClick = { xxtExportLauncher.launch("${document.title}.xxt") },
                        modifier = Modifier.weight(1f)
                    )
                    PillButton(
                        text = "导出 PDF",
                        icon = Icons.Default.PictureAsPdf,
                        style = PillButtonStyle.Neutral,
                        horizontalPadding = Spacing.sm,
                        buttonHeight = 44.dp,
                        textStyle = MaterialTheme.typography.labelMedium,
                        onClick = { pdfLauncher.launch("学习报告_${document.title}.pdf") },
                        modifier = Modifier.weight(1f)
                    )
                }
                PillButton(
                    text = "开始练习",
                    icon = Icons.Default.PlayArrow,
                    style = PillButtonStyle.Primary,
                    buttonHeight = 48.dp,
                    onClick = { showPracticeSetup = true },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }

    if (showPracticeSetup) {
        PracticeSetupDialog(
            document = document,
            viewModel = viewModel,
            onDismiss = { showPracticeSetup = false },
        )
    }

    if (showSourceTextDialog) {
        AlertDialog(
            onDismissRequest = { showSourceTextDialog = false },
            title = {
                Text(
                    text = "源文档提取文本内容",
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleMedium
                )
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 400.dp)
                ) {
                    Text(
                        text = "以下是通过 AI 及解析器从源文件中提取的文本，本题库和总结即基于此内容生成：",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.2f), shape = RoundedCornerShape(8.dp))
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape = RoundedCornerShape(8.dp))
                            .padding(12.dp)
                    ) {
                        LazyColumn(modifier = Modifier.fillMaxSize()) {
                            item {
                                Text(
                                    text = document.extractedText.ifBlank { "【暂无提取的原文内容】" },
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontFamily = FontFamily.Monospace,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = { showSourceTextDialog = false }) {
                    Text("关闭")
                }
            }
        )
    }
}

@Composable
fun QuestionBankEditorView(
    document: QuizDocument,
    viewModel: QuizViewModel
) {
    val context = LocalContext.current
    var questions by remember(document.questionsJson) {
        mutableStateOf(viewModel.parseQuestions(document.questionsJson))
    }
    var editingIndex by remember { mutableStateOf<Int?>(null) }
    var showChapterEditor by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = Spacing.pageHorizontal)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "共 ${questions.size} 道题目",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton(
                    onClick = { showChapterEditor = true },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("章节", fontSize = 13.sp)
                }
                Button(
                    onClick = {
                        val newQ = QuizQuestion(
                            question = "请在此输入新问题的题干",
                            options = listOf("选项A", "选项B", "选项C", "选项D"),
                            correctOptionIndex = 0,
                            explanation = "请在此输入题目答案的解析内容",
                            type = "SINGLE_CHOICE"
                        )
                        val updated = questions + newQ
                        questions = updated
                        viewModel.updateDocumentQuestions(document, updated)
                        editingIndex = updated.lastIndex // Directly enter editing mode for the newly added question
                        Toast.makeText(context, "已添加新题目，请编辑并保存", Toast.LENGTH_SHORT).show()
                    },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("新增", fontSize = 13.sp)
                }
            }
        }

        if (showChapterEditor) {
            ChapterEditorDialog(
                document = document,
                viewModel = viewModel,
                onDismiss = { showChapterEditor = false },
            )
        }

        if (questions.isEmpty()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                Text("暂无任何题目", color = MaterialTheme.colorScheme.outline)
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                contentPadding = PaddingValues(bottom = Spacing.lg)
            ) {
                items(questions.size) { index ->
                    val q = questions[index]
                    QuestionEditCard(
                        question = q,
                        index = index,
                        isEditing = editingIndex == index,
                        onStartEdit = { editingIndex = index },
                        onSave = { updatedQ ->
                            val updatedList = questions.toMutableList()
                            updatedList[index] = updatedQ
                            questions = updatedList
                            viewModel.updateDocumentQuestions(document, updatedList)
                            editingIndex = null
                            Toast.makeText(context, "题目 Q${index + 1} 已更新并保存", Toast.LENGTH_SHORT).show()
                        },
                        onCancel = {
                            editingIndex = null
                        },
                        onDelete = {
                            val updatedList = questions.toMutableList()
                            updatedList.removeAt(index)
                            questions = updatedList
                            viewModel.updateDocumentQuestions(document, updatedList)
                            editingIndex = null
                            Toast.makeText(context, "已删除该题目", Toast.LENGTH_SHORT).show()
                        }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuestionEditCard(
    question: QuizQuestion,
    index: Int,
    isEditing: Boolean,
    onStartEdit: () -> Unit,
    onSave: (QuizQuestion) -> Unit,
    onCancel: () -> Unit,
    onDelete: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isEditing) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.15f) else MaterialTheme.colorScheme.surface
        ),
        border = BorderStroke(
            width = if (isEditing) 2.dp else 1.dp,
            color = if (isEditing) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
        )
    ) {
        if (!isEditing) {
            // View Mode
            Column(modifier = Modifier.padding(14.dp)) {
                val typeLabel = when (question.type) {
                    "MULTIPLE_CHOICE" -> "【多选题】"
                    "FILL_IN_THE_BLANK" -> "【填空题】"
                    "SHORT_ANSWER" -> "【问答题】"
                    else -> "【单选题】"
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Q${index + 1}. $typeLabel ${question.question}",
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        modifier = Modifier.weight(1f)
                    )
                    Row {
                        IconButton(onClick = onStartEdit, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Default.Edit, contentDescription = "编辑", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                        }
                        IconButton(onClick = onDelete, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Default.Delete, contentDescription = "删除", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                // 题干配图（如有）：点击可放大查看
                com.example.ui.components.QuestionImageStrip(imageNames = question.images)

                if (question.type == "SINGLE_CHOICE" || question.type == "MULTIPLE_CHOICE" || question.options.isNotEmpty()) {
                    question.options.forEachIndexed { optIdx, option ->
                        val prefix = when (optIdx) {
                            0 -> "A. "
                            1 -> "B. "
                            2 -> "C. "
                            3 -> "D. "
                            else -> "${(optIdx + 65).toChar()}. "
                        }
                        val isCorrect = if (question.type == "MULTIPLE_CHOICE") {
                            question.correctOptionIndices.contains(optIdx)
                        } else {
                            question.correctOptionIndex == optIdx
                        }
                        Text(
                            text = "    $prefix$option",
                            fontSize = 14.sp,
                            color = if (isCorrect) Color(0xFF2E7D32) else MaterialTheme.colorScheme.onSurface,
                            fontWeight = if (isCorrect) FontWeight.Bold else FontWeight.Normal,
                            modifier = Modifier.padding(vertical = 2.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                val correctText = when (question.type) {
                    "MULTIPLE_CHOICE" -> "正确答案: " + question.correctOptionIndices.sorted().map { "${(it + 65).toChar()}" }.joinToString(",")
                    "FILL_IN_THE_BLANK" -> "正确答案: " + question.correctAnswers.joinToString(" 或 ")
                    "SHORT_ANSWER" -> "参考要点:\n" + question.correctAnswers.joinToString("\n") { "  • $it" }
                    else -> "正确答案: " + if (question.correctOptionIndex in question.options.indices) "${(question.correctOptionIndex + 65).toChar()}" else "未设置"
                }

                Text(
                    text = correctText,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (question.type == "SHORT_ANSWER") MaterialTheme.colorScheme.primary else Color(0xFF2E7D32)
                )

                if (question.explanation.isNotBlank()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "解析: ${question.explanation}",
                        fontSize = 13.sp,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            // Edit Mode
            var editedQuestion by remember(question, index) { mutableStateOf(question.question) }
            var editedType by remember(question, index) { mutableStateOf(question.type) }
            
            // Options state (must support adding/removing/updating)
            var editedOptions by remember(question, index) { mutableStateOf(question.options.toMutableList()) }
            var editedCorrectOptionIndex by remember(question, index) { mutableStateOf(question.correctOptionIndex) }
            var editedCorrectOptionIndices by remember(question, index) { mutableStateOf(question.correctOptionIndices.toSet()) }
            var editedCorrectAnswers by remember(question, index) { mutableStateOf(question.correctAnswers.toMutableList()) }
            var editedExplanation by remember(question, index) { mutableStateOf(question.explanation) }
            // 题目配图（插入的图片会存入本地 question_images，并随 .xxt 导出传输）
            var editedImages by remember(question, index) { mutableStateOf(question.images) }
            val imageContext = LocalContext.current
            val imageScope = rememberCoroutineScope()
            val imagePicker = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.GetContent()
            ) { uri: Uri? ->
                if (uri == null) return@rememberLauncherForActivityResult
                imageScope.launch {
                    val saved = withContext(kotlinx.coroutines.Dispatchers.IO) {
                        val bitmap = com.example.ocr.OcrImagePreparer.decodeFromUri(
                            imageContext, uri, maxSide = 1600
                        )
                        if (bitmap != null) {
                            try {
                                com.example.util.QuestionImageStore.saveBitmap(imageContext, bitmap, "manual")
                            } finally {
                                runCatching { bitmap.recycle() }
                            }
                        } else ""
                    }
                    if (saved.isNotEmpty()) {
                        editedImages = editedImages + saved
                    } else {
                        Toast.makeText(imageContext, "插入图片失败，请重试", Toast.LENGTH_SHORT).show()
                    }
                }
            }

            Column(modifier = Modifier.padding(14.dp)) {
                Text(
                    text = "编辑 Q${index + 1}",
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.height(8.dp))

                // Question Type selector
                Text("题目类型", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.outline)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    val types = listOf(
                        "SINGLE_CHOICE" to "单选",
                        "MULTIPLE_CHOICE" to "多选",
                        "FILL_IN_THE_BLANK" to "填空",
                        "SHORT_ANSWER" to "简答"
                    )
                    types.forEach { (tValue, tLabel) ->
                        val isSelected = editedType == tValue
                        FilterChip(
                            selected = isSelected,
                            onClick = { editedType = tValue },
                            label = { Text(tLabel, fontSize = 12.sp) }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Question Text field
                OutlinedTextField(
                    value = editedQuestion,
                    onValueChange = { editedQuestion = it },
                    label = { Text("题目内容") },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(8.dp)
                )

                Spacer(modifier = Modifier.height(12.dp))

                // Conditionally render fields based on editedType
                if (editedType == "SINGLE_CHOICE" || editedType == "MULTIPLE_CHOICE") {
                    Text("选项与答案 (勾选代表正确答案)", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.outline)
                    Spacer(modifier = Modifier.height(4.dp))

                    if (editedOptions.isEmpty()) {
                        editedOptions = mutableListOf("选项1", "选项2")
                    }

                    editedOptions.forEachIndexed { optIdx, option ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 2.dp)
                        ) {
                            if (editedType == "SINGLE_CHOICE") {
                                RadioButton(
                                    selected = editedCorrectOptionIndex == optIdx,
                                    onClick = { editedCorrectOptionIndex = optIdx }
                                )
                            } else {
                                Checkbox(
                                    checked = editedCorrectOptionIndices.contains(optIdx),
                                    onCheckedChange = { checked ->
                                        editedCorrectOptionIndices = if (checked) {
                                            editedCorrectOptionIndices + optIdx
                                        } else {
                                            editedCorrectOptionIndices - optIdx
                                        }
                                    }
                                )
                            }

                            val optLetter = when (optIdx) {
                                0 -> "A"
                                1 -> "B"
                                2 -> "C"
                                3 -> "D"
                                else -> "${(optIdx + 65).toChar()}"
                            }

                            OutlinedTextField(
                                value = option,
                                onValueChange = { newVal ->
                                    val updated = editedOptions.toMutableList()
                                    updated[optIdx] = newVal
                                    editedOptions = updated
                                },
                                label = { Text("选项 $optLetter") },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(8.dp),
                                singleLine = true
                            )

                            IconButton(onClick = {
                                if (editedOptions.size > 2) {
                                    val updated = editedOptions.toMutableList()
                                    updated.removeAt(optIdx)
                                    editedOptions = updated
                                    
                                    // Adjust indices
                                    if (editedType == "SINGLE_CHOICE") {
                                        if (editedCorrectOptionIndex == optIdx) {
                                            editedCorrectOptionIndex = 0
                                        } else if (editedCorrectOptionIndex > optIdx) {
                                            editedCorrectOptionIndex--
                                        }
                                    } else {
                                        editedCorrectOptionIndices = editedCorrectOptionIndices
                                            .filter { it != optIdx }
                                            .map { if (it > optIdx) it - 1 else it }
                                            .toSet()
                                    }
                                }
                            }) {
                                Icon(Icons.Default.Delete, contentDescription = "删除选项", tint = MaterialTheme.colorScheme.error)
                            }
                        }
                    }

                    TextButton(
                        onClick = {
                            val updated = editedOptions.toMutableList()
                            val nextChar = when (updated.size) {
                                0 -> "A"
                                1 -> "B"
                                2 -> "C"
                                3 -> "D"
                                else -> "${(updated.size + 65).toChar()}"
                            }
                            updated.add("新选项 $nextChar")
                            editedOptions = updated
                        },
                        modifier = Modifier.padding(top = 4.dp)
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("添加选项")
                    }
                } else {
                    // FILL_IN_THE_BLANK or SHORT_ANSWER
                    val label = if (editedType == "FILL_IN_THE_BLANK") "参考正确答案" else "参考评分要点"
                    Text(label, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.outline)
                    Spacer(modifier = Modifier.height(4.dp))

                    if (editedCorrectAnswers.isEmpty()) {
                        editedCorrectAnswers = mutableListOf("")
                    }

                    editedCorrectAnswers.forEachIndexed { ansIdx, ans ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 2.dp)
                        ) {
                            OutlinedTextField(
                                value = ans,
                                onValueChange = { newVal ->
                                    val updated = editedCorrectAnswers.toMutableList()
                                    updated[ansIdx] = newVal
                                    editedCorrectAnswers = updated
                                },
                                label = { Text("参考点 ${ansIdx + 1}") },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(8.dp)
                            )

                            IconButton(onClick = {
                                if (editedCorrectAnswers.size > 1) {
                                    val updated = editedCorrectAnswers.toMutableList()
                                    updated.removeAt(ansIdx)
                                    editedCorrectAnswers = updated
                                }
                            }) {
                                Icon(Icons.Default.Delete, contentDescription = "删除参考答案", tint = MaterialTheme.colorScheme.error)
                            }
                        }
                    }

                    TextButton(
                        onClick = {
                            val updated = editedCorrectAnswers.toMutableList()
                            updated.add("")
                            editedCorrectAnswers = updated
                        },
                        modifier = Modifier.padding(top = 4.dp)
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("添加参考点")
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                // 题目配图：展示已有图片，支持插入图片 / 删除图片
                Text(
                    text = "题目配图（${editedImages.size} 张）",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.outline
                )
                Spacer(modifier = Modifier.height(4.dp))
                if (editedImages.isNotEmpty()) {
                    com.example.ui.components.QuestionImageStrip(imageNames = editedImages)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        editedImages.forEachIndexed { imgIdx, name ->
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(AppTheme.colors.fillSecondary)
                                    .padding(horizontal = 6.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "图片 ${imgIdx + 1}",
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(Modifier.width(4.dp))
                                Icon(
                                    Icons.Default.Delete,
                                    contentDescription = "删除图片 ${imgIdx + 1}",
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier
                                        .size(16.dp)
                                        .clickable {
                                            editedImages = editedImages.filterIndexed { i, _ -> i != imgIdx }
                                        }
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                }
                OutlinedButton(
                    onClick = { imagePicker.launch("image/*") },
                    shape = RoundedCornerShape(8.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("插入图片", fontSize = 13.sp)
                }
                Text(
                    text = "图片保存为题目配图，刷题时按顺序展示，导出 .xxt 时会随题库一起传输。",
                    fontSize = 11.sp,
                    color = AppTheme.colors.tertiaryLabel,
                    modifier = Modifier.padding(top = 2.dp)
                )

                Spacer(modifier = Modifier.height(8.dp))

                // Explanation field
                OutlinedTextField(
                    value = editedExplanation,
                    onValueChange = { editedExplanation = it },
                    label = { Text("答案解析") },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(8.dp)
                )

                Spacer(modifier = Modifier.height(16.dp))

                // Save / Cancel Actions row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onCancel) {
                        Text("取消", color = MaterialTheme.colorScheme.outline)
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = {
                            val finalQuestion = QuizQuestion(
                                question = editedQuestion.trim(),
                                type = editedType,
                                options = if (editedType == "SINGLE_CHOICE" || editedType == "MULTIPLE_CHOICE") editedOptions.map { it.trim() } else emptyList(),
                                correctOptionIndex = if (editedType == "SINGLE_CHOICE") editedCorrectOptionIndex else -1,
                                correctOptionIndices = if (editedType == "MULTIPLE_CHOICE") editedCorrectOptionIndices.toList().sorted() else emptyList(),
                                correctAnswers = if (editedType == "FILL_IN_THE_BLANK" || editedType == "SHORT_ANSWER") editedCorrectAnswers.map { it.trim() }.filter { it.isNotEmpty() } else emptyList(),
                                explanation = editedExplanation.trim(),
                                // 编辑题目时保留原有章节；配图使用编辑后的列表（支持插入/删除图片）
                                chapter = question.chapter,
                                images = editedImages
                            )
                            onSave(finalQuestion)
                        }
                    ) {
                        Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("保存")
                    }
                }
            }
        }
    }
}

// Simple Custom Markdown parsing text renderer for Compose
@Composable
fun MarkdownRenderer(text: String) {
    val scrollState = rememberScrollState()
    val blocks = remember(text) { MarkdownParser.parseBlocks(text) }
    val primary = MaterialTheme.colorScheme.primary
    val surfaceVariant = MaterialTheme.colorScheme.surfaceVariant
    val outline = MaterialTheme.colorScheme.outlineVariant
    val onSurface = MaterialTheme.colorScheme.onSurface
    val onSurfaceVariant = MaterialTheme.colorScheme.onSurfaceVariant

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
    ) {
        blocks.forEach { block ->
            when (block) {
                is MdBlock.Spacer -> Spacer(modifier = Modifier.height(6.dp))
                is MdBlock.Heading -> {
                    val prefix = when (block.level) {
                        1 -> "★ "
                        2 -> "■ "
                        else -> "· "
                    }
                    val fontSize = when (block.level) {
                        1 -> 19.sp
                        2 -> 17.sp
                        else -> 15.sp
                    }
                    val topPad = when (block.level) {
                        1 -> 18.dp
                        2 -> 14.dp
                        else -> 10.dp
                    }
                    Text(
                        text = buildMarkdownAnnotatedString(
                            text = prefix + block.text,
                            codeBackground = surfaceVariant,
                            mathColor = primary,
                        ),
                        fontSize = fontSize,
                        fontWeight = FontWeight.Bold,
                        color = primary,
                        modifier = Modifier.padding(top = topPad, bottom = 4.dp),
                    )
                }
                is MdBlock.BulletItem -> {
                    Row(modifier = Modifier.padding(vertical = 2.dp, horizontal = 4.dp)) {
                        Text(
                            "•",
                            fontWeight = FontWeight.Bold,
                            color = primary,
                            modifier = Modifier.padding(end = 6.dp),
                        )
                        Text(
                            text = buildMarkdownAnnotatedString(
                                text = block.text,
                                codeBackground = surfaceVariant,
                                mathColor = primary,
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = onSurface,
                        )
                    }
                }
                is MdBlock.OrderedItem -> {
                    Row(modifier = Modifier.padding(vertical = 2.dp, horizontal = 4.dp)) {
                        Text(
                            "${block.index}.",
                            fontWeight = FontWeight.SemiBold,
                            color = primary,
                            modifier = Modifier.padding(end = 6.dp),
                        )
                        Text(
                            text = buildMarkdownAnnotatedString(
                                text = block.text,
                                codeBackground = surfaceVariant,
                                mathColor = primary,
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = onSurface,
                        )
                    }
                }
                is MdBlock.Quote -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(surfaceVariant.copy(alpha = 0.45f))
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .width(3.dp)
                                .height(20.dp)
                                .background(primary, RoundedCornerShape(2.dp)),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = buildMarkdownAnnotatedString(
                                text = block.text,
                                codeBackground = surfaceVariant,
                                mathColor = primary,
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = onSurfaceVariant,
                        )
                    }
                }
                is MdBlock.CodeBlock -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 6.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(surfaceVariant.copy(alpha = 0.7f))
                            .border(0.5.dp, outline, RoundedCornerShape(8.dp))
                            .padding(10.dp),
                    ) {
                        if (block.language.isNotBlank()) {
                            Text(
                                text = block.language,
                                fontSize = 11.sp,
                                color = onSurfaceVariant,
                                modifier = Modifier.padding(bottom = 4.dp),
                            )
                        }
                        Box(modifier = Modifier.horizontalScroll(rememberScrollState())) {
                            Text(
                                text = block.code,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.sp,
                                color = onSurface,
                            )
                        }
                    }
                }
                is MdBlock.MathBlock -> {
                    val readable = remember(block.latex) { MarkdownParser.renderLatexToReadable(block.latex) }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 6.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(primary.copy(alpha = 0.06f))
                            .border(0.5.dp, primary.copy(alpha = 0.28f), RoundedCornerShape(8.dp))
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = readable,
                            fontFamily = FontFamily.Serif,
                            fontStyle = FontStyle.Italic,
                            fontSize = 15.sp,
                            color = onSurface,
                        )
                    }
                }
                is MdBlock.Table -> {
                    MarkdownTableView(
                        headers = block.headers,
                        rows = block.rows,
                        headerBackground = primary.copy(alpha = 0.10f),
                        borderColor = outline,
                        codeBackground = surfaceVariant,
                        mathColor = primary,
                        textColor = onSurface,
                    )
                }
                is MdBlock.Paragraph -> {
                    Text(
                        text = buildMarkdownAnnotatedString(
                            text = block.text,
                            codeBackground = surfaceVariant,
                            mathColor = primary,
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = onSurface,
                        modifier = Modifier.padding(vertical = 3.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun MarkdownTableView(
    headers: List<String>,
    rows: List<List<String>>,
    headerBackground: Color,
    borderColor: Color,
    codeBackground: Color,
    mathColor: Color,
    textColor: Color,
) {
    val cellMinWidth = 96.dp
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
            .horizontalScroll(rememberScrollState())
            .clip(RoundedCornerShape(6.dp))
            .border(0.8.dp, borderColor, RoundedCornerShape(6.dp)),
    ) {
        Column {
            Row(
                modifier = Modifier
                    .background(headerBackground)
                    .border(0.5.dp, borderColor),
            ) {
                headers.forEach { cell ->
                    Box(
                        modifier = Modifier
                            .widthIn(min = cellMinWidth, max = 220.dp)
                            .border(0.5.dp, borderColor)
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                    ) {
                        Text(
                            text = buildMarkdownAnnotatedString(cell, codeBackground, mathColor),
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            color = textColor,
                        )
                    }
                }
            }
            rows.forEach { row ->
                Row(modifier = Modifier.border(0.5.dp, borderColor)) {
                    row.forEach { cell ->
                        Box(
                            modifier = Modifier
                                .widthIn(min = cellMinWidth, max = 220.dp)
                                .border(0.5.dp, borderColor)
                                .padding(horizontal = 10.dp, vertical = 7.dp),
                        ) {
                            Text(
                                text = buildMarkdownAnnotatedString(cell, codeBackground, mathColor),
                                fontSize = 13.sp,
                                color = textColor,
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun buildMarkdownAnnotatedString(
    text: String,
    codeBackground: Color,
    mathColor: Color,
): AnnotatedString = buildAnnotatedString {
    val spans = MarkdownParser.parseInline(text)
    for (span in spans) {
        val start = length
        append(span.text)
        when (span.kind) {
            MdSpanKind.BOLD -> addStyle(SpanStyle(fontWeight = FontWeight.Bold), start, length)
            MdSpanKind.ITALIC -> addStyle(SpanStyle(fontStyle = FontStyle.Italic), start, length)
            MdSpanKind.CODE -> addStyle(
                SpanStyle(
                    fontFamily = FontFamily.Monospace,
                    background = codeBackground,
                    fontSize = 12.sp,
                ),
                start,
                length,
            )
            MdSpanKind.MATH -> addStyle(
                SpanStyle(
                    fontFamily = FontFamily.Serif,
                    fontStyle = FontStyle.Italic,
                    color = mathColor,
                ),
                start,
                length,
            )
            MdSpanKind.TEXT -> Unit
        }
    }
}

// Clean bold formatting extractor (retained for compatibility)
fun parseBoldText(text: String): String {
    return MarkdownParser.parseInline(text).joinToString("") { it.text }
}
