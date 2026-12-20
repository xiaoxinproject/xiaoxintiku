package com.example.util

import android.content.Context
import android.util.Log
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import java.util.UUID

/**
 * 接口协议类型。
 *
 * 只有两种，因为市面上的大模型 API 基本归为两类：
 * - [GEMINI]：Google 原生 generateContent 接口
 * - [OPENAI_COMPATIBLE]：OpenAI /chat/completions 接口，
 *   涵盖 DeepSeek、通义千问、Moonshot、Ollama、OneAPI、各类中转站等
 *
 * 用户新增服务商时选协议 + 填参数即可，无需改代码。
 */
enum class AiProtocol(val displayName: String, val hint: String) {
    OPENAI_COMPATIBLE(
        "OpenAI 兼容",
        "适用于 DeepSeek、通义千问、Kimi、Ollama、OneAPI 等绝大多数接口"
    ),
    GEMINI(
        "Gemini 原生",
        "Google Gemini 官方接口（generativelanguage.googleapis.com）"
    )
}

/**
 * 一个用户可配置的 AI 服务商实例。
 *
 * 与旧版 `enum class AiProvider` 的区别：
 * 旧版把服务商写死在代码里，且每种服务商的 model/key/url 用固定 prefs key 存储，
 * 无法增删。现在改为「协议 + 参数」的数据对象，用户可随意新建、编辑、删除。
 *
 * @param id       稳定标识，内部引用用，不可变
 * @param name     展示名称，用户可改
 * @param protocol 接口协议
 * @param baseUrl  接口基础地址（Gemini 可留空，用官方地址）
 * @param apiKey   API 密钥
 * @param model    模型名称
 * @param isBuiltIn 是否为内置预设（内置的不可删除，但可编辑）
 */
@JsonClass(generateAdapter = true)
data class AiProviderConfig(
    val id: String,
    val name: String,
    val protocol: AiProtocol,
    val baseUrl: String = "",
    val apiKey: String = "",
    val model: String = "",
    val isBuiltIn: Boolean = false,
    /** 模型单价（元 / 百万 token）：输入未命中缓存。null 表示未自定义，回退全局默认/内置默认 */
    val priceInputMissPerMillion: Double? = null,
    /** 模型单价（元 / 百万 token）：输入命中缓存 */
    val priceInputHitPerMillion: Double? = null,
    /** 模型单价（元 / 百万 token）：输出 */
    val priceOutputPerMillion: Double? = null,
) {
    /** 协议对外的模型名默认值 */
    val effectiveBaseUrl: String
        get() = when (protocol) {
            AiProtocol.GEMINI -> baseUrl.ifBlank { "https://generativelanguage.googleapis.com" }
            AiProtocol.OPENAI_COMPATIBLE -> baseUrl
        }
}

/** 内置预设模板（首次启动时写入，用户可在此基础上修改或删除） */
object BuiltInProviders {

    const val ID_GEMINI = "builtin_gemini"
    const val ID_DEEPSEEK = "builtin_deepseek"
    const val ID_QWEN = "builtin_qwen"

    fun all(): List<AiProviderConfig> = listOf(
        AiProviderConfig(
            id = ID_GEMINI,
            name = "Gemini",
            protocol = AiProtocol.GEMINI,
            baseUrl = "https://generativelanguage.googleapis.com",
            model = "gemini-1.5-flash",
            isBuiltIn = true
        ),
        AiProviderConfig(
            id = ID_DEEPSEEK,
            name = "DeepSeek",
            protocol = AiProtocol.OPENAI_COMPATIBLE,
            baseUrl = "https://api.deepseek.com/v1",
            model = "deepseek-chat",
            isBuiltIn = true
        ),
        AiProviderConfig(
            id = ID_QWEN,
            name = "通义千问",
            protocol = AiProtocol.OPENAI_COMPATIBLE,
            baseUrl = "https://dashscope.aliyuncs.com/compatible-mode/v1",
            model = "qwen-plus",
            isBuiltIn = true
        )
    )

