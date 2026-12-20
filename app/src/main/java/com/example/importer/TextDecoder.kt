package com.example.importer

import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

/**
 * 文本文件编码探测与解码。
 *
 * 中文题库文件来源杂：Windows 记事本常是 GBK/GB18030，Word 另存为可能是 UTF-16 LE，
 * 现代工具输出 UTF-8（可能带 BOM）。直接 `String(bytes, UTF_8)` 会把 GBK 文件解成乱码，
 * 后续解析全部失效。这里按 BOM → 严格 UTF-8 → GB18030 → UTF-8 回退的顺序探测。
 *
 * 纯 Kotlin，不依赖 Android，便于单元测试。
 */
object TextDecoder {

    private val GB18030: Charset = Charset.forName("GB18030")

    /**
     * 解码字节数组为文本，并剥离可能存在的 BOM。
     *
     * @return 解码后的文本（永不为 null）
     */
    fun decode(bytes: ByteArray): String {
        if (bytes.isEmpty()) return ""

        // 1) BOM 优先
        if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()) {
            return String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
        }
        if (bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) {
            return String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
        }
        if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
            return String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
        }

        // 2) 严格 UTF-8（非法字节序列会抛异常）
        decodeStrictUtf8(bytes)?.let { return it }

        // 3) GB18030（GBK 的超集，覆盖常见中文 Windows 编码）
        val gb = runCatching {
            val decoder = GB18030.newDecoder()
                .onMalformedInput(CodingErrorAction.REPLACE)
                .onUnmappableCharacter(CodingErrorAction.REPLACE)
            decoder.decode(ByteBuffer.wrap(bytes)).toString()
        }.getOrNull()
        if (gb != null && looksMostlyReadable(gb)) return gb

        // 4) 最后回退：宽松 UTF-8
        return String(bytes, Charsets.UTF_8)
    }

    private fun decodeStrictUtf8(bytes: ByteArray): String? = try {
        val decoder = Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        decoder.decode(ByteBuffer.wrap(bytes)).toString()
    } catch (t: Throwable) {
        null
    }

    /**
     * 简单启发式：文本里「替换字符 U+FFFD」与大量私有区字符占比过高，认为解码失败。
     */
    private fun looksMostlyReadable(text: String): Boolean {
        if (text.isEmpty()) return true
        val sample = text.take(4000)
        var bad = 0
        for (c in sample) {
            if (c == '\uFFFD' || c in '\uE000'..'\uF8FF') bad++
        }
        return bad.toFloat() / sample.length < 0.05f
    }

    /**
     * 判断解码后的文本是否像乱码（用于选择解析路径）。
     */
    fun looksGarbled(text: String): Boolean {
        if (text.isEmpty()) return false
        val sample = text.take(2000)
        var bad = 0
        for (c in sample) {
            if (c == '\uFFFD') bad++
        }
        return bad.toFloat() / sample.length > 0.05f
    }
}
