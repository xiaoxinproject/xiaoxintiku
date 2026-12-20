package com.example.ui.screen

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownParserTest {

    @Test
    fun parseBlocks_parsesHeadingsTableCodeAndMath() {
        val md = """
            # 生理学总结
            
            | 指标 | 正常值 |
            | --- | --- |
            | 血钠 | 135-145 mmol/L |
            | 血钾 | 3.5-5.5 mmol/L |
            
            ```kotlin
            val x = 1
            ```
            
            $$
            \frac{a}{b} + \sqrt{x^2} \geq 0
            $$
            
            > 注意单位换算
            - 第一条
            1. 顺序项
        """.trimIndent()

        val blocks = MarkdownParser.parseBlocks(md)
        assertTrue(blocks.any { it is MdBlock.Heading && it.level == 1 && it.text == "生理学总结" })
        val table = blocks.filterIsInstance<MdBlock.Table>().single()
        assertEquals(listOf("指标", "正常值"), table.headers)
        assertEquals(2, table.rows.size)
        assertEquals("血钾", table.rows[1][0])

        val code = blocks.filterIsInstance<MdBlock.CodeBlock>().single()
        assertEquals("kotlin", code.language)
        assertEquals("val x = 1", code.code)

        val math = blocks.filterIsInstance<MdBlock.MathBlock>().single()
        assertTrue(math.latex.contains("\\frac{a}{b}"))

        assertTrue(blocks.any { it is MdBlock.Quote && it.text == "注意单位换算" })
        assertTrue(blocks.any { it is MdBlock.BulletItem && it.text == "第一条" })
        assertTrue(blocks.any { it is MdBlock.OrderedItem && it.index == "1" && it.text == "顺序项" })
    }

    @Test
    fun parseInline_extractsBoldItalicCodeAndMath() {
        val spans = MarkdownParser.parseInline("重点是**心输出量**、*速率*、`CO` 与 \$x_1 + y^2\$。")
        assertTrue(spans.any { it.kind == MdSpanKind.BOLD && it.text == "心输出量" })
        assertTrue(spans.any { it.kind == MdSpanKind.ITALIC && it.text == "速率" })
        assertTrue(spans.any { it.kind == MdSpanKind.CODE && it.text == "CO" })
        assertTrue(spans.any { it.kind == MdSpanKind.MATH && it.text == "x₁ + y²" })
    }

    @Test
    fun renderLatexToReadable_convertsCommonMathSymbols() {
        assertEquals("(a)/(b) × √(c) ≤ π", MarkdownParser.renderLatexToReadable("""\frac{a}{b} \times \sqrt{c} \leq \pi"""))
        assertEquals("ΔH = ∑(qᵢ)", MarkdownParser.renderLatexToReadable("""\Delta H = \sum(q_i)"""))
    }
}
