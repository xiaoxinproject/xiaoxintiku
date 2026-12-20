package com.example.importer

import com.example.data.QuizAttempt
import com.example.data.QuizDocument
import com.example.util.QuizBackupHelper
import com.example.util.AiSettings
import com.squareup.moshi.JsonClass

/**
 * `.xxt` 增量合并：把备份/题库包里的内容并入本地，不覆盖已有题库。
 *
 * 合并规则：
 * - 题库按标题判断重名：重名则跳过（保留本地版本），不重名则新增
 * - 作答记录按「所属题库标题 + 完成时间 + 得分」去重，避免重复导入产生重复历史
 * - 题目状态键（已掌握/收藏/重点/斩题）取并集
 * - 配图字节按文件名写入应用私有目录，题目里的相对名保持不变
 */
@JsonClass(generateAdapter = true)
data class XxtMergeResult(
    val importedDocuments: Int,
    val skippedDocuments: Int,
    val importedQuestions: Int,
    val importedAttempts: Int,
    val importedMastered: Int,
    val importedImages: Int,
)

object XxtMerger {

    suspend fun merge(
        content: XxtArchiveContent,
        currentDocuments: List<QuizDocument>,
        currentAttempts: List<QuizAttempt>,
        insertDocument: suspend (QuizDocument) -> Long,
        insertAttempt: suspend (QuizAttempt) -> Long,
        mergeMasteredKeys: (Set<String>) -> Unit,
        writeImage: (name: String, bytes: ByteArray) -> Unit,
        mergeFavoriteKeys: (Set<String>) -> Unit = {},
        mergeImportantKeys: (Set<String>) -> Unit = {},
        mergeSlashedKeys: (Set<String>) -> Unit = {},
    ): XxtMergeResult {
        var importedDocs = 0
        var skippedDocs = 0
        var importedQuestions = 0
        val titleToDocId = mutableMapOf<String, Int>()

        // 1) 题库
        val knownDocs = currentDocuments.toMutableList()
        for (xd in content.data.documents) {
            val resolvedTitle = xd.title.ifBlank { "未命名题库" }
            val existing = knownDocs.firstOrNull { it.title == resolvedTitle || it.title == xd.title }
            if (existing != null) {
                skippedDocs++
                titleToDocId[xd.title] = existing.id
                titleToDocId[resolvedTitle] = existing.id
                continue
            }
            val newDoc = QuizDocument(
                title = resolvedTitle,
                fileName = xd.fileName,
                extractedText = xd.extractedText,
                summary = xd.summary,
                questionsJson = xd.questionsJson.ifBlank { "[]" },
                createdAt = if (xd.createdAt > 0) xd.createdAt else System.currentTimeMillis(),
            )
            val id = insertDocument(newDoc).toInt()
            knownDocs.add(newDoc.copy(id = id))
            importedDocs++
            titleToDocId[xd.title] = id
            titleToDocId[newDoc.title] = id
            importedQuestions += com.example.data.QuizCodec.decodeQuestions(newDoc.questionsJson).size
        }

        // 2) 作答记录（去重）
        val existingAttemptKeys = currentAttempts.map {
            Triple(it.quizTitle, it.completedAt, it.score)
        }.toMutableSet()
        var importedAttempts = 0
        for (xa in content.data.attempts) {
            val docId = titleToDocId[xa.documentTitle] ?: continue
            val key = Triple(xa.documentTitle, xa.completedAt, xa.score)
            if (!existingAttemptKeys.add(key)) continue
            insertAttempt(
                QuizAttempt(
                    documentId = docId,
                    quizTitle = xa.documentTitle,
                    score = xa.score,
                    totalQuestions = xa.totalQuestions,
                    answersJson = xa.answersJson,
                    completedAt = xa.completedAt,
                    durationSeconds = xa.durationSeconds.coerceAtLeast(0L),
                )
            )
            importedAttempts++
        }

        // 3) 题目状态键（已掌握/收藏/重点/斩题）
        val keys = content.data.masteredKeys.toSet()
        if (keys.isNotEmpty()) mergeMasteredKeys(keys)
        val favoriteKeys = content.data.favoriteKeys.toSet()
        if (favoriteKeys.isNotEmpty()) mergeFavoriteKeys(favoriteKeys)
        val importantKeys = content.data.importantKeys.toSet()
        if (importantKeys.isNotEmpty()) mergeImportantKeys(importantKeys)
        val slashedKeys = content.data.slashedKeys.toSet()
        if (slashedKeys.isNotEmpty()) mergeSlashedKeys(slashedKeys)

        // 4) 配图
        var importedImages = 0
        for ((name, bytes) in content.images) {
            if (name.isBlank() || name.contains("..") || name.contains('/') || name.contains('\\')) continue
            writeImage(name, bytes)
            importedImages++
        }

        return XxtMergeResult(
            importedDocuments = importedDocs,
            skippedDocuments = skippedDocs,
            importedQuestions = importedQuestions,
            importedAttempts = importedAttempts,
            importedMastered = keys.size,
            importedImages = importedImages,
        )
    }

    /** 把当前本地数据打包为 `.xxt` 字节（全量备份；attempts/mastered/状态键/版本信息可选）。 */
    fun buildBackup(
        documents: List<QuizDocument>,
        attempts: List<QuizAttempt>,
        masteredKeys: Set<String>,
        images: Map<String, ByteArray> = emptyMap(),
        favoriteKeys: Set<String> = emptySet(),
        importantKeys: Set<String> = emptySet(),
        slashedKeys: Set<String> = emptySet(),
        appVersionName: String = "",
        appVersionCode: Int = 0,
        dbVersion: Int = 0,
    ): ByteArray = XxtArchive.write(
        documents = documents.map { XxtArchive.documentOf(it) },
        attempts = attempts.map { XxtArchive.attemptOf(it) },
        masteredKeys = masteredKeys,
        images = images,
        favoriteKeys = favoriteKeys,
        importantKeys = importantKeys,
        slashedKeys = slashedKeys,
        appVersionName = appVersionName,
        appVersionCode = appVersionCode,
        dbVersion = dbVersion,
    )

    /**
     * 导出单个题库为标准 xxt 题库包（不含作答历史与掌握状态）。
     *
     * @param images 题目配图的 文件名 -> 字节；非空时随包写入 `images/` 目录，
     *               接收方导入后按同名文件还原，题目里的 `images` 引用因此保持有效。
     */
    fun buildBankPackage(
        doc: QuizDocument,
        images: Map<String, ByteArray> = emptyMap(),
        appVersionName: String = "",
        appVersionCode: Int = 0,
        dbVersion: Int = 0,
    ): ByteArray = XxtArchive.write(
        documents = listOf(XxtArchive.documentOf(doc)),
        images = images,
        appVersionName = appVersionName,
        appVersionCode = appVersionCode,
        dbVersion = dbVersion,
    )
}
