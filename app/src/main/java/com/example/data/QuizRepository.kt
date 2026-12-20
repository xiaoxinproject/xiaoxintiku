package com.example.data

import kotlinx.coroutines.flow.Flow

class QuizRepository(private val quizDao: QuizDao) {
    val allDocumentsFlow: Flow<List<QuizDocument>> = quizDao.getAllDocumentsFlow()
    val allAttemptsFlow: Flow<List<QuizAttempt>> = quizDao.getAllAttemptsFlow()

    suspend fun getDocumentById(id: Int): QuizDocument? {
        return quizDao.getDocumentById(id)
    }

    suspend fun getAllDocumentsOnce(): List<QuizDocument> = quizDao.getAllDocumentsOnce()

    suspend fun getAllAttemptsOnce(): List<QuizAttempt> = quizDao.getAllAttemptsOnce()

    suspend fun insertDocument(document: QuizDocument): Long {
        return quizDao.insertDocument(document)
    }

    suspend fun deleteDocument(id: Int) {
        quizDao.deleteDocument(id)
    }

    fun getAttemptsForDocumentFlow(documentId: Int): Flow<List<QuizAttempt>> {
        return quizDao.getAttemptsForDocumentFlow(documentId)
    }

    suspend fun insertAttempt(attempt: QuizAttempt): Long {
        return quizDao.insertAttempt(attempt)
    }

    suspend fun deleteAttempt(id: Int) {
        quizDao.deleteAttempt(id)
    }
}
