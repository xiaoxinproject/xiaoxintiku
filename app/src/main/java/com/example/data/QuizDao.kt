package com.example.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface QuizDao {
    @Query("SELECT * FROM quiz_documents ORDER BY createdAt DESC")
    fun getAllDocumentsFlow(): Flow<List<QuizDocument>>

    @Query("SELECT * FROM quiz_documents WHERE id = :id")
    suspend fun getDocumentById(id: Int): QuizDocument?

    @Query("SELECT * FROM quiz_documents ORDER BY createdAt DESC")
    suspend fun getAllDocumentsOnce(): List<QuizDocument>

    @Query("SELECT * FROM quiz_attempts ORDER BY completedAt DESC")
    suspend fun getAllAttemptsOnce(): List<QuizAttempt>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertDocument(document: QuizDocument): Long

    @Query("DELETE FROM quiz_documents WHERE id = :id")
    suspend fun deleteDocument(id: Int)

    @Query("SELECT * FROM quiz_attempts ORDER BY completedAt DESC")
    fun getAllAttemptsFlow(): Flow<List<QuizAttempt>>

    @Query("SELECT * FROM quiz_attempts WHERE documentId = :documentId ORDER BY completedAt DESC")
    fun getAttemptsForDocumentFlow(documentId: Int): Flow<List<QuizAttempt>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAttempt(attempt: QuizAttempt): Long

    @Query("DELETE FROM quiz_attempts WHERE id = :id")
    suspend fun deleteAttempt(id: Int)
}
