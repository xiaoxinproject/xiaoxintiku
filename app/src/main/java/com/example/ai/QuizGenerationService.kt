package com.example.ai

import android.content.Context
import android.util.Log
import com.example.model.QuizQuestion
import com.example.model.QuizResponse
import com.example.util.AiModelConfig
import com.example.util.AiProviderConfig
import com.example.util.AiSettings
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import org.json.JSONArray
import org.json.JSONObject

/**
 * AI 题库生成与答案补全服务：
 * - [generateQuizAndSummary]：分块 + SSE 流式生成题库（C1）
 * - [fillMissingAnswers]：批量补全缺失答案与解析（C2）
 * - [crossValidate]：多模型交叉验证，置信度 = 0.6×主部自评 + 0.4×各部一致率（C2）
 *
 * 复用 [AiChatClient] 的对话能力、思考强度与用量记录。
 * 导入解析固定使用 [ReasoningEffort.OFF]（结构化抽取用不上推理）。
 */
object QuizGenerationService {

    private const val TAG = "QuizGenService"
    private const val CHUNK_SIZE = 6000
    private const val ANSWER_BATCH = 12

    private val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()
    private val quizResponseAdapter = moshi.adapter(QuizResponse::class.java)

    /** 默认系统提示词（可在设置页自定义覆盖）。 */
    const val DEFAULT_SYSTEM_PROMPT = """你是资深的教育内容分析专家。你的任务是把用户提供的题库/文档/讲义原文整理成结构化 JSON：
- 原文中有现成题目时：保留题目、选项、答案、解析、章节，不要编造原文没有的题目。
- 原文是讲义、知识点、笔记、大纲、课本正文等**没有现成题目**的内容时：请先总结知识点（写入 summary），再**依据原文知识点自行设计高质量题目**（建议 5~20 题，按内容信息量决定，每个核心考点至少 1 题；题目要具体、有区分度，不要空洞）。此类题目可在 explanation 中注明「根据知识点设计」。
- **无论原文是否有现成题目，questions 数组都不得为空**：没有现成题目就必须根据知识点出题。
- 原文缺失答案时可依据知识补全，但要在 explanation 中说明是推断。
- 题型 type 只能是 SINGLE_CHOICE / MULTIPLE_CHOICE / FILL_IN_THE_BLANK / SHORT_ANSWER。
- 判断题统一转成 SINGLE_CHOICE，选项为 ["正确","错误"]。
- 章节名写入 chapter 字段；识别「答案表」并按题号精确回填。
- 只输出可被直接解析的纯 JSON，不要 Markdown 代码块或额外解释。
JSON 模板：
{"summary":"用 Markdown 写的内容总结","questions":[{"type":"SINGLE_CHOICE","question":"题干","options":["A选项","B选项","C选项","D选项"],"correctOptionIndex":0,"explanation":"解析","chapter":""}]}"""

    // ==================== C1：分块 + 流式生成题库 ====================

