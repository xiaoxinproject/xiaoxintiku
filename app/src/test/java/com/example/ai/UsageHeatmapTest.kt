package com.example.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class UsageHeatmapTest {

    private fun millis(y: Int, m: Int, d: Int, hour: Int = 12): Long {
        val cal = Calendar.getInstance()
        cal.set(y, m - 1, d, hour, 0, 0)
        cal.set(Calendar.MILLISECOND, 0)
        return cal.timeInMillis
    }

    @Test
    fun byDayAggregatesCallsAndCost() {
        val price = CostCalculator.Price(inputMissPerMillion = 2.0, inputHitPerMillion = 0.5, outputPerMillion = 8.0)
        val records = listOf(
            AiUsageRecord(timestamp = millis(2026, 12, 16, 9), promptTokens = 1000, completionTokens = 500),
            AiUsageRecord(timestamp = millis(2026, 12, 16, 10), promptTokens = 2000, completionTokens = 1000),
            AiUsageRecord(timestamp = millis(2026, 12, 15, 9), promptTokens = 100, completionTokens = 50),
        )
        val byDay = UsageHeatmap.byDay(records, price)
        val d16 = byDay["2026-12-16"]!!
        assertEquals(2, d16.calls)
        assertEquals(3000, d16.promptTokens)
        assertEquals(1500, d16.completionTokens)
        assertTrue(d16.estimatedYuan > 0.0)
        assertEquals(1, byDay["2026-12-15"]!!.calls)
    }

    @Test
    fun buildProducesWeekRowsAndMarksFuture() {
        val now = millis(2026, 12, 16, 12) // 周三
        val rows = UsageHeatmap.build(
            records = listOf(AiUsageRecord(timestamp = millis(2026, 12, 16, 9), promptTokens = 10, completionTokens = 5)),
            weeks = 4,
            now = now,
        )
        assertEquals(4, rows.size)
        assertTrue(rows.all { it.size == 7 })
        val flat = rows.flatten()
        val today = flat.firstOrNull { it.dateKey == "2026-12-16" }
        assertEquals(1, today?.calls)
        assertTrue(today?.inFuture == false)
        // 本周日一定在未来
        assertTrue(flat.any { it.inFuture })
    }

    @Test
    fun buildCarriesCalendarFieldsAcrossYearBoundary() {
        // 站在 2027-01-02 看近 4 周：格子应覆盖 2026-12，且年月日字段与 dateKey 一致
        val now = millis(2027, 1, 2, 12) // 周六
        val rows = UsageHeatmap.build(records = emptyList(), weeks = 4, now = now)
        val flat = rows.flatten()
        flat.forEach { cell ->
            val parts = cell.dateKey.split("-")
            assertEquals(parts[0].toInt(), cell.year)
            assertEquals(parts[1].toInt(), cell.month)
            assertEquals(parts[2].toInt(), cell.dayOfMonth)
        }
        assertTrue(flat.any { it.year == 2026 && it.month == 12 })
        assertTrue(flat.any { it.year == 2027 && it.month == 1 })
    }

    @Test
    fun byDayAcceptsPerRecordPriceResolver() {
        val records = listOf(
            AiUsageRecord(timestamp = millis(2026, 12, 16, 9), providerName = "贵模型", promptTokens = 1_000_000, completionTokens = 0),
        )
        val expensive = CostCalculator.Price(inputMissPerMillion = 100.0, inputHitPerMillion = 0.0, outputPerMillion = 0.0)
        val byDay = UsageHeatmap.byDay(records, priceOf = { expensive })
        assertEquals(100.0, byDay["2026-12-16"]!!.estimatedYuan, 1e-6)
    }

    @Test
    fun intensityLevels() {
        assertEquals(0, UsageHeatmap.intensity(0))
        assertEquals(1, UsageHeatmap.intensity(1))
        assertEquals(2, UsageHeatmap.intensity(3))
        assertEquals(3, UsageHeatmap.intensity(4))
    }
}
