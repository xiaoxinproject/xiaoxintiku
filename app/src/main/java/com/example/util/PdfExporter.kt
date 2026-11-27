package com.example.util

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.util.Log
import com.example.data.QuizAttempt
import com.example.data.QuizDocument
import com.example.model.QuizQuestion
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object PdfExporter {
    private const val TAG = "PdfExporter"
    private const val PAGE_WIDTH = 595 // A4 width in points (72 dpi)
    private const val PAGE_HEIGHT = 842 // A4 height in points
    private const val MARGIN = 45f
    private const val CONTENT_WIDTH = PAGE_WIDTH - 2 * MARGIN

    fun exportToPdf(
        context: Context,
        document: QuizDocument,
        attempt: QuizAttempt?,
        outputStream: OutputStream
    ) {
        val pdfDocument = PdfDocument()
        var pageNumber = 1
        
        // Helper to start a new page
        fun createNewPage(): Pair<PdfDocument.Page, Canvas> {
            val pageInfo = PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber++).create()
            val page = pdfDocument.startPage(pageInfo)
            val canvas = page.canvas
            
            // Draw page background
            val bgPaint = Paint().apply { color = Color.WHITE }
            canvas.drawRect(0f, 0f, PAGE_WIDTH.toFloat(), PAGE_HEIGHT.toFloat(), bgPaint)
            
            return Pair(page, canvas)
        }

        var (currentPage, canvas) = createNewPage()
        var currentY = MARGIN

        // Paints
        val titlePaint = TextPaint().apply {
            color = Color.rgb(18, 30, 49) // Deep Navy
            textSize = 20f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            isAntiAlias = true
        }

        val sectionHeaderPaint = TextPaint().apply {
            color = Color.rgb(41, 128, 185) // Slate Blue
            textSize = 14f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            isAntiAlias = true
        }

        val bodyPaint = TextPaint().apply {
            color = Color.rgb(44, 62, 80) // Dark Charcoal
            textSize = 10f
            typeface = Typeface.DEFAULT
            isAntiAlias = true
        }

        val boldBodyPaint = TextPaint().apply {
            color = Color.rgb(44, 62, 80)
            textSize = 10f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            isAntiAlias = true
        }

        val greenPaint = TextPaint().apply {
            color = Color.rgb(39, 174, 96) // Emerald Green
            textSize = 10f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            isAntiAlias = true
        }

        val redPaint = TextPaint().apply {
            color = Color.rgb(192, 57, 43) // Alizarin Red
            textSize = 10f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            isAntiAlias = true
        }

        val metaPaint = TextPaint().apply {
            color = Color.rgb(127, 140, 141) // Gray
            textSize = 8f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.ITALIC)
            isAntiAlias = true
        }

        val borderPaint = Paint().apply {
            color = Color.rgb(220, 224, 230)
            strokeWidth = 1f
            style = Paint.Style.STROKE
        }

        // Draw header and page frame
        fun drawPageDecorations(canvas: Canvas, pageNum: Int) {
            // Header line
            canvas.drawLine(MARGIN, 30f, PAGE_WIDTH - MARGIN, 30f, borderPaint)
            // Footer line
            canvas.drawLine(MARGIN, PAGE_HEIGHT - 35f, PAGE_WIDTH - MARGIN, PAGE_HEIGHT - 35f, borderPaint)
            
            // Header title
            canvas.drawText("DocuQuiz 智能学习报告", MARGIN, 24f, metaPaint)
            
            // Footer page number
            val pageText = "第 ${pageNum - 1} 页"
            canvas.drawText(pageText, PAGE_WIDTH - MARGIN - metaPaint.measureText(pageText), PAGE_HEIGHT - 22f, metaPaint)
        }

        // --- DRAW TITLE BLOCK ---
        drawPageDecorations(canvas, pageNumber)
        
        // Document Title (wrapped if long)
        val titleLayout = StaticLayout(
            document.title,
            titlePaint,
            CONTENT_WIDTH.toInt(),
            Layout.Alignment.ALIGN_NORMAL,
            1.1f,
            0.0f,
            false
        )
        titleLayout.draw(canvas)
        currentY += titleLayout.height + 12f

        // Document Meta Info
        val dateStr = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date(document.createdAt))
        val metaText = "源文件：${document.fileName}   |   生成时间：$dateStr"
        canvas.drawText(metaText, MARGIN, currentY, metaPaint)
        currentY += 18f

        // If there is an attempt, draw the Score Box
        if (attempt != null) {
            val scorePercent = (attempt.score.toFloat() / attempt.totalQuestions * 100).toInt()
            val scoreText = "测试成绩：${attempt.score} / ${attempt.totalQuestions} (得分率: $scorePercent%)"
            
            // Draw a light blue box for score
            val boxPaint = Paint().apply {
                color = Color.rgb(235, 245, 251)
                style = Paint.Style.FILL
            }
            canvas.drawRect(MARGIN, currentY, PAGE_WIDTH - MARGIN, currentY + 32f, boxPaint)
            canvas.drawRect(MARGIN, currentY, PAGE_WIDTH - MARGIN, currentY + 32f, borderPaint)
            
            canvas.drawText(scoreText, MARGIN + 12f, currentY + 20f, boldBodyPaint.apply { textSize = 11f })
            currentY += 45f
        } else {
            currentY += 10f
        }

        // Divider
        canvas.drawLine(MARGIN, currentY, PAGE_WIDTH - MARGIN, currentY, borderPaint)
        currentY += 20f

        // Helper function to draw block of text with page-break awareness
        fun drawTextBlock(text: String, paint: TextPaint, spacingAfter: Float, isSectionHeader: Boolean = false) {
            // Compute layout
            val layout = StaticLayout(
                text,
                paint,
                CONTENT_WIDTH.toInt(),
                Layout.Alignment.ALIGN_NORMAL,
                1.15f,
                0.0f,
                false
            )

            // If it exceeds page height, create a new page
            if (currentY + layout.height > PAGE_HEIGHT - MARGIN - 15f) {
                pdfDocument.finishPage(currentPage)
                val pair = createNewPage()
                currentPage = pair.first
                canvas = pair.second
                drawPageDecorations(canvas, pageNumber)
                currentY = MARGIN + 10f // Reset Y on new page
                
                // Redraw section header on new page if we broke right after or before it
                if (!isSectionHeader && currentY == MARGIN + 10f) {
                    // Normal text fits on new page
                }
            }

            canvas.save()
            canvas.translate(MARGIN, currentY)
            layout.draw(canvas)
            canvas.restore()
            currentY += layout.height + spacingAfter
        }

        // --- SECTION 1: CONTENT SUMMARY ---
        drawTextBlock("一、 内容关键总结", sectionHeaderPaint, 12f, isSectionHeader = true)
        
        // Split summary by paragraphs to draw each paragraph neatly
        val paragraphs = document.summary.split("\n\n")
        for (paragraph in paragraphs) {
            val cleanPara = paragraph.trim()
            if (cleanPara.isNotEmpty()) {
                // Strip simple markdown formatting for clean PDF display
                val textToDraw = cleanPara
                    .replace("**", "")
                    .replace("*", "")
                    .replace("###", "·")
                    .replace("##", "■")
                    .replace("#", "★")
                    .trim()
                
                drawTextBlock(textToDraw, bodyPaint, 10f)
            }
        }

        currentY += 15f

        // --- SECTION 2: QUIZ QUESTIONS ---
        drawTextBlock("二、 智能评测题目", sectionHeaderPaint, 15f, isSectionHeader = true)

        // Decode questions JSON
        val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
        val listType = Types.newParameterizedType(List::class.java, QuizQuestion::class.java)
        val adapter = moshi.adapter<List<QuizQuestion>>(listType)
        val questions = try {
            adapter.fromJson(document.questionsJson) ?: emptyList()
        } catch (e: Exception) {
            Log.e(TAG, "Failed to parse questions for PDF export", e)
            emptyList()
        }

        // Parse user answers if attempt exists
        val userAnswersNew = mutableMapOf<Int, com.example.ui.UserQuizAnswer>()
        val userAnswersOld = mutableMapOf<Int, Int>()
        var isNewFormat = false
        if (attempt != null) {
            try {
                val answersType = Types.newParameterizedType(Map::class.java, String::class.java, com.example.ui.UserQuizAnswer::class.java)
                val answersAdapter = moshi.adapter<Map<String, com.example.ui.UserQuizAnswer>>(answersType)
                val rawMap = answersAdapter.fromJson(attempt.answersJson) ?: emptyMap()
                rawMap.forEach { (k, v) ->
                    userAnswersNew[k.toIntOrNull() ?: 0] = v
                }
                isNewFormat = true
            } catch (e: Exception) {
                try {
                    val answersType = Types.newParameterizedType(Map::class.java, String::class.java, Double::class.java)
                    val answersAdapter = moshi.adapter<Map<String, Double>>(answersType)
                    val rawMap = answersAdapter.fromJson(attempt.answersJson) ?: emptyMap()
                    rawMap.forEach { (k, v) ->
                        userAnswersOld[k.toIntOrNull() ?: 0] = v.toInt()
                    }
                } catch (ex: Exception) {
                    Log.e(TAG, "Failed to parse user answers for PDF export", ex)
                }
            }
        }

        for ((idx, q) in questions.withIndex()) {
            val typeLabel = when (q.type) {
                "MULTIPLE_CHOICE" -> "[多选题] "
                "FILL_IN_THE_BLANK" -> "[填空题] "
                "SHORT_ANSWER" -> "[问答题] "
                else -> "[单选题] "
            }
            // Draw Question Header
            val qNumText = "Q${idx + 1}. $typeLabel${q.question}"
            drawTextBlock(qNumText, boldBodyPaint.apply { textSize = 10.5f }, 8f)

            if (q.type == "SINGLE_CHOICE" || q.type == "MULTIPLE_CHOICE" || q.options.isNotEmpty()) {
                // Draw options
                for ((optIdx, opt) in q.options.withIndex()) {
                    val prefix = when (optIdx) {
                        0 -> "A. "
                        1 -> "B. "
                        2 -> "C. "
                        3 -> "D. "
                        else -> "${(optIdx + 65).toChar()}. "
                    }
                    
                    var optPaint = bodyPaint
                    if (attempt != null) {
                        if (isNewFormat) {
                            val userAns = userAnswersNew[idx]
                            if (q.type == "MULTIPLE_CHOICE") {
                                val isCorrectOpt = q.correctOptionIndices.contains(optIdx)
                                val isSelected = userAns?.selectedIndices?.contains(optIdx) == true
                                optPaint = if (isCorrectOpt) {
                                    greenPaint
                                } else if (isSelected) {
                                    redPaint
                                } else {
                                    bodyPaint
                                }
                            } else {
                                val isCorrectOpt = optIdx == q.correctOptionIndex
                                val isSelected = userAns?.selectedIndex == optIdx
                                optPaint = if (isCorrectOpt) {
                                    greenPaint
                                } else if (isSelected) {
                                    redPaint
                                } else {
                                    bodyPaint
                                }
                            }
                        } else {
                            val userAnswerIdx = userAnswersOld[idx]
                            if (optIdx == q.correctOptionIndex) {
                                optPaint = greenPaint
                            } else if (userAnswerIdx == optIdx) {
                                optPaint = redPaint
                            }
                        }
                    }
                    
                    drawTextBlock("    $prefix$opt", optPaint, 5f)
                }
            }

            // Draw answer details
            if (attempt != null) {
                val isCorrect: Boolean
                val userAnsText: String
                val correctAnsText: String
                
                if (isNewFormat) {
                    val userAns = userAnswersNew[idx] ?: com.example.ui.UserQuizAnswer()
                    when (q.type) {
                        "MULTIPLE_CHOICE" -> {
                            isCorrect = userAns.selectedIndices == q.correctOptionIndices.toSet()
                            userAnsText = if (userAns.selectedIndices.isEmpty()) "未作答" else userAns.selectedIndices.sorted().map { "${(it + 65).toChar()}" }.joinToString(",")
                            correctAnsText = q.correctOptionIndices.sorted().map { "${(it + 65).toChar()}" }.joinToString(",")
                        }
                        "FILL_IN_THE_BLANK" -> {
                            val cleanUser = userAns.textAnswer.trim().lowercase()
                            isCorrect = if (cleanUser.isBlank()) false else q.correctAnswers.isEmpty() || q.correctAnswers.any { cleanUser == it.trim().lowercase() || it.trim().lowercase().contains(cleanUser) }
                            userAnsText = userAns.textAnswer.ifBlank { "未作答" }
                            correctAnsText = q.correctAnswers.joinToString(" 或 ")
                        }
                        "SHORT_ANSWER" -> {
                            val cleanUser = userAns.textAnswer.trim()
                            isCorrect = if (cleanUser.length < 2) false else q.correctAnswers.isEmpty() || q.correctAnswers.any { cleanUser.contains(it.trim(), ignoreCase = true) || it.trim().contains(cleanUser, ignoreCase = true) } || cleanUser.length >= 5
                            userAnsText = userAns.textAnswer.ifBlank { "未作答" }
                            correctAnsText = q.correctAnswers.joinToString(" / ")
                        }
                        else -> { // SINGLE_CHOICE
                            isCorrect = userAns.selectedIndex == q.correctOptionIndex
                            userAnsText = if (userAns.selectedIndex != null) "${(userAns.selectedIndex + 65).toChar()}" else "未作答"
                            correctAnsText = "${(q.correctOptionIndex + 65).toChar()}"
                        }
                    }
                } else {
                    val userAnswerIdx = userAnswersOld[idx]
                    isCorrect = userAnswerIdx == q.correctOptionIndex
                    userAnsText = if (userAnswerIdx != null) "${(userAnswerIdx + 65).toChar()}" else "未作答"
                    correctAnsText = "${(q.correctOptionIndex + 65).toChar()}"
                }
                
                val resultLabel = if (isCorrect) "【回答正确】" else "【回答错误】"
                val resultPaint = if (isCorrect) greenPaint else redPaint
                
                currentY += 4f
                drawTextBlock("    您的答案: $userAnsText    |    正确答案: $correctAnsText    |    $resultLabel", resultPaint, 4f)
            } else {
                val correctAnsText = when (q.type) {
                    "MULTIPLE_CHOICE" -> q.correctOptionIndices.sorted().map { "${(it + 65).toChar()}" }.joinToString(",")
                    "FILL_IN_THE_BLANK" -> q.correctAnswers.joinToString(" 或 ")
                    "SHORT_ANSWER" -> q.correctAnswers.joinToString(" / ")
                    else -> "${(q.correctOptionIndex + 65).toChar()}"
                }
                currentY += 4f
                drawTextBlock("    正确答案: $correctAnsText", greenPaint, 4f)
            }

            // Draw explanation
            currentY += 2f
            drawTextBlock("    解析: ${q.explanation}", bodyPaint.apply { textSize = 9.5f }, 15f)
            
            // Add spacing between questions
            currentY += 5f
        }

        // Finish the document
        pdfDocument.finishPage(currentPage)
        pdfDocument.writeTo(outputStream)
        pdfDocument.close()
    }
}