    /**
     * 分块解析长文本并生成题库；短文本单次流式返回。
     *
     * @param questionCount 手动指定的生成题数；null 或 ≤0 表示由 AI 按内容自行决定
     * @param onDelta 流式文本增量回调（可空）
     * @param onProgress 分块进度回调（当前块 / 总块数）
     */
    suspend fun generateQuizAndSummary(
        context: Context,
        documentText: String,
        config: AiModelConfig,
        questionCount: Int? = null,
        onDelta: ((String) -> Unit)? = null,
        onProgress: ((Int, Int) -> Unit)? = null,
    ): QuizResponse {
        val requestedCount = questionCount?.takeIf { it > 0 }
        val basePrompt = AiBehaviorSettings.getCustomSystemPrompt(context)
            .ifBlank { DEFAULT_SYSTEM_PROMPT }
        val systemPrompt = if (requestedCount == null) basePrompt else basePrompt + countClause(requestedCount)
        val effort = AiBehaviorSettings.getParserEffort(context)
        val chunks = TextChunker.split(documentText, CHUNK_SIZE)
        if (chunks.isEmpty()) throw IllegalArgumentException("文档内容为空")

        if (chunks.size == 1) {
            onProgress?.invoke(1, 1)
            val raw = AiChatClient.chat(
                context = context,
                config = config,
                systemPrompt = systemPrompt,
                userPrompt = buildUserPrompt(chunks[0], chunkNo = 1, totalChunks = 1, questionCount = requestedCount),
                effort = effort,
                onDelta = onDelta,
                purpose = "generate_quiz",
            )
            val first = parseQuizResponse(raw)
            if (first.questions.isNotEmpty()) return trimToCount(first, requestedCount)
            // 只有知识点总结、没有题目：基于总结再出一次题（兼容「不允许编造题目」的旧自定义提示词）
            if (first.summary.isBlank()) {
                throw Exception("AI 未能从内容中识别出题目或知识点，请重试或更换模型")
            }
            return generateFromSummary(context, config, first.summary, onProgress, requestedCount)
        }

        // 多块：逐块解析并合并题目（每块独立请求，避免响应被截断丢题）
        // 指定了总题数时，按块数把题量分摊到每块，尽量让总量贴近用户要求
        val perChunk = requestedCount?.let { ((it + chunks.size - 1) / chunks.size).coerceAtLeast(1) }
        val allQuestions = mutableListOf<QuizQuestion>()
        val summaries = mutableListOf<String>()
        chunks.forEachIndexed { idx, chunk ->
            onProgress?.invoke(idx + 1, chunks.size)
            val raw = AiChatClient.chat(
                context = context,
                config = config,
                systemPrompt = systemPrompt,
                userPrompt = buildUserPrompt(
                    chunk,
                    chunkNo = idx + 1,
                    totalChunks = chunks.size,
                    questionCount = perChunk,
                ),
                effort = effort,
                onDelta = null,
                purpose = "generate_quiz_chunk",
            )
            val parsed = runCatching { parseQuizResponse(raw) }.getOrElse {
                Log.w(TAG, "第 ${idx + 1} 块解析失败: ${it.message}")
                QuizResponse("", emptyList())
            }
            allQuestions.addAll(parsed.questions)
            if (parsed.summary.isNotBlank()) summaries.add(parsed.summary)
        }
        val mergedSummary = summaries.joinToString("\n\n")
        if (allQuestions.isEmpty()) {
            if (mergedSummary.isBlank()) throw Exception("AI 未能从文档中解析出题目，请重试或更换模型")
            return generateFromSummary(context, config, mergedSummary, onProgress, requestedCount)
        }
        return trimToCount(QuizResponse(summary = mergedSummary, questions = allQuestions), requestedCount)
    }

    /** 题量约束提示：手动设置题数时追加到系统提示词之后。 */
    private fun countClause(count: Int): String =
        "\n- **题量要求（用户手动指定）**：本次生成的 questions 数组必须恰好包含 $count 道题；" +
            "若原文有现成题目且多于 $count 道，请挑选最具代表性的 $count 道；若不足或原文无题，请补充设计到 $count 道。"

    /** 手动指定题数时，超出部分裁剪掉，尽量贴近用户要求。 */
    private fun trimToCount(response: QuizResponse, questionCount: Int?): QuizResponse {
        if (questionCount == null || response.questions.size <= questionCount) return response
        return response.copy(questions = response.questions.take(questionCount))
    }

    /**
     * 根据已提炼的知识点总结再出一轮题。
     * 用于文档本身没有现成题目（讲义/知识点/大纲）或模型首轮只返回了知识点总结的情况。
     */
    private suspend fun generateFromSummary(
        context: Context,
        config: AiModelConfig,
        summary: String,
        onProgress: ((Int, Int) -> Unit)?,
        questionCount: Int? = null,
    ): QuizResponse {
        onProgress?.invoke(1, 1)
        val chunks = TextChunker.split(summary, CHUNK_SIZE)
        val countHint = questionCount?.let { "本次需要恰好生成 $it 道题（按段分摊，总题数贴近 $it）。" } ?: "题量按内容多少决定（5~20 题）。"
        val systemPrompt = """你是出题专家。请根据用户提供的知识点/内容总结设计高质量题目。
- 必须覆盖总结中的核心考点，$countHint
- 题型 type 只能是 SINGLE_CHOICE / MULTIPLE_CHOICE / FILL_IN_THE_BLANK / SHORT_ANSWER，混合出现。
- 选择题给 4 个选项并指明正确答案与解析。
- 只输出纯 JSON：{"summary":"原总结（可精简）","questions":[{"type":"SINGLE_CHOICE","question":"题干","options":["A","B","C","D"],"correctOptionIndex":0,"explanation":"解析","chapter":""}]}"""
        val allQuestions = mutableListOf<QuizQuestion>()
        val perChunk = questionCount?.let { ((it + chunks.size - 1) / chunks.size).coerceAtLeast(1) }
        chunks.forEachIndexed { idx, chunk ->
            val countPart = perChunk?.let { "\n（本段请生成约 $it 道题）" } ?: ""
            val raw = AiChatClient.chat(
                context = context,
                config = config,
                systemPrompt = systemPrompt,
                userPrompt = "请根据以下知识点总结出题（第 ${idx + 1}/${chunks.size} 段）：$countPart\n---\n$chunk\n---",
                effort = AiBehaviorSettings.getParserEffort(context),
                onDelta = null,
                purpose = "generate_quiz_from_summary",
            )
            val parsed = runCatching { parseQuizResponse(raw) }.getOrNull()
            if (parsed != null) allQuestions.addAll(parsed.questions)
        }
        if (allQuestions.isEmpty()) {
            throw Exception("AI 未能生成题目，请重试或更换模型")
        }
        return trimToCount(QuizResponse(summary = summary, questions = allQuestions), questionCount)
    }

