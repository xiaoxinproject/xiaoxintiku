package com.example.importer

import com.example.model.QuizQuestion

/**
 * 导入结果诊断报告：统计题目数量、无答案/无解析题目、章节覆盖情况，
 * 并在预览页提示用户哪些内容可能需要人工核对（类似参考项目的 ParseReport）。
 *
 * 纯 Kotlin，可单测。
 */
data class ImportReport(
    val totalQuestions: Int,
    val missingAnswerCount: Int,
    val missingExplanationCount: Int,
    val chaptersCount: Int,
    val answeringRate: Float,
) {
    val summary: String
        get() = buildString {
            append("共 $totalQuestions 题")
            if (chaptersCount > 0) append(" · $chaptersCount 个章节")
            if (missingAnswerCount > 0) append(" · $missingAnswerCount 题缺答案")
            if (missingExplanationCount > 0) append(" · $missingExplanationCount 题缺解析")
            if (missingAnswerCount == 0 && missingExplanationCount == 0) append(" · 答案完整")
        }

    val needAttention: Boolean get() = missingAnswerCount > 0 || missingExplanationCount > 0
}

object ImportReportBuilder {

    /** 题目是否缺少答案（按题型判断）。 */
    fun missingAnswer(q: QuizQuestion): Boolean = when (q.type) {
        "MULTIPLE_CHOICE" -> q.correctOptionIndices.isEmpty()
        "FILL_IN_THE_BLANK", "SHORT_ANSWER" -> q.correctAnswers.isEmpty()
        else -> q.correctOptionIndex !in q.options.indices
    }

    fun build(questions: List<QuizQuestion>): ImportReport {
        val total = questions.size
        val missingAnswer = questions.count { missingAnswer(it) }
        val missingExplain = questions.count { it.explanation.isBlank() }
        val chapters = questions.map { it.chapter }.filter { it.isNotBlank() }.distinct().size
        val answeringRate = if (total == 0) 0f else (total - missingAnswer).toFloat() / total
        return ImportReport(
            totalQuestions = total,
            missingAnswerCount = missingAnswer,
            missingExplanationCount = missingExplain,
            chaptersCount = chapters,
            answeringRate = answeringRate,
        )
    }

    /** 生成给用户看的失败/注意原因列表（最多若干条）。 */
    fun warnings(questions: List<QuizQuestion>, parseWarnings: List<String> = emptyList()): List<String> {
        val report = build(questions)
        val out = mutableListOf<String>()
        out.addAll(parseWarnings.take(3))
        if (report.missingAnswerCount > 0) {
            out.add("有 ${report.missingAnswerCount} 题缺少答案，可在预览中编辑或稍后点「AI 补全答案」")
        }
        if (report.missingExplanationCount > 0) {
            out.add("有 ${report.missingExplanationCount} 题缺少解析，可在题库详情中用「AI 补全答案」补齐")
        }
        // 低答案覆盖章节提示
        val byChapter = questions.filter { it.chapter.isNotBlank() }.groupBy { it.chapter }
        byChapter.forEach { (chapter, list) ->
            if (list.size >= 3) {
                val missing = list.count { missingAnswer(it) }
                if (missing.toFloat() / list.size >= 0.5f) {
                    out.add("章节「${chapter.take(12)}」有 $missing/${list.size} 题缺答案，疑似答案表未对齐")
                }
            }
        }
        return out
    }
}
