package com.example.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "quiz_attempts")
data class QuizAttempt(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val documentId: Int,
    val quizTitle: String,
    val score: Int,
    val totalQuestions: Int,
    val answersJson: String, // Map or List of user selected indices: "{"0":1, "1":0, ...}"
    val completedAt: Long = System.currentTimeMillis(),
    /** 本次练习用时（秒）；0 表示未记录（旧数据升级后的默认值） */
    val durationSeconds: Long = 0L
)
