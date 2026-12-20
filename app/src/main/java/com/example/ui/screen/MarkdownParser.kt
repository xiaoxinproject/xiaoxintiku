package com.example.ui.screen

/**
 * 纯 Kotlin 的 Markdown 块级与行内解析器（含 GFM 表格与 LaTeX 公式可读化），
 * 供 `DocumentDetailScreen.MarkdownRenderer` 使用，同时支持 JVM 单元测试。
 */
sealed class MdBlock {
    data class Heading(val level: Int, val text: String) : MdBlock()
    data class Paragraph(val text: String) : MdBlock()
    data class BulletItem(val text: String) : MdBlock()
    data class OrderedItem(val index: String, val text: String) : MdBlock()
    data class Quote(val text: String) : MdBlock()
    data class CodeBlock(val language: String, val code: String) : MdBlock()
    data class MathBlock(val latex: String) : MdBlock()
    data class Table(val headers: List<String>, val rows: List<List<String>>) : MdBlock()
    data object Spacer : MdBlock()
}

enum class MdSpanKind { TEXT, BOLD, ITALIC, CODE, MATH }

data class MdSpan(val kind: MdSpanKind, val text: String)

object MarkdownParser {

    private val TABLE_SEP = Regex("""^\s*\|?\s*:?-{2,}:?\s*(\|\s*:?-{2,}:?\s*)+\|?\s*$""")
    private val ORDERED_ITEM = Regex("""^(\d{1,3})\.\s+(.*)$""")

