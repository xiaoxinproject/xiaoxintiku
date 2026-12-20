package com.example.ai

/**
 * SSE（Server-Sent Events）行解析工具：把 `data: ...` 帧中的文本增量抽出。
 *
 * 纯 Kotlin，可单测。
 */
object SseParser {

    /** 从一行 SSE 文本提取 data 负载；非 data 行返回 null。 */
    fun dataOf(line: String): String? {
        val trimmed = line.trim()
        if (!trimmed.startsWith("data:")) return null
        return trimmed.removePrefix("data:").trim()
    }

    /**
     * 解析 OpenAI 兼容流式帧，返回 choices[0].delta.content（可能为空串）。
     * 解析失败返回 null。
     */
    fun openAiDelta(frame: String): String? {
        return runCatching {
            val json = org.json.JSONObject(frame)
            val choices = json.optJSONArray("choices") ?: return ""
            if (choices.length() == 0) return ""
            val delta = choices.getJSONObject(0).optJSONObject("delta") ?: return ""
            if (delta.isNull("content")) "" else delta.optString("content", "")
        }.getOrNull()
    }

    /**
     * 解析 OpenAI 兼容 / DeepSeek 思考模型流式帧中的思考增量
     * `choices[0].delta.reasoning_content`（可能为空串）。解析失败返回 null。
     */
    fun openAiReasoningDelta(frame: String): String? {
        return runCatching {
            val json = org.json.JSONObject(frame)
            val choices = json.optJSONArray("choices") ?: return ""
            if (choices.length() == 0) return ""
            val delta = choices.getJSONObject(0).optJSONObject("delta") ?: return ""
            if (delta.isNull("reasoning_content")) "" else delta.optString("reasoning_content", "")
        }.getOrNull()
    }

    /** 解析 Gemini 流式帧，返回候选文本（可能为空串）。 */
    fun geminiDelta(frame: String): String? {
        return runCatching {
            val json = org.json.JSONObject(frame)
            val candidates = json.optJSONArray("candidates") ?: return ""
            if (candidates.length() == 0) return ""
            val parts = candidates.getJSONObject(0).optJSONObject("content")?.optJSONArray("parts")
                ?: return ""
            val sb = StringBuilder()
            for (i in 0 until parts.length()) {
                val part = parts.getJSONObject(i)
                if (!part.isNull("text")) sb.append(part.optString("text", ""))
            }
            sb.toString()
        }.getOrNull()
    }

    /** 粗略估算 token 数（中文约 1 字 1 token，英文约 4 字符 1 token）。 */
    fun estimateTokens(text: String): Int {
        if (text.isEmpty()) return 0
        var cjk = 0
        var other = 0
        for (ch in text) {
            if (ch.code in 0x4E00..0x9FFF || ch.code in 0x3000..0x303F) cjk++ else other++
        }
        return cjk + (other + 3) / 4
    }
}
