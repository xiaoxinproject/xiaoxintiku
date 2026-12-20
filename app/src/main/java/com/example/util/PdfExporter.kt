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
import com.example.data.QuizCodec
import com.example.data.QuizDocument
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

        fun buildLayout(text: String, paint: TextPaint, width: Int, lineSpacingMult: Float): StaticLayout =
            StaticLayout.Builder.obtain(text, 0, text.length, paint, width.coerceAtLeast(1))
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setLineSpacing(0f, lineSpacingMult)
                .setIncludePad(false)
                .build()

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
            textSize = 10.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            isAntiAlias = true
        }

        val scoreBoxPaint = TextPaint().apply {
            color = Color.rgb(44, 62, 80)
            textSize = 11f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            isAntiAlias = true
        }

        val explanationPaint = TextPaint().apply {
            color = Color.rgb(44, 62, 80)
            textSize = 9.5f
            typeface = Typeface.DEFAULT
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
            
            // Footer page number (pageNumber is post-incremented when page is created)
            val pageText = "第 ${pageNum.coerceAtLeast(1)} 页"
            canvas.drawText(pageText, PAGE_WIDTH - MARGIN - metaPaint.measureText(pageText), PAGE_HEIGHT - 22f, metaPaint)
        }

        // --- DRAW TITLE BLOCK ---
        drawPageDecorations(canvas, pageNumber - 1)

        // Document Title (wrapped if long)
        val titleLayout = buildLayout(document.title, titlePaint, CONTENT_WIDTH.toInt(), 1.1f)
        canvas.save()
        canvas.translate(MARGIN, currentY)
        titleLayout.draw(canvas)
        canvas.restore()
        currentY += titleLayout.height + 12f

        // Document Meta Info
        val dateStr = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date(document.createdAt))
        val metaText = "源文件：${document.fileName}   |   生成时间：$dateStr"
        canvas.drawText(metaText, MARGIN, currentY, metaPaint)
        currentY += 18f

        // If there is an attempt, draw the Score Box
        if (attempt != null) {
            val scorePercent = if (attempt.totalQuestions > 0)
                (attempt.score.toFloat() / attempt.totalQuestions * 100).toInt() else 0
            val scoreText = "测试成绩：${attempt.score} / ${attempt.totalQuestions} (得分率: $scorePercent%)"

            // Draw a light blue box for score
            val boxPaint = Paint().apply {
                color = Color.rgb(235, 245, 251)
                style = Paint.Style.FILL
            }
            canvas.drawRect(MARGIN, currentY, PAGE_WIDTH - MARGIN, currentY + 32f, boxPaint)
            canvas.drawRect(MARGIN, currentY, PAGE_WIDTH - MARGIN, currentY + 32f, borderPaint)

            canvas.drawText(scoreText, MARGIN + 12f, currentY + 20f, scoreBoxPaint)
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
            val layout = buildLayout(text, paint, CONTENT_WIDTH.toInt(), 1.15f)

            // If it exceeds page height, create a new page
            if (currentY + layout.height > PAGE_HEIGHT - MARGIN - 15f) {
                pdfDocument.finishPage(currentPage)
                val pair = createNewPage()
                currentPage = pair.first
                canvas = pair.second
                drawPageDecorations(canvas, pageNumber - 1)
                currentY = MARGIN + 10f // Reset Y on new page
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
        val questions = QuizCodec.decodeQuestions(document.questionsJson)

        // Parse user answers if attempt exists
        val userAnswersNew = mutableMapOf<Int, com.example.ui.UserQuizAnswer>()
        val userAnswersOld = mutableMapOf<Int, Int>()
        var isNewFormat = false
        if (attempt != null) {
            // 先用当前格式解析；失败再回退到旧格式（值为选项下标数字）
            val newFormat = QuizCodec.decodeAnswersOrNull(attempt.answersJson)
            if (newFormat != null) {
                userAnswersNew.putAll(newFormat)
                isNewFormat = true
            } else {
                val oldFormat = QuizCodec.decodeLegacyAnswersOrNull(attempt.answersJson)
                if (oldFormat != null) {
                    userAnswersOld.putAll(oldFormat)
                } else {
                    Log.e(TAG, "Failed to parse user answers for PDF export")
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
            drawTextBlock(qNumText, boldBodyPaint, 8f)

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
                    isCorrect = com.example.ui.QuizViewModel.checkAnswerCorrect(q, userAns)
                    when (q.type) {
                        "MULTIPLE_CHOICE" -> {
                            userAnsText = if (userAns.selectedIndices.isEmpty()) "未作答" else userAns.selectedIndices.sorted().joinToString(",") { "${(it + 65).toChar()}" }
                            correctAnsText = q.correctOptionIndices.sorted().joinToString(",") { "${(it + 65).toChar()}" }.ifBlank { "未设置" }
                        }
                        "FILL_IN_THE_BLANK" -> {
                            userAnsText = userAns.textAnswer.ifBlank { "未作答" }
                            correctAnsText = q.correctAnswers.joinToString(" 或 ").ifBlank { "未设置" }
                        }
                        "SHORT_ANSWER" -> {
                            userAnsText = userAns.textAnswer.ifBlank { "未作答" }
                            correctAnsText = q.correctAnswers.joinToString(" / ").ifBlank { "未设置" }
                        }
                        else -> { // SINGLE_CHOICE
                            userAnsText = if (userAns.selectedIndex != null && userAns.selectedIndex >= 0) "${(userAns.selectedIndex + 65).toChar()}" else "未作答"
                            correctAnsText = if (q.correctOptionIndex in q.options.indices) "${(q.correctOptionIndex + 65).toChar()}" else "未设置"
                        }
                    }
                } else {
                    val userAnswerIdx = userAnswersOld[idx]
                    isCorrect = q.correctOptionIndex >= 0 && userAnswerIdx == q.correctOptionIndex
                    userAnsText = if (userAnswerIdx != null && userAnswerIdx >= 0) "${(userAnswerIdx + 65).toChar()}" else "未作答"
                    correctAnsText = if (q.correctOptionIndex in q.options.indices) "${(q.correctOptionIndex + 65).toChar()}" else "未设置"
                }
                
                val resultLabel = if (isCorrect) "【回答正确】" else "【回答错误】"
                val resultPaint = if (isCorrect) greenPaint else redPaint
                
                currentY += 4f
                drawTextBlock("    您的答案: $userAnsText    |    正确答案: $correctAnsText    |    $resultLabel", resultPaint, 4f)
            } else {
                val correctAnsText = when (q.type) {
                    "MULTIPLE_CHOICE" -> q.correctOptionIndices.sorted().joinToString(",") { "${(it + 65).toChar()}" }.ifBlank { "未设置" }
                    "FILL_IN_THE_BLANK" -> q.correctAnswers.joinToString(" 或 ").ifBlank { "未设置" }
                    "SHORT_ANSWER" -> q.correctAnswers.joinToString(" / ").ifBlank { "未设置" }
                    else -> if (q.correctOptionIndex in q.options.indices) "${(q.correctOptionIndex + 65).toChar()}" else "未设置"
                }
                currentY += 4f
                drawTextBlock("    正确答案: $correctAnsText", greenPaint, 4f)
            }

            // Draw explanation
            currentY += 2f
            drawTextBlock("    解析: ${q.explanation}", explanationPaint, 15f)
            
            // Add spacing between questions
            currentY += 5f
        }

        // Finish the document
        try {
            pdfDocument.finishPage(currentPage)
            pdfDocument.writeTo(outputStream)
        } finally {
            pdfDocument.close()
        }
    }
}
