package com.example.importer

import com.example.model.QuizQuestion
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory

/**
 * 标准题库 JSON 的读写（与 `.xxt` 内部 `banks.json` 共用同一套结构）。
 *
 * 支持三种输入：
 * 1. 对象：`{"title": "...", "summary": "...", "questions": [...]}`
 * 2. 纯数组：`[ {question, options, ...}, ... ]`（可能来自 AI 生成的题库片段）
 * 3. 带 `banks` 数组的批量格式：`{"banks": [ {title, questions}, ... ]}`
 */
@JsonClass(generateAdapter = true)
data class BankPayload(
    val title: String = "",
    val summary: String = "",
    val extractedText: String = "",
    val questions: List<QuizQuestion> = emptyList(),
)

@JsonClass(generateAdapter = true)
data class BankBatchPayload(
    val banks: List<BankPayload> = emptyList(),
)

object BankJsonCodec {

    private val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private val payloadAdapter = moshi.adapter(BankPayload::class.java)
    private val batchAdapter = moshi.adapter(BankBatchPayload::class.java)
    private val questionListAdapter = moshi.adapter<List<QuizQuestion>>(
        Types.newParameterizedType(List::class.java, QuizQuestion::class.java)
    )

    /**
     * 解析标准题库 JSON，返回若干题库（单个对象/数组返回 1 个，`banks` 批量返回多个）。
     * 解析失败抛 IllegalArgumentException，由调用方提示用户。
     */
    fun parseBanks(json: String): List<BankPayload> {
        val trimmed = json.trim()
        if (trimmed.isEmpty()) throw IllegalArgumentException("题库内容为空")
        return when {
            trimmed.startsWith("[") -> {
                val questions = questionListAdapter.fromJson(trimmed)
                    ?: throw IllegalArgumentException("题库 JSON 格式不正确")
                listOf(BankPayload(questions = questions))
            }
            trimmed.startsWith("{") -> {
                // 优先尝试批量格式
                val batch = runCatching { batchAdapter.fromJson(trimmed) }.getOrNull()
                if (batch != null && batch.banks.isNotEmpty()) return batch.banks
                val payload = runCatching { payloadAdapter.fromJson(trimmed) }.getOrNull()
                    ?: throw IllegalArgumentException("题库 JSON 格式不正确")
                val hasTitle = trimmed.contains("\"title\"")
                if (payload.questions.isEmpty() && !hasTitle) {
                    throw IllegalArgumentException("题库 JSON 中没有题目")
                }
                listOf(payload)
            }
            else -> throw IllegalArgumentException("不是有效的 JSON 题库文件")
        }
    }

    fun encode(payload: BankPayload): String = payloadAdapter.toJson(payload)

    fun encodeBatch(banks: List<BankPayload>): String = batchAdapter.toJson(BankBatchPayload(banks))
}
