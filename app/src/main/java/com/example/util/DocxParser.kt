package com.example.util

import android.util.Log
import com.example.importer.ImageMarker
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.zip.ZipInputStream

/**
 * Word `.docx` 文本 + 配图抽取。
 *
 * docx 是 ZIP：正文在 `word/document.xml`，图片在 `word/media/`。
 * 正文里 `<w:drawing>` / `<w:pict>` 引用的图片关系（r:embed）对应
 * `word/_rels/document.xml.rels` 里的 Target（如 `media/image1.png`）。
 *
 * 抽取结果：
 * - `text`：正文文本，图片所在段落处插入 `[[IMG:文件名]]` 标记
 * - `images`：`文件名 -> 原始字节`（由调用方决定保存位置）
 */
data class DocxExtractionResult(
    val text: String,
    val images: Map<String, ByteArray>,
)

object DocxParser {
    private const val TAG = "DocxParser"
    private const val MAX_ENTRY_BYTES = 16 * 1024 * 1024
    private const val MAX_TOTAL_BYTES = 64 * 1024 * 1024

    private fun readEntryBounded(zip: ZipInputStream, remainingBudget: Int): ByteArray {
        val limit = minOf(MAX_ENTRY_BYTES, remainingBudget)
        if (limit <= 0) throw IllegalArgumentException("DOCX 解压体积超过安全上限")
        val bos = ByteArrayOutputStream()
        val buf = ByteArray(8 * 1024)
        var total = 0
        while (true) {
            val n = zip.read(buf)
            if (n < 0) break
            total += n
            if (total > limit) throw IllegalArgumentException("DOCX 内容过大，已拒绝读取")
            bos.write(buf, 0, n)
        }
        return bos.toByteArray()
    }

    fun extractText(inputStream: InputStream): String = extractWithImages(inputStream).text

    /**
     * 抽取正文与内嵌图片；无法解析图片关系时退化为纯文本抽取。
     */
    fun extractWithImages(inputStream: InputStream): DocxExtractionResult {
        try {
            val entries = mutableMapOf<String, ByteArray>()
            var totalExtracted = 0
            ZipInputStream(inputStream).use { zip ->
                var entry = zip.nextEntry
                while (entry != null) {
                    if (!entry.isDirectory && (entry.name == "word/document.xml" ||
                            entry.name.startsWith("word/media/") ||
                            entry.name == "word/_rels/document.xml.rels")
                    ) {
                        val content = readEntryBounded(zip, MAX_TOTAL_BYTES - totalExtracted)
                        totalExtracted += content.size
                        entries[entry.name] = content
                    }
                    entry = zip.nextEntry
                }
            }
            val documentXml = entries["word/document.xml"]?.let { String(it, Charsets.UTF_8) }
                ?: return DocxExtractionResult("", emptyMap())

            val rels = parseRels(entries["word/_rels/document.xml.rels"]?.let { String(it, Charsets.UTF_8) })
            val media = entries.filterKeys { it.startsWith("word/media/") }
                .mapKeys { it.key.removePrefix("word/media/") }
                .filterKeys { QuestionImageStore.isSafeName(it) }

            // 只为正文实际引用到的 media 保留（无 rId 时保留全部）
            val (text, usedMedia) = parseDocumentXml(documentXml, rels, media)
            val extractedImages = media.filterKeys { it in usedMedia }
            if (extractedImages.isEmpty()) {
                // 没有可识别的关系映射时，仍返回正文文本
                return DocxExtractionResult(text.ifBlank { parseXmlText(documentXml) }, emptyMap())
            }
            return DocxExtractionResult(text, extractedImages)
        } catch (e: Exception) {
            Log.e(TAG, "Error extracting text from docx", e)
            throw e
        }
    }

    /** rels: rId -> media 文件名（如 image1.png） */
    internal fun parseRels(relsXml: String?): Map<String, String> {
        if (relsXml.isNullOrBlank()) return emptyMap()
        val result = mutableMapOf<String, String>()
        val regex = Regex("""<Relationship\b[^>]*>""")
        for (match in regex.findAll(relsXml)) {
            val tag = match.value
            val id = attr(tag, "Id") ?: continue
            val target = attr(tag, "Target") ?: continue
            if (target.contains("media/")) {
                result[id] = target.substringAfterLast('/')
            }
        }
        return result
    }

