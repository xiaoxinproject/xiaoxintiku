package com.example.importer

/**
 * 题干预览配图标记：`[[IMG:文件名]]`。
 *
 * 文本抽取阶段把图片存到本地后，在文本流中留下该标记（图片在文本中的相对位置），
 * 解析题目时再把标记从题干里剥离，并挂到 [QuizQuestion.images]。
 * 纯 Kotlin，便于单测。
 */
object ImageMarker {

    private val MARKER = Regex("""\[\[IMG:([^\]\s]+)]]""")

    fun marker(fileName: String): String = "[[IMG:$fileName]]"

    /** 提取文本中所有图片标记的文件名（去重，保持出现顺序）。 */
    fun extractNames(text: String): List<String> =
        MARKER.findAll(text).map { it.groupValues[1] }.distinct().toList()

    /** 去掉文本中的全部图片标记。 */
    fun strip(text: String): String = MARKER.replace(text, "")

    /** 是否存在图片标记。 */
    fun contains(text: String): Boolean = MARKER.containsMatchIn(text)
}
