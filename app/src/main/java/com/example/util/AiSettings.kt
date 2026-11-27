package com.example.util

import android.content.Context
import android.content.SharedPreferences

enum class AiProvider(val displayName: String) {
    GEMINI("Gemini (Google)"),
    DEEPSEEK("DeepSeek"),
    QWEN("Qwen (阿里千问)")
}

data class AiModelConfig(
    val provider: AiProvider,
    val modelName: String,
    val apiKey: String,
    val customUrl: String = ""
)

object AiSettings {
    private const val PREFS_NAME = "ai_settings_prefs"
    private const val KEY_PROVIDER = "ai_provider"
    private const val KEY_GEMINI_MODEL = "gemini_model"
    private const val KEY_DEEPSEEK_MODEL = "deepseek_model"
    private const val KEY_QWEN_MODEL = "qwen_model"
    private const val KEY_GEMINI_KEY = "gemini_key"
    private const val KEY_DEEPSEEK_KEY = "deepseek_key"
    private const val KEY_QWEN_KEY = "qwen_key"
    private const val KEY_DEEPSEEK_URL = "deepseek_url"
    private const val KEY_QWEN_URL = "qwen_url"
    private const val KEY_QUESTION_COUNT = "ai_question_count"

    private fun getPrefs(context: Context): SharedPreferences {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    fun getQuestionCount(context: Context): Int {
        return getPrefs(context).getInt(KEY_QUESTION_COUNT, 8)
    }

    fun setQuestionCount(context: Context, count: Int) {
        getPrefs(context).edit().putInt(KEY_QUESTION_COUNT, count).apply()
    }

    fun getProvider(context: Context): AiProvider {
        val name = getPrefs(context).getString(KEY_PROVIDER, AiProvider.GEMINI.name) ?: AiProvider.GEMINI.name
        return try {
            AiProvider.valueOf(name)
        } catch (e: Exception) {
            AiProvider.GEMINI
        }
    }

    fun setProvider(context: Context, provider: AiProvider) {
        getPrefs(context).edit().putString(KEY_PROVIDER, provider.name).apply()
    }

    fun getModelName(context: Context, provider: AiProvider): String {
        return when (provider) {
            AiProvider.GEMINI -> getPrefs(context).getString(KEY_GEMINI_MODEL, "gemini-1.5-flash") ?: "gemini-1.5-flash"
            AiProvider.DEEPSEEK -> getPrefs(context).getString(KEY_DEEPSEEK_MODEL, "deepseek-v4-flash") ?: "deepseek-v4-flash"
            AiProvider.QWEN -> getPrefs(context).getString(KEY_QWEN_MODEL, "qwen-3.7") ?: "qwen-3.7"
        }
    }

    fun setModelName(context: Context, provider: AiProvider, modelName: String) {
        val key = when (provider) {
            AiProvider.GEMINI -> KEY_GEMINI_MODEL
            AiProvider.DEEPSEEK -> KEY_DEEPSEEK_MODEL
            AiProvider.QWEN -> KEY_QWEN_MODEL
        }
        getPrefs(context).edit().putString(key, modelName).apply()
    }

    fun getApiKey(context: Context, provider: AiProvider): String {
        return when (provider) {
            AiProvider.GEMINI -> getPrefs(context).getString(KEY_GEMINI_KEY, "") ?: ""
            AiProvider.DEEPSEEK -> getPrefs(context).getString(KEY_DEEPSEEK_KEY, "") ?: ""
            AiProvider.QWEN -> getPrefs(context).getString(KEY_QWEN_KEY, "") ?: ""
        }
    }

    fun setApiKey(context: Context, provider: AiProvider, key: String) {
        val prefKey = when (provider) {
            AiProvider.GEMINI -> KEY_GEMINI_KEY
            AiProvider.DEEPSEEK -> KEY_DEEPSEEK_KEY
            AiProvider.QWEN -> KEY_QWEN_KEY
        }
        getPrefs(context).edit().putString(prefKey, key).apply()
    }

    fun getCustomUrl(context: Context, provider: AiProvider): String {
        return when (provider) {
            AiProvider.GEMINI -> ""
            AiProvider.DEEPSEEK -> getPrefs(context).getString(KEY_DEEPSEEK_URL, "https://api.deepseek.com/v1") ?: "https://api.deepseek.com/v1"
            AiProvider.QWEN -> getPrefs(context).getString(KEY_QWEN_URL, "https://dashscope.aliyuncs.com/compatible-mode/v1") ?: "https://dashscope.aliyuncs.com/compatible-mode/v1"
        }
    }

    fun setCustomUrl(context: Context, provider: AiProvider, url: String) {
        val key = when (provider) {
            AiProvider.GEMINI -> return
            AiProvider.DEEPSEEK -> KEY_DEEPSEEK_URL
            AiProvider.QWEN -> KEY_QWEN_URL
        }
        getPrefs(context).edit().putString(key, url).apply()
    }

    fun getFullConfig(context: Context): AiModelConfig {
        val provider = getProvider(context)
        return AiModelConfig(
            provider = provider,
            modelName = getModelName(context, provider),
            apiKey = getApiKey(context, provider),
            customUrl = getCustomUrl(context, provider)
        )
    }
}
