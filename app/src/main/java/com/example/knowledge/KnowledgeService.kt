package com.example.knowledge

import android.content.Context
import com.example.ai.AiChatClient
import com.example.ai.ReasoningEffort
import com.example.model.QuizQuestion
import com.example.model.QuizResponse
import com.example.util.AiModelConfig
import com.example.util.AiSettings
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * 知识库提炼与 AI 定制出题服务。
 *
 * - [extractKnowledgeTree]：把文本提炼为树状知识点
 * - [generateQuizFromNodes]：按选定知识点子树/自定义题量出题，可带自定义出题风格
 * - [masteryReport]：根据节点掌握度生成薄弱点报告
 */
object KnowledgeService {

    private const val EXTRACT_SYSTEM = """你是课程知识整理专家。请从给定文本中提炼树状知识点，只输出 JSON：
{"name":"知识库名","nodes":[{"id":"n1","parentId":null,"title":"一级标题","content":"该知识点的讲解（Markdown，含要点/公式/易错点）"},{"id":"n2","parentId":"n1","title":"二级知识点","content":"..."}]}
id 用短字符串，parentId 指向父节点；层级通常 2~4 层；标题简短准确。"""

    private const val QUIZ_SYSTEM = """你是出题专家。根据给定的知识点列表出题，只输出 JSON：
{"summary":"薄弱点简要总结","questions":[{"type":"SINGLE_CHOICE","question":"题干","options":["A选项","B选项","C选项","D选项"],"correctOptionIndex":0,"explanation":"解析","chapter":"知识点标题"}]}
题型只能是 SINGLE_CHOICE / MULTIPLE_CHOICE / FILL_IN_THE_BLANK / SHORT_ANSWER；题目必须紧扣给定知识点；不要重复。"""

    /** 从文本提炼知识库（长文本自动分块合并节点）。 */
    suspend fun extractKnowledgeTree(
        context: Context,
        name: String,
        text: String,
        config: AiModelConfig = AiSettings.getFullConfig(context),
    ): KnowledgeBase {
        val chunks = com.example.ai.TextChunker.split(text, 6000)
        val allNodes = mutableListOf<KnowledgeNode>()
        var baseName = name
        chunks.forEachIndexed { chunkIdx, chunk ->
            val raw = AiChatClient.chat(
                context = context,
                config = config,
                systemPrompt = EXTRACT_SYSTEM,
                userPrompt = "请从下面第 ${chunkIdx + 1}/${chunks.size} 段内容提炼知识点：\n---\n$chunk\n---",
                effort = ReasoningEffort.OFF,
                onDelta = null,
                purpose = "knowledge_extract",
            )
            val parsed = parseKnowledgeJson(raw, chunkIdx)
            if (baseName.isBlank()) baseName = parsed.first
            allNodes.addAll(parsed.second)
        }
        if (allNodes.isEmpty()) throw Exception("未能从内容中提炼出知识点，请重试或更换模型")
        // 去重（同标题同层级），并将被移除节点的子节点重新挂到保留节点下，避免孤儿节点
        val keptIdByKey = mutableMapOf<String, String>()
        val idRemap = mutableMapOf<String, String>()
        val unique = mutableListOf<KnowledgeNode>()
        for (node in allNodes) {
            val resolvedParent = node.parentId?.let { idRemap[it] ?: it }
            val key = "${resolvedParent ?: "root"}|${node.title}"
            val keptId = keptIdByKey[key]
            if (keptId != null) {
                idRemap[node.id] = keptId
            } else {
                keptIdByKey[key] = node.id
                unique.add(if (resolvedParent != node.parentId) node.copy(parentId = resolvedParent) else node)
            }
        }
        return KnowledgeBase(
            id = "kb_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(4)}",
            name = baseName.ifBlank { name.ifBlank { "知识库" } },
            createdAt = System.currentTimeMillis(),
            nodes = unique,
        )
    }

