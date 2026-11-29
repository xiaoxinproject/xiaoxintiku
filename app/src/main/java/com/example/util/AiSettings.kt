package com.example.util

import android.content.Context

/**
 * 一次 AI 调用所需的完整配置快照。
 *
 * 由 [AiProviderConfig] 投影而来，去掉了 id/name 等仅用于 UI 的字段，
 * 让 [AiApiClient] 只关心「用什么协议、打到哪个地址、带什么密钥」。
 */
data class AiModelConfig(
    val protocol: AiProtocol,
    val modelName: String,
    val apiKey: String,
    val baseUrl: String = ""
) {
    /** 展示用名称，日志与错误提示里需要 */
    var providerName: String = ""
        internal set
}

/**
 * AI 设置的读写入口。
 *
 * 现在只是 [ProviderRepository] 之上的一层便捷封装：
 * 服务商列表由用户维护，这里负责取出「当前激活的那一个」并投影成 [AiModelConfig]。
 */
object AiSettings {

    /** 当前激活的服务商原始配置 */
    fun getActiveProvider(context: Context): AiProviderConfig =
        ProviderRepository.getActive(context)

    /** 供 UI 展示的全部服务商 */
    fun getAllProviders(context: Context): List<AiProviderConfig> =
        ProviderRepository.getAll(context)

    fun setActiveProvider(context: Context, id: String) =
        ProviderRepository.setActiveId(context, id)

    /**
     * 组装当前应使用的调用配置。
     * Gemini 未填 Key 时回落到 BuildConfig 内置密钥（保持旧行为）。
     */
    fun getFullConfig(context: Context): AiModelConfig {
        val provider = getActiveProvider(context)
        val key = when {
            provider.apiKey.isNotBlank() -> provider.apiKey
            provider.protocol == AiProtocol.GEMINI -> com.example.BuildConfig.GEMINI_API_KEY
            else -> ""
        }
        return AiModelConfig(
            protocol = provider.protocol,
            modelName = provider.model,
            apiKey = key,
            baseUrl = provider.effectiveBaseUrl
        ).also { it.providerName = provider.name }
    }

    /**
     * 按指定服务商组装配置（用于「测试连通性」时验证尚未保存的编辑内容）。
     */
    fun buildConfig(provider: AiProviderConfig): AiModelConfig {
        val key = when {
            provider.apiKey.isNotBlank() -> provider.apiKey
            provider.protocol == AiProtocol.GEMINI -> com.example.BuildConfig.GEMINI_API_KEY
            else -> ""
        }
        return AiModelConfig(
            protocol = provider.protocol,
            modelName = provider.model,
            apiKey = key,
            baseUrl = provider.effectiveBaseUrl
        ).also { it.providerName = provider.name }
    }
}