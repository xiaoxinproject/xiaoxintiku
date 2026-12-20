package com.example.util

import com.example.data.QuizAttempt
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * 学习统计的纯计算工具（不依赖 Android，可在 JVM 单测中运行）。
 *
 * 提供：
 * - 按天聚合每日刷题数（用于 8/16/32 周热力图）
 * - 累计/今日刷题数与刷题时长
 * - 连续打卡天数
 */
object StudyStats {

    data class DayCount(
        val dateKey: String, // yyyy-MM-dd
        val attempts: Int,
        val questions: Int,
        val seconds: Long,
    )

    /** 按「本地日」聚合，返回 dateKey -> DayCount。 */
    fun byDay(attempts: List<QuizAttempt>): Map<String, DayCount> {
        val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val map = HashMap<String, DayCount>()
        for (a in attempts) {
            val key = fmt.format(Date(a.completedAt))
            val prev = map[key]
            map[key] = DayCount(
                dateKey = key,
                attempts = (prev?.attempts ?: 0) + 1,
                questions = (prev?.questions ?: 0) + a.totalQuestions,
                seconds = (prev?.seconds ?: 0L) + a.durationSeconds,
            )
        }
        return map
    }

    /** 今日完成次数与题数（按本地日）。 */
    fun todaySummary(attempts: List<QuizAttempt>, now: Long = System.currentTimeMillis()): DayCount {
        val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val todayKey = fmt.format(Date(now))
        return byDay(attempts)[todayKey]
            ?: DayCount(todayKey, 0, 0, 0L)
    }

    /** 累计刷题数（题次）与累计时长（秒）。 */
    fun totalSummary(attempts: List<QuizAttempt>): DayCount {
        return DayCount(
            dateKey = "total",
            attempts = attempts.size,
            questions = attempts.sumOf { it.totalQuestions },
            seconds = attempts.sumOf { it.durationSeconds },
        )
    }

    /**
     * 生成最近 [weeks] 周、按周排列的每日完成次数矩阵（每行 7 天，周一为起点，最后一格为今天）。
     * 返回值为 List（周） -> List（天，DailyCell）。
     */
    data class DailyCell(
        val dateKey: String,
        val attempts: Int,
        val seconds: Long,
        val inFuture: Boolean,
        val dayOfMonth: Int,
        /** 公历月份（1~12），与日历对应展示用 */
        val month: Int = 1,
        /** 公历年份（如 2026），跨年热力图按月/年标注用 */
        val year: Int = 1970,
    )

    fun heatmap(
        attempts: List<QuizAttempt>,
        weeks: Int = 16,
        now: Long = System.currentTimeMillis(),
    ): List<List<DailyCell>> {
        val safeWeeks = weeks.coerceIn(4, 32)
        val byDay = byDay(attempts)
        val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val cal = Calendar.getInstance()
        cal.timeInMillis = now
        // 归零到当天 00:00
        cal.set(Calendar.HOUR_OF_DAY, 0)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        // 对齐到本周周一
        val dayOfWeek = cal.get(Calendar.DAY_OF_WEEK) // Sunday=1
        val offsetToMonday = if (dayOfWeek == Calendar.SUNDAY) 6 else dayOfWeek - Calendar.MONDAY
        cal.add(Calendar.DAY_OF_YEAR, -offsetToMonday)

        // 这一行是本周，向前推 weeks-1 周得到开始日
        val start = cal.clone() as Calendar
        start.add(Calendar.DAY_OF_YEAR, -7 * (safeWeeks - 1))

        val rows = mutableListOf<List<DailyCell>>()
        val cursor = start.clone() as Calendar
        for (w in 0 until safeWeeks) {
            val row = mutableListOf<DailyCell>()
            for (d in 0 until 7) {
                val date = cursor.time
                val key = fmt.format(date)
                val cell = byDay[key]
                row.add(
                    DailyCell(
                        dateKey = key,
                        attempts = cell?.attempts ?: 0,
                        seconds = cell?.seconds ?: 0L,
                        inFuture = date.after(Date(now)),
                        dayOfMonth = cursor.get(Calendar.DAY_OF_MONTH),
                        month = cursor.get(Calendar.MONTH) + 1,
                        year = cursor.get(Calendar.YEAR),
                    )
                )
                cursor.add(Calendar.DAY_OF_YEAR, 1)
            }
            rows.add(row)
        }
        return rows
    }

    /** 连续打卡天数（从今天或昨天往前数，某天有记录即算打卡）。 */
    fun currentStreak(attempts: List<QuizAttempt>, now: Long = System.currentTimeMillis()): Int {
        val byDay = byDay(attempts)
        val cal = Calendar.getInstance()
        cal.timeInMillis = now
        val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        var streak = 0
        // 如果今天没有记录，从昨天开始数
        if (byDay[fmt.format(cal.time)] == null) {
            cal.add(Calendar.DAY_OF_YEAR, -1)
        }
        while (byDay[fmt.format(cal.time)] != null) {
            streak++
            cal.add(Calendar.DAY_OF_YEAR, -1)
        }
        return streak
    }

    /** 把秒数格式化为「X 小时 Y 分钟」或「Y 分钟」。 */
    fun formatDuration(seconds: Long): String {
        if (seconds <= 0) return "0 分钟"
        val minutes = seconds / 60
        if (minutes < 60) {
            return if (minutes <= 0) "不足 1 分钟" else "$minutes 分钟"
        }
        val hours = minutes / 60
        val remainMin = minutes % 60
        return if (remainMin == 0L) "$hours 小时" else "$hours 小时 $remainMin 分钟"
    }
}
