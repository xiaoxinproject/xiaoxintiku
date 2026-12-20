package com.example.model

import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class QuizQuestion(
    val question: String,
    val options: List<String> = emptyList(),
    val correctOptionIndex: Int = -1,
    val explanation: String = "",
    val type: String = "SINGLE_CHOICE", // "SINGLE_CHOICE", "MULTIPLE_CHOICE", "FILL_IN_THE_BLANK", "SHORT_ANSWER"
    val correctOptionIndices: List<Int> = emptyList(), // For MULTIPLE_CHOICE
    val correctAnswers: List<String> = emptyList(), // For FILL_IN_THE_BLANK and SHORT_ANSWER
    /** 所属章节名（可空），用于章节筛选与统计 */
    val chapter: String = "",
    /** 配图引用（相对题库包内的图片名，或本地缓存路径），题干按顺序展示 */
    val images: List<String> = emptyList()
)

@JsonClass(generateAdapter = true)
data class QuizResponse(
    val summary: String,
    val questions: List<QuizQuestion>
)
