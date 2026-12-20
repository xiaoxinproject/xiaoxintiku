package com.example.ai

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * AI 用量的按天聚合与热力图数据（纯 Kotlin，可在 JVM 单测中运行）。
 *
 * 数据来源为 [AiUsageStore] 的 [AiUsageRecord]（每次调用记录时间戳、token 与估算费用）。
 */
object UsageHeatmap {

    data class DayUsage(
        val dateKey: String,
        val calls: Int = 0,
        val promptTokens: Int = 0,
        val completionTokens: Int = 0,
        val cachedTokens: Int = 0,
        val estimatedYuan: Double = 0.0,
    )

    /** 某个格子（一天）的热力图数据。 */
    data class Cell(
        val dateKey: String,
        val calls: Int,
        val promptTokens: Int,
        val completionTokens: Int,
        val estimatedYuan: Double,
        val inFuture: Boolean,
        val dayOfMonth: Int,
        /** 公历月份（1~12），与日历对应展示用 */
        val month: Int = 1,
        /** 公历年份（如 2026），跨年热力图按月/年标注用 */
        val year: Int = 1970,
    )

    fun byDay(
        records: List<AiUsageRecord>,
        price: CostCalculator.Price = CostCalculator.Price(),
        priceOf: ((AiUsageRecord) -> CostCalculator.Price)? = null,
    ): Map<String, DayUsage> {
        val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val map = HashMap<String, DayUsage>()
        for (r in records) {
            val key = fmt.format(Date(r.timestamp))
            val prev = map[key] ?: DayUsage(key)
            val yuan = if (priceOf != null) CostCalculator.estimateYuan(r, priceOf(r))
            else CostCalculator.estimateYuan(r, price)
            map[key] = prev.copy(
                calls = prev.calls + 1,
                promptTokens = prev.promptTokens + r.promptTokens,
                completionTokens = prev.completionTokens + r.completionTokens,
                cachedTokens = prev.cachedTokens + r.cachedTokens,
                estimatedYuan = prev.estimatedYuan + yuan,
            )
        }
        return map
    }

    /**
     * 生成最近 [weeks] 周的每日热力图矩阵：外层为周（周一为起始），内层为 7 天。
     * 最后一行的最后一个格子是本周日（未来日期标记 inFuture）。
     */
    fun build(
        records: List<AiUsageRecord>,
        weeks: Int = 4,
        price: CostCalculator.Price = CostCalculator.Price(),
        now: Long = System.currentTimeMillis(),
        priceOf: ((AiUsageRecord) -> CostCalculator.Price)? = null,
    ): List<List<Cell>> {
        val safeWeeks = weeks.coerceIn(2, 26)
        val byDay = byDay(records, price, priceOf)
        val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val cal = Calendar.getInstance()
        cal.timeInMillis = now
        cal.set(Calendar.HOUR_OF_DAY, 0)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        val dayOfWeek = cal.get(Calendar.DAY_OF_WEEK)
        val offsetToMonday = if (dayOfWeek == Calendar.SUNDAY) 6 else dayOfWeek - Calendar.MONDAY
        cal.add(Calendar.DAY_OF_YEAR, -offsetToMonday)

        val start = cal.clone() as Calendar
        start.add(Calendar.DAY_OF_YEAR, -7 * (safeWeeks - 1))

        val rows = mutableListOf<List<Cell>>()
        val cursor = start.clone() as Calendar
        for (w in 0 until safeWeeks) {
            val row = mutableListOf<Cell>()
            for (d in 0 until 7) {
                val date = cursor.time
                val key = fmt.format(date)
                val usage = byDay[key]
                row.add(
                    Cell(
                        dateKey = key,
                        calls = usage?.calls ?: 0,
                        promptTokens = usage?.promptTokens ?: 0,
                        completionTokens = usage?.completionTokens ?: 0,
                        estimatedYuan = usage?.estimatedYuan ?: 0.0,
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

    /** 把热力图格子的调用次数映射为 0~3 的强度等级（用于着色）。 */
    fun intensity(calls: Int): Int = when {
        calls <= 0 -> 0
        calls == 1 -> 1
        calls <= 3 -> 2
        else -> 3
    }
}
