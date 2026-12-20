package com.example.importer

import com.example.data.QuizAttempt
import com.example.data.QuizDocument
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * 自定义 `.xxt` 题库/备份容器。
 *
 * 结构是一个 ZIP：
 * - `manifest.json`：格式标识、版本、导出时间、各表条目数、题库标题列表
 * - `data.json`：题库（documents）、作答记录（attempts）、已掌握题键（masteredKeys）、
 *   学习记录（studyLogs，可选）、配图文件索引
 * - `images/<file>`：题干配图的原始字节
 *
 * `.xxt` 同时承担「全量备份」与「标准题库导出/导入」两种用途：
 * - 导出时 `data.json` 里 attempts/masteredKeys 可为空数组（纯题库包）；
 * - 导入时按标题/内容做增量合并，不覆盖已有题库。
 */
@JsonClass(generateAdapter = true)
data class XxtManifest(
    val app: String = "xiaoxintiku",
    val format: String = "xxt",
    val version: Int = 1,
    val exportedAt: Long = System.currentTimeMillis(),
    val documentCount: Int = 0,
    val attemptCount: Int = 0,
    val questionCount: Int = 0,
    val bankTitles: List<String> = emptyList(),
    val imageFiles: List<String> = emptyList(),
)

@JsonClass(generateAdapter = true)
data class XxtDocument(
    val title: String = "",
    val fileName: String = "",
    val extractedText: String = "",
    val summary: String = "",
    val questionsJson: String = "[]",
    val createdAt: Long = 0L,
)

@JsonClass(generateAdapter = true)
data class XxtAttempt(
    val documentTitle: String = "",
    val score: Int = 0,
    val totalQuestions: Int = 0,
    val answersJson: String = "",
    val completedAt: Long = 0L,
    val durationSeconds: Long = 0L,
)

@JsonClass(generateAdapter = true)
data class XxtData(
    val documents: List<XxtDocument> = emptyList(),
    val attempts: List<XxtAttempt> = emptyList(),
    val masteredKeys: List<String> = emptyList(),
    /** 本包携带的配图文件名列表（与 images/ 下的条目对应） */
    val images: List<String> = emptyList(),
)

data class XxtArchiveContent(
    val manifest: XxtManifest,
    val data: XxtData,
    /** 文件名 -> 字节 */
    val images: Map<String, ByteArray>,
)

object XxtArchive {

    const val EXTENSION = "xxt"
    private const val ENTRY_MANIFEST = "manifest.json"
    private const val ENTRY_DATA = "data.json"
    private const val DIR_IMAGES = "images/"
    private const val MAX_ENTRY_BYTES = 16 * 1024 * 1024
    private const val MAX_TOTAL_BYTES = 64 * 1024 * 1024

    private fun readEntryBounded(zis: ZipInputStream, maxEntryBytes: Int, remainingBudget: Int): ByteArray {
        val limit = minOf(maxEntryBytes, remainingBudget)
        if (limit <= 0) throw IllegalArgumentException(".xxt 文件解压体积超过安全上限")
        val bos = ByteArrayOutputStream()
        val buf = ByteArray(8 * 1024)
        var total = 0
        while (true) {
            val n = zis.read(buf)
            if (n < 0) break
            total += n
            if (total > limit) throw IllegalArgumentException(".xxt 文件内容过大，已拒绝读取")
            bos.write(buf, 0, n)
        }
        return bos.toByteArray()
    }

    private val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()
    private val manifestAdapter = moshi.adapter(XxtManifest::class.java)
    private val dataAdapter = moshi.adapter(XxtData::class.java)
    private val questionListAdapter = moshi.adapter<List<com.example.model.QuizQuestion>>(
        Types.newParameterizedType(List::class.java, com.example.model.QuizQuestion::class.java)
    )