    /** 将 Markdown 文本拆分为结构化块列表。 */
    fun parseBlocks(rawText: String): List<MdBlock> {
        val lines = rawText.replace("\r\n", "\n").replace('\r', '\n').split('\n')
        val blocks = mutableListOf<MdBlock>()
        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            val trimmed = line.trim()

            when {
                trimmed.isEmpty() -> {
                    blocks.add(MdBlock.Spacer)
                    i++
                }
                trimmed.startsWith("```") -> {
                    val lang = trimmed.removePrefix("```").trim()
                    val codeLines = mutableListOf<String>()
                    i++
                    while (i < lines.size && !lines[i].trim().startsWith("```")) {
                        codeLines.add(lines[i])
                        i++
                    }
                    if (i < lines.size) i++
                    blocks.add(MdBlock.CodeBlock(lang, codeLines.joinToString("\n")))
                }
                trimmed.startsWith("$$") -> {
                    if (trimmed.endsWith("$$") && trimmed.length > 4) {
                        val expr = trimmed.removePrefix("$$").removeSuffix("$$").trim()
                        blocks.add(MdBlock.MathBlock(expr))
                        i++
                    } else {
                        val mathLines = mutableListOf<String>()
                        val firstRest = trimmed.removePrefix("$$").trim()
                        if (firstRest.isNotEmpty()) mathLines.add(firstRest)
                        i++
                        while (i < lines.size) {
                            val t = lines[i].trim()
                            if (t.endsWith("$$")) {
                                val endPart = t.removeSuffix("$$").trim()
                                if (endPart.isNotEmpty()) mathLines.add(endPart)
                                i++
                                break
                            }
                            mathLines.add(t)
                            i++
                        }
                        blocks.add(MdBlock.MathBlock(mathLines.joinToString("\n")))
                    }
                }
                trimmed.startsWith("\\[") -> {
                    if (trimmed.endsWith("\\]") && trimmed.length > 4) {
                        val expr = trimmed.removePrefix("\\[").removeSuffix("\\]").trim()
                        blocks.add(MdBlock.MathBlock(expr))
                        i++
                    } else {
                        val mathLines = mutableListOf<String>()
                        val firstRest = trimmed.removePrefix("\\[").trim()
                        if (firstRest.isNotEmpty()) mathLines.add(firstRest)
                        i++
                        while (i < lines.size) {
                            val t = lines[i].trim()
                            if (t.endsWith("\\]")) {
                                val endPart = t.removeSuffix("\\]").trim()
                                if (endPart.isNotEmpty()) mathLines.add(endPart)
                                i++
                                break
                            }
                            mathLines.add(t)
                            i++
                        }
                        blocks.add(MdBlock.MathBlock(mathLines.joinToString("\n")))
                    }
                }
                isTableHeaderAt(lines, i) -> {
                    val headers = splitTableRow(lines[i])
                    i += 2 // 跳过表头与分隔行
                    val rows = mutableListOf<List<String>>()
                    while (i < lines.size) {
                        val rowTrim = lines[i].trim()
                        if (rowTrim.isEmpty() || !rowTrim.contains('|')) break
                        val cells = splitTableRow(rowTrim)
                        val normalized = if (cells.size < headers.size) {
                            cells + List(headers.size - cells.size) { "" }
                        } else {
                            cells.take(headers.size)
                        }
                        rows.add(normalized)
                        i++
                    }
                    blocks.add(MdBlock.Table(headers, rows))
                }
                trimmed.startsWith("###") -> {
                    blocks.add(MdBlock.Heading(3, trimmed.removePrefix("###").trim()))
                    i++
                }
                trimmed.startsWith("##") -> {
                    blocks.add(MdBlock.Heading(2, trimmed.removePrefix("##").trim()))
                    i++
                }
                trimmed.startsWith("#") -> {
                    blocks.add(MdBlock.Heading(1, trimmed.removePrefix("#").trim()))
                    i++
                }
                trimmed.startsWith(">") -> {
                    blocks.add(MdBlock.Quote(trimmed.removePrefix(">").trim()))
                    i++
                }
                trimmed.startsWith("- ") || trimmed.startsWith("* ") -> {
                    blocks.add(MdBlock.BulletItem(trimmed.substring(2).trim()))
                    i++
                }
                ORDERED_ITEM.matches(trimmed) -> {
                    val m = ORDERED_ITEM.find(trimmed)!!
                    blocks.add(MdBlock.OrderedItem(m.groupValues[1], m.groupValues[2].trim()))
                    i++
                }
                else -> {
                    blocks.add(MdBlock.Paragraph(trimmed))
                    i++
                }
            }
        }
        return blocks
    }

    private fun isTableHeaderAt(lines: List<String>, index: Int): Boolean {
        if (index + 1 >= lines.size) return false
        val header = lines[index].trim()
        val sep = lines[index + 1].trim()
        return header.contains('|') && TABLE_SEP.matches(sep)
    }

    internal fun splitTableRow(line: String): List<String> {
        var trimmed = line.trim()
        if (trimmed.startsWith("|")) trimmed = trimmed.substring(1)
        if (trimmed.endsWith("|")) trimmed = trimmed.substring(0, trimmed.length - 1)
        return trimmed.split('|').map { it.trim() }
    }

    /** 将行内文本切分为加粗/斜体/行内代码/行内公式片段。 */
    fun parseInline(text: String): List<MdSpan> {
        val spans = mutableListOf<MdSpan>()
        val buf = StringBuilder()
        var i = 0
        fun flushText() {
            if (buf.isNotEmpty()) {
                spans.add(MdSpan(MdSpanKind.TEXT, buf.toString()))
                buf.setLength(0)
            }
        }

        while (i < text.length) {
            when {
                text.startsWith("**", i) -> {
                    val end = text.indexOf("**", i + 2)
                    if (end > i + 2) {
                        flushText()
                        spans.add(MdSpan(MdSpanKind.BOLD, text.substring(i + 2, end)))
                        i = end + 2
                    } else {
                        buf.append(text[i])
                        i++
                    }
                }
                text[i] == '`' -> {
                    val end = text.indexOf('`', i + 1)
                    if (end > i + 1) {
                        flushText()
                        spans.add(MdSpan(MdSpanKind.CODE, text.substring(i + 1, end)))
                        i = end + 1
                    } else {
                        buf.append(text[i])
                        i++
                    }
                }
                text[i] == '$' && (i + 1 < text.length && text[i + 1] != ' ' && text[i + 1] != '$') -> {
                    val end = text.indexOf('$', i + 1)
                    if (end > i + 1 && text[end - 1] != ' ') {
                        flushText()
                        spans.add(MdSpan(MdSpanKind.MATH, renderLatexToReadable(text.substring(i + 1, end))))
                        i = end + 1
                    } else {
                        buf.append(text[i])
                        i++
                    }
                }
                text[i] == '*' && !text.startsWith("**", i) -> {
                    val end = text.indexOf('*', i + 1)
                    if (end > i + 1) {
                        flushText()
                        spans.add(MdSpan(MdSpanKind.ITALIC, text.substring(i + 1, end)))
                        i = end + 1
                    } else {
                        buf.append(text[i])
                        i++
                    }
                }
                else -> {
                    buf.append(text[i])
                    i++
                }
            }
        }
        flushText()
        return spans
    }

    private val SYMBOL_MAP = listOf(
        "\\times" to "×",
        "\\cdot" to "·",
        "\\div" to "÷",
        "\\pm" to "±",
        "\\mp" to "∓",
        "\\leq" to "≤",
        "\\le" to "≤",
        "\\geq" to "≥",
        "\\ge" to "≥",
        "\\neq" to "≠",
        "\\ne" to "≠",
        "\\approx" to "≈",
        "\\equiv" to "≡",
        "\\infty" to "∞",
        "\\rightarrow" to "→",
        "\\to" to "→",
        "\\leftarrow" to "←",
        "\\Rightarrow" to "⇒",
        "\\sum" to "∑",
        "\\prod" to "∏",
        "\\int" to "∫",
        "\\partial" to "∂",
        "\\nabla" to "∇",
        "\\in" to "∈",
        "\\notin" to "∉",
        "\\subset" to "⊂",
        "\\cup" to "∪",
        "\\cap" to "∩",
        "\\forall" to "∀",
        "\\exists" to "∃",
        "\\alpha" to "α",
        "\\beta" to "β",
        "\\gamma" to "γ",
        "\\delta" to "δ",
        "\\epsilon" to "ε",
        "\\theta" to "θ",
        "\\lambda" to "λ",
        "\\mu" to "μ",
        "\\pi" to "π",
        "\\rho" to "ρ",
        "\\sigma" to "σ",
        "\\tau" to "τ",
        "\\phi" to "φ",
        "\\omega" to "ω",
        "\\Delta" to "Δ",
        "\\Sigma" to "Σ",
        "\\Omega" to "Ω",
        "\\degree" to "°",
    )

    private val SUPERSCRIPTS = mapOf(
        '0' to '⁰', '1' to '¹', '2' to '²', '3' to '³', '4' to '⁴',
        '5' to '⁵', '6' to '⁶', '7' to '⁷', '8' to '⁸', '9' to '⁹',
        '+' to '⁺', '-' to '⁻', 'n' to 'ⁿ',
    )

    private val SUBSCRIPTS = mapOf(
        '0' to '₀', '1' to '₁', '2' to '₂', '3' to '₃', '4' to '₄',
        '5' to '₅', '6' to '₆', '7' to '₇', '8' to '₈', '9' to '₉',
        '+' to '₊', '-' to '₋', 'i' to 'ᵢ',
    )

    private val FRAC_REGEX = Regex("""\\frac\{([^{}]+)\}\{([^{}]+)\}""")
    private val SQRT_REGEX = Regex("""\\sqrt\{([^{}]+)\}""")
    private val TEXT_REGEX = Regex("""\\(?:text|mathrm|mathbf)\{([^{}]+)\}""")
    private val SUP_BRACE_REGEX = Regex("""\^\{([^{}]+)\}""")
    private val SUB_BRACE_REGEX = Regex("""_\{([^{}]+)\}""")
    private val SUP_SINGLE_REGEX = Regex("""\^([0-9+\-n])""")
    private val SUB_SINGLE_REGEX = Regex("""_([0-9+\-i])""")

    /** 将常见 LaTeX 数学表达转为清晰可读的 Unicode 文本。 */
    fun renderLatexToReadable(latex: String): String {
        var s = latex.trim()
        s = TEXT_REGEX.replace(s) { it.groupValues[1] }
        repeat(2) {
            s = FRAC_REGEX.replace(s) { "(${it.groupValues[1]})/(${it.groupValues[2]})" }
            s = SQRT_REGEX.replace(s) { "√(${it.groupValues[1]})" }
        }
        for ((cmd, sym) in SYMBOL_MAP) {
            s = s.replace(cmd, sym)
        }
        s = SUP_BRACE_REGEX.replace(s) { m -> mapScript(m.groupValues[1], SUPERSCRIPTS, "^") }
        s = SUB_BRACE_REGEX.replace(s) { m -> mapScript(m.groupValues[1], SUBSCRIPTS, "_") }
        s = SUP_SINGLE_REGEX.replace(s) { m -> mapScript(m.groupValues[1], SUPERSCRIPTS, "^") }
        s = SUB_SINGLE_REGEX.replace(s) { m -> mapScript(m.groupValues[1], SUBSCRIPTS, "_") }
        return s.replace("\\left", "").replace("\\right", "").replace("\\ ", " ")
    }

    private fun mapScript(raw: String, table: Map<Char, Char>, fallbackPrefix: String): String {
        return if (raw.all { it in table }) {
            raw.map { table[it]!! }.joinToString("")
        } else {
            if (raw.length == 1) "$fallbackPrefix$raw" else "$fallbackPrefix($raw)"
        }
    }
}
