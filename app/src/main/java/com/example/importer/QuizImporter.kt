package com.example.importer

import android.content.Context
import android.net.Uri
import com.example.util.DocxParser
import com.example.util.PdfParser
import java.io.InputStream

/**
 * 统一文件读取与格式判定：按扩展名 → MIME → 内容魔数/文本启发式，判断一个输入文件
 * 应该走哪条导入链（docx / pdf / xxt / json / markdown / 纯文本 / 图片）。
 */
object QuizImporter {

    enum class Kind { DOCX, PDF, XXT, JSON, MARKDOWN, TEXT, UNKNOWN }

    data class LoadedFile(
        val fileName: String,
        val kind: Kind,
        /** 文本类文件解码后的文本（已做 Markdown 规范化，若适用） */
        val text: String = "",
        /** 原始字节（.xxt / .json 需要） */
        val bytes: ByteArray? = null,
    )

    /** 判定扩展名对应的类型。 */
    fun kindOf(fileName: String, mime: String? = null): Kind {
        val lower = fileName.lowercase()
        return when {
            lower.endsWith(".docx") -> Kind.DOCX
            lower.endsWith(".pdf") -> Kind.PDF
            lower.endsWith(".xxt") -> Kind.XXT
            lower.endsWith(".json") -> Kind.JSON
            lower.endsWith(".md") || lower.endsWith(".markdown") -> Kind.MARKDOWN
            lower.endsWith(".txt") -> Kind.TEXT
            else -> when (mime) {
                "application/pdf" -> Kind.PDF
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document" -> Kind.DOCX
                "application/json" -> Kind.JSON
                "text/markdown", "text/x-markdown" -> Kind.MARKDOWN
                "text/plain" -> Kind.TEXT
                else -> Kind.UNKNOWN
            }
        }
    }

    /**
     * 读取文件内容并分流。
     * - 文本类：按 BOM/UTF-8/GB18030 探测解码；Markdown 额外做标记规范化
     * - `.xxt`/`.json`：保留原始字节供容器/题库解析
     * - `.docx`/`.pdf`：由调用方用原有解析器处理（本函数只给出 Kind 与文件名）
     */
    fun load(context: Context, uri: Uri, fileName: String, mime: String? = null): LoadedFile {
        val kind = kindOf(fileName, mime)
        return when (kind) {
            Kind.DOCX, Kind.PDF -> LoadedFile(fileName = fileName, kind = kind)
            Kind.XXT, Kind.JSON -> {
                val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    ?: throw IllegalArgumentException("无法读取所选文件")
                LoadedFile(fileName = fileName, kind = kind, bytes = bytes)
            }
            Kind.MARKDOWN, Kind.TEXT -> {
                val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    ?: throw IllegalArgumentException("无法读取所选文件")
                val decoded = TextDecoder.decode(bytes)
                val text = if (kind == Kind.MARKDOWN) MarkdownToText.normalize(decoded) else decoded
                LoadedFile(fileName = fileName, kind = kind, text = text, bytes = bytes)
            }
            Kind.UNKNOWN -> {
                // 内容启发式：看是否是 zip（docx/xxt）或 PDF 头，否则当纯文本
                val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    ?: throw IllegalArgumentException("无法读取所选文件")
                val sniffed = sniff(kind, bytes) ?: return LoadedFile(fileName, Kind.UNKNOWN, bytes = bytes)
                if (sniffed == Kind.TEXT || sniffed == Kind.MARKDOWN) {
                    LoadedFile(fileName, sniffed, text = TextDecoder.decode(bytes), bytes = bytes)
                } else {
                    LoadedFile(fileName, sniffed, bytes = bytes)
                }
            }
        }
    }

    /** 用文件头魔数判断类型：PDF(`%PDF`)、ZIP(看内部条目名)、否则当文本。 */
    fun sniff(fallback: Kind, bytes: ByteArray): Kind? {
        if (bytes.isEmpty()) return fallback
        if (bytes.size >= 4 && bytes[0] == '%'.code.toByte() && bytes[1] == 'P'.code.toByte() &&
            bytes[2] == 'D'.code.toByte() && bytes[3] == 'F'.code.toByte()
        ) return Kind.PDF
        if (bytes.size >= 4 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte()) {
            // ZIP：区分 docx 与 xxt（查字节串里是否含 "word/document.xml" 或 "manifest.json"）
            val probe = String(bytes, 0, minOf(bytes.size, 200_000), Charsets.ISO_8859_1)
            return when {
                probe.contains("word/document.xml") -> Kind.DOCX
                probe.contains("data.json") && probe.contains("manifest.json") -> Kind.XXT
                else -> Kind.UNKNOWN
            }
        }
        val trimmed = String(bytes, 0, minOf(bytes.size, 64), Charsets.ISO_8859_1).trimStart()
        if (trimmed.startsWith("{") || trimmed.startsWith("[")) return Kind.JSON
        return Kind.TEXT
    }

    /** 从已有 Uri 读取纯文本（供 docx/pdf 抽取复用）。 */
    fun extractDocumentText(context: Context, uri: Uri, kind: Kind): String {
        val stream: InputStream = context.contentResolver.openInputStream(uri)
            ?: throw IllegalArgumentException("无法读取所选文件，InputStream 为空")
        return stream.use { s ->
            when (kind) {
                Kind.PDF -> PdfParser.extractText(s)
                else -> DocxParser.extractText(s)
            }
        }
    }
}