    private fun attr(tag: String, name: String): String? {
        val regex = Regex("""\b${Regex.escape(name)}\s*=\s*"([^"]*)"""")
        return regex.find(tag)?.groupValues?.get(1)
    }

    /**
     * 解析 document.xml：产出带 `[[IMG:xxx]]` 标记的文本与实际使用到的媒体文件名。
     */
    private fun parseDocumentXml(
        xmlContent: String,
        rels: Map<String, String>,
        media: Map<String, ByteArray>,
    ): Pair<String, Set<String>> {
        val used = mutableSetOf<String>()
        val sb = StringBuilder()
        try {
            val factory = XmlPullParserFactory.newInstance()
            factory.isNamespaceAware = true
            val parser = factory.newPullParser()
            parser.setInput(xmlContent.reader())
            var eventType = parser.eventType
            var drawingDepth = 0
            var skippedFallbackDepth = 0
            while (eventType != XmlPullParser.END_DOCUMENT) {
                when (eventType) {
                    XmlPullParser.START_TAG -> {
                        val name = parser.name ?: ""
                        when (name) {
                            "t" -> if (skippedFallbackDepth == 0) sb.append(parser.nextText())
                            "drawing", "pict" -> drawingDepth++
                            "Fallback" -> skippedFallbackDepth++
                            "blip", "imagedata" -> {
                                // r:embed 或 r:id；跳过 AlternateContent/Fallback 中的重复图片
                                val embed = parser.getAttributeValue(
                                    "http://schemas.openxmlformats.org/officeDocument/2006/relationships", "embed"
                                ) ?: parser.getAttributeValue(
                                    "http://schemas.openxmlformats.org/officeDocument/2006/relationships", "id"
                                ) ?: parser.getAttributeValue(null, "embed") ?: parser.getAttributeValue(null, "id")
                                if (embed != null && drawingDepth > 0 && skippedFallbackDepth == 0) {
                                    val fileName = rels[embed]
                                    if (fileName != null && media.containsKey(fileName)) {
                                        used.add(fileName)
                                        sb.append(ImageMarker.marker(fileName))
                                    }
                                }
                            }
                        }
                    }
                    XmlPullParser.END_TAG -> {
                        val name = parser.name ?: ""
                        when (name) {
                            "p" -> if (skippedFallbackDepth == 0) sb.append("\n\n")
                            "drawing", "pict" -> if (drawingDepth > 0) drawingDepth--
                            "Fallback" -> if (skippedFallbackDepth > 0) skippedFallbackDepth--
                        }
                    }
                }
                eventType = parser.next()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error parsing document XML", e)
            return parseXmlText(xmlContent) to used
        }
        return sb.toString().trim() to used
    }

    private fun parseXmlText(xmlContent: String): String {
        val builder = StringBuilder()
        try {
            val factory = XmlPullParserFactory.newInstance()
            factory.isNamespaceAware = true
            val parser = factory.newPullParser()
            parser.setInput(xmlContent.reader())
            var eventType = parser.eventType
            while (eventType != XmlPullParser.END_DOCUMENT) {
                val name = parser.name
                when (eventType) {
                    XmlPullParser.START_TAG -> {
                        if (name == "t" || name == "w:t") {
                            builder.append(parser.nextText())
                        }
                    }
                    XmlPullParser.END_TAG -> {
                        if (name == "p" || name == "w:p") {
                            builder.append("\n\n")
                        }
                    }
                }
                eventType = parser.next()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error parsing document XML", e)
            return extractTextUsingRegex(xmlContent)
        }
        return builder.toString().trim()
    }

    private fun extractTextUsingRegex(xmlContent: String): String {
        val cleanedText = StringBuilder()
        val pPattern = java.util.regex.Pattern.compile("<w:p(?: [^>]*)?>(.*?)</w:p>")
        val tPattern = java.util.regex.Pattern.compile("<w:t(?: [^>]*)?>(.*?)</w:t>")

        val pMatcher = pPattern.matcher(xmlContent)
        while (pMatcher.find()) {
            val pContent = pMatcher.group(1) ?: ""
            val tMatcher = tPattern.matcher(pContent)
            while (tMatcher.find()) {
                val text = tMatcher.group(1) ?: ""
                val decoded = text
                    .replace("&amp;", "&")
                    .replace("&lt;", "<")
                    .replace("&gt;", ">")
                    .replace("&quot;", "\"")
                    .replace("&apos;", "'")
                cleanedText.append(decoded)
            }
            cleanedText.append("\n\n")
        }

        if (cleanedText.isEmpty()) {
            val tagPattern = java.util.regex.Pattern.compile("<[^>]+>")
            val stripped = tagPattern.matcher(xmlContent).replaceAll("")
            return stripped.trim()
        }
        return cleanedText.toString().trim()
    }
}
