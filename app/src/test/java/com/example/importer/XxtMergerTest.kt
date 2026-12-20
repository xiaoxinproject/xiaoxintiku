package com.example.importer

import com.example.data.QuizAttempt
import com.example.data.QuizCodec
import com.example.data.QuizDocument
import com.example.model.QuizQuestion
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class XxtMergerTest {

    private fun questionsJson(vararg stems: String): String = QuizCodec.encodeQuestions(
        stems.map { QuizQuestion(question = it, options = listOf("A", "B"), correctOptionIndex = 0) }
    )

    private fun document(id: Int, title: String, vararg stems: String) = QuizDocument(
        id = id, title = title, fileName = "$title.docx", extractedText = "原文",
        summary = "总结", questionsJson = questionsJson(*stems), createdAt = 100L
    )

    @Test
    fun merge_addsNewDocs_skipsSameTitle_andDedupesAttempts() = runBlocking {
        val existing = listOf(document(1, "已有题库", "Q1"))
        val existingAttempts = listOf(
            QuizAttempt(id = 1, documentId = 1, quizTitle = "已有题库", score = 1, totalQuestions = 1,
                answersJson = "{}", completedAt = 1000L)
        )
        val content = XxtArchiveContent(
            manifest = XxtManifest(),
            data = XxtData(
                documents = listOf(
                    XxtArchive.documentOf(document(0, "已有题库", "Q1")),
                    XxtArchive.documentOf(document(0, "新题库", "Q2", "Q3")),
                ),
                attempts = listOf(
                    XxtAttempt(documentTitle = "已有题库", score = 1, totalQuestions = 1, answersJson = "{}", completedAt = 1000L),
                    XxtAttempt(documentTitle = "已有题库", score = 1, totalQuestions = 1, answersJson = "{}", completedAt = 2000L),
                    XxtAttempt(documentTitle = "新题库", score = 2, totalQuestions = 2, answersJson = "{}", completedAt = 3000L),
                ),
                masteredKeys = listOf("doc_1_q_0", "doc_2_q_0"),
            ),
            images = mapOf(
                "img_ok.png" to byteArrayOf(1, 2),
                "../evil.png" to byteArrayOf(3),
                "a/b.png" to byteArrayOf(4),
            ),
        )
        val insertedDocs = mutableListOf<QuizDocument>()
        val insertedAttempts = mutableListOf<QuizAttempt>()
        var mergedKeys: Set<String> = emptySet()
        val writtenImages = mutableMapOf<String, ByteArray>()

        val result = XxtMerger.merge(
            content = content,
            currentDocuments = existing,
            currentAttempts = existingAttempts,
            insertDocument = { doc ->
                val newId = 2
                insertedDocs.add(doc.copy(id = newId))
                newId.toLong()
            },
            insertAttempt = { att ->
                insertedAttempts.add(att)
                (insertedAttempts.size).toLong()
            },
            mergeMasteredKeys = { keys -> mergedKeys = keys },
            writeImage = { name, bytes -> writtenImages[name] = bytes },
        )

        assertEquals(1, result.importedDocuments)
        assertEquals(1, result.skippedDocuments)
        assertEquals(2, result.importedQuestions)
        // 只有 "新题库" 在 3000 那次是新记录；"已有题库" 1000 去重，2000 是新的
        assertEquals(2, result.importedAttempts)
        assertEquals(setOf("doc_1_q_0", "doc_2_q_0"), mergedKeys)
        assertEquals(1, result.importedImages)
        assertTrue(writtenImages.containsKey("img_ok.png"))
        assertTrue(insertedDocs.single().title == "新题库")
        assertEquals(1, insertedAttempts.count { it.quizTitle == "新题库" })
        assertEquals(1, insertedAttempts.count { it.quizTitle == "已有题库" })
    }

    @Test
    fun buildBackup_roundTripsThroughArchive() {
        val docs = listOf(document(1, "A库", "Q1"))
        val attempts = listOf(
            QuizAttempt(id = 1, documentId = 1, quizTitle = "A库", score = 1, totalQuestions = 1,
                answersJson = "{}", completedAt = 500L, durationSeconds = 42L)
        )
        val bytes = XxtMerger.buildBackup(docs, attempts, setOf("doc_1_q_0"), mapOf("x.png" to byteArrayOf(9)))
        val read = XxtArchive.read(bytes)
        assertEquals(1, read.manifest.documentCount)
        assertEquals(1, read.manifest.questionCount)
        assertEquals("A库", read.data.documents.single().title)
        assertEquals(500L, read.data.attempts.single().completedAt)
        assertEquals(1, read.data.masteredKeys.size)
        assertTrue(read.images.containsKey("x.png"))
    }

    @Test
    fun buildBankPackage_containsOnlyOneDoc() {
        val bytes = XxtMerger.buildBankPackage(document(1, "单库", "Q1", "Q2"))
        val read = XxtArchive.read(bytes)
        assertEquals(1, read.manifest.documentCount)
        assertEquals(2, read.manifest.questionCount)
        assertTrue(read.data.attempts.isEmpty())
        assertTrue(read.data.masteredKeys.isEmpty())
    }

    @Test
    fun buildBankPackage_withImages_roundTripsImages() {
        // 题目带配图：导出的 .xxt 必须携带图片字节，导入合并后能按同名还原
        val questionsWithImages = listOf(
            QuizQuestion(
                question = "看图作答",
                options = listOf("A", "B"),
                correctOptionIndex = 0,
                images = listOf("manual_1.png", "manual_2.jpg"),
            )
        )
        val doc = document(1, "带图题库", "ignored").copy(
            questionsJson = QuizCodec.encodeQuestions(questionsWithImages)
        )
        val bytes = XxtMerger.buildBankPackage(
            doc = doc,
            images = mapOf(
                "manual_1.png" to byteArrayOf(1, 2, 3),
                "manual_2.jpg" to byteArrayOf(4, 5),
            ),
        )
        val read = XxtArchive.read(bytes)
        assertEquals(2, read.data.images.size)
        assertEquals(listOf("manual_1.png", "manual_2.jpg"), read.manifest.imageFiles)
        assertTrue(read.images.containsKey("manual_1.png"))
        assertTrue(read.images.containsKey("manual_2.jpg"))
        // 题目里的配图引用保持有效（文件名一致）
        val decoded = QuizCodec.decodeQuestions(read.data.documents.single().questionsJson)
        assertEquals(listOf("manual_1.png", "manual_2.jpg"), decoded.single().images)
    }
}