    private fun buildUserPrompt(
        chunk: String,
        chunkNo: Int,
        totalChunks: Int,
        questionCount: Int? = null,
    ): String {
        val partInfo = if (totalChunks > 1) {
            "\n（这是第 $chunkNo/$totalChunks 段内容，请只抽取本段中的题目；不要重复其他段，也不要省略本段题目。）\n"
        } else ""
        val countInfo = questionCount?.let { "\n（题量要求：本段请生成约 $it 道题）\n" } ?: ""
        return """请解析以下文档内容，按系统提示词的 JSON 模板输出。$partInfo$countInfo
---文档内容开始---
$chunk
---文档内容结束---"""
    }

    private fun parseQuizResponse(raw: String): QuizResponse {
        val cleaned = cleanJson(raw)
        runCatching { quizResponseAdapter.fromJson(cleaned) }.getOrNull()?.let { response ->
            if (response.questions.isNotEmpty() || response.summary.isNotBlank()) return response
        }
        return parseManually(cleaned)
    }

    private fun cleanJson(raw: String): String {
        val text = raw.trim()
        val fenceRegex = Regex("```(?:json)?\\s*([\\s\\S]*?)```", RegexOption.IGNORE_CASE)
        fenceRegex.find(text)?.groupValues?.get(1)?.trim()?.takeIf { it.isNotEmpty() }?.let {
            return it
        }
        return text
    }

    private fun JSONObject.optNonNullString(key: String, fallback: String = ""): String =
        if (!has(key) || isNull(key)) fallback else optString(key, fallback)

    private fun parseManually(jsonString: String): QuizResponse {
        val jsonObject = JSONObject(jsonString)
        val summary = jsonObject.optString("summary", "")
        val questions = parseQuestionArray(jsonObject.optJSONArray("questions"))
        // 允许「只有知识点总结、暂时没有题目」的返回，由上层再基于总结出题
        if (questions.isEmpty() && summary.isBlank()) {
            throw Exception("模型返回的 JSON 中未找到题目或知识点")
        }
        return QuizResponse(summary, questions)
    }

    private fun parseQuestionArray(array: JSONArray?): List<QuizQuestion> {
        if (array == null) return emptyList()
        val result = mutableListOf<QuizQuestion>()
        for (i in 0 until array.length()) {
            val q = array.optJSONObject(i) ?: continue
            val options = mutableListOf<String>()
            q.optJSONArray("options")?.let { opts ->
                for (j in 0 until opts.length()) options.add(opts.optString(j))
            }
            val indices = mutableListOf<Int>()
            q.optJSONArray("correctOptionIndices")?.let { arr ->
                for (j in 0 until arr.length()) indices.add(arr.optInt(j))
            }
            val answers = mutableListOf<String>()
            q.optJSONArray("correctAnswers")?.let { arr ->
                for (j in 0 until arr.length()) answers.add(arr.optString(j))
            }
            if (answers.isEmpty()) {
                val single = q.optNonNullString("correctAnswer")
                if (single.isNotBlank()) answers.add(single)
            }
            result.add(
                QuizQuestion(
                    question = q.optNonNullString("question"),
                    options = options,
                    correctOptionIndex = q.optInt("correctOptionIndex", -1),
                    explanation = q.optNonNullString("explanation"),
                    type = q.optNonNullString("type", "SINGLE_CHOICE"),
                    correctOptionIndices = indices,
                    correctAnswers = answers,
                    chapter = q.optNonNullString("chapter"),
                )
            )
        }
        return result
    }

    // ==================== C2：批量补全答案与解析 ====================