    /** 生成 `.xxt` 字节。 */
    fun write(
        documents: List<XxtDocument>,
        attempts: List<XxtAttempt> = emptyList(),
        masteredKeys: Set<String> = emptySet(),
        images: Map<String, ByteArray> = emptyMap(),
    ): ByteArray {
        val questionCount = documents.sumOf { doc ->
            runCatching { questionListAdapter.fromJson(doc.questionsJson)?.size ?: 0 }.getOrDefault(0)
        }
        val manifest = XxtManifest(
            exportedAt = System.currentTimeMillis(),
            documentCount = documents.size,
            attemptCount = attempts.size,
            questionCount = questionCount,
            bankTitles = documents.map { it.title },
            imageFiles = images.keys.sorted(),
        )
        val data = XxtData(
            documents = documents,
            attempts = attempts,
            masteredKeys = masteredKeys.toList(),
            images = images.keys.sorted(),
        )

        val bos = ByteArrayOutputStream()
        ZipOutputStream(bos).use { zos ->
            zos.putNextEntry(ZipEntry(ENTRY_MANIFEST))
            zos.write(manifestAdapter.toJson(manifest).toByteArray(Charsets.UTF_8))
            zos.closeEntry()

            zos.putNextEntry(ZipEntry(ENTRY_DATA))
            zos.write(dataAdapter.toJson(data).toByteArray(Charsets.UTF_8))
            zos.closeEntry()

            for ((name, bytes) in images) {
                zos.putNextEntry(ZipEntry(DIR_IMAGES + name))
                zos.write(bytes)
                zos.closeEntry()
            }
        }
        return bos.toByteArray()
    }

    /** 读取 `.xxt` 字节；不是合法 xxt 时抛 IllegalArgumentException。 */
    fun read(bytes: ByteArray): XxtArchiveContent {
        var manifestJson: String? = null
        var dataJson: String? = null
        val images = LinkedHashMap<String, ByteArray>()

        var totalExtracted = 0
        ZipInputStream(bytes.inputStream()).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                if (!entry.isDirectory) {
                    val remaining = MAX_TOTAL_BYTES - totalExtracted
                    when {
                        entry.name == ENTRY_MANIFEST -> {
                            val content = readEntryBounded(zis, MAX_ENTRY_BYTES, remaining)
                            totalExtracted += content.size
                            manifestJson = String(content, Charsets.UTF_8)
                        }
                        entry.name == ENTRY_DATA -> {
                            val content = readEntryBounded(zis, MAX_ENTRY_BYTES, remaining)
                            totalExtracted += content.size
                            dataJson = String(content, Charsets.UTF_8)
                        }
                        entry.name.startsWith(DIR_IMAGES) -> {
                            val imgName = entry.name.removePrefix(DIR_IMAGES)
                            if (imgName.isNotBlank() && !imgName.contains("..") && !imgName.contains('/') && !imgName.contains('\\')) {
                                val content = readEntryBounded(zis, MAX_ENTRY_BYTES, remaining)
                                totalExtracted += content.size
                                images[imgName] = content
                            }
                        }
                    }
                }
                entry = zis.nextEntry
            }
        }
        if (manifestJson == null || dataJson == null) {
            throw IllegalArgumentException("不是有效的 .xxt 文件（缺少 manifest.json 或 data.json）")
        }
        val manifest = runCatching { manifestAdapter.fromJson(manifestJson) }.getOrNull()
            ?: throw IllegalArgumentException("manifest.json 解析失败")
        if (manifest.format != "xxt") {
            throw IllegalArgumentException("文件格式标识不是 xxt")
        }
        val data = runCatching { dataAdapter.fromJson(dataJson) }.getOrNull()
            ?: throw IllegalArgumentException("data.json 解析失败")
        return XxtArchiveContent(manifest, data, images)
    }

    /** 由文档构建导出条目。 */
    fun documentOf(doc: QuizDocument): XxtDocument = XxtDocument(
        title = doc.title,
        fileName = doc.fileName,
        extractedText = doc.extractedText,
        summary = doc.summary,
        questionsJson = doc.questionsJson,
        createdAt = doc.createdAt,
    )

    fun attemptOf(attempt: QuizAttempt): XxtAttempt = XxtAttempt(
        documentTitle = attempt.quizTitle,
        score = attempt.score,
        totalQuestions = attempt.totalQuestions,
        answersJson = attempt.answersJson,
        completedAt = attempt.completedAt,
        durationSeconds = attempt.durationSeconds,
    )
}