    internal fun parseKnowledgeJson(raw: String, offset: Int): Pair<String, List<KnowledgeNode>> {
        return runCatching {
            val cleaned = cleanJson(raw)
            val json = JSONObject(cleaned)
            val name = json.optString("name", "")
            val arr = json.optJSONArray("nodes") ?: JSONArray()
            val nodes = mutableListOf<KnowledgeNode>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val localId = o.optString("id", "n$i")
                val parentRaw = o.optString("parentId", "").let { if (it.isBlank() || it == "null") null else it }
                nodes.add(
                    KnowledgeNode(
                        id = "c${offset}_$localId",
                        parentId = parentRaw?.let { "c${offset}_$it" },
                        title = o.optString("title", ""),
                        content = o.optString("content", ""),
                    )
                )
            }
            name to nodes
        }.getOrDefault("" to emptyList())
    }

    /** 按知识点子树出题。 */
    suspend fun generateQuizFromNodes(
        context: Context,
        base: KnowledgeBase,
        rootId: String? = null,
        questionCount: Int = 10,
        customStyle: String = "",
        config: AiModelConfig = AiSettings.getFullConfig(context),
    ): QuizResponse {
        val selectedNodes = if (rootId == null) base.nodes else {
            val ids = base.subtreeIds(rootId)
            base.nodes.filter { it.id in ids }
        }
        if (selectedNodes.isEmpty()) throw IllegalArgumentException("所选知识点为空")
        val nodeText = selectedNodes.joinToString("\n") { n ->
            "- 【${n.title}】${n.content.take(200)}"
        }
        val styleClause = if (customStyle.isNotBlank()) "\n出题风格要求（最高优先级）：$customStyle\n" else ""
        val raw = AiChatClient.chat(
            context = context,
            config = config,
            systemPrompt = QUIZ_SYSTEM,
            userPrompt = "请根据以下知识点出 $questionCount 道题：\n$nodeText$styleClause",
            effort = ReasoningEffort.OFF,
            onDelta = null,
            purpose = "knowledge_quiz",
        )
        return parseQuizResponse(raw)
    }

    internal fun parseQuizResponse(raw: String): QuizResponse {
        val cleaned = cleanJson(raw)
        return runCatching {
            val json = JSONObject(cleaned)
            val summary = json.optString("summary", "")
            val arr = json.optJSONArray("questions") ?: JSONArray()
            val questions = mutableListOf<QuizQuestion>()
            for (i in 0 until arr.length()) {
                val q = arr.optJSONObject(i) ?: continue
                val options = mutableListOf<String>()
                q.optJSONArray("options")?.let { a -> for (j in 0 until a.length()) options.add(a.optString(j)) }
                val indices = mutableListOf<Int>()
                q.optJSONArray("correctOptionIndices")?.let { a -> for (j in 0 until a.length()) indices.add(a.optInt(j)) }
                val answers = mutableListOf<String>()
                q.optJSONArray("correctAnswers")?.let { a -> for (j in 0 until a.length()) answers.add(a.optString(j)) }
                questions.add(
                    QuizQuestion(
                        question = q.optString("question", ""),
                        options = options,
                        correctOptionIndex = q.optInt("correctOptionIndex", -1),
                        explanation = q.optString("explanation", ""),
                        type = q.optString("type", "SINGLE_CHOICE"),
                        correctOptionIndices = indices,
                        correctAnswers = answers,
                        chapter = q.optString("chapter", ""),
                    )
                )
            }
            QuizResponse(summary, questions)
        }.getOrElse { throw Exception("模型返回无法解析为题目 JSON：${it.message}") }
    }

    /** 生成薄弱点报告：按掌握度升序列出节点。 */
    fun masteryReport(base: KnowledgeBase): String {
        if (base.nodes.isEmpty()) return "暂无知识点数据"
        val sorted = base.nodes.sortedBy { it.mastery }
        val weak = sorted.filter { it.mastery < 0.6f }
        val sb = StringBuilder()
        sb.append("整体掌握度：${(base.averageMastery * 100).toInt()}%\n")
        if (weak.isEmpty()) {
            sb.append("未发现明显薄弱点，保持练习节奏。")
        } else {
            sb.append("薄弱知识点（掌握度 < 60%）共 ${weak.size} 个：\n")
            weak.take(10).forEach { n ->
                sb.append("· ${n.title}（${(n.mastery * 100).toInt()}%）\n")
            }
        }
        return sb.toString().trim()
    }

    private fun cleanJson(raw: String): String {
        val text = raw.trim()
        val fenceRegex = Regex("```(?:json)?\\s*([\\s\\S]*?)```", RegexOption.IGNORE_CASE)
        fenceRegex.find(text)?.groupValues?.get(1)?.trim()?.takeIf { it.isNotEmpty() }?.let {
            return it
        }
        return text
    }
}