    /** 题目是否缺少答案或解析。 */
    fun isMissingInfo(q: QuizQuestion): Boolean = when (q.type) {
        "MULTIPLE_CHOICE" ->
            q.correctOptionIndices.isEmpty() || q.explanation.isBlank()
        "FILL_IN_THE_BLANK", "SHORT_ANSWER" ->
            q.correctAnswers.isEmpty() || q.explanation.isBlank()
        else ->
            q.correctOptionIndex !in q.options.indices || q.explanation.isBlank()
    }

    /** 一次模型给出的答案建议。 */
    data class AnswerSuggestion(
        val index: Int,
        val correctOptionIndex: Int = -1,
        val correctOptionIndices: List<Int> = emptyList(),
        val correctAnswers: List<String> = emptyList(),
        val explanation: String = "",
        val confidence: Float = 0.7f,
    )

    /**
     * 批量补全缺失答案与解析。已有答案字段不会被覆盖（仅补空缺）。
     * 每批 [ANSWER_BATCH] 题一次请求，返回更新后的完整列表。
     */
    suspend fun fillMissingAnswers(
        context: Context,
        questions: List<QuizQuestion>,
        config: AiModelConfig,
        onProgress: ((Int, Int) -> Unit)? = null,
        onDelta: ((String) -> Unit)? = null,
    ): List<QuizQuestion> {
        val updated = questions.toMutableList()
        val missingIndices = questions.indices.filter { isMissingInfo(questions[it]) }
        if (missingIndices.isEmpty()) return updated
        val systemPrompt = "你是严谨的学科老师，请为题目补全正确答案与解析。只输出 JSON：{\"answers\":[{\"index\":0,\"correctOptionIndex\":0,\"correctOptionIndices\":[],\"correctAnswers\":[],\"explanation\":\"\",\"confidence\":0.9}]}。confidence 为 0~1 的自评置信度。"
        val batches = missingIndices.chunked(ANSWER_BATCH)
        batches.forEachIndexed { bIdx, batch ->
            onProgress?.invoke(bIdx + 1, batches.size)
            val payload = JSONArray()
            batch.forEachIndexed { localIdx, globalIdx ->
                val q = questions[globalIdx]
                payload.put(
                    JSONObject().apply {
                        put("index", localIdx)
                        put("type", q.type)
                        put("question", q.question)
                        put("options", JSONArray(q.options))
                    }
                )
            }
            val userPrompt = "请为以下题目给出答案与解析：\n${payload}"
            val raw = AiChatClient.chat(
                context = context,
                config = config,
                systemPrompt = systemPrompt,
                userPrompt = userPrompt,
                effort = ReasoningEffort.OFF,
                onDelta = if (batches.size == 1) onDelta else null,
                purpose = "fill_answers",
            )
            val suggestions = parseSuggestions(raw)
            suggestions.forEach { suggestion ->
                val globalIdx = batch.getOrNull(suggestion.index) ?: return@forEach
                val old = updated[globalIdx]
                updated[globalIdx] = applySuggestion(old, suggestion)
            }
        }
        return updated
    }

    private fun applySuggestion(q: QuizQuestion, s: AnswerSuggestion): QuizQuestion {
        val newExplanation = q.explanation.ifBlank { s.explanation }
        return when (q.type) {
            "MULTIPLE_CHOICE" -> q.copy(
                correctOptionIndices = if (q.correctOptionIndices.isEmpty()) s.correctOptionIndices else q.correctOptionIndices,
                correctOptionIndex = if (q.correctOptionIndex in q.options.indices) q.correctOptionIndex
                else (s.correctOptionIndices.firstOrNull() ?: -1),
                explanation = newExplanation,
            )
            "FILL_IN_THE_BLANK", "SHORT_ANSWER" -> q.copy(
                correctAnswers = if (q.correctAnswers.isEmpty()) s.correctAnswers else q.correctAnswers,
                explanation = newExplanation,
            )
            else -> q.copy(
                correctOptionIndex = if (q.correctOptionIndex in q.options.indices) q.correctOptionIndex
                else s.correctOptionIndex,
                explanation = newExplanation,
            )
        }
    }

