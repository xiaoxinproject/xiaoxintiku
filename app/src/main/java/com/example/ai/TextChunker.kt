package com.example.ai

/**
 * 长文本分块器：按段落/题号边界切块，避免一次请求被截断丢题。
 *
 * 纯 Kotlin，可单测。
 */
object TextChunker {

    /**
     * 把文本按 [maxChars] 切块。优先在空行/题号起止处切分，找不到就退化为硬切。
     */
    fun split(text: String, maxChars: Int = 6000): List<String> {
        val limit = maxChars.coerceAtLeast(500)
        val normalized = text.replace("\r\n", "\n").replace('\r', '\n').trim()
        if (normalized.isEmpty()) return emptyList()
        if (normalized.length <= limit) return listOf(normalized)

        val chunks = mutableListOf<String>()
        val lines = normalized.split('\n')
        val buf = StringBuilder()
        val questionStart = Regex("""^\s*(?:\(|（)?\d{1,4}\s*[.、．)）]""")

        fun flush() {
            val s = buf.toString().trim()
            if (s.isNotEmpty()) chunks.add(s)
            buf.setLength(0)
        }

        for (line in lines) {
            val candidateLen = buf.length + line.length + 1
            // 题号处是天然切块点：当前块已积累一半以上容量时，遇到新题号就提前切，
            // 宁可块略小也要保证同一道题不跨块。
            if (buf.isNotEmpty() && questionStart.containsMatchIn(line) &&
                (candidateLen > limit || buf.length >= limit * 0.5)
            ) {
                flush()
            } else if (candidateLen > limit && buf.isNotEmpty()) {
                // 非题号行：到上限就切（硬切兜底）
                flush()
            }
            if (line.length > limit) {
                // 单行超长：先 flush 再硬切
                flush()
                var start = 0
                while (start < line.length) {
                    val end = minOf(start + limit, line.length)
                    chunks.add(line.substring(start, end))
                    start = end
                }
                continue
            }
            if (buf.isNotEmpty()) buf.append('\n')
            buf.append(line)
        }
        flush()
        return chunks
    }
}
