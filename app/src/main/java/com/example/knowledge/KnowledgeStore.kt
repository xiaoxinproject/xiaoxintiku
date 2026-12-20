package com.example.knowledge

import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory

/** 知识库中的一个知识点节点（树状）。 */
@JsonClass(generateAdapter = true)
data class KnowledgeNode(
    val id: String = "",
    val parentId: String? = null,
    val title: String = "",
    /** 知识点的 Markdown 讲解内容 */
    val content: String = "",
    /** 掌握度 0f~1f（由 AI 出题作答回写） */
    val mastery: Float = 0f,
    /** 与该知识点相关的题目数量（用于展示） */
    val questionCount: Int = 0,
)

/** 一个知识库（由题库或文档提炼）。 */
@JsonClass(generateAdapter = true)
data class KnowledgeBase(
    val id: String = "",
    val name: String = "",
    val sourceDocTitle: String = "",
    val createdAt: Long = 0L,
    val nodes: List<KnowledgeNode> = emptyList(),
) {
    val rootCount: Int get() = nodes.count { it.parentId == null }

    fun childrenOf(parentId: String?): List<KnowledgeNode> = nodes.filter { it.parentId == parentId }

    fun nodeById(id: String?): KnowledgeNode? = nodes.firstOrNull { it.id == id }

    /** 某节点的所有子孙 id（含自身），用于按子树出题/汇总掌握度。 */
    fun subtreeIds(rootId: String): Set<String> {
        val result = mutableSetOf(rootId)
        var changed = true
        while (changed) {
            changed = false
            for (n in nodes) {
                if (n.parentId != null && n.parentId in result && n.id !in result) {
                    result.add(n.id); changed = true
                }
            }
        }
        return result
    }

    /** 整库掌握度：所有节点 mastery 的平均值。 */
    val averageMastery: Float
        get() = if (nodes.isEmpty()) 0f else nodes.map { it.mastery }.average().toFloat()
}

/** 知识库本地存储（SharedPreferences JSON）。 */
object KnowledgeStore {

    private const val PREFS = "knowledge_base_prefs"
    private const val KEY_LIST = "bases_json"

    private val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()
    private val adapter = moshi.adapter<List<KnowledgeBase>>(
        Types.newParameterizedType(List::class.java, KnowledgeBase::class.java)
    )

    fun getAll(context: android.content.Context): List<KnowledgeBase> {
        val raw = context.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE)
            .getString(KEY_LIST, null) ?: return emptyList()
        return runCatching { adapter.fromJson(raw) ?: emptyList() }.getOrDefault(emptyList())
    }

    private fun save(context: android.content.Context, list: List<KnowledgeBase>) {
        context.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE)
            .edit().putString(KEY_LIST, adapter.toJson(list)).apply()
    }

    @Synchronized
    fun upsert(context: android.content.Context, base: KnowledgeBase) {
        val list = getAll(context).toMutableList()
        val idx = list.indexOfFirst { it.id == base.id }
        if (idx >= 0) list[idx] = base else list.add(base)
        save(context, list)
    }

    @Synchronized
    fun delete(context: android.content.Context, id: String) {
        save(context, getAll(context).filterNot { it.id == id })
    }

    /** 出题作答后回写某节点掌握度（滑动平均）。 */
    @Synchronized
    fun updateMastery(context: android.content.Context, baseId: String, nodeId: String, scoreRatio: Float) {
        val list = getAll(context).toMutableList()
        val idx = list.indexOfFirst { it.id == baseId }
        if (idx < 0) return
        val base = list[idx]
        val nodes = base.nodes.map { n ->
            if (n.id == nodeId) n.copy(mastery = ((n.mastery * 0.6f) + (scoreRatio.coerceIn(0f, 1f) * 0.4f)).coerceIn(0f, 1f))
            else n
        }
        list[idx] = base.copy(nodes = nodes)
        save(context, list)
    }
}
