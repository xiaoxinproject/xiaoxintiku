package com.example.importer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ImageMarkerTest {

    @Test
    fun extractsAndStripsMarkers() {
        val text = "1. 请看下图 [[IMG:docx_1.png]] 回答问题"
        assertEquals(listOf("docx_1.png"), ImageMarker.extractNames(text))
        assertEquals("1. 请看下图  回答问题", ImageMarker.strip(text))
    }

    @Test
    fun parserBindsImagesToFollowingQuestion() {
        val text = """
            1. 请识别下图中的染色体结构
            [[IMG:docx_1.png]]
            A. 甲 B. 乙
            答案：A
            2. 第二题
            A. 丙 B. 丁
            答案：B
        """.trimIndent()
        val res = TextQuestionParser.parse(text)
        assertEquals(2, res.questions.size)
        assertTrue(res.questions[0].question.contains("染色体结构"))
        assertEquals(listOf("docx_1.png"), res.questions[0].images)
        assertTrue(res.questions[1].images.isEmpty())
    }

    @Test
    fun parserHandlesImageOnlyLineBetweenQuestions() {
        val text = """
            1. 第一题题干
            A. 甲 B. 乙
            答案：A
            [[IMG:p1_fig.jpg]]
            2. 第二题题干
            A. 丙 B. 丁
            答案：B
        """.trimIndent()
        val res = TextQuestionParser.parse(text)
        assertEquals(2, res.questions.size)
        // 图片行出现在第 1 题与第 2 题之间，归到下一题
        assertEquals(listOf("p1_fig.jpg"), res.questions[1].images)
    }

    @Test
    fun parserStripsMarkerFromStem() {
        val text = """
            1. 如图 [[IMG:a.png]] 所示，下列说法正确的是
            A. 对 B. 错
            答案：A
        """.trimIndent()
        val res = TextQuestionParser.parse(text)
        assertEquals(1, res.questions.size)
        assertEquals(listOf("a.png"), res.questions[0].images)
        assertTrue(res.questions[0].question.none { it == '[' })
    }
}
