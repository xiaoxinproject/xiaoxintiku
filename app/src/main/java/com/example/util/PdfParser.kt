package com.example.util

import android.util.Log
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.zip.Inflater

object PdfParser {
    private const val TAG = "PdfParser"

    /**
     * 当 PDF 中提取不到任何文本（典型情况：纯图片扫描件）时返回的固定提示。
     * 调用方通过 [isTextless] 判断，进而回退到本地 OCR。
     */
    const val NO_TEXT_MESSAGE = "无法提取 PDF 文本内容。请确保该 PDF 文件是文字版（而非纯图片扫描件）。"

    /** 判断 [extractText] 的返回值是否代表「没有可提取的文本」。 */
    fun isTextless(text: String): Boolean =
        text.isBlank() || text.trim() == NO_TEXT_MESSAGE

    fun extractText(inputStream: InputStream): String {
        try {
            val bytes = inputStream.readBytes()
            return parsePdfBytes(bytes)
        } catch (e: Exception) {
            Log.e(TAG, "Error extracting text from PDF", e)
            throw e
        }
    }

    private fun parsePdfBytes(bytes: ByteArray): String {
        val result = StringBuilder()
        var index = 0
        
        while (index < bytes.size) {
            // Find "stream" and "endstream"
            val streamStartIndex = findBytes(bytes, "stream".toByteArray(Charsets.US_ASCII), index)
            if (streamStartIndex == -1) break
            
            // Find the end of the stream
            val streamEndIndex = findBytes(bytes, "endstream".toByteArray(Charsets.US_ASCII), streamStartIndex)
            if (streamEndIndex == -1) break
            
            // Move index forward for next searches
            index = streamEndIndex + 9
            
            // Extract stream content bytes. Stream is followed by CR, LF or CRLF
            var dataStart = streamStartIndex + 6
            if (dataStart < bytes.size && bytes[dataStart] == '\r'.code.toByte()) dataStart++
            if (dataStart < bytes.size && bytes[dataStart] == '\n'.code.toByte()) dataStart++
            
            var dataEnd = streamEndIndex
            // Truncate trailing whitespace before "endstream"
            while (dataEnd > dataStart && (bytes[dataEnd - 1] == '\r'.code.toByte() || bytes[dataEnd - 1] == '\n'.code.toByte() || bytes[dataEnd - 1] == ' '.code.toByte())) {
                dataEnd--
            }
            
            if (dataEnd <= dataStart) continue
            
            val streamBytes = bytes.copyOfRange(dataStart, dataEnd)
            
            // Check if this stream is FlateDecoded by searching backwards for "/Filter"
            val searchStart = maxOf(0, streamStartIndex - 1000)
            val headerBytes = bytes.copyOfRange(searchStart, streamStartIndex)
            val headerText = String(headerBytes, Charsets.US_ASCII)
            
            val isFlateDecoded = headerText.contains("/FlateDecode") || headerText.contains("/Flate")
            
            val decompressedBytes = if (isFlateDecoded) {
                try {
                    decompressFlate(streamBytes)
                } catch (e: Exception) {
                    null
                }
            } else {
                streamBytes
            }
            
            if (decompressedBytes != null) {
                val textSegment = extractTextFromStream(decompressedBytes)
                if (textSegment.isNotBlank()) {
                    result.append(textSegment).append("\n")
                }
            }
        }
        
        val output = result.toString().trim()
        if (output.isBlank()) {
            return NO_TEXT_MESSAGE
        }
        
        return output
    }

    private const val MAX_STREAM_DECOMPRESSED_BYTES = 16 * 1024 * 1024

    private fun decompressFlate(data: ByteArray): ByteArray {
        val inflater = Inflater()
        inflater.setInput(data)
        val outputStream = ByteArrayOutputStream()
        val buffer = ByteArray(2048)
        try {
            var total = 0
            while (!inflater.finished()) {
                val count = inflater.inflate(buffer)
                if (count == 0) {
                    if (inflater.needsInput() || inflater.needsDictionary() || inflater.finished()) {
                        break
                    }
                    break
                }
                total += count
                if (total > MAX_STREAM_DECOMPRESSED_BYTES) break
                outputStream.write(buffer, 0, count)
            }
        } catch (e: Exception) {
            // If decompression fails partly, return whatever we have decompressed
        } finally {
            inflater.end()
        }
        return outputStream.toByteArray()
    }

