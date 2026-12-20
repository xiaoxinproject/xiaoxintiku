package com.example.ai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.math.abs

data class DeepSeekCurrencyBalance(
    val currency: String,
    val totalBalance: Double,
    val grantedBalance: Double,
    val toppedUpBalance: Double,
)

data class DeepSeekBalanceInfo(
    val isAvailable: Boolean,
    val balances: List<DeepSeekCurrencyBalance>,
) {
    /** 优先返回 CNY 余额；不存在时返回第一个币种。 */
    fun primaryBalance(preferredCurrency: String = "CNY"): DeepSeekCurrencyBalance? =
        balances.firstOrNull { it.currency.equals(preferredCurrency, ignoreCase = true) }
            ?: balances.firstOrNull()
}

data class CostReconciliation(
    val currency: String,
    val officialDrop: Double,
    val localEstimatedCost: Double,
    val diff: Double,
    val deviationPercent: Double?,
)

/**
 * DeepSeek 官方余额查询与「官方账单下降量 vs 本地 token 估算」核对工具，
 * 同时提供固定系统前缀构造辅助以提升前缀缓存命中率。
 */
object DeepSeekBalanceClient {

    private const val OFFICIAL_BALANCE_URL = "https://api.deepseek.com/user/balance"

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    /** 判断配置 Base URL 是否指向 DeepSeek 官方 API。 */
    fun isDeepSeekOfficialEndpoint(baseUrl: String): Boolean {
        val normalized = baseUrl.trim().lowercase()
        return normalized.contains("api.deepseek.com")
    }

    /** 解析 DeepSeek `/user/balance` 响应 JSON（纯逻辑，便于 JVM 单元测试）。 */
    fun parseBalanceJson(json: String): DeepSeekBalanceInfo? {
        return runCatching {
            val obj = JSONObject(json)
            val available = obj.optBoolean("is_available", false)
            val arr = obj.optJSONArray("balance_infos") ?: return DeepSeekBalanceInfo(available, emptyList())
            val list = mutableListOf<DeepSeekCurrencyBalance>()
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                val currency = item.optString("currency", "").trim()
                val total = item.optString("total_balance", "").toDoubleOrNull()
                    ?: item.optDouble("total_balance", 0.0)
                val granted = item.optString("granted_balance", "").toDoubleOrNull()
                    ?: item.optDouble("granted_balance", 0.0)
                val toppedUp = item.optString("topped_up_balance", "").toDoubleOrNull()
                    ?: item.optDouble("topped_up_balance", 0.0)
                if (currency.isNotEmpty()) {
                    list.add(
                        DeepSeekCurrencyBalance(
                            currency = currency,
                            totalBalance = total,
                            grantedBalance = granted,
                            toppedUpBalance = toppedUp,
                        )
                    )
                }
            }
            DeepSeekBalanceInfo(isAvailable = available, balances = list)
        }.getOrNull()
    }

    /** 对比官方余额下降量与本地 token 估算费用。 */
    fun reconcileCost(
        beforeBalance: Double,
        afterBalance: Double,
        localEstimatedCost: Double,
        currency: String = "CNY",
    ): CostReconciliation {
        val drop = (beforeBalance - afterBalance).coerceAtLeast(0.0)
        val diff = drop - localEstimatedCost
        val pct = if (localEstimatedCost > 1e-9) (abs(diff) / localEstimatedCost) * 100.0 else null
        return CostReconciliation(
            currency = currency,
            officialDrop = drop,
            localEstimatedCost = localEstimatedCost,
            diff = diff,
            deviationPercent = pct,
        )
    }

    /**
     * 固定静态系统前缀（不含时间戳/动态题号等易变内容），再拼接任务专属规则，
     * 以提高 DeepSeek / OpenAI 等平台的 Prompt Prefix Caching 命中率。
     */
    fun buildCacheFriendlySystemPrompt(
        staticPrefix: String,
        taskSpecificRules: String = "",
    ): String {
        val prefix = staticPrefix.trim()
        val extra = taskSpecificRules.trim()
        return when {
            prefix.isEmpty() -> extra
            extra.isEmpty() -> prefix
            else -> "$prefix\n\n$extra"
        }
    }

    /** 查询 DeepSeek 官方账户余额。 */
    suspend fun fetchBalance(apiKey: String): Result<DeepSeekBalanceInfo> = withContext(Dispatchers.IO) {
        val key = apiKey.trim()
        if (key.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("API Key 不能为空"))
        }
        val request = Request.Builder()
            .url(OFFICIAL_BALANCE_URL)
            .header("Authorization", "Bearer $key")
            .header("Accept", "application/json")
            .get()
            .build()
        try {
            client.newCall(request).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(IOException("余额查询失败 (${resp.code}): ${resp.message}"))
                }
                val parsed = parseBalanceJson(body)
                    ?: return@withContext Result.failure(IOException("余额响应解析失败"))
                Result.success(parsed)
            }
        } catch (e: Exception) {
            Result.failure(IOException("余额查询网络异常：${e.message ?: "请检查网络"}", e))
        }
    }
}
