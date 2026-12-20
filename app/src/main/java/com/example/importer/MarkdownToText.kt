package com.example.importer

/**
 * Markdown 题库文本规范化：把常见排版标记降级为纯文本，供 [TextQuestionParser] 离线解析。
 *
 * 处理范围（对照「刷了个题」的做法）：
 * - 代码块围栏去掉、内容保留
 * - 行内代码、粗体、斜体、删除线去掉标记保留内容
 * - 链接 `[文本](url)` → 文本，图片 `![alt](url)` → alt
 * - 引用 `>`、无序列表前缀 `- ` / `* ` / `+ ` 去掉
 * - 独立分隔线 `---` / `***` / `___` 丢弃（表格的 `| --- |` 保留）
 * - 标题 `#` 行原样保留（作为章节/题型分组）
 * - 数学区 `$...$` / `$$...$$` 一个字符都不改
 *
 * 纯 Kotlin，无 Android 依赖。
 */
object MarkdownToText {

    private val HR_LINE = Regex("""^\s*([-*_])(\s*\1){2,}\s*$""")
    private val HEADING = Regex("""^\s{0,3}#{1,6}\s+.*$""")
    private val TABLE_ROW = Regex("""^\s*\|.*\|\s*$""")
    private val BOLD_ITALIC = Regex("""(\*\*\*|___)(.+?)\1""")
    private val BOLD = Regex("""(\*\*|__)(.+?)\1""")
    private val ITALIC_STAR = Regex("""(?<!\*)\*(?!\s)(.+?)(?<!\s)\*(?!\*)""")
    private val ITALIC_UNDER = Regex("""(?<![A-Za-z0-9_])_(?!\s)(.+?)(?<!\s)_(?![A-Za-z0-9_])""")
    private val STRIKE = Regex("""~~(.+?)~~""")
    private val LINK = Regex("""\[([^\]]*)\]\(([^)]*)\)""")
    private val IMAGE = Regex("""!\[([^\]]*)\]\(([^)]*)\)""")
    private val INLINE_CODE = Regex("""`+([^`]+)`+""")
    private val QUOTE_PREFIX = Regex("""^\s{0,3}>\s?""", RegexOption.MULTILINE)
    private val LIST_PREFIX = Regex("""^\s{0,3}[-*+]\s+""", RegexOption.MULTILINE)
    private val NUMBERED_LIST_PREFIX = Regex("""^\s{0,3}\d+[.)]\s+""", RegexOption.MULTILINE)

    fun normalize(raw: String): String {
        val text = raw.replace("\r\n", "\n").replace('\r', '\n')
        val out = StringBuilder()
        // 按行处理代码块；数学区用占位符保护，避免被强调正则误伤
        val protectedBlocks = mutableListOf<String>()
        val lines = text.split('\n')
        var inFence = false
        for (line in lines) {
            val trimmed = line.trim()
            if (trimmed.startsWith("```")) {
                inFence = !inFence
                continue
            }
            if (inFence) {
                // 代码块内容原样保留
                out.append(line).append('\n')
                continue
            }
            if (HEADING.matches(line)) {
                out.append(line.trim()).append('\n')
                continue
            }
            if (TABLE_ROW.matches(line)) {
                out.append(line.trim()).append('\n')
                continue
            }
            if (HR_LINE.matches(line)) {
                continue
            }
            // 保护数学片段与行内代码，避免强调/下划线正则破坏
            var working = protectMath(line, protectedBlocks)
            working = LINK.replace(working) { m -> m.groupValues[1] }
            working = IMAGE.replace(working) { m -> m.groupValues[1] }
            working = INLINE_CODE.replace(working) { m -> m.groupValues[1] }
            working = STRIKE.replace(working) { m -> m.groupValues[1] }
            working = BOLD_ITALIC.replace(working) { m -> m.groupValues[2] }
            working = BOLD.replace(working) { m -> m.groupValues[2] }
            working = ITALIC_STAR.replace(working) { m -> m.groupValues[1] }
            working = ITALIC_UNDER.replace(working) { m -> m.groupValues[1] }
            working = QUOTE_PREFIX.replace(working, "")
            // 列表前缀：只去掉真正的 Markdown 无序列表标记；
            // 若列表项直接以 `A.` 开头，去掉 `- ` 后正好交给选项正则识别。
            working = LIST_PREFIX.replace(working, "")
            // 编号列表前缀保留（题号靠它识别）；这里不剥离
            out.append(working.trimEnd()).append('\n')
        }

        var result = out.toString()
        // 还原数学片段占位符
        protectedBlocks.forEachIndexed { idx, original ->
            result = result.replace("\u0000MATH$idx\u0000", original)
        }
        // 折叠超过两个的连续空行
        result = Regex("""\n{3,}""").replace(result, "\n\n")
        return result.trim()
    }

    private fun protectMath(line: String, store: MutableList<String>): String {
        if ('$' !in line) return line
        val sb = StringBuilder()
        var i = 0
        while (i < line.length) {
            if (line[i] == '$') {
                val isDouble = i + 1 < line.length && line[i + 1] == '$'
                val open = if (isDouble) "$$" else "$"
                val closeIdx = line.indexOf(open, i + open.length)
                if (closeIdx > i) {
                    val end = closeIdx + open.length
                    val original = line.substring(i, end)
                    val token = "\u0000MATH${store.size}\u0000"
                    store.add(original)
                    sb.append(token)
                    i = end
                    continue
                }
            }
            sb.append(line[i])
            i++
        }
        return sb.toString()
    }
}
