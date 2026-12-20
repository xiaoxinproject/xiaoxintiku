package com.example.ocr.layout

import com.example.ocr.OcrGeometry
import com.example.ocr.OcrBox

/** 版面分析出的一个区域（段落级，不是文字行）。坐标与原图一致。 */
data class LayoutRegion(
    val type: String,
    val box: OcrBox,
    val score: Float,
) {
    val isTextual: Boolean get() = type in TEXTUAL_TYPES
    val isNoise: Boolean get() = type in NOISE_TYPES
    val isTable: Boolean get() = type == "table" || type == "table_title"
    val isFormula: Boolean get() = type == "formula" || type == "formula_number"
    val isFigure: Boolean get() = type in FIGURE_TYPES
    val isFigureCaption: Boolean get() = type in CAPTION_TYPES

    companion object {
        val TEXTUAL_TYPES = setOf(
            "text", "content", "abstract", "reference",
            "paragraph_title", "figure_title", "doc_title", "aside_text"
        )
        val NOISE_TYPES = setOf("header", "footer", "header_image", "footer_image", "number")
        val FIGURE_TYPES = setOf("image", "chart")
        val CAPTION_TYPES = setOf("figure_title", "chart_title")
    }
}

/** 一页的版面结论。 */
data class PageLayout(
    val regions: List<LayoutRegion> = emptyList(),
    val tableBoxes: List<OcrBox> = emptyList(),
    val formulaBoxes: List<OcrBox> = emptyList(),
    val noiseBoxes: List<OcrBox> = emptyList(),
    val figureBoxes: List<OcrBox> = emptyList(),
    val analyzed: Boolean = false,
) {
    companion object {
        val NONE = PageLayout()
    }
}

/**
 * 版面分析结果到几何结论的转换（纯 Kotlin，可在 JVM 单测中运行）。
 *
 * 移植自参考项目「刷了个题」的实测经验：
 * 1. 页眉页脚只在页面上下 12% 内才算数（模型偶尔把正文里的「一、名词解释」误判成 header）；
 * 2. 插图与图表框跨类别去重（IoU >= 0.35 或小框被覆盖 >= 65% 只留一框），
 *    并将紧邻的 figure_title / chart_title 并入外接框；
 * 3. 栏缝不由版面模型给出，而由 OCR 行块垂直投影得到（见 [OcrGeometry.detectGutters]）。
 */
object LayoutAnalyzer {

    private const val NOISE_REGION_MARGIN = 0.12f

    fun fromRegions(regions: List<LayoutRegion>, pageWidth: Int, pageHeight: Int): PageLayout {
        if (regions.isEmpty()) return PageLayout.NONE

        val noise = regions.filter {
            it.isNoise && (it.box.centerY < pageHeight * NOISE_REGION_MARGIN ||
                it.box.centerY > pageHeight * (1 - NOISE_REGION_MARGIN))
        }.map { it.box }

        val figures = buildMergedFigureBoxes(regions, pageWidth, pageHeight, noise)

        return PageLayout(
            regions = regions,
            tableBoxes = regions.filter { it.isTable }.map { it.box },
            formulaBoxes = regions.filter { it.isFormula }.map { it.box },
            noiseBoxes = noise,
            figureBoxes = figures,
            analyzed = true,
        )
    }

    /** OCR 行是否落在页眉/页脚/页码区域（中心点在内且被覆盖 >= 50%）。 */
    fun isNoise(box: OcrBox, layout: PageLayout): Boolean =
        layout.noiseBoxes.any { n ->
            if (!n.contains(box.centerX, box.centerY)) return@any false
            val iw = (minOf(box.right, n.right) - maxOf(box.left, n.left)).coerceAtLeast(0)
            val ih = (minOf(box.bottom, n.bottom) - maxOf(box.top, n.top)).coerceAtLeast(0)
            val inter = iw.toLong() * ih
            val area = box.width.toLong() * box.height
            area > 0 && inter.toFloat() / area >= 0.5f
        }

    /** 页眉里的「第X章」是整章唯一的章号来源，不能当噪声丢掉。 */
    fun isChapterHeader(text: String): Boolean =
        Regex("""^\s*第\s*[一二三四五六七八九十百零\d]{1,4}\s*[章节篇卷]""")
            .containsMatchIn(text.trim())

