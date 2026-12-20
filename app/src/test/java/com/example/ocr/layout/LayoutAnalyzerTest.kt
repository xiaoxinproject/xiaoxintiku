package com.example.ocr.layout

import com.example.ocr.OcrBox
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LayoutAnalyzerTest {

    private fun region(type: String, l: Int, t: Int, r: Int, b: Int, score: Float = 0.8f) =
        LayoutRegion(type = type, box = OcrBox(l, t, r, b), score = score)

    @Test
    fun headerNoiseOnlyCountsNearPageTopOrBottom() {
        val pageW = 1000
        val pageH = 1500
        val regions = listOf(
            region("header", 60, 40, 500, 80),      // 中心 y=60 < 12%*1500=180 -> 噪声
            region("text", 60, 50, 500, 100, 0.9f), // 正文标题被误标成正文，不是噪声
            region("header", 100, 400, 500, 440), // 中心 y=420 不在上下 12% -> 不算噪声
            region("footer", 60, 1420, 300, 1460), // 中心 y=1440 > 88%*1500=1320 -> 噪声
            region("number", 480, 60, 520, 90),     // 页码 -> 噪声
        )
        val layout = LayoutAnalyzer.fromRegions(regions, pageW, pageH)
        assertTrue(layout.analyzed)
        assertEquals(3, layout.noiseBoxes.size)
        assertTrue(layout.noiseBoxes.any { it == OcrBox(60, 40, 500, 80) })
        assertTrue(layout.noiseBoxes.any { it == OcrBox(60, 1420, 300, 1460) })
        assertTrue(layout.noiseBoxes.any { it == OcrBox(480, 60, 520, 90) })
        assertFalse(layout.noiseBoxes.any { it == OcrBox(100, 400, 500, 440) })
    }

    @Test
    fun tableAndFormulaRegionsAreReported() {
        val regions = listOf(
            region("table", 100, 200, 800, 400),
            region("formula", 200, 500, 600, 560),
            region("text", 80, 100, 900, 140),
        )
        val layout = LayoutAnalyzer.fromRegions(regions, 1000, 1500)
        assertEquals(1, layout.tableBoxes.size)
        assertEquals(1, layout.formulaBoxes.size)
    }

    @Test
    fun figureBoxesDedupeCrossTypeAndMergeCaption() {
        val pageW = 1000
        val pageH = 1500
        val regions = listOf(
            region("image", 100, 300, 500, 600, score = 0.9f),
            region("chart", 110, 305, 495, 595, score = 0.7f), // 同类交叉框，与上面高重叠
            region("figure_title", 120, 610, 480, 640, score = 0.6f), // 紧邻下方图注
            region("text", 60, 100, 900, 140),
        )
        val layout = LayoutAnalyzer.fromRegions(regions, pageW, pageH)
        assertEquals(1, layout.figureBoxes.size)
        val fig = layout.figureBoxes[0]
        assertTrue(fig.top <= 300)
        assertTrue(fig.bottom >= 640)
    }

    @Test
    fun tinyFigureRegionsAreDropped() {
        val regions = listOf(
            region("image", 10, 10, 40, 40), // 小于 64px 且面积太小
            region("text", 100, 100, 900, 300),
        )
        val layout = LayoutAnalyzer.fromRegions(regions, 1000, 1500)
        assertTrue(layout.figureBoxes.isEmpty())
    }

    @Test
    fun chapterHeaderDetection() {
        assertTrue(LayoutAnalyzer.isChapterHeader("第三章 细胞的基本功能"))
        assertTrue(LayoutAnalyzer.isChapterHeader("第 12 节 复习"))
        assertFalse(LayoutAnalyzer.isChapterHeader("一、单项选择题"))
    }

    @Test
    fun expandWithMarginStaysInsidePage() {
        val box = OcrBox(5, 5, 995, 1495)
        val expanded = LayoutAnalyzer.expandWithMargin(box, 1000, 1500)
        assertEquals(0, expanded.left)
        assertEquals(0, expanded.top)
        assertTrue(expanded.right <= 1000)
        assertTrue(expanded.bottom <= 1500)
    }
}
