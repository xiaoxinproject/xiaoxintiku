package com.example.ai

import android.content.Context
import android.util.Log
import com.example.util.AiModelConfig
import com.example.util.AiProtocol
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.concurrent.TimeUnit

/**
 * 统一的对话客户端（支持 OpenAI 兼容与 Gemini 原生），
 * 具备 SSE 逐字流式输出、思考强度参数、用量记录。
 */
object AiChatClient {
    private const val TAG = "AiChatClient"
    private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

    private val client = OkHttpClient.Builder()
        .connectTimeout(60, TimeUnit.SECONDS)
        .readTimeout(300, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    /**
     * 发送一次对话请求并返回完整文本。
     *
     * @param onDelta 流式回调（非空时启用 SSE 流式）
     * @param effort 思考强度（仅 OpenAI 兼容且非 OFF 时携带 reasoning_effort）
     */
    suspend fun chat(
        context: Context?,
        config: AiModelConfig,
        systemPrompt: String,
        userPrompt: String,
        effort: ReasoningEffort = ReasoningEffort.OFF,
        onDelta: ((String) -> Unit)? = null,
        purpose: String = "chat",
        onReasoningDelta: ((String) -> Unit)? = null,
    ): String = withContext(Dispatchers.IO) {
        val result = when (config.protocol) {
            AiProtocol.OPENAI_COMPATIBLE -> callOpenAi(
                config = config,
                systemPrompt = systemPrompt,
                userPrompt = userPrompt,
                effort = effort,
                onDelta = onDelta,
                onReasoningDelta = onReasoningDelta,
            )
            AiProtocol.GEMINI -> callGemini(
                config = config,
                systemPrompt = systemPrompt,
                userPrompt = userPrompt,
                onDelta = onDelta,
            )
        }
        // 用量记录
        if (context != null) {
            val promptTokens = SseParser.estimateTokens(systemPrompt + userPrompt)
            val completionTokens = SseParser.estimateTokens(result.text)
            AiUsageStore.add(
                context,
                AiUsageRecord(
                    providerName = config.providerName,
                    model = config.modelName,
                    promptTokens = result.promptTokens ?: promptTokens,
                    completionTokens = result.completionTokens ?: completionTokens,
                    cachedTokens = result.cachedTokens,
                    purpose = purpose,
                )
            )
        }
        result.text
    }

    private data class ChatResult(
        val text: String,
        val promptTokens: Int? = null,
        val completionTokens: Int? = null,
        val cachedTokens: Int = 0,
    )

    private fun openAiUrl(baseUrl: String): String {
        var url = baseUrl.trim().trimEnd('/')
        if (!url.endsWith("/chat/completions")) {
            url = "$url/chat/completions"
        }
        return url
    }

    private suspend fun callOpenAi(
        config: AiModelConfig,
        systemPrompt: String,
        userPrompt: String,
        effort: ReasoningEffort,
        onDelta: ((String) -> Unit)?,
        onReasoningDelta: ((String) -> Unit)? = null,
    ): ChatResult {
        if (config.apiKey.isBlank()) {
            throw IllegalArgumentException("API Key 不能为空，请在「设置」页面中配置。")
        }
        val messages = JSONArray()
        if (systemPrompt.isNotBlank()) {
            messages.put(JSONObject().put("role", "system").put("content", systemPrompt))
        }
        messages.put(JSONObject().put("role", "user").put("content", userPrompt))
        val body = JSONObject().apply {
            put("model", config.modelName)
            put("messages", messages)
            put("stream", onDelta != null)
            if (onDelta != null) {
                put("stream_options", JSONObject().put("include_usage", true))
            }
            if (effort.value != null) {
                put("reasoning_effort", effort.value)
            }
        }
        val request = Request.Builder()
            .url(openAiUrl(config.baseUrl))
            .header("Authorization", "Bearer ${config.apiKey}")
            .header("Content-Type", "application/json")
            .post(body.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()

        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                val err = response.body?.string() ?: ""
                Log.e(TAG, "OpenAI call failed ${response.code}: $err")
                throw Exception("API 请求失败 (${response.code}): ${response.message}. ${err.take(200)}")
            }
            if (onDelta == null) {
                val text = response.body?.string() ?: ""
                val parsed = parseOpenAiFull(text)
                return ChatResult(parsed.first, parsed.second?.first, parsed.second?.second, parsed.second?.third ?: 0)
            }
            // 流式：逐行读取 SSE
            val sb = StringBuilder()
            var promptTokens: Int? = null
            var completionTokens: Int? = null
            var cached = 0
            val reader = BufferedReader(InputStreamReader(response.body?.byteStream() ?: return ChatResult(""), Charsets.UTF_8))
            reader.use { br ->
                while (true) {
                    coroutineContext.ensureActive()
                    val line = br.readLine() ?: break
                    val data = SseParser.dataOf(line) ?: continue
                    if (data == "[DONE]") break
                    if (data.startsWith("{")) {
                        // usage 帧
                        runCatching {
                            val json = JSONObject(data)
                            val usage = json.optJSONObject("usage")
                            if (usage != null) {
                                if (usage.has("prompt_tokens")) {
                                    val pt = usage.optInt("prompt_tokens", 0)
                                    if (pt > 0 || promptTokens == null) promptTokens = pt
                                }
                                if (usage.has("completion_tokens")) {
                                    val ct = usage.optInt("completion_tokens", 0)
                                    if (ct > 0 || completionTokens == null) completionTokens = ct
                                }
                                val detailsCached = usage.optJSONObject("prompt_tokens_details")
                                    ?.takeIf { it.has("cached_tokens") }
                                    ?.optInt("cached_tokens", 0)
                                val newCached = detailsCached ?: usage.optInt("prompt_cache_hit_tokens", -1)
                                if (newCached >= 0) cached = newCached
                            }
                        }
                        if (onReasoningDelta != null) {
                            val reasoningDelta = SseParser.openAiReasoningDelta(data)
                            if (!reasoningDelta.isNullOrEmpty()) {
                                onReasoningDelta(reasoningDelta)
                            }
                        }
                        val delta = SseParser.openAiDelta(data)
                        if (!delta.isNullOrEmpty()) {
                            sb.append(delta)
                            onDelta(delta)
                        }
                    }
                }
            }
            return ChatResult(sb.toString(), promptTokens, completionTokens, cached)
        }
    }