    fun buildMergedFigureBoxes(
        regions: List<LayoutRegion>,
        pageWidth: Int,
        pageHeight: Int,
        noiseBoxes: List<OcrBox>,
    ): List<OcrBox> {
        val minFigArea = (pageWidth.toLong() * pageHeight.toLong()) / 200L
        val rawFigures = regions.filter { r ->
            if (!r.isFigure || r.score < 0.40f) return@filter false
            val b = r.box
            if (b.width < 64 || b.height < 64) return@filter false
            if (b.width.toLong() * b.height.toLong() < minFigArea) return@filter false
            noiseBoxes.none { nb -> overlapMinRatio(b, nb) >= 0.5f }
        }.sortedByDescending { it.score }

        val deduped = mutableListOf<OcrBox>()
        for (r in rawFigures) {
            val b = r.box
            val matchIdx = deduped.indexOfFirst { kept ->
                iou(kept, b) >= 0.35f || overlapMinRatio(kept, b) >= 0.65f
            }
            if (matchIdx < 0) {
                deduped += b
            } else if (iou(deduped[matchIdx], b) >= 0.50f) {
                deduped[matchIdx] = unionBox(deduped[matchIdx], b)
            }
        }
        if (deduped.isEmpty()) return emptyList()

        val captions = regions.filter { r ->
            r.isFigureCaption && r.score >= 0.25f &&
                noiseBoxes.none { nb -> overlapMinRatio(r.box, nb) >= 0.5f }
        }.map { it.box }

        for (cap in captions) {
            val bestIdx = deduped.indices.filter { idx ->
                val fig = deduped[idx]
                val hOverlap = (minOf(cap.right, fig.right) - maxOf(cap.left, fig.left)).coerceAtLeast(0)
                val horizOk = hOverlap >= minOf(cap.width, fig.width) * 0.25f ||
                    cap.centerX in (fig.left - 48)..(fig.right + 48)
                if (!horizOk) return@filter false
                val maxGap = maxOf((fig.height * 0.22f).toInt(), (pageHeight * 0.045f).toInt(), 32)
                val gapBelow = cap.top - fig.bottom
                val gapAbove = fig.top - cap.bottom
                (gapBelow in -24..maxGap) || (gapAbove in -24..maxGap)
            }.minByOrNull { idx ->
                val fig = deduped[idx]
                val vGap = maxOf(0, maxOf(cap.top - fig.bottom, fig.top - cap.bottom))
                vGap.toLong() * 10000L + kotlin.math.abs(cap.centerX - fig.centerX)
            }
            if (bestIdx != null) {
                deduped[bestIdx] = unionBox(deduped[bestIdx], cap)
            }
        }

        val finalBoxes = mutableListOf<OcrBox>()
        for (b in deduped) {
            val idx = finalBoxes.indexOfFirst { iou(it, b) >= 0.50f || overlapMinRatio(it, b) >= 0.75f }
            if (idx < 0) finalBoxes += b else finalBoxes[idx] = unionBox(finalBoxes[idx], b)
        }
        return finalBoxes
    }

    /** 按页面比例给配图框向外扩一点边距，避开四周文字行。 */
    fun expandWithMargin(box: OcrBox, pageWidth: Int, pageHeight: Int): OcrBox {
        val mx = (pageWidth * 0.02f).toInt().coerceAtLeast(4)
        val my = (pageHeight * 0.015f).toInt().coerceAtLeast(4)
        return OcrBox(
            left = (box.left - mx).coerceAtLeast(0),
            top = (box.top - my).coerceAtLeast(0),
            right = (box.right + mx).coerceAtMost(pageWidth),
            bottom = (box.bottom + my).coerceAtMost(pageHeight),
        )
    }

    private fun intersectionArea(a: OcrBox, b: OcrBox): Long {
        val ix1 = maxOf(a.left, b.left)
        val iy1 = maxOf(a.top, b.top)
        val ix2 = minOf(a.right, b.right)
        val iy2 = minOf(a.bottom, b.bottom)
        return (ix2 - ix1).coerceAtLeast(0).toLong() * (iy2 - iy1).coerceAtLeast(0).toLong()
    }

    private fun iou(a: OcrBox, b: OcrBox): Float {
        val inter = intersectionArea(a, b)
        if (inter <= 0L) return 0f
        val areaA = a.width.toLong() * a.height.toLong()
        val areaB = b.width.toLong() * b.height.toLong()
        val union = (areaA + areaB - inter).coerceAtLeast(1L)
        return inter.toFloat() / union.toFloat()
    }

    private fun overlapMinRatio(a: OcrBox, b: OcrBox): Float {
        val inter = intersectionArea(a, b)
        if (inter <= 0L) return 0f
        val minArea = minOf(
            a.width.toLong() * a.height.toLong(),
            b.width.toLong() * b.height.toLong()
        ).coerceAtLeast(1L)
        return inter.toFloat() / minArea.toFloat()
    }

    private fun unionBox(a: OcrBox, b: OcrBox): OcrBox = OcrBox(
        left = minOf(a.left, b.left),
        top = minOf(a.top, b.top),
        right = maxOf(a.right, b.right),
        bottom = maxOf(a.bottom, b.bottom),
    )

    /** 供单测/调用方使用的 OcrBox 辅助。 */
    private fun OcrBox.contains(x: Int, y: Int): Boolean =
        x >= left && x <= right && y >= top && y <= bottom
}
