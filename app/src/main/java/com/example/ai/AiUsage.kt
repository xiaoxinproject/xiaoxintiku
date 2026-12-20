package com.example.ai

import com.squareup.moshi.JsonClass

/**
 * 一次 AI 请求的用量记录。
 */
@JsonClass(generateAdapter = true)
data class AiUsageRecord(
    val timestamp: Long = System.currentTimeMillis(),
    val providerName: String = "",
    val model: String = "",
    val promptTokens: Int = 0,
    val completionTokens: Int = 0,
    val cachedTokens: Int = 0,
    val purpose: String = "",
)

/**
 * 费用估算：按每 100 万 token 的单价计算（人民币元），并区分缓存命中价。
 *
 * 默认单价参考 DeepSeek 峰谷均价，用户可在设置里调整；纯计算可单测。
 */
object CostCalculator {

    data class Price(
        val inputMissPerMillion: Double = 2.0,
        val inputHitPerMillion: Double = 0.5,
        val outputPerMillion: Double = 8.0,
    )

    fun estimateYuan(record: AiUsageRecord, price: Price = Price()): Double {
        val miss = (record.promptTokens - record.cachedTokens).coerceAtLeast(0)
        val hit = record.cachedTokens.coerceAtMost(record.promptTokens).coerceAtLeast(0)
        val inputMissCost = miss / 1_000_000.0 * price.inputMissPerMillion
        val inputHitCost = hit / 1_000_000.0 * price.inputHitPerMillion
        val outputCost = record.completionTokens / 1_000_000.0 * price.outputPerMillion
        return inputMissCost + inputHitCost + outputCost
    }

    /** 按记录取各自单价（不同服务商/模型价格不同时使用）。 */
    fun estimateYuan(record: AiUsageRecord, priceOf: (AiUsageRecord) -> Price): Double =
        estimateYuan(record, priceOf(record))

    fun summarize(records: List<AiUsageRecord>, price: Price = Price()): UsageSummary {
        var prompt = 0
        var completion = 0
        var cached = 0
        var cost = 0.0
        for (r in records) {
            prompt += r.promptTokens
            completion += r.completionTokens
            cached += r.cachedTokens
            cost += estimateYuan(r, price)
        }
        return UsageSummary(records.size, prompt, completion, cached, cost)
    }

    /** 按记录取各自单价汇总（服务商未自定义价格时由调用方回退到默认价）。 */
    fun summarizeBy(records: List<AiUsageRecord>, priceOf: (AiUsageRecord) -> Price): UsageSummary {
        var prompt = 0
        var completion = 0
        var cached = 0
        var cost = 0.0
        for (r in records) {
            prompt += r.promptTokens
            completion += r.completionTokens
            cached += r.cachedTokens
            cost += estimateYuan(r, priceOf(r))
        }
        return UsageSummary(records.size, prompt, completion, cached, cost)
    }

    data class UsageSummary(
        val calls: Int,
        val promptTokens: Int,
        val completionTokens: Int,
        val cachedTokens: Int,
        val estimatedYuan: Double,
    ) {
        val hitRate: Double
            get() = if (promptTokens <= 0) 0.0 else cachedTokens.toDouble() / promptTokens
    }
}

/** 用量存储：按时间倒序保存最近若干条记录。 */
object AiUsageStore {

    private const val PREFS = "ai_usage_prefs"
    private const val KEY_RECORDS = "records_json"
    private const val MAX_RECORDS = 200

    private val moshi = com.squareup.moshi.Moshi.Builder()
        .addLast(com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory())
        .build()
    private val adapter = moshi.adapter<List<AiUsageRecord>>(
        com.squareup.moshi.Types.newParameterizedType(List::class.java, AiUsageRecord::class.java)
    )

    fun getAll(context: android.content.Context): List<AiUsageRecord> {
        val raw = context.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE)
            .getString(KEY_RECORDS, null) ?: return emptyList()
        return runCatching { adapter.fromJson(raw) ?: emptyList() }.getOrDefault(emptyList())
    }

    @Synchronized
    fun add(context: android.content.Context, record: AiUsageRecord) {
        val list = (listOf(record) + getAll(context)).take(MAX_RECORDS)
        context.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE)
            .edit().putString(KEY_RECORDS, adapter.toJson(list)).apply()
    }

    /** 近 N 天的记录。 */
    fun recent(context: android.content.Context, days: Int = 7): List<AiUsageRecord> {
        val cutoff = System.currentTimeMillis() - days * 24L * 3600 * 1000
        return getAll(context).filter { it.timestamp >= cutoff }
    }
}

/**
 * 从 OpenAI 兼容 / Gemini 响应里提取 token 用量。
 * 纯字符串解析，便于单测。
 */
object UsageParser {

    /**
     * 解析 OpenAI 兼容响应中的 usage，返回 (prompt, completion, cached)。
     * 找不到时返回 null。
     */
    fun fromOpenAiResponse(body: String): Triple<Int, Int, Int>? {
        return runCatching {
            val json = org.json.JSONObject(body)
            val usage = json.optJSONObject("usage") ?: return null
            val prompt = usage.optInt("prompt_tokens", 0)
            val completion = usage.optInt("completion_tokens", 0)
            val cached = usage.optJSONObject("prompt_tokens_details")
                ?.takeIf { it.has("cached_tokens") }
                ?.optInt("cached_tokens", 0)
                ?: usage.optInt("prompt_cache_hit_tokens", 0)
            Triple(prompt, completion, cached)
        }.getOrNull()
    }

    /** 解析 Gemini 响应中的 usageMetadata。 */
    fun fromGeminiResponse(body: String): Triple<Int, Int, Int>? {
        return runCatching {
            val json = org.json.JSONObject(body)
            val meta = json.optJSONObject("usageMetadata") ?: return null
            val prompt = meta.optInt("promptTokenCount", 0)
            val completion = meta.optInt("candidatesTokenCount", 0)
            val cached = meta.optInt("cachedContentTokenCount", 0)
            Triple(prompt, completion, cached)
        }.getOrNull()
    }
}
