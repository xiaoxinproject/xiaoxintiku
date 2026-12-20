package com.example.util

import android.content.Context
import android.util.Log
import com.example.BuildConfig
import com.example.model.QuizQuestion
import com.example.model.QuizResponse
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

object AiApiClient {
    private const val TAG = "AiApiClient"
    private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

    private val okHttpClient = OkHttpClient.Builder()
        .connectTimeout(60, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    private val moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private val quizResponseAdapter = moshi.adapter(QuizResponse::class.java)

    /**
     * 从服务商自动拉取可用模型列表（支持 OpenAI 兼容 `/models` 与 Gemini 原生 `/v1beta/models`）。
     * 返回去重并排序后的模型 ID 列表。
     */
    suspend fun fetchAvailableModels(
        protocol: AiProtocol,
        baseUrl: String,
        apiKey: String,
    ): List<String> = withContext(Dispatchers.IO) {
        val trimmedKey = apiKey.trim()
        when (protocol) {
            AiProtocol.GEMINI -> {
                val resolvedKey = trimmedKey.ifBlank { BuildConfig.GEMINI_API_KEY }
                if (resolvedKey.isBlank() || resolvedKey == "MY_GEMINI_API_KEY") {
                    throw IllegalArgumentException("请先填写有效的 Gemini API Key")
                }
                val base = baseUrl.trim().ifBlank { "https://generativelanguage.googleapis.com" }.trimEnd('/')
                val url = "$base/v1beta/models?pageSize=100&key=$resolvedKey"
                val request = Request.Builder().url(url).get().build()
                okHttpClient.newCall(request).execute().use { response ->
                    val body = response.body?.string().orEmpty()
                    if (!response.isSuccessful) {
                        val hint = when (response.code) {
                            400, 401, 403 -> "API Key 无效或无权限"
                            else -> response.message
                        }
                        throw Exception("拉取模型失败 (HTTP ${response.code}): $hint")
                    }
                    val root = JSONObject(body)
                    val arr = root.optJSONArray("models") ?: JSONArray()
                    val result = LinkedHashSet<String>()
                    val fallbackAll = LinkedHashSet<String>()
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val rawName = obj.optString("name", "").trim()
                        if (rawName.isBlank()) continue
                        val cleanName = rawName.removePrefix("models/")
                        fallbackAll.add(cleanName)
                        val methods = obj.optJSONArray("supportedGenerationMethods")
                        if (methods == null) {
                            result.add(cleanName)
                        } else {
                            var supportsGen = false
                            for (j in 0 until methods.length()) {
                                if (methods.optString(j) == "generateContent") {
                                    supportsGen = true
                                    break
                                }
                            }
                            if (supportsGen) result.add(cleanName)
                        }
                    }
                    val list = (if (result.isNotEmpty()) result else fallbackAll).toList().sorted()
                    if (list.isEmpty()) throw Exception("接口未返回任何可用模型")
                    list
                }
            }

            AiProtocol.OPENAI_COMPATIBLE -> {
                var base = baseUrl.trim().trimEnd('/')
                if (base.isBlank()) {
                    throw IllegalArgumentException("请先填写 Base URL")
                }
                if (!base.startsWith("http://", ignoreCase = true) &&
                    !base.startsWith("https://", ignoreCase = true)
                ) {
                    base = "https://$base"
                }
                if (base.endsWith("/chat/completions", ignoreCase = true)) {
                    base = base.removeSuffix("/chat/completions").trimEnd('/')
                }
                val candidateUrls = buildList {
                    add("$base/models")
                    if (!base.endsWith("/v1", ignoreCase = true) && !base.contains("/v1/")) {
                        add("$base/v1/models")
                    }
                }
                var lastError: Exception? = null
                for (url in candidateUrls) {
                    val reqBuilder = Request.Builder().url(url).get()
                    if (trimmedKey.isNotBlank()) {
                        reqBuilder.header("Authorization", "Bearer $trimmedKey")
                    }
                    try {
                        okHttpClient.newCall(reqBuilder.build()).execute().use { response ->
                            val body = response.body?.string().orEmpty()
                            if (response.code == 404 && url != candidateUrls.last()) {
                                return@use
                            }
                            if (!response.isSuccessful) {
                                val hint = when (response.code) {
                                    401, 403 -> "API Key 无效或无权限"
                                    404 -> "该服务商不支持 /models 接口"
                                    else -> response.message
                                }
                                throw Exception("拉取模型失败 (HTTP ${response.code}): $hint")
                            }
                            val models = parseModelListJson(body)
                            if (models.isEmpty()) {
                                throw Exception("接口未返回任何可用模型")
                            }
                            return@withContext models
                        }
                    } catch (e: Exception) {
                        lastError = e
                        if (url == candidateUrls.last()) throw e
                    }
                }
                throw lastError ?: Exception("拉取模型失败")
            }
        }
    }

