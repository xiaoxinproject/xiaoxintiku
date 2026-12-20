package com.example.importer

import com.example.model.QuizQuestion

/**
 * 离线文本/题库解析器：把纯文本（OCR 结果、粘贴内容、Markdown、txt）解析成 [QuizQuestion]。
 *
 * 支持的常见试卷排版：
 * - 题号：`1.` `1、` `1．` `(1)` `（1）` `1)`（可到 4 位）
 * - 选项：`A. xxx` / `A、xxx` / `A．xxx` / `A) xxx` / `A xxx`，支持同行多个选项
 *   （`A. 磷脂  B. 胆固醇  C. 糖脂  D. 甘油三酯`）
 * - 答案：`【答案】A` / `答案：A` / `参考答案：A` / 行尾 `（答案：A）`
 * - 解析：`【解析】...` / `解析：...` / `【分析】...`
 * - 题型分组标题：`# 药理学 第一章`、`一、单项选择题`、`二、填空题`、`三、判断题`、
 *   `四、简答题`、`名词解释` 等（作为章节/题型提示，不产生题目）
 * - 判断题：答案写成 对/错/√/×/正确/错误/T/F 均可；原文没给选项时自动补 `正确/错误` 两个选项
 * - 填空/名词解释/简答：无选项，`correctAnswers` 存放参考答案
 *
 * 纯 Kotlin，不依赖 Android，可在 JVM 单元测试中直接运行。
 */
object TextQuestionParser {

    data class ParseResult(
        val questions: List<QuizQuestion>,
        val chapters: List<String>,
        val warnings: List<String> = emptyList(),
    )

    private enum class SectionKind { UNKNOWN, CHOICE, MULTI_CHOICE, FILL, TRUE_FALSE, SHORT, TERM }

    private val QUESTION_START = Regex("""^\s*(?:\(|（)?(\d{1,4})\s*(?:[.、．)）]|、)\s*(.*)$""")
    private val OPTION_MARKER = Regex("""(?:^|\s)([A-Ha-h])\s*[.、．)）]\s*""")
    private val OPTION_MARKER_LOOSE = Regex("""^\s*([A-Ha-h])\s+(\S.*)$""")
    private val ANSWER_INLINE = Regex("""[（(]\s*(?:参考答案|答案)\s*[:：]?\s*([^）)]+)[）)]""")
    private val ANSWER_LINE = Regex("""^\s*(?:【\s*(?:参考答案|答案)\s*】|(?:参考答案|答案)\s*[:：])\s*(.*)$""")
    private val EXPLAIN_LINE = Regex("""^\s*(?:【\s*(?:解析|分析|详解)\s*】|(?:解析|分析|详解)\s*[:：])\s*(.*)$""")
    private val BRACKET_TAG = Regex("""^\s*[【\[(（]\s*(单项选择题|单选题|多项选择题|多选题|不定项选择题|判断题|填空题|简答题|问答题|名词解释|名词解释题|论述题|计算题|案例分析题)\s*[】\])）]?\s*$""")
    private val SECTION_HEADER = Regex("""^\s*(?:[一二三四五六七八九十]+\s*[、.．]\s*)?(单项选择题|单选题|多项选择题|多选题|不定项选择题|判断题|填空题|简答题|问答题|名词解释|名词解释题|论述题|计算题|案例分析题)\s*(?:[（(].*)?$""")
    private val CHAPTER_HEADING = Regex("""^\s*(?:#{1,6}\s+.*|第\s*[一二三四五六七八九十百零\d]{1,4}\s*[章节篇卷部分].*)$""")
    private val TRUE_WORDS = setOf("对", "正确", "√", "T", "TRUE", "是", "Y", "YES")
    private val FALSE_WORDS = setOf("错", "错误", "×", "X", "F", "FALSE", "否", "N", "NO")
    private val ANSWER_LETTERS = Regex("""^[A-Ha-h](?:[\s,，、;；]*[A-Ha-h])*$""")

