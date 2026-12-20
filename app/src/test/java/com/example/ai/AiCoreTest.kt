package com.example.ai

import com.example.model.QuizQuestion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AiCoreTest {

    // ===== TextChunker =====

    @Test
    fun chunker_shortTextSingleChunk() {
        assertEquals(listOf("hello"), TextChunker.split("hello", 6000))
        assertTrue(TextChunker.split("   ").isEmpty())
    }

    @Test
    fun chunker_splitsAtQuestionBoundary() {
        val q1 = "1. 第一题\nA. 甲\nB. 乙\n答案：A\n" + "x".repeat(300)
        val q2 = "2. 第二题\nA. 丙\nB. 丁\n答案：B\n" + "y".repeat(300)
        val chunks = TextChunker.split(q1 + "\n" + q2, maxChars = 500)
        assertEquals(2, chunks.size)
        assertTrue(chunks[0].contains("第一题"))
        assertTrue(chunks[1].contains("第二题"))
    }

    // ===== SseParser =====

    @Test
    fun sse_parsesOpenAiDelta() {
        val frame = """{"choices":[{"delta":{"content":"你好"}}]}"""
        assertEquals("你好", SseParser.openAiDelta(frame))
        assertEquals("""{"a":1}""", SseParser.dataOf("data: {\"a\":1}"))
        assertEquals(null, SseParser.dataOf("event: ping"))
        assertEquals(null, SseParser.dataOf("data: [DONE]")?.takeIf { it != "[DONE]" })
    }

    @Test
    fun sse_parsesGeminiDelta() {
        val frame = """{"candidates":[{"content":{"parts":[{"text":" A"},{"text":"B"}]}}]}"""
        assertEquals(" AB", SseParser.geminiDelta(frame))
    }

    @Test
    fun sse_estimateTokens() {
        assertTrue(SseParser.estimateTokens("你好世界") == 4)
        assertTrue(SseParser.estimateTokens("") == 0)
        assertTrue(SseParser.estimateTokens("hello world") in 2..4)
    }

    // ===== UsageParser =====

    @Test
    fun usage_parsesOpenAiAndGemini() {
        val openAi = """{"usage":{"prompt_tokens":100,"completion_tokens":50,"prompt_tokens_details":{"cached_tokens":20}}}"""
        val t1 = UsageParser.fromOpenAiResponse(openAi)!!
        assertEquals(100, t1.first)
        assertEquals(50, t1.second)
        assertEquals(20, t1.third)

        val gemini = """{"usageMetadata":{"promptTokenCount":80,"candidatesTokenCount":30,"cachedContentTokenCount":10}}"""
        val t2 = UsageParser.fromGeminiResponse(gemini)!!
        assertEquals(80, t2.first)
        assertEquals(30, t2.second)
        assertEquals(10, t2.third)
    }

    // ===== CostCalculator =====

    @Test
    fun cost_estimationWithCacheAndOutput() {
        val price = CostCalculator.Price(inputMissPerMillion = 2.0, inputHitPerMillion = 0.5, outputPerMillion = 8.0)
        val record = AiUsageRecord(promptTokens = 1_000_000, completionTokens = 500_000, cachedTokens = 200_000)
        // miss 800k*2/1M=1.6; hit 200k*0.5/1M=0.1; output 500k*8/1M=4.0 → 5.7
        assertEquals(5.7, CostCalculator.estimateYuan(record, price), 1e-6)
        val summary = CostCalculator.summarize(listOf(record, AiUsageRecord()), price)
        assertEquals(2, summary.calls)
        assertEquals(1_000_000, summary.promptTokens)
        assertEquals(0.2, summary.hitRate, 1e-6)
    }

    // ===== QuizGenerationService helpers =====

    @Test
    fun missingInfoDetectsIncompleteQuestions() {
        val noAnswer = QuizQuestion(question = "Q", options = listOf("A", "B"), correctOptionIndex = -1, explanation = "")
        val ok = QuizQuestion(question = "Q", options = listOf("A", "B"), correctOptionIndex = 0, explanation = "解析")
        val fillNoAns = QuizQuestion(question = "Q ___", type = "FILL_IN_THE_BLANK", correctAnswers = emptyList(), explanation = "x")
        assertTrue(QuizGenerationService.isMissingInfo(noAnswer))
        assertTrue(!QuizGenerationService.isMissingInfo(ok))
        assertTrue(QuizGenerationService.isMissingInfo(fillNoAns))
    }
}
