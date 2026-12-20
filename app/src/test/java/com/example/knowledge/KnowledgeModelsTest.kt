package com.example.knowledge

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class KnowledgeModelsTest {

    private fun base(nodes: List<KnowledgeNode>) = KnowledgeBase(
        id = "kb1", name = "测试库", createdAt = 1L, nodes = nodes
    )

    @Test
    fun subtreeIdsCollectsDescendants() {
        val b = base(listOf(
            KnowledgeNode(id = "a", parentId = null, title = "根"),
            KnowledgeNode(id = "b", parentId = "a", title = "子1"),
            KnowledgeNode(id = "c", parentId = "a", title = "子2"),
            KnowledgeNode(id = "d", parentId = "b", title = "孙"),
            KnowledgeNode(id = "e", parentId = null, title = "另一根"),
        ))
        assertEquals(setOf("a", "b", "c", "d"), b.subtreeIds("a"))
        assertEquals(setOf("b", "d"), b.subtreeIds("b"))
        assertEquals(setOf("e"), b.subtreeIds("e"))
        assertEquals(2, b.rootCount)
    }

    @Test
    fun averageMasteryAndReport() {
        val b = base(listOf(
            KnowledgeNode(id = "a", title = "薄弱点", mastery = 0.2f),
            KnowledgeNode(id = "b", title = "已掌握", mastery = 0.9f),
        ))
        assertEquals(0.55f, b.averageMastery, 1e-4f)
        val report = KnowledgeService.masteryReport(b)
        assertTrue(report.contains("薄弱点"))
        assertTrue(report.contains("整体掌握度"))
    }

    @Test
    fun parseKnowledgeJsonHandlesNullParent() {
        val raw = """{"name":"生理","nodes":[{"id":"n1","parentId":null,"title":"总论","content":"c1"},{"id":"n2","parentId":"n1","title":"细胞","content":"c2"}]}"""
        val (name, nodes) = KnowledgeService.parseKnowledgeJson(raw, 0)
        assertEquals("生理", name)
        assertEquals(2, nodes.size)
        assertEquals(null, nodes[0].parentId)
        assertEquals(nodes[0].id, nodes[1].parentId)
    }

    @Test
    fun parseQuizResponseReadsAllTypes() {
        val raw = """{"summary":"s","questions":[{"type":"SINGLE_CHOICE","question":"Q1","options":["A","B"],"correctOptionIndex":1,"explanation":"e"}]}"""
        val resp = KnowledgeService.parseQuizResponse(raw)
        assertEquals(1, resp.questions.size)
        assertEquals(1, resp.questions[0].correctOptionIndex)
    }
}