    fun parse(rawText: String): ParseResult {
        val text = rawText.replace("\r\n", "\n").replace('\r', '\n')
        val lines = text.split('\n')

        val questions = mutableListOf<QuizQuestion>()
        val chapters = mutableListOf<String>()
        val warnings = mutableListOf<String>()

        var chapter = ""
        var sectionKind = SectionKind.UNKNOWN

        // 当前题目构建状态
        var curNumber: Int? = null
        var stemLines = mutableListOf<String>()
        var optionLines = mutableListOf<String>()
        var answerLines = mutableListOf<String>()
        var explainLines = mutableListOf<String>()
        var inExplain = false
        var inOptions = false
        // 配图标记绑定：文本里的 [[IMG:文件]] 挂到当前/下一道题
        val pendingImages = mutableListOf<String>()
        // 出现在上一题答案段之后的孤立图片行：留给下一题
        val orphanImages = mutableListOf<String>()

        fun flush() {
            val num = curNumber ?: return
            val stemRaw = stemLines.joinToString("\n").trim()
            val answerRaw = answerLines.joinToString("\n").trim()
            val explainRaw = explainLines.joinToString("\n").trim()
            if (stemRaw.isBlank() && answerRaw.isBlank()) {
                curNumber = null; stemLines = mutableListOf(); optionLines = mutableListOf()
                answerLines = mutableListOf(); explainLines = mutableListOf(); inExplain = false; inOptions = false
                return
            }
            val combined = buildString {
                if (stemRaw.isNotBlank()) append(stemRaw)
                if (optionLines.isNotEmpty()) {
                    if (isNotEmpty()) append('\n')
                    append(optionLines.joinToString("\n"))
                }
            }
            val attachedImages = pendingImages.distinct().toList()
            pendingImages.clear()
            val q = buildQuestion(
                number = num,
                stemAndOptions = combined,
                answerRaw = answerRaw,
                explainRaw = explainRaw,
                chapter = chapter,
                hintKind = sectionKind,
            )?.let { if (attachedImages.isNotEmpty()) it.copy(images = attachedImages) else it }
            if (q == null) {
                warnings.add("第 $num 题未能解析出题干")
            } else {
                questions.add(q)
            }
            curNumber = null
            stemLines = mutableListOf()
            optionLines = mutableListOf()
            answerLines = mutableListOf()
            explainLines = mutableListOf()
            inExplain = false
            inOptions = false
        }

        for (rawLine in lines) {
            var line = rawLine.trim()
            if (line.isEmpty()) continue
            // 抽离图片标记：题干/选项内的图归当前题；单独成行且上一题已到答案段的图留给下一题
            if (ImageMarker.contains(line)) {
                val names = ImageMarker.extractNames(line)
                line = ImageMarker.strip(line).trim()
                if (line.isEmpty()) {
                    if (curNumber == null || answerLines.isNotEmpty() || inExplain) {
                        orphanImages.addAll(names)
                    } else {
                        pendingImages.addAll(names)
                    }
                    continue
                } else {
                    pendingImages.addAll(names)
                }
            }

            // # 章节标题
            if (CHAPTER_HEADING.matches(line)) {
                // 去掉 Markdown # 前缀
                val cleaned = line.replace(Regex("""^\s*#{1,6}\s+"""), "").trim()
                // `## 单项选择题` / `### 名词解释` 这类是题型分组标题，不是章节名：
                // 只更新题型提示，不覆盖 `# 药理学 第一章` 这样的真实章节。
                val headingSection = SECTION_HEADER.matchEntire(cleaned)
                if (headingSection != null) {
                    flush()
                    sectionKind = sectionKindOf(headingSection.groupValues[1])
                    continue
                }
                flush()
                chapter = cleaned
                if (chapters.lastOrNull() != cleaned) chapters.add(cleaned)
                // 标题行里若带题型（"第一章 单项选择题"）也用于提示题型
                val m = SECTION_HEADER.find(cleaned)
                if (m != null) sectionKind = sectionKindOf(m.groupValues[1])
                continue
            }
            // 题型分组标题（一、单项选择题）
            val sm = SECTION_HEADER.matchEntire(line)
            if (sm != null) {
                // 只有行很短且没有题号才算纯分组标题
                if (line.length <= 30) {
                    flush()
                    sectionKind = sectionKindOf(sm.groupValues[1])
                    continue
                }
            }
            // 独立题型标签 [单项选择题]
            val bm = BRACKET_TAG.matchEntire(line)
            if (bm != null) {
                flush()
                sectionKind = sectionKindOf(bm.groupValues[1])
                continue
            }

            // 解析行 / 答案行
            val explainMatch = EXPLAIN_LINE.matchEntire(line)
            if (explainMatch != null) {
                inExplain = true
                explainLines.add(explainMatch.groupValues[1])
                continue
            }
            val answerMatch = ANSWER_LINE.matchEntire(line)
            if (answerMatch != null) {
                val ans = answerMatch.groupValues[1].trim()
                if (ANSWER_LINE.matches(line) && ans.isEmpty() && line.contains("答案")) {
                    // 例如「参考答案：」单独一行，后续行继续填答案
                    answerLines.add("")
                } else {
                    answerLines.add(ans)
                }
                inExplain = false
                continue
            }

            // 新题号
            val qm = QUESTION_START.matchEntire(line)
            if (qm != null) {
                val numStr = qm.groupValues[1]
                val rest = qm.groupValues[2].trim()
                // 避免把「A. 4 层」「1) 选项」误判成新题：
                // 如果当前题处于选项状态且该行能解析成选项字母，则按选项处理
                val isOptionLike = parseOptionLine(line) != null
                val looksLikeNumberedAnswer =
                    curNumber != null && answerLines.isNotEmpty() && (rest.isEmpty() || line.endsWith("分"))
                if ((isOptionLike && curNumber != null) || looksLikeNumberedAnswer) {
                    // 继续按当前题内容处理
                } else if (curNumber != null && isContinuationOfStem(line)) {
                    // 不切题
                } else {
                    flush()
                    curNumber = numStr.toIntOrNull() ?: curNumber
                    inExplain = false
                    inOptions = false
                    if (orphanImages.isNotEmpty()) {
                        pendingImages.addAll(orphanImages)
                        orphanImages.clear()
                    }
                    if (rest.isNotEmpty()) stemLines.add(rest)
                    continue
                }
            }

            // 选项行
            if (curNumber != null) {
                if (inExplain) {
                    explainLines.add(line)
                    continue
                }
                val optionParts = parseOptionLine(line)
                if (optionParts != null) {
                    inOptions = true
                    optionLines.add(line)
                    continue
                }
                // 题干/选项续行：若已有选项则视为选项续行，否则视为题干续行
                if (inOptions && optionLines.isNotEmpty() && !line.startsWith("【")) {
                    // 如果这行看起来像下一段解析/答案已经处理过；否则接在最后一个选项后
                    optionLines.add(line)
                } else if (answerLines.isNotEmpty() && optionLines.isEmpty()) {
                    // 答案块后面的行当作解析补充
                    explainLines.add(line)
                } else {
                    stemLines.add(line)
                }
            }
            // 不在任何题目中且非标题的行（如开头的说明文字）忽略
        }
        flush()

        return ParseResult(questions = questions, chapters = chapters, warnings = warnings)
    }

