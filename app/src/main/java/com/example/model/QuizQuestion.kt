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
    val correctAnswers: List<String> = emptyList() // For FILL_IN_THE_BLANK and SHORT_ANSWER
)

@JsonClass(generateAdapter = true)
data class QuizResponse(
    val summary: String,
    val questions: List<QuizQuestion>
)