    private suspend fun callGemini(
        config: AiModelConfig,
        systemPrompt: String,
        userPrompt: String,
        onDelta: ((String) -> Unit)?,
    ): ChatResult {
        if (config.apiKey.isBlank()) {
            throw IllegalArgumentException("请输入有效的 Gemini API Key。")
        }
        val base = config.baseUrl.ifBlank { "https://generativelanguage.googleapis.com" }.trimEnd('/')
        val model = config.modelName.ifBlank { "gemini-1.5-flash" }
        val contents = JSONArray().put(
            JSONObject().put("role", "user").put(
                "parts", JSONArray().put(JSONObject().put("text", userPrompt))
            )
        )
        val body = JSONObject().apply {
            put("contents", contents)
            if (systemPrompt.isNotBlank()) {
                put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemPrompt))))
            }
        }
        val endpoint = if (onDelta != null) {
            "$base/v1beta/models/$model:streamGenerateContent?alt=sse&key=${config.apiKey}"
        } else {
            "$base/v1beta/models/$model:generateContent?key=${config.apiKey}"
        }
        val request = Request.Builder()
            .url(endpoint)
            .header("Content-Type", "application/json")
            .post(body.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()

        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                val err = response.body?.string() ?: ""
                throw Exception("Gemini API 请求失败 (${response.code}): ${response.message}. ${err.take(200)}")
            }
            if (onDelta == null) {
                val text = response.body?.string() ?: ""
                val json = JSONObject(text)
                val candidates = json.getJSONArray("candidates")
                val parts = candidates.getJSONObject(0).getJSONObject("content").getJSONArray("parts")
                val out = StringBuilder()
                for (i in 0 until parts.length()) out.append(parts.getJSONObject(i).optString("text", ""))
                val usage = UsageParser.fromGeminiResponse(text)
                return ChatResult(out.toString(), usage?.first, usage?.second, usage?.third ?: 0)
            }
            val sb = StringBuilder()
            var promptTokens: Int? = null
            var completionTokens: Int? = null
            var cached = 0
            val reader = BufferedReader(InputStreamReader(response.body?.byteStream() ?: return ChatResult(""), Charsets.UTF_8))
            reader.use { br ->
                while (true) {
                    coroutineContext.ensureActive()
                    val line = br.readLine() ?: break
                    val data = SseParser.dataOf(line) ?: continue
                    if (!data.startsWith("{")) continue
                    UsageParser.fromGeminiResponse(data)?.let { (pt, ct, ch) ->
                        if (pt > 0 || promptTokens == null) promptTokens = pt
                        if (ct > 0 || completionTokens == null) completionTokens = ct
                        if (ch > 0) cached = ch
                    }
                    val delta = SseParser.geminiDelta(data)
                    if (!delta.isNullOrEmpty()) {
                        sb.append(delta)
                        onDelta(delta)
                    }
                }
            }
            return ChatResult(sb.toString(), promptTokens, completionTokens, cached)
        }
    }

    private fun parseOpenAiFull(body: String): Pair<String, Triple<Int, Int, Int>?> {
        return runCatching {
            val json = JSONObject(body)
            val choices = json.getJSONArray("choices")
            val message = choices.getJSONObject(0).getJSONObject("message")
            val text = if (message.isNull("content")) "" else message.optString("content", "")
            val usage = UsageParser.fromOpenAiResponse(body)
            text to usage
        }.getOrElse {
            throw Exception("无法解析 AI 接口响应：${it.message}")
        }
    }
}
