package com.example.ai

/** 思考强度（对应 OpenAI 兼容的 reasoning_effort）。 */
enum class ReasoningEffort(val label: String, val value: String?) {
    OFF("关闭", null),
    LOW("低", "low"),
    HIGH("高", "high"),
    MAX("最大", "max"),
}

/**
 * AI 行为设置：思考强度、导入解析是否关闭思考、自定义系统提示词、费用单价。
 * 存 SharedPreferences，提供纯函数默认值便于单测。
 */
object AiBehaviorSettings {

    private const val PREFS = "ai_behavior_prefs"
    private const val KEY_EFFORT = "reasoning_effort"
    private const val KEY_PARSER_EFFORT = "parser_effort"
    private const val KEY_SYSTEM_PROMPT = "custom_system_prompt"
    private const val KEY_PRICE_INPUT_MISS = "price_input_miss"
    private const val KEY_PRICE_INPUT_HIT = "price_input_hit"
    private const val KEY_PRICE_OUTPUT = "price_output"

    /** 导入解析默认固定关闭思考：结构化抽取用不上推理，开启会烧掉输出预算。 */
    const val DEFAULT_PARSER_EFFORT = "OFF"

    fun getReasoningEffort(context: android.content.Context): ReasoningEffort =
        parseEffort(prefs(context).getString(KEY_EFFORT, ReasoningEffort.LOW.name))

    fun setReasoningEffort(context: android.content.Context, effort: ReasoningEffort) {
        prefs(context).edit().putString(KEY_EFFORT, effort.name).apply()
    }

    fun getParserEffort(context: android.content.Context): ReasoningEffort =
        parseEffort(prefs(context).getString(KEY_PARSER_EFFORT, DEFAULT_PARSER_EFFORT))

    fun setParserEffort(context: android.content.Context, effort: ReasoningEffort) {
        prefs(context).edit().putString(KEY_PARSER_EFFORT, effort.name).apply()
    }

    /** 自定义系统提示词；空串表示使用内置默认提示词。 */
    fun getCustomSystemPrompt(context: android.content.Context): String =
        prefs(context).getString(KEY_SYSTEM_PROMPT, "") ?: ""

    fun setCustomSystemPrompt(context: android.content.Context, prompt: String) {
        prefs(context).edit().putString(KEY_SYSTEM_PROMPT, prompt.trim()).apply()
    }

    fun getPrice(context: android.content.Context): CostCalculator.Price {
        val p = prefs(context)
        return CostCalculator.Price(
            inputMissPerMillion = p.getFloat(KEY_PRICE_INPUT_MISS, 2.0f).toDouble(),
            inputHitPerMillion = p.getFloat(KEY_PRICE_INPUT_HIT, 0.5f).toDouble(),
            outputPerMillion = p.getFloat(KEY_PRICE_OUTPUT, 8.0f).toDouble(),
        )
    }

    fun setPrice(context: android.content.Context, price: CostCalculator.Price) {
        prefs(context).edit()
            .putFloat(KEY_PRICE_INPUT_MISS, price.inputMissPerMillion.toFloat())
            .putFloat(KEY_PRICE_INPUT_HIT, price.inputHitPerMillion.toFloat())
            .putFloat(KEY_PRICE_OUTPUT, price.outputPerMillion.toFloat())
            .apply()
    }

    fun parseEffort(name: String?): ReasoningEffort =
        ReasoningEffort.entries.firstOrNull { it.name == name } ?: ReasoningEffort.LOW

    private fun prefs(context: android.content.Context) =
        context.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE)
}
