package com.example.data

import android.content.Context
import android.content.SharedPreferences

data class AiConfig(
    val provider: String,
    val apiKey: String,
    val model: String,
    val baseUrl: String
)

class SettingsRepository(context: Context) {
    private val prefs: SharedPreferences = context.getSharedPreferences("docuquiz_ai_settings", Context.MODE_PRIVATE)

    companion object {
        private const val KEY_PROVIDER = "selected_provider"
        private const val DEFAULT_PROVIDER = "Gemini"

        // Default values per provider
        private const val GEMINI_DEFAULT_MODEL = "gemini-1.5-flash"
        private const val GEMINI_DEFAULT_URL = "https://generativelanguage.googleapis.com"

        private const val DEEPSEEK_DEFAULT_MODEL = "deepseek-v4-flash"
        private const val DEEPSEEK_DEFAULT_URL = "https://api.deepseek.com"

        private const val QWEN_DEFAULT_MODEL = "qwen-3.7"
        private const val QWEN_DEFAULT_URL = "https://dashscope.aliyuncs.com/compatible-mode/v1"
    }

    fun getSelectedProvider(): String {
        return prefs.getString(KEY_PROVIDER, DEFAULT_PROVIDER) ?: DEFAULT_PROVIDER
    }

    fun setSelectedProvider(provider: String) {
        prefs.edit().putString(KEY_PROVIDER, provider).apply()
    }

    fun getApiKey(provider: String): String {
        return prefs.getString("${provider}_api_key", "") ?: ""
    }

    fun setApiKey(provider: String, apiKey: String) {
        prefs.edit().putString("${provider}_api_key", apiKey.trim()).apply()
    }

    fun getModel(provider: String): String {
        val defaultModel = when (provider) {
            "Gemini" -> GEMINI_DEFAULT_MODEL
            "DeepSeek" -> DEEPSEEK_DEFAULT_MODEL
            "Qwen" -> QWEN_DEFAULT_MODEL
            else -> ""
        }
        return prefs.getString("${provider}_model", defaultModel) ?: defaultModel
    }

    fun setModel(provider: String, model: String) {
        prefs.edit().putString("${provider}_model", model.trim()).apply()
    }

    fun getBaseUrl(provider: String): String {
        val defaultUrl = when (provider) {
            "Gemini" -> GEMINI_DEFAULT_URL
            "DeepSeek" -> DEEPSEEK_DEFAULT_URL
            "Qwen" -> QWEN_DEFAULT_URL
            else -> ""
        }
        return prefs.getString("${provider}_base_url", defaultUrl) ?: defaultUrl
    }

    fun setBaseUrl(provider: String, baseUrl: String) {
        prefs.edit().putString("${provider}_base_url", baseUrl.trim()).apply()
    }

    fun getFullConfig(): AiConfig {
        val provider = getSelectedProvider()
        return AiConfig(
            provider = provider,
            apiKey = getApiKey(provider),
            model = getModel(provider),
            baseUrl = getBaseUrl(provider)
        )
    }
}