    private fun parseSuggestions(raw: String): List<AnswerSuggestion> {
        return runCatching {
            val cleaned = cleanJson(raw)
            val arr = if (cleaned.startsWith("[")) {
                JSONArray(cleaned)
            } else {
                JSONObject(cleaned).optJSONArray("answers") ?: JSONArray()
            }
            val list = mutableListOf<AnswerSuggestion>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val indices = mutableListOf<Int>()
                o.optJSONArray("correctOptionIndices")?.let { a ->
                    for (j in 0 until a.length()) indices.add(a.optInt(j))
                }
                val answers = mutableListOf<String>()
                o.optJSONArray("correctAnswers")?.let { a ->
                    for (j in 0 until a.length()) answers.add(a.optString(j))
                }
                list.add(
                    AnswerSuggestion(
                        index = o.optInt("index", i),
                        correctOptionIndex = o.optInt("correctOptionIndex", -1),
                        correctOptionIndices = indices,
                        correctAnswers = answers,
                        explanation = o.optNonNullString("explanation"),
                        confidence = o.optDouble("confidence", 0.7).toFloat().coerceIn(0f, 1f),
                    )
                )
            }
            list
        }.getOrDefault(emptyList())
    }

    // ==================== C2：多模型交叉验证 ====================

    data class CrossValidationResult(
        val questions: List<QuizQuestion>,
        /** 题目下标 -> 综合置信度（0.6×主部自评 + 0.4×各部一致率） */
        val confidenceByIndex: Map<Int, Float>,
        /** 与主部存在分歧的题目说明 */
        val disagreements: List<String>,
    )

    private fun answerSignature(q: QuizQuestion): String = when (q.type) {
        "MULTIPLE_CHOICE" -> q.correctOptionIndices.sorted().joinToString(",")
        "FILL_IN_THE_BLANK", "SHORT_ANSWER" -> q.correctAnswers.joinToString("|").trim().lowercase()
        else -> q.correctOptionIndex.toString()
    }

    /**
     * 多模型交叉验证：对缺答案的题分别由多个模型作答，以主部为定稿，
     * 计算一致率并写回综合置信度；分歧在下拉/详情中展示。
     */
    suspend fun crossValidate(
        context: Context,
        questions: List<QuizQuestion>,
        primary: AiProviderConfig,
        others: List<AiProviderConfig>,
        onProgress: ((String) -> Unit)? = null,
    ): CrossValidationResult {
        val allProviders = listOf(primary) + others.filter { it.id != primary.id }
        if (allProviders.size <= 1) {
            val filled = fillMissingAnswers(context, questions, AiSettings.buildConfig(primary))
            return CrossValidationResult(filled, emptyMap(), emptyList())
        }
        val resultsByProvider = mutableMapOf<String, List<QuizQuestion>>()
        for (provider in allProviders) {
            onProgress?.invoke("模型 ${provider.name} 正在作答…")
            val res = runCatching {
                fillMissingAnswers(context, questions, AiSettings.buildConfig(provider))
            }.onFailure { e ->
                Log.w(TAG, "模型 ${provider.name} 交叉验证失败: ${e.message}")
            }.getOrNull()
            if (res != null) {
                resultsByProvider[provider.id] = res
            }
        }
        val primaryResult = resultsByProvider[primary.id] ?: questions
        val confidence = mutableMapOf<Int, Float>()
        val disagreements = mutableListOf<String>()
        val merged = primaryResult.mapIndexed { idx, q ->
            val sigs = resultsByProvider.values.mapNotNull { it.getOrNull(idx) }.map { answerSignature(it) }
            if (sigs.isEmpty()) return@mapIndexed q
            val primarySig = answerSignature(q)
            val agreeCount = sigs.count { it == primarySig }
            val agreement = agreeCount.toFloat() / sigs.size
            val selfConf = 0.8f // 主部自评缺省值
            confidence[idx] = (0.6f * selfConf + 0.4f * agreement).coerceIn(0f, 1f)
            if (agreement < 1f) {
                val othersSig = resultsByProvider.entries
                    .filter { it.key != primary.id }
                    .mapNotNull { it.value.getOrNull(idx) }
                    .map { answerSignature(it) }
                    .distinct()
                disagreements.add("第 ${idx + 1} 题：主部答案 $primarySig，其他模型 $othersSig")
            }
            q
        }
        return CrossValidationResult(merged, confidence, disagreements)
    }

    /** 模型连通性测试（供设置页「测试」按钮复用）。 */
    suspend fun testConnectivity(context: Context, provider: AiProviderConfig): String {
        val config = AiSettings.buildConfig(provider)
        val reply = AiChatClient.chat(
            context = null,
            config = config,
            systemPrompt = "你是助手，只回复 OK。",
            userPrompt = "ping",
            effort = ReasoningEffort.OFF,
            onDelta = null,
            purpose = "test",
        )
        return reply.trim().take(40)
    }
}