    private fun extractTextFromStream(decompressed: ByteArray): String {
        // Look for parenthesized strings ( ... ) and hexadecimal strings < ... > inside text streams
        val content = String(decompressed, Charsets.UTF_8)
        val sb = StringBuilder()
        
        var i = 0
        while (i < content.length) {
            val c = content[i]
            if (c == '(') {
                val start = i + 1
                var depth = 1
                var end = start
                while (end < content.length && depth > 0) {
                    val curr = content[end]
                    if (curr == '(' && content[end - 1] != '\\') {
                        depth++
                    } else if (curr == ')' && content[end - 1] != '\\') {
                        depth--
                    }
                    if (depth > 0) end++
                }
                
                if (end < content.length) {
                    val literal = content.substring(start, end)
                    val decoded = decodePdfString(literal)
                    if (decoded.any { it.code in 0x4E00..0x9FA5 || it.isLetterOrDigit() }) {
                        sb.append(decoded).append(" ")
                    }
                    i = end + 1
                } else {
                    break
                }
            } else if (c == '<') {
                val end = content.indexOf('>', i)
                if (end != -1 && end - i > 1) {
                    val hex = content.substring(i + 1, end).filter { it.isLetterOrDigit() }
                    if (hex.length % 2 == 0) {
                        try {
                            val decodedHex = hexToUtf8(hex)
                            if (decodedHex.isNotBlank()) {
                                sb.append(decodedHex).append(" ")
                            }
                        } catch (e: Exception) {
                            // ignore hex decoding errors
                        }
                    }
                    i = end + 1
                } else {
                    i++
                }
            } else {
                i++
            }
        }
        
        return sb.toString().trim()
    }

    private fun decodePdfString(s: String): String {
        val sb = StringBuilder()
        var i = 0
        while (i < s.length) {
            val c = s[i]
            if (c == '\\' && i + 1 < s.length) {
                val next = s[i + 1]
                if (next.isDigit()) {
                    var octalStr = ""
                    var j = i + 1
                    while (j < s.length && j < i + 4 && s[j].isDigit() && s[j].digitToInt() < 8) {
                        octalStr += s[j]
                        j++
                    }
                    try {
                        val charCode = octalStr.toInt(8)
                        sb.append(charCode.toChar())
                    } catch (e: Exception) {
                        sb.append(octalStr)
                    }
                    i = j
                } else {
                    when (next) {
                        'n' -> sb.append('\n')
                        'r' -> sb.append('\r')
                        't' -> sb.append('\t')
                        'b' -> sb.append('\b')
                        'f' -> sb.append('\u000C')
                        '(' -> sb.append('(')
                        ')' -> sb.append(')')
                        '\\' -> sb.append('\\')
                        else -> sb.append(next)
                    }
                    i += 2
                }
            } else {
                sb.append(c)
                i++
            }
        }
        return sb.toString()
    }

    private fun hexToUtf8(hex: String): String {
        if (hex.length >= 4) {
            val sb = StringBuilder()
            var i = 0
            while (i < hex.length - 3) {
                val byte1 = hex.substring(i, i + 2).toInt(16)
                val byte2 = hex.substring(i + 2, i + 4).toInt(16)
                val charCode = (byte1 shl 8) or byte2
                if (charCode != 0xFEFF) {
                    sb.append(charCode.toChar())
                }
                i += 4
            }
            return sb.toString()
        }
        
        val bytes = ByteArray(hex.length / 2)
        for (i in bytes.indices) {
            val index = i * 2
            val v = hex.substring(index, index + 2).toInt(16)
            bytes[i] = v.toByte()
        }
        return String(bytes, Charsets.UTF_8)
    }

    private fun findBytes(source: ByteArray, target: ByteArray, startIndex: Int): Int {
        if (target.isEmpty()) return -1
        for (i in startIndex..source.size - target.size) {
            var found = true
            for (j in target.indices) {
                if (source[i + j] != target[j]) {
                    found = false
                    break
                }
            }
            if (found) return i
        }
        return -1
    }
}