    /** 新建服务商时的模板建议 */
    fun templatesFor(protocol: AiProtocol): List<Pair<String, String>> =
        when (protocol) {
            AiProtocol.GEMINI -> listOf(
                "gemini-1.5-flash" to "极速，性价比高",
                "gemini-1.5-pro" to "更强推理"
            )
            AiProtocol.OPENAI_COMPATIBLE -> listOf(
                "deepseek-chat" to "DeepSeek 通用对话",
                "qwen-plus" to "通义千问增强版",
                "moonshot-v1-8k" to "Kimi 长文本",
                "gpt-4o-mini" to "OpenAI 轻量"
            )
        }
}

/**
 * 服务商配置仓库。
 *
 * 存储为 JSON 列表，整体覆盖写入。相比旧版「每个字段一个 prefs key」的做法，
 * 数量不再受限，且新增服务商无需改代码。
 */
object ProviderRepository {

    private const val TAG = "ProviderRepository"
    private const val PREFS = "ai_providers_prefs"
    private const val KEY_LIST = "providers_json"
    private const val KEY_ACTIVE = "active_provider_id"

    private val moshi: Moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
    private val listAdapter = moshi.adapter<List<AiProviderConfig>>(
        Types.newParameterizedType(List::class.java, AiProviderConfig::class.java)
    )

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** 读取全部服务商；首次调用时自动写入内置模板。 */
    fun getAll(context: Context): List<AiProviderConfig> {
        val raw = prefs(context).getString(KEY_LIST, null)
        if (raw == null) {
            val defaults = BuiltInProviders.all()
            save(context, defaults)
            return defaults
        }
        return try {
            listAdapter.fromJson(raw)?.takeIf { it.isNotEmpty() } ?: BuiltInProviders.all()
        } catch (e: Exception) {
            Log.e(TAG, "解析服务商配置失败，回退到内置模板", e)
            BuiltInProviders.all()
        }
    }

    private fun save(context: Context, list: List<AiProviderConfig>) {
        prefs(context).edit().putString(KEY_LIST, listAdapter.toJson(list)).apply()
    }

    /** 当前激活的服务商 id。 */
    fun getActiveId(context: Context): String {
        val saved = prefs(context).getString(KEY_ACTIVE, null)
        val all = getAll(context)
        return if (saved != null && all.any { it.id == saved }) saved
        else all.first().id
    }

    fun setActiveId(context: Context, id: String) {
        prefs(context).edit().putString(KEY_ACTIVE, id).apply()
    }

    /** 当前激活的配置对象。 */
    fun getActive(context: Context): AiProviderConfig {
        val all = getAll(context)
        val activeId = getActiveId(context)
        return all.firstOrNull { it.id == activeId } ?: all.first()
    }

    /**
     * 新增服务商。
     * @return 新建的配置（已分配 id 并持久化）
     */
    fun add(context: Context, config: AiProviderConfig): AiProviderConfig {
        val created = config.copy(id = "custom_${UUID.randomUUID()}")
        save(context, getAll(context) + created)
        return created
    }

    /** 更新已有服务商（按 id 匹配）。 */
    fun update(context: Context, config: AiProviderConfig) {
        val list = getAll(context).map { if (it.id == config.id) config else it }
        save(context, list)
    }

    /** 删除服务商；内置的不允许删除。 */
    fun delete(context: Context, id: String): Boolean {
        val all = getAll(context)
        val target = all.firstOrNull { it.id == id } ?: return false
        if (target.isBuiltIn) return false
        val wasActive = prefs(context).getString(KEY_ACTIVE, null) == id
        val remaining = all.filterNot { it.id == id }
        save(context, remaining)
        // 若删除的是当前激活项，回退到第一个
        if (wasActive) {
            remaining.firstOrNull()?.let { setActiveId(context, it.id) }
        }
        return true
    }
}