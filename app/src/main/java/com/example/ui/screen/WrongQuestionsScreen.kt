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
import com.example.ui.QuizViewModel
import com.example.ui.WrongQuestion

// ==================== 5. WRONG QUESTIONS SCREEN (错题本) ====================
@Composable
fun WrongQuestionsScreen(viewModel: QuizViewModel) {
    val documents by viewModel.documents.collectAsStateWithLifecycle()
    val attempts by viewModel.attempts.collectAsStateWithLifecycle()
    val masteredQuestions by viewModel.masteredQuestions.collectAsStateWithLifecycle()

    var hideMastered by remember { mutableStateOf(true) }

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

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
    ) {
        // Top banner
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 16.dp),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.3f)
            ),
            shape = RoundedCornerShape(16.dp)
        ) {
            Row(
                modifier = Modifier.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .background(MaterialTheme.colorScheme.primary, shape = RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Book,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(24.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "智能错题本",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "自动汇总各科目在测试中做错的题目，通过反复训练和标记，彻底攻克薄弱考点。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Action Buttons & Filter Summary
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(
                    checked = hideMastered,
                    onCheckedChange = { hideMastered = it }
                )
                Text(
                    text = "隐藏已掌握题目",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (displayedWrongQuestions.isNotEmpty()) {
                Button(
                    onClick = {
                        val dummyDoc = QuizDocument(
                            id = -1,
                            title = "错题专项巩固练习",
                            fileName = "",
                            extractedText = "",
                            summary = "这是根据您的智能错题本动态生成的练习。共有 ${displayedWrongQuestions.size} 道错题，祝您取得好成绩！",
                            questionsJson = ""
                        )
                        viewModel.startCustomQuiz(
                            dummyDoc,
                            displayedWrongQuestions.map { it.question },
                            sourceWrongQuestions = displayedWrongQuestions
                        )
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary
                    ),
                    shape = RoundedCornerShape(8.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("错题重练 (${displayedWrongQuestions.size})", fontSize = 13.sp)
                }
            }
        }

        if (displayedWrongQuestions.isEmpty()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(72.dp)
                            .background(MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.4f), shape = RoundedCornerShape(20.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = null,
                            tint = Color(0xFF2E7D32),
                            modifier = Modifier.size(36.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = if (allWrongQuestions.isEmpty()) "一个错题都没有，太棒了！" else "已掌握所有错题！",
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = if (allWrongQuestions.isEmpty()) "导入 Word 题库并进行测验，做错的题目会自动记录在此。" else "您可以取消勾选“隐藏已掌握”来查看历史错题。",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 24.dp).padding(top = 4.dp)
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(displayedWrongQuestions) { wrongQ ->
                    val key = "doc_${wrongQ.documentId}_q_${wrongQ.originalQuestionIndex}"
                    val isMastered = masteredQuestions.contains(key)

                    WrongQuestionCard(
                        wrongQuestion = wrongQ,
                        isMastered = isMastered,
                        onToggleMastered = {
                            viewModel.toggleQuestionMastered(key)
                        }
                    )
                }
            }
        }
    }
}

@Composable
fun WrongQuestionCard(
    wrongQuestion: WrongQuestion,
    isMastered: Boolean,
    onToggleMastered: () -> Unit
) {
    val q = wrongQuestion.question
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            // Document source Tag
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "科目: ${wrongQuestion.docTitle}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f), shape = RoundedCornerShape(4.dp))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                )

                IconButton(
                    onClick = onToggleMastered,
                    modifier = Modifier.size(28.dp)
                ) {
                    Icon(
                        imageVector = if (isMastered) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                        contentDescription = "标记掌握",
                        tint = if (isMastered) Color(0xFF2E7D32) else MaterialTheme.colorScheme.outline
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            val typeLabel = when (q.type) {
                "MULTIPLE_CHOICE" -> "【多选题】"
                "FILL_IN_THE_BLANK" -> "【填空题】"
                "SHORT_ANSWER" -> "【问答题】"
                else -> "【单选题】"
            }

            Text(
                text = "$typeLabel ${q.question}",
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp,
                color = MaterialTheme.colorScheme.onSurface
            )

            Spacer(modifier = Modifier.height(12.dp))

            // Display Options & Highlighting User Choice vs Correct Choice
            if (q.type == "SINGLE_CHOICE" || q.type == "MULTIPLE_CHOICE" || q.options.isNotEmpty()) {
                q.options.forEachIndexed { optIdx, option ->
                    val optLetter = when (optIdx) {
                        0 -> "A"
                        1 -> "B"
                        2 -> "C"
                        3 -> "D"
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

                    val bgColor = when {
                        isCorrect -> Color(0xFFE8F5E9) // soft green for correct
                        userSelected -> Color(0xFFFDE8E8) // soft red for wrong user selection
                        else -> Color.Transparent
                    }

                    val borderStroke = when {
                        isCorrect -> BorderStroke(1.dp, Color(0xFF81C784))
                        userSelected -> BorderStroke(1.dp, Color(0xFFF8B4B4))
                        else -> null
                    }

                    val icon = when {
                        isCorrect -> Icons.Default.CheckCircle
                        userSelected -> Icons.Default.Cancel
                        else -> null
                    }

                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 2.dp),
                        color = bgColor,
                        shape = RoundedCornerShape(8.dp),
                        border = borderStroke
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "$optLetter. $option",
                                fontSize = 13.5.sp,
                                color = when {
                                    isCorrect -> Color(0xFF1B5E20)
                                    userSelected -> Color(0xFFB71C1C)
                                    else -> MaterialTheme.colorScheme.onSurface
                                },
                                fontWeight = if (isCorrect || userSelected) FontWeight.Bold else FontWeight.Normal,
                                modifier = Modifier.weight(1f)
                            )
                            if (icon != null) {
                                Icon(
                                    imageVector = icon,
                                    contentDescription = null,
                                    tint = if (isCorrect) Color(0xFF2E7D32) else Color(0xFFC81E1E),
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            } else {
                // FILL_IN_THE_BLANK or SHORT_ANSWER
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFFF5F5F5), shape = RoundedCornerShape(8.dp))
                        .padding(10.dp)
                ) {
                    Text(
                        text = "您的回答：${wrongQuestion.userAnswer?.textAnswer ?: "（未作答）"}",
                        fontSize = 13.sp,
                        color = Color(0xFFC81E1E),
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    val refLabel = if (q.type == "FILL_IN_THE_BLANK") "参考答案" else "参考评分点"
                    Text(
                        text = "正确 $refLabel：${q.correctAnswers.joinToString(" / ")}",
                        fontSize = 13.sp,
                        color = Color(0xFF2E7D32),
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            // Explanation Section
            if (q.explanation.isNotBlank()) {
                Spacer(modifier = Modifier.height(10.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.2f), shape = RoundedCornerShape(8.dp))
                        .padding(10.dp)
                ) {
                    Text(
                        text = "答案解析：",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = q.explanation,
                        fontSize = 12.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }
    }
}