    private fun isContinuationOfStem(line: String): Boolean {
        // 明显的章节/题型/答案/选项标记不应被当作续行
        if (ANSWER_LINE.matches(line)) return false
        if (EXPLAIN_LINE.matches(line)) return false
        if (BRACKET_TAG.matches(line)) return false
        return false
    }

    /** 判断该行是否包含至少一个 `A. / A、/ A) / A．` 选项标记。 */
    private fun parseOptionLine(line: String): List<String>? {
        val markers = OPTION_MARKER.findAll(line).toList()
        if (markers.isEmpty()) {
            // 宽松形式：`A xxx`（少见，仅在行首且后面不像题干时）
            val loose = OPTION_MARKER_LOOSE.matchEntire(line)
            if (loose != null) {
                val letter = loose.groupValues[1].uppercase()
                // 避免把 "A 类" 之类误判：要求首字母是 A 且原行不是以 "A " 开头的中文题干
                if (letter == "A") return listOf(line)
            }
            return null
        }
        // 第一个标记必须在行首附近（允许前导空格）
        if (markers.first().range.first > 2) return null
        // 至少需要 2 个标记，或整行只有一个选项但形如 "A. xxx"
        return markers.map { it.groupValues[1] }
    }

    private fun splitOptions(optionText: String): List<String> {
        val markers = OPTION_MARKER.findAll(optionText).toList()
        if (markers.isEmpty()) return emptyList()
        val result = mutableListOf<String>()
        for (i in markers.indices) {
            val start = markers[i].range.last + 1
            val end = if (i + 1 < markers.size) markers[i + 1].range.first else optionText.length
            val content = optionText.substring(start, end).trim().trimEnd('；', ';', '，', ',')
            result.add(content)
        }
        return result
    }

