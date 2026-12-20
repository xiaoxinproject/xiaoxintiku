package com.example.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeepSeekBalanceClientTest {

    @Test
    fun isDeepSeekOfficialEndpoint_matchesOfficialDomainOnly() {
        assertTrue(DeepSeekBalanceClient.isDeepSeekOfficialEndpoint("https://api.deepseek.com"))
        assertTrue(DeepSeekBalanceClient.isDeepSeekOfficialEndpoint("https://api.deepseek.com/v1"))
        assertFalse(DeepSeekBalanceClient.isDeepSeekOfficialEndpoint("https://api.openai.com/v1"))
    }

    @Test
    fun parseBalanceJson_readsCurrencyInfos() {
        val json = """
            {
              "is_available": true,
              "balance_infos": [
                {
                  "currency": "CNY",
                  "total_balance": "12.50",
                  "granted_balance": "2.00",
                  "topped_up_balance": "10.50"
                }
              ]
            }
        """.trimIndent()
        val info = DeepSeekBalanceClient.parseBalanceJson(json)!!
        assertTrue(info.isAvailable)
        val cny = info.primaryBalance()!!
        assertEquals("CNY", cny.currency)
        assertEquals(12.50, cny.totalBalance, 1e-6)
        assertEquals(2.00, cny.grantedBalance, 1e-6)
        assertEquals(10.50, cny.toppedUpBalance, 1e-6)
    }

    @Test
    fun reconcileCost_computesDropAndDeviation() {
        val rec = DeepSeekBalanceClient.reconcileCost(
            beforeBalance = 10.00,
            afterBalance = 9.88,
            localEstimatedCost = 0.10,
        )
        assertEquals(0.12, rec.officialDrop, 1e-6)
        assertEquals(0.02, rec.diff, 1e-6)
        assertEquals(20.0, rec.deviationPercent!!, 1e-4)
    }

    @Test
    fun openAiReasoningDelta_extractsReasoningContent() {
        val frame = """{"choices":[{"delta":{"reasoning_content":"先分析题干","content":""}}]}"""
        assertEquals("先分析题干", SseParser.openAiReasoningDelta(frame))
        assertEquals("", SseParser.openAiDelta(frame))
    }

    @Test
    fun buildCacheFriendlySystemPrompt_preservesStablePrefix() {
        val prompt = DeepSeekBalanceClient.buildCacheFriendlySystemPrompt(
            staticPrefix = "你是专业题库助教。",
            taskSpecificRules = "请输出 JSON。",
        )
        assertTrue(prompt.startsWith("你是专业题库助教。"))
        assertTrue(prompt.endsWith("请输出 JSON。"))
    }
}
