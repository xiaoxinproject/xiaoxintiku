package com.xiaoxintiku.flutter

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.os.Build
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.util.Base64
import java.io.ByteArrayOutputStream

/**
 * Android 原生矢量 PDF 渲染器（基于 android.graphics.pdf.PdfDocument + StaticLayout）。
 * 直接使用系统内置 CJK/Unicode 字体在后台线程绘制矢量文字与内嵌图片：
 * - 零 Chromium WebView 冷启动、零 DOM/CSS 分页开销，比 Printing.convertHtml 快一个数量级
 * - 离线 100% 正常显示中文与数学符号，文字可复制、可搜索，体积小
 */
object NativePdfRenderer {
    private const val PAGE_WIDTH = 595   // A4 @ 72pt/in
    private const val PAGE_HEIGHT = 842
    private const val MARGIN_LEFT = 40f
    private const val MARGIN_RIGHT = 40f
    private const val MARGIN_TOP = 42f
    private const val MARGIN_BOTTOM = 46f
    private const val CONTENT_WIDTH = PAGE_WIDTH - MARGIN_LEFT - MARGIN_RIGHT

    @Suppress("DEPRECATION")
    private fun makeLayout(
        text: CharSequence,
        paint: TextPaint,
        width: Int,
        align: Layout.Alignment = Layout.Alignment.ALIGN_NORMAL,
        spacingMult: Float = 1.32f,
        spacingAdd: Float = 0f
    ): StaticLayout {
        val safeWidth = width.coerceAtLeast(1)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            StaticLayout.Builder.obtain(text, 0, text.length, paint, safeWidth)
                .setAlignment(align)
                .setLineSpacing(spacingAdd, spacingMult)
                .setIncludePad(false)
                .build()
        } else {
            StaticLayout(text, paint, safeWidth, align, spacingMult, spacingAdd, false)
        }
    }

    private fun drawLayout(canvas: Canvas, layout: StaticLayout, x: Float, y: Float) {
        canvas.save()
        canvas.translate(x, y)
        layout.draw(canvas)
        canvas.restore()
    }

    private fun decodeBase64Image(raw: String): Bitmap? {
        val src = raw.trim()
        if (!src.startsWith("data:image/")) return null
        val commaIdx = src.indexOf(',')
        if (commaIdx <= 0 || commaIdx >= src.length - 1) return null
        return try {
            val bytes = Base64.decode(src.substring(commaIdx + 1), Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        } catch (_: Throwable) {
            null
        }
    }

    fun renderPaperPdf(payload: Map<String, Any?>): ByteArray {
        val title = (payload["title"] as? String).orEmpty().ifBlank { "小新题库导出" }
        val totalCount = (payload["totalCount"] as? Number)?.toInt() ?: 0
        val includeAnswers = payload["includeAnswers"] as? Boolean ?: false
        @Suppress("UNCHECKED_CAST")
        val sections = (payload["sections"] as? List<Map<String, Any?>>) ?: emptyList()

        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#111827")
            textSize = 17f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val metaPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#4B5563")
            textSize = 9.5f
        }
        val examBarPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#334155")
            textSize = 9.5f
        }
        val sectionPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#1E1B4B")
            textSize = 11f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val stemPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#111827")
            textSize = 10.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val optPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#1F2937")
            textSize = 10f
        }
        val ansPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#065F46")
            textSize = 9.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val expPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#374151")
            textSize = 9.5f
        }
        val footerPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#6B7280")
            textSize = 9f
            textAlign = Paint.Align.CENTER
        }
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
        }
        val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG)

        val doc = PdfDocument()
        var pageNumber = 0
        var page: PdfDocument.Page? = null
        var canvas: Canvas? = null
        var y = MARGIN_TOP
        val maxY = PAGE_HEIGHT - MARGIN_BOTTOM

        fun finishCurrentPage() {
            val p = page ?: return
            val c = canvas ?: return
            c.drawText("第 $pageNumber 页", PAGE_WIDTH / 2f, PAGE_HEIGHT - 20f, footerPaint)
            doc.finishPage(p)
            page = null
            canvas = null
        }

        fun startNewPage() {
            finishCurrentPage()
            pageNumber++
            val info = PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create()
            page = doc.startPage(info)
            canvas = page!!.canvas
            canvas!!.drawColor(Color.WHITE)
            y = MARGIN_TOP
        }

        fun ensureSpace(needed: Float) {
            if (y + needed > maxY && y > MARGIN_TOP + 4f) {
                startNewPage()
            }
        }

        try {
            startNewPage()

            // Header
            val titleLayout = makeLayout(
                title, titlePaint, CONTENT_WIDTH.toInt(),
                align = Layout.Alignment.ALIGN_CENTER, spacingMult = 1.25f
            )
            drawLayout(canvas!!, titleLayout, MARGIN_LEFT, y)
            y += titleLayout.height + 6f

            val metaText = "共 $totalCount 题 · 小新题库导出${if (includeAnswers) "（含答案与解析）" else "（空白试卷）"}"
            val metaLayout = makeLayout(
                metaText, metaPaint, CONTENT_WIDTH.toInt(),
                align = Layout.Alignment.ALIGN_CENTER, spacingMult = 1.2f
            )
            drawLayout(canvas!!, metaLayout, MARGIN_LEFT, y)
            y += metaLayout.height + 8f

            // Exam info bar
            val barHeight = 24f
            fillPaint.color = Color.parseColor("#F8FAFC")
            strokePaint.color = Color.parseColor("#CBD5E1")
            strokePaint.strokeWidth = 0.8f
            val barRect = RectF(MARGIN_LEFT, y, MARGIN_LEFT + CONTENT_WIDTH, y + barHeight)
            canvas!!.drawRect(barRect, fillPaint)
            canvas!!.drawRect(barRect, strokePaint)
            val barText = "姓名：__________   班级：__________   学号：__________   得分：_______"
            val barLayout = makeLayout(
                barText, examBarPaint, (CONTENT_WIDTH - 12f).toInt(),
                align = Layout.Alignment.ALIGN_CENTER, spacingMult = 1.0f
            )
            drawLayout(canvas!!, barLayout, MARGIN_LEFT + 6f, y + (barHeight - barLayout.height) / 2f)
            y += barHeight + 10f

            // Divider
            strokePaint.color = Color.parseColor("#1F2937")
            strokePaint.strokeWidth = 1.2f
            canvas!!.drawLine(MARGIN_LEFT, y, MARGIN_LEFT + CONTENT_WIDTH, y, strokePaint)
            y += 12f

            // Sections & Questions
            for (section in sections) {
                val secTitle = (section["title"] as? String).orEmpty()
                @Suppress("UNCHECKED_CAST")
                val questions = (section["questions"] as? List<Map<String, Any?>>) ?: emptyList()
                if (questions.isEmpty()) continue

                if (secTitle.isNotEmpty()) {
                    val secLayout = makeLayout(secTitle, sectionPaint, (CONTENT_WIDTH - 18f).toInt(), spacingMult = 1.2f)
                    val secBoxH = secLayout.height + 10f
                    ensureSpace(secBoxH + 46f) // Avoid orphan section header
                    fillPaint.color = Color.parseColor("#EEF2FF")
                    canvas!!.drawRect(MARGIN_LEFT, y, MARGIN_LEFT + CONTENT_WIDTH, y + secBoxH, fillPaint)
                    fillPaint.color = Color.parseColor("#3730A3")
                    canvas!!.drawRect(MARGIN_LEFT, y, MARGIN_LEFT + 3f, y + secBoxH, fillPaint)
                    drawLayout(canvas!!, secLayout, MARGIN_LEFT + 10f, y + 5f)
                    y += secBoxH + 10f
                }

                for (q in questions) {
                    val stem = (q["stem"] as? String).orEmpty()
                    @Suppress("UNCHECKED_CAST")
                    val options = (q["options"] as? List<String>) ?: emptyList()
                    @Suppress("UNCHECKED_CAST")
                    val images = (q["images"] as? List<String>) ?: emptyList()
                    val answer = (q["answer"] as? String).orEmpty()
                    val explanation = (q["explanation"] as? String).orEmpty()

                    val stemLayout = makeLayout(stem, stemPaint, CONTENT_WIDTH.toInt(), spacingMult = 1.32f)
                    val optLayouts = options.map { opt ->
                        makeLayout(opt, optPaint, (CONTENT_WIDTH - 16f).toInt(), spacingMult = 1.28f)
                    }
                    val ansLayout = if (includeAnswers) {
                        makeLayout("答案：$answer", ansPaint, (CONTENT_WIDTH - 20f).toInt(), spacingMult = 1.25f)
                    } else null
                    val expLayout = if (includeAnswers && explanation.isNotBlank()) {
                        makeLayout("解析：$explanation", expPaint, (CONTENT_WIDTH - 20f).toInt(), spacingMult = 1.28f)
                    } else null

                    // Estimate height (without decoding images yet) for keep-together check
                    var estH = stemLayout.height + 4f
                    for (ol in optLayouts) estH += ol.height + 2.5f
                    if (ansLayout != null) {
                        estH += ansLayout.height + 14f + (expLayout?.let { it.height + 4f } ?: 0f)
                    }
                    if (images.isEmpty()) {
                        ensureSpace(estH + 6f)
                    } else {
                        ensureSpace((stemLayout.height + 48f).coerceAtMost(maxY - MARGIN_TOP))
                    }

                    // Draw stem
                    drawLayout(canvas!!, stemLayout, MARGIN_LEFT, y)
                    y += stemLayout.height + 4f

                    // Draw inline images
                    for (imgSrc in images) {
                        val bmp = decodeBase64Image(imgSrc) ?: continue
                        try {
                            val maxImgW = CONTENT_WIDTH * 0.88f
                            val maxImgH = 175f
                            val scale = minOf(maxImgW / bmp.width.coerceAtLeast(1), maxImgH / bmp.height.coerceAtLeast(1), 1f)
                            val dw = bmp.width * scale
                            val dh = bmp.height * scale
                            ensureSpace(dh + 6f)
                            val dst = RectF(MARGIN_LEFT, y, MARGIN_LEFT + dw, y + dh)
                            canvas!!.drawBitmap(bmp, null, dst, bitmapPaint)
                            strokePaint.color = Color.parseColor("#E5E7EB")
                            strokePaint.strokeWidth = 0.6f
                            canvas!!.drawRect(dst, strokePaint)
                            y += dh + 6f
                        } finally {
                            bmp.recycle()
                        }
                    }

                    // Draw options
                    for (ol in optLayouts) {
                        ensureSpace(ol.height + 3f)
                        drawLayout(canvas!!, ol, MARGIN_LEFT + 16f, y)
                        y += ol.height + 2.5f
                    }

                    // Draw answer & explanation box
                    if (ansLayout != null) {
                        val boxInnerH = ansLayout.height + (expLayout?.let { it.height + 4f } ?: 0f)
                        val boxH = boxInnerH + 10f
                        ensureSpace(boxH + 6f)
                        y += 3f
                        fillPaint.color = Color.parseColor("#ECFDF5")
                        canvas!!.drawRect(MARGIN_LEFT, y, MARGIN_LEFT + CONTENT_WIDTH, y + boxH, fillPaint)
                        fillPaint.color = Color.parseColor("#10B981")
                        canvas!!.drawRect(MARGIN_LEFT, y, MARGIN_LEFT + 3f, y + boxH, fillPaint)
                        var by = y + 5f
                        drawLayout(canvas!!, ansLayout, MARGIN_LEFT + 10f, by)
                        by += ansLayout.height + 4f
                        if (expLayout != null) {
                            drawLayout(canvas!!, expLayout, MARGIN_LEFT + 10f, by)
                        }
                        y += boxH + 4f
                    }

                    y += 8f
                }
            }

            finishCurrentPage()
            val out = ByteArrayOutputStream(32 * 1024)
            doc.writeTo(out)
            return out.toByteArray()
        } finally {
            doc.close()
        }
    }

    fun renderReportPdf(payload: Map<String, Any?>): ByteArray {
        val bankTitle = (payload["bankTitle"] as? String).orEmpty()
        val modeLabel = (payload["modeLabel"] as? String).orEmpty()
        val scorePercent = (payload["scorePercent"] as? Number)?.toInt() ?: 0
        val correct = (payload["correct"] as? Number)?.toInt() ?: 0
        val total = (payload["total"] as? Number)?.toInt() ?: 0
        val durationSeconds = (payload["durationSeconds"] as? Number)?.toInt() ?: 0

        val doc = PdfDocument()
        try {
            val info = PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, 1).create()
            val page = doc.startPage(info)
            val canvas = page.canvas
            canvas.drawColor(Color.WHITE)

            var y = 52f
            val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#1E3A8A")
                textSize = 20f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val titleLayout = makeLayout("小新题库 · 学习评测报告", titlePaint, CONTENT_WIDTH.toInt())
            drawLayout(canvas, titleLayout, MARGIN_LEFT, y)
            y += titleLayout.height + 10f

            val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#1E3A8A")
                strokeWidth = 2f
            }
            canvas.drawLine(MARGIN_LEFT, y, MARGIN_LEFT + CONTENT_WIDTH, y, linePaint)
            y += 22f

            val cardTop = y
            val cardHeight = 200f
            val cardRect = RectF(MARGIN_LEFT, cardTop, MARGIN_LEFT + CONTENT_WIDTH, cardTop + cardHeight)
            val cardFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#F8FAFC") }
            val cardStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#E2E8F0")
                style = Paint.Style.STROKE
                strokeWidth = 1f
            }
            canvas.drawRoundRect(cardRect, 10f, 10f, cardFill)
            canvas.drawRoundRect(cardRect, 10f, 10f, cardStroke)

            var cy = cardTop + 20f
            val scorePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#1D4ED8")
                textSize = 28f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val scoreLayout = makeLayout("$scorePercent%", scorePaint, (CONTENT_WIDTH - 40f).toInt())
            drawLayout(canvas, scoreLayout, MARGIN_LEFT + 20f, cy)
            cy += scoreLayout.height + 14f

            val rowPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#111827")
                textSize = 11.5f
            }
            val dashPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#CBD5E1")
                strokeWidth = 0.8f
                pathEffect = DashPathEffect(floatArrayOf(4f, 3f), 0f)
            }
            val rows = listOf(
                "题库名称：$bankTitle",
                "练习模式：$modeLabel",
                "答对 / 总题数：$correct / $total",
                "用时：$durationSeconds 秒"
            )
            rows.forEachIndexed { i, text ->
                val rl = makeLayout(text, rowPaint, (CONTENT_WIDTH - 40f).toInt(), spacingMult = 1.2f)
                drawLayout(canvas, rl, MARGIN_LEFT + 20f, cy)
                cy += rl.height + 8f
                if (i < rows.lastIndex) {
                    canvas.drawLine(MARGIN_LEFT + 20f, cy, MARGIN_LEFT + CONTENT_WIDTH - 20f, cy, dashPaint)
                    cy += 8f
                }
            }

            val footerPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#6B7280")
                textSize = 9f
                textAlign = Paint.Align.CENTER
            }
            canvas.drawText("第 1 页", PAGE_WIDTH / 2f, PAGE_HEIGHT - 20f, footerPaint)

            doc.finishPage(page)
            val out = ByteArrayOutputStream(8 * 1024)
            doc.writeTo(out)
            return out.toByteArray()
        } finally {
            doc.close()
        }
    }
}