    private fun sectionKindOf(label: String): SectionKind = when {
        label.contains("多项选择") || label.contains("多选") || label.contains("不定项") -> SectionKind.MULTI_CHOICE
        label.contains("单项选择") || label.contains("单选") || label.contains("选择") -> SectionKind.CHOICE
        label.contains("判断") -> SectionKind.TRUE_FALSE
        label.contains("填空") -> SectionKind.FILL
        label.contains("名词解释") -> SectionKind.TERM
        label.contains("简答") || label.contains("问答") || label.contains("论述") ||
            label.contains("计算") || label.contains("案例") -> SectionKind.SHORT
        else -> SectionKind.UNKNOWN
    }

    private fun buildQuestion(
        number: Int,
        stemAndOptions: String,
        answerRaw: String,
        explainRaw: String,
        chapter: String,
        hintKind: SectionKind,
    ): QuizQuestion? {
        var stem = stemAndOptions.trim()
        if (stem.isBlank()) return null

        // 题干行内可能带（答案：X）内联答案
        var inlineAnswer = ""
        ANSWER_INLINE.find(stem)?.let { m ->
            inlineAnswer = m.groupValues[1].trim()
            stem = stem.replace(m.value, "").trim()
        }

        // 从题干末尾切出并排的选项
        var options = mutableListOf<String>()
        val lines = stem.split('\n')
        val stemLines = mutableListOf<String>()
        var optStartIdx = -1
        for ((idx, ln) in lines.withIndex()) {
            val parts = parseOptionLine(ln.trim())
            if (parts != null) {
                optStartIdx = idx
                break
            }
        }
        if (optStartIdx >= 0) {
            stemLines.addAll(lines.subList(0, optStartIdx))
            val optBlock = lines.subList(optStartIdx, lines.size).joinToString(" ")
            options = splitOptions(optBlock).toMutableList()
        } else {
            stemLines.addAll(lines)
        }

        // 清理题干/选项里的 Markdown 残留
        stem = stemLines.joinToString("\n").trim().trimEnd('；', ';')
        stem = stem.replace(Regex("""[（(]\s*[）)]"""), "（  ）")
        stem = ImageMarker.strip(stem)
        options = options.map { it.replace(Regex("""\s+"""), " ").trim() }.filter { it.isNotEmpty() }.toMutableList()

        val answerText = (answerRaw.ifBlank { inlineAnswer }).trim()
        val explanation = explainRaw.trim()

        // 1) 判断题：有选项且选项只有 正确/错误 或答案是对错词
        val isTrueFalseAnswer = answerText.isNotBlank() &&
            (TRUE_WORDS.contains(answerText.uppercase()) || FALSE_WORDS.contains(answerText.uppercase()))

        // 2) 选项题：答案形如 A / A,B / AB / A、B
        if (options.isNotEmpty()) {
            val normalizedAnswer = answerText.uppercase().replace(Regex("""[\s,，、;；]"""), "")
            val letters = if (normalizedAnswer.isNotEmpty() && ANSWER_LETTERS.matches(answerText)) {
                normalizedAnswer.toList()
            } else {
                emptyList()
            }
            val multi = hintKind == SectionKind.MULTI_CHOICE || letters.size > 1
            if (letters.isNotEmpty()) {
                val indices = letters.mapNotNull { c -> (c - 'A').takeIf { it in options.indices } }
                if (indices.size == 1 && !multi) {
                    return QuizQuestion(
                        question = stem,
                        options = options,
                        correctOptionIndex = indices[0],
                        explanation = explanation,
                        type = "SINGLE_CHOICE",
                        chapter = chapter,
                    )
                }
                if (indices.isNotEmpty()) {
                    return QuizQuestion(
                        question = stem,
                        options = options,
                        correctOptionIndex = indices.firstOrNull() ?: -1,
                        explanation = explanation,
                        type = "MULTIPLE_CHOICE",
                        correctOptionIndices = indices,
                        chapter = chapter,
                    )
                }
            }
            // 判断题：原文给了选项（如 正确/错误）或答案是对错
            if (isTrueFalseAnswer) {
                val correctIdx = (if (TRUE_WORDS.contains(answerText.uppercase())) locateTrueOption(options) else locateFalseOption(options))
                    .coerceIn(0, options.lastIndex)
                return QuizQuestion(
                    question = stem,
                    options = options,
                    correctOptionIndex = correctIdx.coerceAtLeast(0),
                    explanation = explanation,
                    type = "SINGLE_CHOICE",
                    correctAnswers = listOf(answerText),
                    chapter = chapter,
                )
            }
            // 选项存在但答案缺失：保留题目（correctOptionIndex=-1），由 AI 生成答案
            return QuizQuestion(
                question = stem,
                options = options,
                correctOptionIndex = -1,
                explanation = explanation,
                type = if (multi) "MULTIPLE_CHOICE" else "SINGLE_CHOICE",
                chapter = chapter,
            )
        }

        // 3) 判断题无选项：自动补 正确/错误
        if (isTrueFalseAnswer) {
            val correctIdx = if (TRUE_WORDS.contains(answerText.uppercase())) 0 else 1
            return QuizQuestion(
                question = stem,
                options = listOf("正确", "错误"),
                correctOptionIndex = correctIdx,
                explanation = explanation,
                type = "SINGLE_CHOICE",
                correctAnswers = listOf(answerText),
                chapter = chapter,
            )
        }

        // 4) 填空题
        val isFill = hintKind == SectionKind.FILL || stem.contains("___") || stem.contains("____") || stem.contains("（  ）")
        if (isFill && hintKind != SectionKind.TERM && hintKind != SectionKind.SHORT) {
            val answers = answerText.split(Regex("""[；;]|(?<!\d),|,(?!\d)"""))
                .map { it.trim() }.filter { it.isNotEmpty() }
            return QuizQuestion(
                question = stem,
                explanation = explanation,
                type = "FILL_IN_THE_BLANK",
                correctAnswers = if (answers.isNotEmpty()) answers else listOf(answerText).filter { it.isNotBlank() },
                chapter = chapter,
            )
        }

        // 5) 名词解释 / 简答 / 未分类
        val answers = listOf(answerText).filter { it.isNotBlank() }
        return QuizQuestion(
            question = stem,
            explanation = explanation,
            type = "SHORT_ANSWER",
            correctAnswers = answers,
            chapter = chapter,
        )
    }

    private fun locateTrueOption(options: List<String>): Int =
        options.indexOfFirst { it.contains("正确") || it.contains("对") || it.contains("√") }
            .takeIf { it >= 0 } ?: 0

    private fun locateFalseOption(options: List<String>): Int =
        options.indexOfFirst { it.contains("错误") || it.contains("错") || it.contains("×") }
            .takeIf { it >= 0 } ?: 1
}
