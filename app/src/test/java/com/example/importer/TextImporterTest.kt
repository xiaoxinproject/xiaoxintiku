package com.example.importer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TextImporterTest {

    // ===== TextDecoder =====

    @Test
    fun decoder_utf8BomStripped() {
        val bytes = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + "第一章".toByteArray(Charsets.UTF_8)
        assertEquals("第一章", TextDecoder.decode(bytes))
    }

    @Test
    fun decoder_gbkDecoded() {
        val gbk = "下列哪项正确？".toByteArray(charset("GBK"))
        assertEquals("下列哪项正确？", TextDecoder.decode(gbk))
    }

    @Test
    fun decoder_utf16LeWithBom() {
        val bytes = byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + "测试内容".toByteArray(Charsets.UTF_16LE)
        assertEquals("测试内容", TextDecoder.decode(bytes))
    }

    // ===== MarkdownToText =====

    @Test
    fun markdown_normalizesEmphasisAndLinks() {
        val src = "**1.** 下列属于受体阻断药的是 \$x_1\$ 与 \$a_{n+1}=a_n+d\$"
        val out = MarkdownToText.normalize(src)
        assertFalse(out.contains("**"))
        assertTrue(out.contains("\$x_1\$"))
        assertTrue(out.contains("\$a_{n+1}=a_n+d\$"))
        assertTrue(out.contains("1."))
    }

    @Test
    fun markdown_keepsHeadingAndTable_dropsHr() {
        val src = "# 药理学 第一章\n\n| 药物 | 受体 |\n| --- | --- |\n| 普萘洛尔 | β |\n\n---\n\n正文"
        val out = MarkdownToText.normalize(src)
        assertTrue(out.contains("# 药理学 第一章"))
        assertTrue(out.contains("| 药物 | 受体 |"))
        assertTrue(out.contains("| --- | --- |"))
        assertFalse(out.lines().any { it.trim() == "---" })
    }

    @Test
    fun markdown_stripsListMarkers() {
        val src = "- A. 普萘洛尔\n- B. 肾上腺素\n\n> 解析内容"
        val out = MarkdownToText.normalize(src)
        assertTrue(out.contains("A. 普萘洛尔"))
        assertTrue(out.contains("B. 肾上腺素"))
        assertFalse(out.contains("> 解析内容"))
    }

    // ===== TextQuestionParser =====

    @Test
    fun parser_choiceQuestionWithAnswerAndExplanation() {
        val text = """
            一、单项选择题
            1. 下列哪一项不是计算机网络的拓扑结构？
            A. 星型  B. 总线型  C. 环型  D. 树形数据库
            【答案】D
            【解析】树形数据库不是拓扑结构。
            2. OSI 参考模型共有多少层？
            A. 4层 B. 5层 C. 6层 D. 7层
            答案：D
        """.trimIndent()
        val res = TextQuestionParser.parse(text)
        assertEquals(2, res.questions.size)
        val q1 = res.questions[0]
        assertEquals("SINGLE_CHOICE", q1.type)
        assertEquals(4, q1.options.size)
        assertEquals(3, q1.correctOptionIndex)
        assertTrue(q1.question.contains("拓扑结构"))
        assertTrue(q1.explanation.contains("树形数据库"))
        val q2 = res.questions[1]
        assertEquals("SINGLE_CHOICE", q2.type)
        assertEquals(3, q2.correctOptionIndex)
    }

    @Test
    fun parser_multipleChoiceWithMultipleLetters() {
        val text = """
            二、多项选择题
            1. 下列属于应用层协议的有（  ）
            A. HTTP  B. TCP  C. FTP  D. IP
            答案：AC
        """.trimIndent()
        val res = TextQuestionParser.parse(text)
        assertEquals(1, res.questions.size)
        val q = res.questions[0]
        assertEquals("MULTIPLE_CHOICE", q.type)
        assertEquals(listOf(0, 2), q.correctOptionIndices)
    }

    @Test
    fun parser_trueFalseWithoutOptionsAutoAddsChoices() {
        val text = """
            三、判断题
            1. UDP 是面向连接的协议。（  ）
            答案：错
            2. 交换机工作在数据链路层。（  ）
            答案：√
        """.trimIndent()
        val res = TextQuestionParser.parse(text)
        assertEquals(2, res.questions.size)
        val q1 = res.questions[0]
        assertEquals("SINGLE_CHOICE", q1.type)
        assertEquals(listOf("正确", "错误"), q1.options)
        assertEquals(1, q1.correctOptionIndex)
        val q2 = res.questions[1]
        assertEquals(0, q2.correctOptionIndex)
        assertEquals(listOf("正确", "错误"), q2.options)
    }

    @Test
    fun parser_fillAndShortAnswer() {
        val text = """
            二、填空题
            1. 计算机网络的功能主要包括资源共享、数据通信和______。
            答案：分布式处理
            三、简答题
            2. 简述 TCP 与 UDP 的区别。
            答案：TCP 面向连接可靠，UDP 无连接不可靠。
        """.trimIndent()
        val res = TextQuestionParser.parse(text)
        assertEquals(2, res.questions.size)
        assertEquals("FILL_IN_THE_BLANK", res.questions[0].type)
        assertEquals(listOf("分布式处理"), res.questions[0].correctAnswers)
        assertEquals("SHORT_ANSWER", res.questions[1].type)
        assertTrue(res.questions[1].correctAnswers[0].contains("面向连接"))
    }

    @Test
    fun parser_markdownBankThroughPipeline() {
        val md = """
            # 药理学 第一章

            ## 单项选择题

            **1.** 下列属于受体阻断药的是
            - A. 普萘洛尔
            - B. 肾上腺素
            - C. 阿托品
            - D. 麻黄碱

            【答案】A
            【解析】普萘洛尔是β受体阻断药。
        """.trimIndent()
        val normalized = MarkdownToText.normalize(md)
        val res = TextQuestionParser.parse(normalized)
        assertEquals(1, res.questions.size)
        val q = res.questions[0]
        assertEquals(4, q.options.size)
        assertEquals("普萘洛尔", q.options[0])
        assertEquals(0, q.correctOptionIndex)
        assertEquals("药理学 第一章", q.chapter)
    }

    @Test
    fun parser_attachesChapterFromHeading() {
        val text = """
            第一章 绪论
            1. 第一题题干
            A. 甲 B. 乙
            答案：A
        """.trimIndent()
        val res = TextQuestionParser.parse(text)
        assertEquals(1, res.questions.size)
        assertEquals("第一章 绪论", res.questions[0].chapter)
    }

    // ===== BankJsonCodec =====

    @Test
    fun bankJson_parsesSingleObjectAndArray() {
        val single = """{"title":"测试","summary":"s","questions":[{"question":"Q1","options":["A","B"],"correctOptionIndex":0,"type":"SINGLE_CHOICE"}]}"""
        val banks = BankJsonCodec.parseBanks(single)
        assertEquals(1, banks.size)
        assertEquals("测试", banks[0].title)
        assertEquals(1, banks[0].questions.size)

        val array = """[{"question":"Q2","options":["X","Y"],"correctOptionIndex":1,"type":"SINGLE_CHOICE"}]"""
        val banks2 = BankJsonCodec.parseBanks(array)
        assertEquals(1, banks2.size)
        assertEquals("Q2", banks2[0].questions[0].question)
    }

    // ===== XxtArchive =====

    @Test
    fun xxt_roundTrip() {
        val questions = com.example.data.QuizCodec.encodeQuestions(
            listOf(
                com.example.model.QuizQuestion(
                    question = "Q", options = listOf("A", "B"), correctOptionIndex = 0
                )
            )
        )
        val docs = listOf(
            XxtArchive.documentOf(
                com.example.data.QuizDocument(
                    id = 1, title = "我的题库", fileName = "a.docx", extractedText = "原文",
                    summary = "总结", questionsJson = questions, createdAt = 123L
                )
            )
        )
        val bytes = XxtArchive.write(
            documents = docs,
            attempts = listOf(XxtAttempt("我的题库", 1, 1, "{}", 456L)),
            masteredKeys = setOf("doc_1_q_0"),
            images = mapOf("img1.png" to byteArrayOf(1, 2, 3)),
        )
        val content = XxtArchive.read(bytes)
        assertEquals(1, content.manifest.documentCount)
        assertEquals(1, content.manifest.questionCount)
        assertEquals("我的题库", content.data.documents[0].title)
        assertEquals(1, content.data.attempts.size)
        assertEquals(setOf("doc_1_q_0"), content.data.masteredKeys.toSet())
        assertTrue(content.images.containsKey("img1.png"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun xxt_rejectsNonArchive() {
        XxtArchive.read("not a zip".toByteArray())
    }
}