    private fun parseModelListJson(body: String): List<String> {
        val trimmed = body.trim()
        val result = LinkedHashSet<String>()
        if (trimmed.startsWith("[")) {
            val arr = JSONArray(trimmed)
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i)
                val id = obj?.optString("id")?.ifBlank { obj.optString("name") }
                    ?: arr.optString(i, "")
                if (id.isNotBlank()) result.add(id.trim())
            }
        } else {
            val root = JSONObject(trimmed)
            val dataArr = root.optJSONArray("data")
            if (dataArr != null) {
                for (i in 0 until dataArr.length()) {
                    val obj = dataArr.optJSONObject(i)
                    val id = obj?.optString("id")?.ifBlank { obj.optString("name") }
                        ?: dataArr.optString(i, "")
                    if (id.isNotBlank()) result.add(id.trim())
                }
            }
            val modelsArr = root.optJSONArray("models")
            if (modelsArr != null) {
                for (i in 0 until modelsArr.length()) {
                    val obj = modelsArr.optJSONObject(i)
                    val id = obj?.optString("id")?.ifBlank { obj.optString("name") }
                        ?: modelsArr.optString(i, "")
                    if (id.isNotBlank()) result.add(id.trim().removePrefix("models/"))
                }
            }
        }
        return result.toList().sorted()
    }

    suspend fun generateQuizAndSummary(
        context: Context,
        documentText: String,
        config: AiModelConfig,
        questionCount: Int? = null,
    ): QuizResponse = withContext(Dispatchers.IO) {
        val truncatedText = if (documentText.length > 20000) {
            documentText.take(20000) + "\n\n[内容过长，已被自动截断...]"
        } else {
            documentText
        }
        val countInstruction = questionCount?.takeIf { it > 0 }?.let {
            "\n            - **本次题量（用户手动指定）**：请恰好生成 $it 道题目，题量必须为 $it 道，不要少也不要多。\n"
        } ?: ""

        val prompt = """
            你是一个资深的教育专家和内容分析师。请阅读以下文档内容，并完成以下任务：
            
            1. 自动提取并总结该文档的关键内容、核心要点与知识架构。总结必须使用 Markdown 格式，具备优秀的视觉层次感，包含粗体、无序列表等排版（注意：用 Markdown 格式进行内容总结，但整个输出必须嵌套在下方的 JSON 结构中）。
            2. 根据文档的核心知识点，设计高质量的多样化评测题目，涵盖文档中的核心考点与概念。
               题目数量请你根据内容的实际信息量自行判断：知识点密集、篇幅长的文档可多出题（15-25 道），
               内容较简略的文档则少出题（5-10 道）。宁缺毋滥——不要为凑数量而出重复或空洞的题目，
               每一道题都应对应文档中真实存在的考点。$countInstruction
            题目类型必须包含以下四种，并在生成的 JSON 中混合出现：
               - SINGLE_CHOICE（单选题）: 4个选项，有且仅有 1 个正确选项
               - MULTIPLE_CHOICE（多选题）: 4-5个选项，有 2 个或 2 个以上正确选项
               - FILL_IN_THE_BLANK（填空题）: 题干中含有一处或多处下划线 ___，没有选项，包含参考正确答案列表
               - SHORT_ANSWER（问答题）: 开放式思考/问答题，没有选项，包含核心参考答案或要点列表
            
            特别强化要求：
            - 请深入识别并专门提取文档中的各种名词概念定义、学术术语、核心公式以及“名词解释”型段落。
            - 针对“名词解释”和“简答题”，请务必将其转化为 SHORT_ANSWER（问答题）或 FILL_IN_THE_BLANK（填空题）类型，并在答案列表中附带专业、详尽、准确的参考解答与核心采分要点解析。
            
            请严格按照以下 JSON 格式进行响应。确保响应是可以被直接解析的纯 JSON，不要包含任何额外的自然语言解释，也不要包含 Markdown 的代码块包装（如 ```json 和 ```）。
            
            JSON 响应格式模板：
            {
              "summary": "这里填入文档的 Markdown 详细总结内容",
              "questions": [
                {
                  "type": "SINGLE_CHOICE",
                  "question": "这里填入单选题的题干",
                  "options": ["选项 A", "选项 B", "选项 C", "选项 D"],
                  "correctOptionIndex": 0,
                  "explanation": "这里填入详细解析"
                },
                {
                  "type": "MULTIPLE_CHOICE",
                  "question": "这里填入多选题的题干",
                  "options": ["选项 A", "选项 B", "选项 C", "选项 D"],
                  "correctOptionIndices": [0, 2],
                  "explanation": "这里填入多选解析，指出哪几个选项正确并说明原因"
                },
                {
                  "type": "FILL_IN_THE_BLANK",
                  "question": "这里填入填空题题干，使用 ___ 作为空格，例如：中国首都是 ___",
                  "correctAnswers": ["北京"],
                  "explanation": "这里填入该空缺词的知识背景和解析"
                },
                {
                  "type": "SHORT_ANSWER",
                  "question": "这里填入名词解释或问答题的题干，例如：请简述什么是牛顿第一定律？",
                  "correctAnswers": ["一切物体在没有受到力的作用时，总保持静止状态或匀速直线运动状态。"],
                  "explanation": "这里填入参考答案的关键给分要点和深度解析"
                }
              ]
            }
            
            待处理的文档内容如下：
            ---
            $truncatedText
            ---
        """.trimIndent()

        val responseText = when (config.protocol) {
            AiProtocol.GEMINI -> callGemini(config.baseUrl, config.modelName, config.apiKey, prompt)
            AiProtocol.OPENAI_COMPATIBLE ->
                callOpenAiCompatible(config.baseUrl, config.modelName, config.apiKey, prompt)
        }

        val cleanedJson = cleanJsonResponse(responseText)
        try {
            quizResponseAdapter.fromJson(cleanedJson) ?: throw Exception("解析 JSON 失败：返回值为空")
        } catch (e: Exception) {
            Log.e(TAG, "Moshi parsing failed. Raw: $responseText, Cleaned: $cleanedJson", e)
            // Robust fallback parser
            parseJsonManually(cleanedJson)
        }
    }

    suspend fun generateQuizAndSummaryFromImages(
        context: Context,
        images: List<android.graphics.Bitmap>,
        config: AiModelConfig,
        questionCount: Int? = null,
    ): QuizResponse = withContext(Dispatchers.IO) {
        if (images.isEmpty()) {
            throw IllegalArgumentException("请先拍摄或选择至少一张图片")
        }
        val countInstruction = questionCount?.takeIf { it > 0 }?.let {
            "\n            - **本次题量（用户手动指定）**：请恰好生成 $it 道题目，题量必须为 $it 道。\n"
        } ?: ""
        
        if (config.protocol != AiProtocol.GEMINI) {
            throw IllegalArgumentException(
                "图片直传需要使用 Gemini 多模态能力，当前服务商「${config.providerName.ifBlank { config.protocol.displayName }}」不是 Gemini 协议。" +
                    "请在「设置」中切换为 Gemini，或开启本地 OCR 后使用任意文本模型处理图片。"
            )
        }
        val apiKey = if (config.apiKey.isNotBlank()) config.apiKey else BuildConfig.GEMINI_API_KEY
        if (apiKey.isBlank() || apiKey == "MY_GEMINI_API_KEY") {
            throw IllegalArgumentException(
                "图片直传需要使用 Gemini 多模态能力，请先在「设置」中为 Gemini 服务商配置有效的 API Key。" +
                    "（提示：开启本地 OCR 后，可改用任意文本模型处理图片）"
            )
        }

        // 模型名取用户配置；留空时回退到视觉能力可用的默认模型
        val model = config.modelName.ifBlank { "gemini-1.5-flash" }
        val base = config.baseUrl.ifBlank { "https://generativelanguage.googleapis.com" }.trimEnd('/')
        val url = "$base/v1beta/models/$model:generateContent?key=$apiKey"

        val prompt = """
            你是一个多模态内容识别专家与资深教育考评专家。请仔细阅读并识别我提供的所有图片（包括黑板、试卷、手写笔记、印刷材料等）中的所有文字与题目内容，并完成以下任务：
            
            1. 自动提取、识别并总结所有图片中的核心知识点与核心要点。总结必须使用 Markdown 格式（注意：用 Markdown 格式进行内容总结，但整个输出必须嵌套在下方的 JSON 结构中）。
            2. 根据图片中已经印刷/书写的具体题目（优先），或根据图片中包含的知识点内容（如果图片中没有具体题目），设计、整理并输出高质量的评测题目。
               题量请按图片实际信息量判断：题目密集的试卷可多输出（按实际题数），知识点型的笔记则 8-15 道即可。
               不要为凑数量编造图片中不存在的题目。$countInstruction
            题目类型必须包含以下四种，并在生成的 JSON 中混合出现：
               - SINGLE_CHOICE（单选题）: 4个选项，有且仅有 1 个正确选项
               - MULTIPLE_CHOICE（多选题）: 4-5个选项，有 2 个或 2 个以上正确选项
               - FILL_IN_THE_BLANK（填空题）: 题干中含有一处或多处下划线 ___，没有选项，包含参考正确答案列表
               - SHORT_ANSWER（问答题）: 开放式思考/问答题，没有选项，包含核心参考答案或要点列表
            
            特别提示：
            - 如果图片中有“名词解释”、“判断题”、“解答题”或手写、印刷的习题，请务必将其完整转化为 SINGLE_CHOICE/MULTIPLE_CHOICE/FILL_IN_THE_BLANK/SHORT_ANSWER 格式存入。对于名词解释，最适合转化为填空题或简答题（SHORT_ANSWER）。
            
            请严格按照以下 JSON 格式进行响应。确保响应是可以被直接解析的纯 JSON，不要包含任何额外的自然语言解释，也不要包含 Markdown 的代码块包装（如 ```json 和 ```）。
            
            JSON 响应格式模板：
            {
              "summary": "这里填入识别出来的多张图片知识点大纲的 Markdown 详细总结内容",
              "questions": [
                {
                  "type": "SINGLE_CHOICE",
                  "question": "这里填入识别出或根据图片设计的单选题题干",
                  "options": ["选项 A", "选项 B", "选项 C", "选项 D"],
                  "correctOptionIndex": 0,
                  "explanation": "这里填入详细解析"
                },
                {
                  "type": "MULTIPLE_CHOICE",
                  "question": "这里填入识别出或根据图片设计的多选题题干",
                  "options": ["选项 A", "选项 B", "选项 C", "选项 D"],
                  "correctOptionIndices": [0, 2],
                  "explanation": "这里填入多选解析，指出哪几个选项正确并说明原因"
                },
                {
                  "type": "FILL_IN_THE_BLANK",
                  "question": "这里填入填空题题干，使用 ___ 作为空格，例如：中国首都是 ___",
                  "correctAnswers": ["北京"],
                  "explanation": "这里填入该空缺词的知识背景 and 解析"
                },
                {
                  "type": "SHORT_ANSWER",
                  "question": "这里填入名词解释或问答题的题干，例如：请简述什么是名词解释概念？",
                  "correctAnswers": ["核心参考答案要点。"],
                  "explanation": "这里填入参考答案的关键给分要点和深度解析"
                }
              ]
            }
        """.trimIndent()

        val partsArray = JSONArray()
        partsArray.put(JSONObject().put("text", prompt))
        images.forEach { bitmap ->
            val base64Str = bitmap.toBase64()
            partsArray.put(JSONObject().put("inlineData", JSONObject().apply {
                put("mimeType", "image/jpeg")
                put("data", base64Str)
            }))
        }

        val requestJson = JSONObject().apply {
            put("contents", JSONArray().put(
                JSONObject().put("parts", partsArray)
            ))
            put("generationConfig", JSONObject().apply {
                put("responseMimeType", "application/json")
            })
        }

        val request = Request.Builder()
            .url(url)
            .post(requestJson.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()

        okHttpClient.newCall(request).execute().use { response ->
            val responseBody = response.body?.string() ?: ""
            if (!response.isSuccessful) {
                Log.e(TAG, "Gemini image call failed with code ${response.code}: $responseBody")
                throw Exception("Gemini API 请求失败 (状态码 ${response.code}): ${response.message}")
            }

            val textResponse = try {
                val jsonObject = JSONObject(responseBody)
                val candidates = jsonObject.getJSONArray("candidates")
                val content = candidates.getJSONObject(0).getJSONObject("content")
                val parts = content.getJSONArray("parts")
                parts.getJSONObject(0).getString("text")
            } catch (e: Exception) {
                Log.e(TAG, "Failed to extract text from Gemini response: $responseBody", e)
                throw Exception("无法解析 Gemini 接口响应：$e")
            }

            val cleanedJson = cleanJsonResponse(textResponse)
            try {
                quizResponseAdapter.fromJson(cleanedJson) ?: throw Exception("解析 JSON 失败：返回值为空")
            } catch (e: Exception) {
                Log.e(TAG, "Moshi parsing failed. Raw: $textResponse, Cleaned: $cleanedJson", e)
                parseJsonManually(cleanedJson)
            }
        }
    }

    private fun android.graphics.Bitmap.toBase64(): String {
        // Downscale image if it is too large to speed up upload, save network data, and prevent API timeouts
        val maxDimension = 1200
        val originalWidth = width
        val originalHeight = height
        val resizedBitmap = if (originalWidth > maxDimension || originalHeight > maxDimension) {
            val ratio = originalWidth.toFloat() / originalHeight.toFloat()
            val (newWidth, newHeight) = if (ratio > 1f) {
                maxDimension to (maxDimension / ratio).toInt()
            } else {
                (maxDimension * ratio).toInt() to maxDimension
            }
            try {
                android.graphics.Bitmap.createScaledBitmap(this, newWidth, newHeight, true)
            } catch (e: Exception) {
                this
            }
        } else {
            this
        }

        val outputStream = java.io.ByteArrayOutputStream()
        try {
            resizedBitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, 70, outputStream)
        } catch (e: Exception) {
            outputStream.reset()
            this.compress(android.graphics.Bitmap.CompressFormat.JPEG, 70, outputStream)
        }
        val base64 = android.util.Base64.encodeToString(outputStream.toByteArray(), android.util.Base64.NO_WRAP)
        
        if (resizedBitmap != this) {
            try {
                resizedBitmap.recycle()
            } catch (e: Exception) {}
        }
        return base64
    }

    private fun callGemini(baseUrl: String, model: String, customKey: String, prompt: String): String {
        // Fallback to BuildConfig if custom key is not set
        val apiKey = if (customKey.isNotBlank()) customKey else BuildConfig.GEMINI_API_KEY
        if (apiKey.isBlank() || apiKey == "MY_GEMINI_API_KEY") {
            throw IllegalArgumentException("请输入有效的 Gemini API Key。您可以在‘设置’页面中配置，或在 AI Studio 的 Secrets 面板中添加 GEMINI_API_KEY。")
        }

        val base = baseUrl.ifBlank { "https://generativelanguage.googleapis.com" }.trimEnd('/')
        val resolvedModel = model.ifBlank { "gemini-1.5-flash" }
        val url = "$base/v1beta/models/$resolvedModel:generateContent?key=$apiKey"

        val requestJson = JSONObject().apply {
            put("contents", JSONArray().put(
                JSONObject().put("parts", JSONArray().put(
                    JSONObject().put("text", prompt)
                ))
            ))
            put("generationConfig", JSONObject().apply {
                put("responseMimeType", "application/json")
            })
        }

        val request = Request.Builder()
            .url(url)
            .post(requestJson.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()

        okHttpClient.newCall(request).execute().use { response ->
            val responseBody = response.body?.string() ?: ""
            if (!response.isSuccessful) {
                Log.e(TAG, "Gemini call failed with code ${response.code}: $responseBody")
                throw Exception("Gemini API 请求失败 (状态码 ${response.code}): ${response.message}")
            }

            try {
                val jsonObject = JSONObject(responseBody)
                val candidates = jsonObject.getJSONArray("candidates")
                val content = candidates.getJSONObject(0).getJSONObject("content")
                val parts = content.getJSONArray("parts")
                return parts.getJSONObject(0).getString("text")
            } catch (e: Exception) {
                Log.e(TAG, "Failed to extract text from Gemini response: $responseBody", e)
                throw Exception("无法解析 Gemini 接口响应：$e")
            }
        }
    }

    private fun callOpenAiCompatible(baseUrl: String, model: String, apiKey: String, prompt: String): String {
        if (apiKey.isBlank()) {
            throw IllegalArgumentException("API Key 不能为空，请在‘设置’页面中配置相应的 API Key。")
        }

        // Clean base URL and append chat/completions if not present
        var url = baseUrl.trim()
        if (!url.endsWith("/chat/completions")) {
            url = if (url.endsWith("/")) {
                "${url}chat/completions"
            } else {
                "$url/chat/completions"
            }
        }

        val requestJson = JSONObject().apply {
            put("model", model)
            put("messages", JSONArray().put(
                JSONObject().apply {
                    put("role", "user")
                    put("content", prompt)
                }
            ))
            // Only add response_format if not using deepseek-reasoner (R1), which sometimes doesn't support structured outputs JSON mode
            if (model != "deepseek-reasoner") {
                put("response_format", JSONObject().apply {
                    put("type", "json_object")
                })
            }
        }

        val request = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $apiKey")
            .header("Content-Type", "application/json")
            .post(requestJson.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()

        okHttpClient.newCall(request).execute().use { response ->
            val responseBody = response.body?.string() ?: ""
            if (!response.isSuccessful) {
                Log.e(TAG, "OpenAI call failed with code ${response.code}: $responseBody")
                throw Exception("API 请求失败 (状态码 ${response.code}): ${response.message}. $responseBody")
            }

            try {
                val jsonObject = JSONObject(responseBody)
                val choices = jsonObject.getJSONArray("choices")
                val message = choices.getJSONObject(0).getJSONObject("message")
                return if (message.isNull("content")) "" else message.optString("content", "")
            } catch (e: Exception) {
                Log.e(TAG, "Failed to parse OpenAI-compatible response: $responseBody", e)
                throw Exception("无法解析 AI 接口响应：$e")
            }
        }
    }

    private fun cleanJsonResponse(rawResponse: String): String {
        val text = rawResponse.trim()
        val fenceRegex = Regex("```(?:json)?\\s*([\\s\\S]*?)```", RegexOption.IGNORE_CASE)
        fenceRegex.find(text)?.groupValues?.get(1)?.trim()?.takeIf { it.isNotEmpty() }?.let {
            return it
        }
        return text
    }

    private fun parseJsonManually(jsonString: String): QuizResponse {
        try {
            val jsonObject = JSONObject(jsonString)
            val summary = jsonObject.optString("summary", "未能生成总结")
            val questionsArray = jsonObject.optJSONArray("questions")
            val questions = mutableListOf<QuizQuestion>()

            if (questionsArray != null) {
                for (i in 0 until questionsArray.length()) {
                    val qObj = questionsArray.getJSONObject(i)
                    val qText = qObj.optString("question", "未知问题")
                    val type = qObj.optString("type", "SINGLE_CHOICE")
                    
                    val optsArray = qObj.optJSONArray("options")
                    val options = mutableListOf<String>()
                    if (optsArray != null) {
                        for (j in 0 until optsArray.length()) {
                            options.add(optsArray.getString(j))
                        }
                    }
                    
                    val correctIdx = qObj.optInt("correctOptionIndex", -1)
                    
                    val indicesArray = qObj.optJSONArray("correctOptionIndices")
                    val correctIndices = mutableListOf<Int>()
                    if (indicesArray != null) {
                        for (j in 0 until indicesArray.length()) {
                            correctIndices.add(indicesArray.getInt(j))
                        }
                    }
                    
                    val answersArray = qObj.optJSONArray("correctAnswers")
                    val correctAnswers = mutableListOf<String>()
                    if (answersArray != null) {
                        for (j in 0 until answersArray.length()) {
                            correctAnswers.add(answersArray.getString(j))
                        }
                    } else {
                        val singleCorrectAnswer = qObj.optString("correctAnswer", "")
                        if (singleCorrectAnswer.isNotBlank()) {
                            correctAnswers.add(singleCorrectAnswer)
                        }
                    }
                    
                    val explanation = qObj.optString("explanation", "暂无解析")
                    
                    questions.add(
                        QuizQuestion(
                            question = qText,
                            options = options,
                            correctOptionIndex = correctIdx,
                            explanation = explanation,
                            type = type,
                            correctOptionIndices = correctIndices,
                            correctAnswers = correctAnswers
                        )
                    )
                }
            }

            return QuizResponse(summary, questions)
        } catch (e: Exception) {
            Log.e(TAG, "Manual JSON parse also failed", e)
            throw Exception("模型返回的内容不符合标准的 JSON 格式，请重试或更换模型。具体原因：$e")
        }
    }
}
