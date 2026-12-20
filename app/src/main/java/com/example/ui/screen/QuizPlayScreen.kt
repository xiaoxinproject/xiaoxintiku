package com.example.ui.screen

import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.QuizAttempt
import com.example.data.QuizCodec
import com.example.data.QuestionStateStore
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.FactCheck
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.ContentCut
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.*
import com.example.ui.ActiveQuizSession
import com.example.ui.QuizMode
import com.example.ui.QuizViewModel
import com.example.ui.UserQuizAnswer
import com.example.ui.theme.AppTheme

// ==================== 5. ACTIVE QUIZ PLAY SCREEN ====================
@Composable
fun QuizPlayScreen(session: ActiveQuizSession, viewModel: QuizViewModel) {
    val context = LocalContext.current
    // 系统返回键：未交卷退出答题；已交卷（逐题回顾）回到测验结果界面
    BackHandler {
        if (session.isSubmitted) viewModel.backToQuizResult() else viewModel.exitQuiz()
    }
    val currentIdx = session.currentQuestionIndex
    val totalQ = session.questions.size
    
    if (totalQ == 0) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("当前测验无可用的测试题", fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(10.dp))
                Button(onClick = { viewModel.exitQuiz() }) {
                    Text("返回列表")
                }
            }
        }
        return
    }

    val q = session.questions[currentIdx]
    val userAnswer = session.userAnswers[currentIdx] ?: UserQuizAnswer()

    // 题目状态（收藏 / 重点 / 斩题）
    val favoriteKeys by viewModel.favoriteQuestions.collectAsStateWithLifecycle()
    val importantKeys by viewModel.importantQuestions.collectAsStateWithLifecycle()
    val slashedKeys by viewModel.slashedQuestions.collectAsStateWithLifecycle()
    val wqAtCurrent = session.sourceWrongQuestions?.getOrNull(currentIdx)
    val subjectDocId = wqAtCurrent?.documentId ?: session.document.id
    val subjectQuestionIndex = wqAtCurrent?.originalQuestionIndex ?: session.originalIndexOf(currentIdx)
    val subjectKey = QuestionStateStore.flagKey(subjectDocId, subjectQuestionIndex)
    val isFavorite = subjectKey in favoriteKeys
    val isImportant = subjectKey in importantKeys
    val isSlashed = subjectKey in slashedKeys

    val exportScope = rememberCoroutineScope()
    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        exportScope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    val attempt = if (session.isSubmitted) {
                        val mappedAnswers = if (session.sourceIndices.isNotEmpty() && session.sourceWrongQuestions == null) {
                            buildMap {
                                session.questions.indices.forEach { sessionIdx ->
                                    put(session.originalIndexOf(sessionIdx), session.userAnswers[sessionIdx] ?: UserQuizAnswer())
                                }
                            }
                        } else {
                            session.userAnswers
                        }
                        val json = QuizCodec.encodeAnswers(mappedAnswers)
                        QuizAttempt(
                            documentId = session.document.id,
                            quizTitle = session.document.title,
                            score = session.score,
                            totalQuestions = totalQ,
                            answersJson = json
                        )
                    } else null
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        viewModel.exportQuizToPdf(session.document, attempt, out)
                    } ?: false
                }.getOrDefault(false)
            }
            Toast.makeText(
                context,
                if (ok) "PDF 测试报告生成成功！" else "导出 PDF 失败",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    var showAnswerSheet by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(16.dp)
    ) {
        // Active Quiz Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = {
                if (session.isSubmitted) viewModel.backToQuizResult() else viewModel.exitQuiz()
            }) {
                Icon(
                    if (session.isSubmitted) Icons.Default.ArrowBack else Icons.Default.Close,
                    contentDescription = if (session.isSubmitted) "返回测验结果" else "退出测试"
                )
            }
            Text(
                text = session.document.title,
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = "${currentIdx + 1} / $totalQ",
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary
            )
            IconButton(onClick = { showAnswerSheet = true }) {
                Icon(
                    Icons.Default.GridView,
                    contentDescription = "答题卡",
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        }

        // 模式标签 + 章节
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "模式：${session.mode.label}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary
            )
            if (q.chapter.isNotBlank()) {
                Text(
                    text = q.chapter.take(24),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
        }

        LinearProgressIndicator(
            progress = { (currentIdx + 1).toFloat() / totalQ },
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp)
                .clip(RoundedCornerShape(4.dp))
        )

        if (session.isSubmitted) {
            val scorePercent = (session.score.toFloat() / totalQ * 100).toInt()
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp),
                colors = CardDefaults.cardColors(
                    containerColor = if (scorePercent >= 60) Color(0xFFE8F5E9) else Color(0xFFFDE8E8)
                ),
                border = BorderStroke(1.2.dp, if (scorePercent >= 60) Color(0xFF81C784) else Color(0xFFF8B4B4))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "测验完成 · 逐题解析",
                            fontWeight = FontWeight.Bold,
                            fontSize = 17.sp,
                            color = if (scorePercent >= 60) Color(0xFF2E7D32) else Color(0xFFC81E1E)
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "答对 ${session.score} / $totalQ 题 · 得分 $scorePercent",
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (scorePercent >= 60) Color(0xFF2E7D32) else Color(0xFFC81E1E),
                            fontWeight = FontWeight.Medium,
                            maxLines = 1
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = "$scorePercent%",
                        fontWeight = FontWeight.Bold,
                        fontSize = 26.sp,
                        color = if (scorePercent >= 60) Color(0xFF2E7D32) else Color(0xFFC81E1E),
                        maxLines = 1
                    )
                }
            }
        }

        // Question display block
        var hasCheckedAnswer by remember(session.startedAt, currentIdx) {
            mutableStateOf(session.mode == QuizMode.MEMORIZE)
        }
        val isChecked = hasCheckedAnswer || session.isSubmitted

        // 速刷模式：作答并显示答案后自动进入下一题
        LaunchedEffect(currentIdx, isChecked, session.mode) {
            if (session.mode == QuizMode.FAST && isChecked && !session.isSubmitted && currentIdx < totalQ - 1) {
                delay(2000L)
                viewModel.setQuestionIndex(currentIdx + 1)
            }
        }

        // 题目操作条：收藏 / 重点 / 斩题
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.End
        ) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { viewModel.toggleFavorite(subjectKey) }
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = if (isFavorite) Icons.Default.Star else Icons.Default.StarBorder,
                    contentDescription = "收藏",
                    tint = if (isFavorite) Color(0xFFF5A623) else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(4.dp))
                Text("收藏", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.width(10.dp))
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { viewModel.toggleImportant(subjectKey) }
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.Flag,
                    contentDescription = "重点",
                    tint = if (isImportant) Color(0xFFD32F2F) else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(4.dp))
                Text("重点", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.width(10.dp))
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable {
                        val nowSlashed = viewModel.toggleSlashedFlag(subjectDocId, subjectQuestionIndex)
                        // 点「斩题」后自动跳到下一题，连续斩题更顺手
                        if (nowSlashed && !session.isSubmitted) {
                            if (currentIdx < totalQ - 1) {
                                viewModel.setQuestionIndex(currentIdx + 1)
                            } else {
                                Toast.makeText(context, "已斩，这是最后一题", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.ContentCut,
                    contentDescription = "斩题",
                    tint = if (isSlashed) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    text = if (isSlashed) "已斩" else "斩题",
                    fontSize = 12.sp,
                    color = if (isSlashed) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Card(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(
                modifier = Modifier
                    .padding(16.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                val qTypeLabel = when (q.type) {
                    "MULTIPLE_CHOICE" -> "【多选题】"
                    "FILL_IN_THE_BLANK" -> "【填空题】"
                    "SHORT_ANSWER" -> "【问答题】"
                    else -> "【单选题】"
                }

                // Question Text
                Text(
                    text = "$qTypeLabel ${q.question}",
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp,
                    lineHeight = 24.sp,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(bottom = 8.dp)
                )

                // 题干配图（如有）：点击可放大查看
                com.example.ui.components.QuestionImageStrip(imageNames = q.images)

                if (q.type == "SINGLE_CHOICE" || q.type == "MULTIPLE_CHOICE" || q.options.isNotEmpty()) {
                    // Option Buttons
                    q.options.forEachIndexed { optIdx, option ->
                        val optChar = when (optIdx) {
                            0 -> "A"
                            1 -> "B"
                            2 -> "C"
                            3 -> "D"
                            else -> "${(optIdx + 65).toChar()}"
                        }

                        val isUserSelected = if (q.type == "MULTIPLE_CHOICE") {
                            userAnswer.selectedIndices.contains(optIdx)
                        } else {
                            userAnswer.selectedIndex == optIdx
                        }

                        val isCorrectOpt = if (q.type == "MULTIPLE_CHOICE") {
                            q.correctOptionIndices.contains(optIdx)
                        } else {
                            q.correctOptionIndex == optIdx
                        }

                        val containerColor = when {
                            isChecked -> {
                                when {
                                    isCorrectOpt -> Color(0xFFE8F5E9) // Green for correct option
                                    isUserSelected -> Color(0xFFFDE8E8) // Red for wrong selected
                                    else -> MaterialTheme.colorScheme.surface
                                }
                            }
                            isUserSelected -> MaterialTheme.colorScheme.primaryContainer
                            else -> MaterialTheme.colorScheme.surface
                        }

                        val borderColor = when {
                            isChecked -> {
                                when {
                                    isCorrectOpt -> Color(0xFF81C784)
                                    isUserSelected -> Color(0xFFF8B4B4)
                                    else -> MaterialTheme.colorScheme.outlineVariant
                                }
                            }
                            isUserSelected -> MaterialTheme.colorScheme.primary
                            else -> MaterialTheme.colorScheme.outlineVariant
                        }

                        val contentColor = when {
                            isChecked -> {
                                when {
                                    isCorrectOpt -> Color(0xFF2E7D32)
                                    isUserSelected -> Color(0xFFC81E1E)
                                    else -> MaterialTheme.colorScheme.onSurface
                                }
                            }
                            isUserSelected -> MaterialTheme.colorScheme.onPrimaryContainer
                            else -> MaterialTheme.colorScheme.onSurface
                        }

                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 6.dp)
                                .clickable(enabled = !isChecked) {
                                    if (q.type == "MULTIPLE_CHOICE") {
                                        viewModel.toggleMultipleChoice(currentIdx, optIdx)
                                    } else {
                                        viewModel.selectSingleChoice(currentIdx, optIdx)
                                        hasCheckedAnswer = true // Auto-check single choice immediately
                                    }
                                }
                                .testTag("question_${currentIdx}_option_${optIdx}"),
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = containerColor),
                            border = BorderStroke(1.2.dp, borderColor)
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "$optChar. ",
                                    fontWeight = FontWeight.Bold,
                                    color = contentColor,
                                    fontSize = 15.sp
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = option,
                                    color = contentColor,
                                    fontSize = 14.sp,
                                    modifier = Modifier.weight(1f)
                                )
                                if (isChecked && isCorrectOpt) {
                                    Icon(Icons.Default.Check, contentDescription = "正确选项", tint = Color(0xFF2E7D32), modifier = Modifier.size(18.dp))
                                } else if (isChecked && isUserSelected) {
                                    Icon(Icons.Default.Close, contentDescription = "选错选项", tint = Color(0xFFC81E1E), modifier = Modifier.size(18.dp))
                                } else if (!isChecked && isUserSelected) {
                                    Icon(Icons.Default.RadioButtonChecked, contentDescription = "已选", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }

                    // For Multiple Choice, if not checked yet, show a Confirm Button
                    if (q.type == "MULTIPLE_CHOICE" && !isChecked) {
                        Spacer(modifier = Modifier.height(12.dp))
                        Button(
                            onClick = { hasCheckedAnswer = true },
                            enabled = userAnswer.selectedIndices.isNotEmpty(),
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("确认选择并查看解析", fontWeight = FontWeight.Bold)
                        }
                    }
                } else if (q.type == "FILL_IN_THE_BLANK") {
                    // Fill in the blank Text Field
                    var textInput by remember(session.startedAt, currentIdx) { mutableStateOf(userAnswer.textAnswer) }

                    OutlinedTextField(
                        value = textInput,
                        onValueChange = {
                            if (!isChecked) {
                                textInput = it
                                viewModel.updateTextAnswer(currentIdx, it)
                            }
                        },
                        label = { Text("在此输入填空答案") },
                        placeholder = { Text("请输入你的解答...") },
                        enabled = !isChecked,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        singleLine = true
                    )

                    if (!isChecked) {
                        Spacer(modifier = Modifier.height(12.dp))
                        Button(
                            onClick = { hasCheckedAnswer = true },
                            enabled = textInput.isNotBlank(),
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("提交答案并查看解析", fontWeight = FontWeight.Bold)
                        }
                    }
                } else if (q.type == "SHORT_ANSWER") {
                    // Short Answer / Essay text area
                    var textInput by remember(session.startedAt, currentIdx) { mutableStateOf(userAnswer.textAnswer) }

                    OutlinedTextField(
                        value = textInput,
                        onValueChange = {
                            if (!isChecked) {
                                textInput = it
                                viewModel.updateTextAnswer(currentIdx, it)
                            }
                        },
                        label = { Text("在此输入您的简答") },
                        placeholder = { Text("请写下你的分析或解答要点...") },
                        enabled = !isChecked,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(120.dp),
                        shape = RoundedCornerShape(12.dp),
                        maxLines = 5
                    )

                    if (!isChecked) {
                        Spacer(modifier = Modifier.height(12.dp))
                        Button(
                            onClick = { hasCheckedAnswer = true },
                            enabled = textInput.isNotBlank(),
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("提交简答并查看参考答案与解析", fontWeight = FontWeight.Bold)
                        }
                    }
                }

                if (!isChecked) {
                    Spacer(modifier = Modifier.height(16.dp))
                    OutlinedButton(
                        onClick = {
                            viewModel.viewAnswerEarly(currentIdx)
                            hasCheckedAnswer = true
                            Toast.makeText(context, "已直接查看答案，此题计入错题本", Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Default.Visibility, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("不选答案，直接看答案 (计入错题)", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }
                }

                // Interactive Correctness feedback & Explanation Block
                if (isChecked) {
                    Spacer(modifier = Modifier.height(16.dp))

                    val isCorrect = viewModel.isQuestionAnswerCorrect(q, userAnswer)

                    val feedbackTitle = when {
                        q.type == "SHORT_ANSWER" -> "📝 问答题参考答案要点："
                        isCorrect -> "🎉 回答正确！太棒了！"
                        else -> "❌ 回答错误，别灰心，来看解析："
                    }

                    val feedbackBgColor = when {
                        q.type == "SHORT_ANSWER" -> Color(0xFFE8F0FE) // Light Blue for short answer
                        isCorrect -> Color(0xFFE8F5E9) // Light Green for correct
                        else -> Color(0xFFFDE8E8) // Light Red for incorrect
                    }

                    val feedbackContentColor = when {
                        q.type == "SHORT_ANSWER" -> Color(0xFF1967D2)
                        isCorrect -> Color(0xFF1B5E20)
                        else -> Color(0xFFB71C1C)
                    }

                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = feedbackBgColor),
                        border = BorderStroke(1.dp, feedbackContentColor.copy(alpha = 0.4f)),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Text(
                                text = feedbackTitle,
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.bodyMedium,
                                color = feedbackContentColor
                            )
                            Spacer(modifier = Modifier.height(6.dp))

                            if (q.type == "MULTIPLE_CHOICE") {
                                val correctChars = q.correctOptionIndices.sorted().map { "${(it + 65).toChar()}" }.joinToString(",")
                                Text("正确答案是: $correctChars", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodySmall, color = feedbackContentColor)
                                Spacer(modifier = Modifier.height(4.dp))
                            } else if (q.type == "FILL_IN_THE_BLANK") {
                                val correctAnswersText = q.correctAnswers.joinToString(" 或 ")
                                Text("参考正确答案: $correctAnswersText", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodySmall, color = feedbackContentColor)
                                Spacer(modifier = Modifier.height(4.dp))
                            } else if (q.type == "SHORT_ANSWER") {
                                val referencePoints = q.correctAnswers.joinToString("\n") { "• $it" }
                                Text(referencePoints, style = MaterialTheme.typography.bodySmall, color = Color(0xFF3C4043), lineHeight = 18.sp)
                                Spacer(modifier = Modifier.height(8.dp))
                            } else {
                                val correctLabel = if (q.correctOptionIndex in q.options.indices) {
                                    "${(q.correctOptionIndex + 65).toChar()}"
                                } else "未设置"
                                Text("正确答案是: $correctLabel", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodySmall, color = feedbackContentColor)
                                Spacer(modifier = Modifier.height(4.dp))
                            }

                            HorizontalDivider(color = feedbackContentColor.copy(alpha = 0.2f), modifier = Modifier.padding(vertical = 6.dp))

                            Text(
                                text = "解析: ${q.explanation}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                lineHeight = 18.sp
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Quiz control buttons
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedButton(
                onClick = { viewModel.setQuestionIndex(currentIdx - 1) },
                enabled = currentIdx > 0,
                modifier = Modifier.weight(1f)
            ) {
                Text("上一题")
            }
            Spacer(modifier = Modifier.width(8.dp))

            if (!session.isSubmitted) {
                if (currentIdx == totalQ - 1) {
                    Button(
                        onClick = { viewModel.submitQuiz() },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                        modifier = Modifier
                            .weight(1.2f)
                            .testTag("submit_quiz_button")
                    ) {
                        Icon(Icons.Default.FactCheck, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("提交测验", fontWeight = FontWeight.Bold)
                    }
                } else {
                    Button(
                        onClick = { viewModel.setQuestionIndex(currentIdx + 1) },
                        modifier = Modifier.weight(1.2f)
                    ) {
                        Text("下一题")
                    }
                }
            } else {
                if (currentIdx == totalQ - 1) {
                    Button(
                        onClick = { viewModel.backToQuizResult() },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary),
                        modifier = Modifier.weight(1.2f)
                    ) {
                        Text("返回结果")
                    }
                } else {
                    Button(
                        onClick = { viewModel.setQuestionIndex(currentIdx + 1) },
                        modifier = Modifier.weight(1.2f)
                    ) {
                        Text("下一题")
                    }
                }
            }
        }

        if (session.isSubmitted) {
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = {
                        val scorePercent = (session.score.toFloat() / totalQ * 100).toInt()
                        exportLauncher.launch("评测报告_${session.document.title}_${session.score}分.pdf")
                    },
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.primary),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("导出本次测验结果 PDF 报告", fontWeight = FontWeight.Bold)
                }
            }
        }
    }

    // 答题卡弹窗：题号网格展示已答 / 未答 / 收藏 / 重点 / 已斩，点击题号跳题
    if (showAnswerSheet) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { showAnswerSheet = false },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Default.GridView,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("答题卡", fontWeight = FontWeight.Bold)
                }
            },
            text = {
                val answeredCount = session.questions.indices.count { idx ->
                    val a = session.userAnswers[idx]
                    a != null && (a.selectedIndex != null || a.selectedIndices.isNotEmpty() || a.textAnswer.isNotBlank())
                }
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "已答 $answeredCount / $totalQ",
                            style = MaterialTheme.typography.labelSmall,
                            color = AppTheme.colors.secondaryLabel
                        )
                        Text(
                            text = "当前第 ${currentIdx + 1} 题",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(5),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 380.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(session.questions.size) { idx ->
                            val ans = session.userAnswers[idx]
                            val answered = ans != null &&
                                (ans.selectedIndex != null || ans.selectedIndices.isNotEmpty() || ans.textAnswer.isNotBlank())
                            val isCurrent = idx == currentIdx
                            val key = if (session.sourceWrongQuestions != null) {
                                session.sourceWrongQuestions.getOrNull(idx)?.let {
                                    QuestionStateStore.flagKey(it.documentId, it.originalQuestionIndex)
                                } ?: QuestionStateStore.flagKey(session.document.id, session.originalIndexOf(idx))
                            } else {
                                QuestionStateStore.flagKey(session.document.id, session.originalIndexOf(idx))
                            }
                            val correct = session.isSubmitted &&
                                viewModel.isQuestionAnswerCorrect(session.questions[idx], ans ?: UserQuizAnswer())
                            val wrongMark = session.isSubmitted && ans != null && !correct
                            val bg = when {
                                session.isSubmitted && correct -> Color(0xFFE8F5E9)
                                session.isSubmitted && wrongMark -> Color(0xFFFDE8E8)
                                isCurrent -> MaterialTheme.colorScheme.primaryContainer
                                answered -> MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                                else -> AppTheme.colors.fillSecondary
                            }
                            val fg = when {
                                session.isSubmitted && correct -> Color(0xFF2E7D32)
                                session.isSubmitted && wrongMark -> Color(0xFFC81E1E)
                                isCurrent -> MaterialTheme.colorScheme.onPrimaryContainer
                                answered -> MaterialTheme.colorScheme.primary
                                else -> MaterialTheme.colorScheme.onSurface
                            }
                            Box(
                                modifier = Modifier
                                    .aspectRatio(1f)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(bg)
                                    .clickable {
                                        viewModel.setQuestionIndex(idx)
                                        showAnswerSheet = false
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "${idx + 1}",
                                    fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                                    fontSize = 14.sp,
                                    color = fg
                                )
                                if (key in importantKeys) {
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(3.dp)
                                            .size(6.dp)
                                            .clip(RoundedCornerShape(3.dp))
                                            .background(Color(0xFFD32F2F))
                                    )
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "红点 = 重点；实心浅色 = 已答；绿/红 = 对/错",
                        style = MaterialTheme.typography.labelSmall,
                        color = AppTheme.colors.tertiaryLabel
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showAnswerSheet = false }) {
                    Text("关闭")
                }
            }
        )
    }
}

// Helper to extract file name from SAF content Uri
// 拆分为多文件后需要跨文件访问（ImportScreen 也会调用），故用 internal 而非 private
internal fun getFileNameFromUri(context: Context, uri: Uri): String? {
    var result: String? = null
    if (uri.scheme == "content") {
        val cursor = context.contentResolver.query(uri, null, null, null, null)
        cursor?.use { c ->
            if (c.moveToFirst()) {
                val index = c.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                if (index != -1) {
                    result = c.getString(index)
                }
            }
        }
    }
    if (result == null) {
        result = uri.path
        val cut = result?.lastIndexOf('/')
        if (cut != null && cut != -1) {
            result = result?.substring(cut + 1)
        }
    }
    return result
}
