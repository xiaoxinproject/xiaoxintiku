package com.example.util

import com.example.data.QuizAttempt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class StudyStatsTest {

    private fun attempt(ts: Long, score: Int = 8, total: Int = 10, duration: Long = 120) =
        QuizAttempt(
            documentId = 1, quizTitle = "t", score = score, totalQuestions = total,
            answersJson = "{}", completedAt = ts, durationSeconds = duration
        )

    private fun millis(y: Int, m: Int, d: Int, hour: Int = 12): Long {
        val cal = Calendar.getInstance()
        cal.set(y, m - 1, d, hour, 0, 0)
        cal.set(Calendar.MILLISECOND, 0)
        return cal.timeInMillis
    }

    @Test
    fun totalSummary_sumsQuestionsAndSeconds() {
        val attempts = listOf(
            attempt(millis(2026, 12, 1), total = 10, duration = 100),
            attempt(millis(2026, 12, 2), total = 5, duration = 50),
        )
        val total = StudyStats.totalSummary(attempts)
        assertEquals(2, total.attempts)
        assertEquals(15, total.questions)
        assertEquals(150, total.seconds)
    }

    @Test
    fun todaySummary_onlyCountsToday() {
        val now = millis(2026, 12, 16, 10)
        val today = millis(2026, 12, 16, 9)
        val yesterday = millis(2026, 12, 15, 20)
        val summary = StudyStats.todaySummary(listOf(attempt(today, total = 7), attempt(yesterday, total = 3)), now)
        assertEquals(1, summary.attempts)
        assertEquals(7, summary.questions)
    }

    @Test
    fun heatmap_shapeAndCellValues() {
        val now = millis(2026, 12, 16, 12) // 周三
        val today = millis(2026, 12, 16, 9)
        val rows = StudyStats.heatmap(listOf(attempt(today, total = 8)), weeks = 8, now = now)
        assertEquals(8, rows.size)
        assertTrue(rows.all { it.size == 7 })
        // 最后一个格子的日期应是包含今天的本周内
        val lastRow = rows.last()
        val todayKey = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date(now))
        val todayCell = lastRow.firstOrNull { it.dateKey == todayKey }
        assertEquals(1, todayCell?.attempts)
        assertTrue(lastRow.any { it.inFuture })
    }

    @Test
    fun heatmap_calendarFieldsMatchDateKeyAcrossYearBoundary() {
        // 站在 2027 年 1 月看 8 周热力图：必须能正确覆盖 2026 年 12 月的日期
        val now = millis(2027, 1, 2, 12) // 周六
        val rows = StudyStats.heatmap(emptyList(), weeks = 8, now = now)
        val flat = rows.flatten()
        // 每一格的 year/month/dayOfMonth 都要与其 dateKey 完全对应（含跨年、跨月）
        flat.forEach { cell ->
            val parts = cell.dateKey.split("-")
            assertEquals(parts[0].toInt(), cell.year)
            assertEquals(parts[1].toInt(), cell.month)
            assertEquals(parts[2].toInt(), cell.dayOfMonth)
        }
        // 必须包含 2026-12 的格子（跨年）
        assertTrue(flat.any { it.year == 2026 && it.month == 12 })
        // 每一行都从周一开始，且一周 7 天连续
        assertEquals(8, rows.size)
        rows.forEach { row ->
            assertEquals(7, row.size)
            row.zipWithNext().forEach { (a, b) ->
                assertTrue(a.dateKey < b.dateKey)
            }
        }
    }

    @Test
    fun heatmap_calendarFieldsCorrectInFutureMonth() {
        // 把 now 设到 2028 年 3 月（未来年份），热力图仍按该时间点对应的日历计算
        val now = millis(2028, 3, 15, 9) // 周三
        val rows = StudyStats.heatmap(emptyList(), weeks = 4, now = now)
        val flat = rows.flatten()
        flat.forEach { cell ->
            val parts = cell.dateKey.split("-")
            assertEquals(parts[0].toInt(), cell.year)
            assertEquals(parts[1].toInt(), cell.month)
            assertEquals(parts[2].toInt(), cell.dayOfMonth)
        }
        assertTrue(flat.any { it.year == 2028 && it.month == 3 && it.dayOfMonth == 15 })
    }

    @Test
    fun streak_countsConsecutiveDaysIncludingYesterdayIfTodayEmpty() {
        val now = millis(2026, 12, 16, 10)
        val attempts = listOf(
            attempt(millis(2026, 12, 16, 9)),
            attempt(millis(2026, 12, 15, 9)),
            attempt(millis(2026, 12, 14, 9)),
            attempt(millis(2026, 12, 12, 9)), // 断档
        )
        assertEquals(3, StudyStats.currentStreak(attempts, now))
        // 今天没记录，从昨天开始数：15、14 两天
        val attempts2 = listOf(
            attempt(millis(2026, 12, 15, 9)),
            attempt(millis(2026, 12, 14, 9)),
        )
        assertEquals(2, StudyStats.currentStreak(attempts2, now))
    }

    @Test
    fun formatDuration_humanReadable() {
        assertEquals("0 分钟", StudyStats.formatDuration(0))
        assertEquals("2 分钟", StudyStats.formatDuration(120))
        assertEquals("1 小时", StudyStats.formatDuration(3600))
        assertEquals("1 小时 5 分钟", StudyStats.formatDuration(3900))
    }
}
