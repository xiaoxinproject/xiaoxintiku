package com.example.ui.screen

import com.example.data.QuizCodec
import com.example.data.QuizDocument
import com.example.model.QuizQuestion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class QuestionSearchTest {

    private fun doc(id: Int, title: String, questions: List<QuizQuestion>): QuizDocument =
        QuizDocument(
            id = id, title = title, fileName = "", extractedText = "", summary = "",
            questionsJson = QuizCodec.encodeQuestions(questions),
            createdAt = 0L
        )

    @Test
    fun searchMatchesStemOptionsExplanationAndChapter() {
        val docs = listOf(
            doc(1, "药理", listOf(
                QuizQuestion(
                    question = "属于受体阻断药的是", options = listOf("普萘洛尔", "肾上腺素"),
                    correctOptionIndex = 0, explanation = "β受体阻断", chapter = "第一章 总论"
                )
            )),
            doc(2, "病理", listOf(
                QuizQuestion(question = "细胞水肿常见原因", options = listOf("缺氧"), correctOptionIndex = 0)
            ))
        )
        assertEquals(1, QuestionSearch.search(docs, "受体").size)
        assertEquals(1, QuestionSearch.search(docs, "普萘洛尔").size)
        assertEquals(1, QuestionSearch.search(docs, "第一章").size)
        assertEquals(1, QuestionSearch.search(docs, "缺氧").size)
        assertEquals(0, QuestionSearch.search(docs, "不存在的词").size)
        assertTrue(QuestionSearch.search(docs, "  ").isEmpty())
    }

    @Test
    fun searchResultCarriesDocumentAndIndex() {
        val docs = listOf(
            doc(7, "测试库", listOf(
                QuizQuestion(question = "第一题", options = listOf("A")),
                QuizQuestion(question = "第二题 关键词", options = listOf("B")),
            ))
        )
        val hits = QuestionSearch.search(docs, "关键词")
        assertEquals(1, hits.size)
        assertEquals(7, hits[0].documentId)
        assertEquals(1, hits[0].index)
        assertEquals("测试库", hits[0].documentTitle)
    }
}
