package com.example.ai

import android.content.Context
import com.example.util.AiProviderConfig
import com.example.util.ProviderRepository

/**
 * 模型单价解析：单价在「API 配置（服务商编辑）界面」由用户手动输入，
 * 保存于 [AiProviderConfig] 的三个可选字段；未填写时回退到全局默认单价
 * （[AiBehaviorSettings.getPrice]，再兜底 [CostCalculator.Price] 内置默认值）。
 *
 * 估算时按用量记录里的 `providerName` 匹配对应服务商单价，
 * 找不到时使用当前激活服务商的单价，再兜底全局默认。
 */
object AiPricing {

    /** 某个服务商的单价；三个字段都未填写时返回 null（表示未自定义）。 */
    fun priceOf(provider: AiProviderConfig?): CostCalculator.Price? {
        val p = provider ?: return null
        if (p.priceInputMissPerMillion == null &&
            p.priceInputHitPerMillion == null &&
            p.priceOutputPerMillion == null
        ) return null
        val defaults = CostCalculator.Price()
        return CostCalculator.Price(
            inputMissPerMillion = p.priceInputMissPerMillion ?: defaults.inputMissPerMillion,
            inputHitPerMillion = p.priceInputHitPerMillion ?: defaults.inputHitPerMillion,
            outputPerMillion = p.priceOutputPerMillion ?: defaults.outputPerMillion,
        )
    }

    /** 某服务商生效单价（自定义优先，否则全局默认）。 */
    fun effectivePrice(context: Context, provider: AiProviderConfig?): CostCalculator.Price =
        priceOf(provider) ?: AiBehaviorSettings.getPrice(context)

    /** 按服务商名匹配的单条记录计价器，用于统计页与热力图估算。 */
    fun resolver(context: Context): (AiUsageRecord) -> CostCalculator.Price {
        val fallback = AiBehaviorSettings.getPrice(context)
        val all = ProviderRepository.getAll(context)
        val active = ProviderRepository.getActive(context)
        val byName = all.associate { it.name to (priceOf(it) ?: fallback) }
        val activePrice = priceOf(active) ?: fallback
        return { record -> byName[record.providerName] ?: activePrice }
    }
}
