package com.example.importer

import com.example.model.QuizQuestion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ImportReportTest {

    private val complete = QuizQuestion(
        question = "Q1", options = listOf("A", "B"), correctOptionIndex = 0,
        explanation = "解析", chapter = "第一章"
    )
    private val missingAnswer = QuizQuestion(
        question = "Q2", options = listOf("A", "B"), correctOptionIndex = -1,
        explanation = "", chapter = "第一章"
    )

    @Test
    fun reportCountsMissingAnswerAndExplanation() {
        val r = ImportReportBuilder.build(listOf(complete, missingAnswer, complete))
        assertEquals(3, r.totalQuestions)
        assertEquals(1, r.missingAnswerCount)
        assertEquals(1, r.missingExplanationCount)
        assertEquals(1, r.chaptersCount)
        assertEquals(2f / 3f, r.answeringRate, 1e-4f)
        assertTrue(r.needAttention)
        assertTrue(r.summary.contains("共 3 题"))
    }

    @Test
    fun reportCompleteQuestionsNoAttention() {
        val r = ImportReportBuilder.build(listOf(complete, complete))
        assertFalse(r.needAttention)
        assertTrue(r.summary.contains("答案完整"))
    }

    @Test
    fun warningsIncludeLowCoverageChapter() {
        val qs = listOf(missingAnswer, missingAnswer.copy(question = "Q3"), missingAnswer.copy(question = "Q4"))
        val warnings = ImportReportBuilder.warnings(qs, listOf("第 1 题未能解析出题干"))
        assertTrue(warnings.any { it.contains("未能解析") })
        assertTrue(warnings.any { it.contains("缺少答案") })
        assertTrue(warnings.any { it.contains("答案表未对齐") })
    }

    @Test
    fun warningsForFillAndMultiTypes() {
        val fill = QuizQuestion(question = "Q ___", type = "FILL_IN_THE_BLANK", correctAnswers = emptyList())
        val multi = QuizQuestion(
            question = "Q", type = "MULTIPLE_CHOICE", options = listOf("A", "B"),
            correctOptionIndices = emptyList()
        )
        assertTrue(ImportReportBuilder.missingAnswer(fill))
        assertTrue(ImportReportBuilder.missingAnswer(multi))
        assertFalse(
            ImportReportBuilder.missingAnswer(
                QuizQuestion(question = "Q ___", type = "FILL_IN_THE_BLANK", correctAnswers = listOf("答案"))
            )
        )
    }
}
