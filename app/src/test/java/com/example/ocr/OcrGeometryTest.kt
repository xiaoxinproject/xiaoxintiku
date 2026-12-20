package com.example.ocr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 双栏重排与行聚类排序的纯 JVM 单元测试（不依赖 Android / Robolectric）。
 *
 * 通过 [OcrGeometry.reorderItems] 直接验证纯几何逻辑；[OcrReadingOrder] 只做
 * RectF -> OcrBox 的薄适配。
 */
class OcrGeometryTest {

    private data class Item(val text: String, val box: OcrBox?)

    private fun reorder(items: List<Item>, pageWidth: Int): List<String> =
        OcrGeometry.reorderItems(items, { it.box }, pageWidth).map { it.text }

    @Test
    fun singleColumn_isOrderedTopToBottom() {
        val items = listOf(
            Item("C", OcrBox(80, 300, 600, 330)),
            Item("A", OcrBox(80, 100, 600, 130)),
            Item("B", OcrBox(80, 200, 600, 230)),
        )
        assertEquals(listOf("A", "B", "C"), reorder(items, pageWidth = 1000))
    }

    @Test
    fun sameRowOptions_areOrderedLeftToRight() {
        // 同一行并排的两个选项，top 有 2px 抖动（旧按 y 排序会变成 B 在前）
        val items = listOf(
            Item("B. 高血压", OcrBox(520, 202, 700, 232)),
            Item("A. 支气管哮喘", OcrBox(80, 200, 300, 230)),
        )
        assertEquals(listOf("A. 支气管哮喘", "B. 高血压"), reorder(items, pageWidth = 1000))
    }

    @Test
    fun twoColumnPage_readsLeftColumnThenRightColumn() {
        // 通栏标题 + 左栏 3 题 + 右栏 3 题，中缝在 ~500 附近
        val items = listOf(
            Item("三、判断题 1", OcrBox(60, 400, 440, 430)),
            Item("二、填空题 1", OcrBox(60, 250, 440, 280)),
            Item("二、填空题 2", OcrBox(60, 320, 440, 350)),
            Item("二、填空题 3", OcrBox(60, 390, 440, 420)),
            Item("三、判断题 2", OcrBox(560, 470, 940, 500)),
            Item("三、判断题 3", OcrBox(560, 540, 940, 570)),
            Item("三、判断题 4", OcrBox(560, 610, 940, 640)),
            Item("一、单项选择题（说明）", OcrBox(60, 100, 940, 140)),
        )
        val texts = reorder(items, pageWidth = 1000)
        assertEquals("一、单项选择题（说明）", texts.first())
        assertTrue(texts.indexOf("二、填空题 1") < texts.indexOf("二、填空题 2"))
        assertTrue(texts.indexOf("二、填空题 2") < texts.indexOf("二、填空题 3"))
        assertTrue(texts.indexOf("二、填空题 3") < texts.indexOf("三、判断题 1"))
        assertTrue(texts.indexOf("三、判断题 1") < texts.indexOf("三、判断题 2"))
        assertTrue(texts.indexOf("三、判断题 3") < texts.indexOf("三、判断题 4"))
    }

    @Test
    fun itemsWithoutBox_keepOriginalOrderAtEnd() {
        val items = listOf(
            Item("无框1", null),
            Item("有框2", OcrBox(80, 300, 600, 330)),
            Item("有框1", OcrBox(80, 100, 600, 130)),
            Item("无框2", null),
        )
        assertEquals(
            listOf("有框1", "有框2", "无框1", "无框2"),
            reorder(items, pageWidth = 1000)
        )
    }

    @Test
    fun gutterDetection_matchesSyntheticTwoColumnPage() {
        val boxes = listOf(
            OcrBox(60, 250, 440, 280),
            OcrBox(60, 320, 440, 350),
            OcrBox(60, 390, 440, 420),
            OcrBox(560, 400, 940, 430),
            OcrBox(560, 470, 940, 500),
            OcrBox(560, 540, 940, 570),
        )
        val cuts = OcrGeometry.detectGutters(boxes, pageWidth = 1000)
        assertEquals(1, cuts.size)
        assertTrue("栏缝应落在中部: $cuts", cuts[0] in 440..560)
    }

    @Test
    fun singleColumnPage_hasNoGutter() {
        val boxes = listOf(
            OcrBox(80, 100, 900, 130),
            OcrBox(80, 200, 900, 230),
            OcrBox(80, 300, 900, 330),
            OcrBox(80, 400, 900, 430),
        )
        assertTrue(OcrGeometry.detectGutters(boxes, pageWidth = 1000).isEmpty())
    }
}
