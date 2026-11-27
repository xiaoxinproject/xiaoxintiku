package com.example.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "quiz_documents")
data class QuizDocument(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val title: String,
    val fileName: String,
    val extractedText: String,
    val summary: String,
    val questionsJson: String, // JSON string of List<QuizQuestion>
    val createdAt: Long = System.currentTimeMillis()
)
