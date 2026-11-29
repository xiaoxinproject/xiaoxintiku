package com.example.ui.screen

import android.content.Context
import android.content.Intent
import android.net.Uri
import kotlinx.coroutines.delay
import android.util.Log
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.QuizAttempt
import com.example.data.QuizDocument
import com.example.model.QuizQuestion
import com.example.ocr.OcrEngineType
import com.example.ocr.OcrProcessor
import com.example.ocr.OcrSettings
import com.example.util.AiApiClient
import com.example.util.AiModelConfig
import com.example.util.AiProvider
import com.example.util.WebDavClient
import com.example.util.QuizBackupHelper
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.QrCode
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.FactCheck
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.ui.layout.ContentScale
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.asImageBitmap
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.*
import com.example.ui.ActiveQuizSession
import com.example.ui.QuizViewModel
import com.example.ui.UserQuizAnswer

// ==================== 5. ACTIVE QUIZ PLAY SCREEN ====================
@Composable
fun QuizPlayScreen(session: ActiveQuizSession, viewModel: QuizViewModel) {
    val context = LocalContext.current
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

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri: Uri? ->
        uri?.let {
            try {
                val outputStream = context.contentResolver.openOutputStream(it)
                if (outputStream != null) {
                    val attempt = if (session.isSubmitted) {
                        // Create mock temp attempt for PDF print
                        val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
                        val answersType = Types.newParameterizedType(Map::class.java, String::class.java, UserQuizAnswer::class.java)
                        val answersAdapter = moshi.adapter<Map<String, UserQuizAnswer>>(answersType)
                        val json = answersAdapter.toJson(session.userAnswers.mapKeys { it.key.toString() })
                        
                        QuizAttempt(
                            documentId = session.document.id,
                            quizTitle = session.document.title,
                            score = session.score,
                            totalQuestions = totalQ,
                            answersJson = json
                        )
                    } else null
                    
                    viewModel.exportQuizToPdf(session.document, attempt, outputStream)
                    outputStream.close()
                    Toast.makeText(context, "PDF 测试报告生成成功！", Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                Toast.makeText(context, "导出 PDF 失败: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(16.dp)
    ) {
        // Active Quiz Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            IconButton(onClick = { viewModel.exitQuiz() }) {
                Icon(Icons.Default.Close, contentDescription = "退出测试")
            }
            Text(
                text = session.document.title,
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = "${currentIdx + 1} / $totalQ",
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary
            )
        }

        LinearProgressIndicator(
            progress = (currentIdx + 1).toFloat() / totalQ,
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
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text(
                            text = "🎉 测验完成！",
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp,
                            color = if (scorePercent >= 60) Color(0xFF1B5E20) else Color(0xFFB71C1C)
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "答对题数：${session.score} / $totalQ （得分：${scorePercent} 分）",
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (scorePercent >= 60) Color(0xFF2E7D32) else Color(0xFFC81E1E),
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Text(
                        text = "$scorePercent%",
                        fontWeight = FontWeight.Bold,
                        fontSize = 32.sp,
                        color = if (scorePercent >= 60) Color(0xFF1B5E20) else Color(0xFFB71C1C)
                    )
                }
            }
        }

        // Question display block
        var hasCheckedAnswer by remember(currentIdx) { mutableStateOf(false) }
        val isChecked = hasCheckedAnswer || session.isSubmitted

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
                    modifier = Modifier.padding(bottom = 16.dp)
                )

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
                    var textInput by remember(currentIdx) { mutableStateOf(userAnswer.textAnswer) }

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
                    var textInput by remember(currentIdx) { mutableStateOf(userAnswer.textAnswer) }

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

                    val isCorrect = when (q.type) {
                        "MULTIPLE_CHOICE" -> userAnswer.selectedIndices == q.correctOptionIndices.toSet()
                        "FILL_IN_THE_BLANK" -> {
                            val cleanUser = userAnswer.textAnswer.trim().lowercase()
                            if (cleanUser.isBlank()) false else q.correctAnswers.isEmpty() || q.correctAnswers.any { cleanUser == it.trim().lowercase() || it.trim().lowercase().contains(cleanUser) }
                        }
                        "SHORT_ANSWER" -> {
                            val cleanUser = userAnswer.textAnswer.trim()
                            if (cleanUser.length < 2) false else q.correctAnswers.isEmpty() || q.correctAnswers.any { cleanUser.contains(it.trim(), ignoreCase = true) || it.trim().contains(cleanUser, ignoreCase = true) } || cleanUser.length >= 5
                        }
                        else -> userAnswer.selectedIndex == q.correctOptionIndex
                    }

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
                                val correctChar = ((q.correctOptionIndex) + 65).toChar()
                                Text("正确答案是: $correctChar", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodySmall, color = feedbackContentColor)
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
                        onClick = { viewModel.exitQuiz() },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary),
                        modifier = Modifier.weight(1.2f)
                    ) {
                        Text("退出测验")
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
