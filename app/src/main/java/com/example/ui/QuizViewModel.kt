package com.example.ui

import android.app.Application
import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.AppDatabase
import com.example.data.QuizAttempt
import com.example.data.QuizDocument
import com.example.data.QuizRepository
import com.example.model.QuizQuestion
import com.example.model.QuizResponse
import com.example.ocr.OcrProcessor
import com.example.ocr.OcrSettings
import com.example.ocr.PdfPageRenderer
import com.example.util.AiApiClient
import com.example.util.AiProvider
import com.example.util.AiSettings
import com.example.util.DocxParser
import com.example.util.PdfParser
import com.example.util.PdfExporter
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.InputStream
import java.io.OutputStream

sealed interface ImportState {
    object Idle : ImportState
    object ExtractingText : ImportState

    /** 正在本机离线识别图片 / 扫描件中的文字。 */
    object OcrRecognizing : ImportState
    object GeneratingQuiz : ImportState
    data class Success(val document: QuizDocument) : ImportState
    data class Error(val message: String) : ImportState
}

@JsonClass(generateAdapter = true)
data class UserQuizAnswer(
    val selectedIndex: Int? = null,
    val selectedIndices: Set<Int> = emptySet(),
    val textAnswer: String = ""
)

data class ActiveQuizSession(
    val document: QuizDocument,
    val questions: List<QuizQuestion>,
    val userAnswers: Map<Int, UserQuizAnswer> = emptyMap(), // Question Index -> UserQuizAnswer
    val currentQuestionIndex: Int = 0,
    val isSubmitted: Boolean = false,
    val score: Int = 0,
    val sourceWrongQuestions: List<WrongQuestion>? = null
)

class QuizViewModel(application: Application, private val repository: QuizRepository) : AndroidViewModel(application) {
    private val TAG = "QuizViewModel"
    private val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()

    // Database Flows
    val documents: StateFlow<List<QuizDocument>> = repository.allDocumentsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val attempts: StateFlow<List<QuizAttempt>> = repository.allAttemptsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // UI States
    private val _importState = MutableStateFlow<ImportState>(ImportState.Idle)
    val importState: StateFlow<ImportState> = _importState.asStateFlow()

    private val _activeSession = MutableStateFlow<ActiveQuizSession?>(null)
    val activeSession: StateFlow<ActiveQuizSession?> = _activeSession.asStateFlow()

    // Model settings state
    private val _provider = MutableStateFlow(AiProvider.GEMINI)
    val provider: StateFlow<AiProvider> = _provider.asStateFlow()

    private val _modelName = MutableStateFlow("")
    val modelName: StateFlow<String> = _modelName.asStateFlow()

    private val _apiKey = MutableStateFlow("")
    val apiKey: StateFlow<String> = _apiKey.asStateFlow()

    private val _customUrl = MutableStateFlow("")
    val customUrl: StateFlow<String> = _customUrl.asStateFlow()

    private val _questionCount = MutableStateFlow(8)
    val questionCount: StateFlow<Int> = _questionCount.asStateFlow()

    private val _masteredQuestions = MutableStateFlow<Set<String>>(emptySet())
    val masteredQuestions: StateFlow<Set<String>> = _masteredQuestions.asStateFlow()

    private val _nfcReceivedShareCode = MutableStateFlow<String?>(null)
    val nfcReceivedShareCode: StateFlow<String?> = _nfcReceivedShareCode.asStateFlow()

    private val _nfcWriteCode = MutableStateFlow<String?>(null)
    val nfcWriteCode: StateFlow<String?> = _nfcWriteCode.asStateFlow()

    fun handleNfcShareCode(code: String) {
        _nfcReceivedShareCode.value = code
    }

    fun clearNfcShareCode() {
        _nfcReceivedShareCode.value = null
    }

    fun setNfcWriteCode(code: String?) {
        _nfcWriteCode.value = code
    }

    init {
        loadSettings()
        loadMasteredQuestions()
    }

    private fun loadMasteredQuestions() {
        val prefs = getApplication<Application>().getSharedPreferences("mastered_questions_prefs", Context.MODE_PRIVATE)
        _masteredQuestions.value = prefs.getStringSet("mastered_keys", emptySet()) ?: emptySet()
    }

    fun toggleQuestionMastered(key: String) {
        val current = _masteredQuestions.value.toMutableSet()
        if (current.contains(key)) {
            current.remove(key)
        } else {
            current.add(key)
        }
        _masteredQuestions.value = current
        getApplication<Application>()
            .getSharedPreferences("mastered_questions_prefs", Context.MODE_PRIVATE)
            .edit()
            .putStringSet("mastered_keys", current)
            .apply()
    }

    fun loadSettings() {
        val context = getApplication<Application>()
        val activeProvider = AiSettings.getProvider(context)
        _provider.value = activeProvider
        _modelName.value = AiSettings.getModelName(context, activeProvider)
        _apiKey.value = AiSettings.getApiKey(context, activeProvider)
        _customUrl.value = AiSettings.getCustomUrl(context, activeProvider)
        _questionCount.value = AiSettings.getQuestionCount(context)
    }

    fun updateQuestionCount(count: Int) {
        val context = getApplication<Application>()
        AiSettings.setQuestionCount(context, count)
        _questionCount.value = count
    }

    fun updateProvider(newProvider: AiProvider) {
        val context = getApplication<Application>()
        AiSettings.setProvider(context, newProvider)
        _provider.value = newProvider
        _modelName.value = AiSettings.getModelName(context, newProvider)
        _apiKey.value = AiSettings.getApiKey(context, newProvider)
        _customUrl.value = AiSettings.getCustomUrl(context, newProvider)
    }

    fun saveModelConfig(newModelName: String, newApiKey: String, newUrl: String) {
        val context = getApplication<Application>()
        val activeProvider = _provider.value
        AiSettings.setModelName(context, activeProvider, newModelName)
        AiSettings.setApiKey(context, activeProvider, newApiKey)
        if (activeProvider != AiProvider.GEMINI) {
            AiSettings.setCustomUrl(context, activeProvider, newUrl)
        }
        loadSettings()
    }

    fun resetImportState() {
        _importState.value = ImportState.Idle
    }

    // Process file import (supports Docx & PDF)
    fun importDocxFile(uri: Uri, titleInput: String) {
        val context = getApplication<Application>()
        viewModelScope.launch {
            _importState.value = ImportState.ExtractingText
            try {
                // 1. Extract text
                val contentResolver = context.contentResolver
                val fileName = getFileName(uri) ?: "未命名文档.docx"
                val resolvedTitle = titleInput.trim().ifBlank { fileName.substringBeforeLast(".") }

                val inputStream: InputStream = contentResolver.openInputStream(uri)
                    ?: throw Exception("无法读取所选文件，InputStream 为空")

                val isPdf = fileName.lowercase().endsWith(".pdf") || contentResolver.getType(uri) == "application/pdf"
                var extractedText = inputStream.use { stream ->
                    if (isPdf) {
                        PdfParser.extractText(stream)
                    } else {
                        DocxParser.extractText(stream)
                    }
                }

                // 扫描件 PDF 没有文字层：回退到「渲染成图 + 本地 OCR」
                if (isPdf && OcrSettings.isEnabled(context) && PdfParser.isTextless(extractedText)) {
                    Log.d(TAG, "PDF 无可提取文字，尝试本地 OCR 回退")
                    _importState.value = ImportState.OcrRecognizing

                    val pages = PdfPageRenderer.renderPages(context, uri)
                    if (pages.isEmpty()) {
                        throw Exception(
                            "无法解析该 PDF：文件既没有可提取的文字层，也无法渲染成图片进行识别。" +
                                "请确认文件未加密或损坏。"
                        )
                    }

                    val ocrResult = OcrProcessor.recognizeAll(context, pages)
                    pages.forEach { it.recycle() }

                    if (ocrResult == null || ocrResult.isEmpty) {
                        throw Exception(
                            "该 PDF 疑似纯图片扫描件，本地 OCR 未能识别出文字。" +
                                "可以尝试提高图片清晰度，或在设置中切换高精度引擎（PP-OCRv6）。"
                        )
                    }
                    extractedText = ocrResult.fullText
                    Log.d(TAG, "PDF OCR 回退成功：${ocrResult.lines.size} 行")
                }

                if (extractedText.isBlank() || (isPdf && PdfParser.isTextless(extractedText))) {
                    throw Exception(if (isPdf) "未能从 PDF 文档中解析出任何文本内容。请确认该 PDF 包含可编辑文字，而不是纯图片扫描件。" else "未能从 Word 文档中解析出任何文本内容。请确认该文件不是加密文件，或者文件损坏。")
                }

                _importState.value = ImportState.GeneratingQuiz

                // 2. Load API settings and generate content
                val config = AiSettings.getFullConfig(context)
                val response = AiApiClient.generateQuizAndSummary(context, extractedText, config)

                // 3. Serialize questions
                val listType = Types.newParameterizedType(List::class.java, QuizQuestion::class.java)
                val questionsAdapter = moshi.adapter<List<QuizQuestion>>(listType)
                val questionsJson = questionsAdapter.toJson(response.questions)

                // 4. Save to Database
                val newDoc = QuizDocument(
                    title = resolvedTitle,
                    fileName = fileName,
                    extractedText = extractedText,
                    summary = response.summary,
                    questionsJson = questionsJson
                )
                val docId = repository.insertDocument(newDoc)
                val savedDoc = newDoc.copy(id = docId.toInt())

                _importState.value = ImportState.Success(savedDoc)
            } catch (e: Exception) {
                Log.e(TAG, "Import failed", e)
                _importState.value = ImportState.Error(e.localizedMessage ?: "导入文件失败，未知错误")
            }
        }
    }

    private fun getFileName(uri: Uri): String? {
        val context = getApplication<Application>()
        var name: String? = null
        val cursor = context.contentResolver.query(uri, null, null, null, null)
        cursor?.use {
            if (it.moveToFirst()) {
                val index = it.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                if (index != -1) {
                    name = it.getString(index)
                }
            }
        }
        return name
    }

    // Play Quiz Session
    fun startQuiz(document: QuizDocument) {
        val listType = Types.newParameterizedType(List::class.java, QuizQuestion::class.java)
        val adapter = moshi.adapter<List<QuizQuestion>>(listType)
        val questions = try {
            adapter.fromJson(document.questionsJson) ?: emptyList()
        } catch (e: Exception) {
            emptyList()
        }

        _activeSession.value = ActiveQuizSession(
            document = document,
            questions = questions
        )
    }

    fun selectOption(questionIndex: Int, optionIndex: Int) {
        selectSingleChoice(questionIndex, optionIndex)
    }

    fun selectSingleChoice(questionIndex: Int, optionIndex: Int) {
        val current = _activeSession.value ?: return
        if (current.isSubmitted) return
        val currentAnswer = current.userAnswers[questionIndex] ?: UserQuizAnswer()
        val updatedAnswers = current.userAnswers.toMutableMap().apply {
            put(questionIndex, currentAnswer.copy(selectedIndex = optionIndex))
        }
        _activeSession.value = current.copy(userAnswers = updatedAnswers)
    }

    fun toggleMultipleChoice(questionIndex: Int, optionIndex: Int) {
        val current = _activeSession.value ?: return
        if (current.isSubmitted) return
        val currentAnswer = current.userAnswers[questionIndex] ?: UserQuizAnswer()
        val newIndices = if (currentAnswer.selectedIndices.contains(optionIndex)) {
            currentAnswer.selectedIndices - optionIndex
        } else {
            currentAnswer.selectedIndices + optionIndex
        }
        val updatedAnswers = current.userAnswers.toMutableMap().apply {
            put(questionIndex, currentAnswer.copy(selectedIndices = newIndices))
        }
        _activeSession.value = current.copy(userAnswers = updatedAnswers)
    }

    fun updateTextAnswer(questionIndex: Int, text: String) {
        val current = _activeSession.value ?: return
        if (current.isSubmitted) return
        val currentAnswer = current.userAnswers[questionIndex] ?: UserQuizAnswer()
        val updatedAnswers = current.userAnswers.toMutableMap().apply {
            put(questionIndex, currentAnswer.copy(textAnswer = text))
        }
        _activeSession.value = current.copy(userAnswers = updatedAnswers)
    }

    fun setQuestionIndex(index: Int) {
        val current = _activeSession.value ?: return
        if (index in current.questions.indices) {
            _activeSession.value = current.copy(currentQuestionIndex = index)
        }
    }

    fun submitQuiz() {
        val current = _activeSession.value ?: return
        if (current.isSubmitted) return

        var score = 0
        current.questions.forEachIndexed { index, question ->
            val userAnswer = current.userAnswers[index] ?: UserQuizAnswer()
            val isCorrect = when (question.type) {
                "MULTIPLE_CHOICE" -> {
                    val correctSet = question.correctOptionIndices.toSet()
                    userAnswer.selectedIndices == correctSet
                }
                "FILL_IN_THE_BLANK" -> {
                    val cleanUser = userAnswer.textAnswer.trim().lowercase()
                    if (cleanUser.isBlank()) {
                        false
                    } else {
                        question.correctAnswers.isEmpty() || question.correctAnswers.any { ref ->
                            cleanUser == ref.trim().lowercase() || ref.trim().lowercase().contains(cleanUser)
                        }
                    }
                }
                "SHORT_ANSWER" -> {
                    val cleanUser = userAnswer.textAnswer.trim()
                    if (cleanUser.length < 2) {
                        false
                    } else {
                        question.correctAnswers.isEmpty() || question.correctAnswers.any { ref ->
                            cleanUser.contains(ref.trim(), ignoreCase = true) || ref.trim().contains(cleanUser, ignoreCase = true)
                        } || cleanUser.length >= 5
                    }
                }
                else -> { // SINGLE_CHOICE or default
                    userAnswer.selectedIndex == question.correctOptionIndex
                }
            }
            if (isCorrect) {
                score++
            }
        }

        val submittedSession = current.copy(
            isSubmitted = true,
            score = score
        )
        _activeSession.value = submittedSession

        // If this is a wrong questions practice session, mark correctly answered questions as mastered automatically
        if (current.sourceWrongQuestions != null) {
            current.questions.forEachIndexed { index, question ->
                val userAnswer = current.userAnswers[index] ?: UserQuizAnswer()
                if (isQuestionAnswerCorrect(question, userAnswer)) {
                    val wq = current.sourceWrongQuestions[index]
                    val key = "doc_${wq.documentId}_q_${wq.originalQuestionIndex}"
                    setQuestionMastered(key, true)
                }
            }
        }

        // Save Attempt to Database
        if (current.document.id != -1) {
            viewModelScope.launch {
                val answersType = Types.newParameterizedType(Map::class.java, String::class.java, UserQuizAnswer::class.java)
                val answersAdapter = moshi.adapter<Map<String, UserQuizAnswer>>(answersType)
                val answersJson = answersAdapter.toJson(current.userAnswers.mapKeys { it.key.toString() })

                val attempt = QuizAttempt(
                    documentId = current.document.id,
                    quizTitle = current.document.title,
                    score = score,
                    totalQuestions = current.questions.size,
                    answersJson = answersJson
                )
                repository.insertAttempt(attempt)
            }
        }
    }

    fun exitQuiz() {
        _activeSession.value = null
    }

    fun startCustomQuiz(
        document: QuizDocument,
        questions: List<QuizQuestion>,
        sourceWrongQuestions: List<WrongQuestion>? = null
    ) {
        _activeSession.value = ActiveQuizSession(
            document = document,
            questions = questions,
            sourceWrongQuestions = sourceWrongQuestions
        )
    }

    fun isQuestionAnswerCorrect(question: QuizQuestion, userAnswer: UserQuizAnswer): Boolean {
        return when (question.type) {
            "MULTIPLE_CHOICE" -> {
                val correctSet = question.correctOptionIndices.toSet()
                userAnswer.selectedIndices == correctSet
            }
            "FILL_IN_THE_BLANK" -> {
                val cleanUser = userAnswer.textAnswer.trim().lowercase()
                if (cleanUser.isBlank()) {
                    false
                } else {
                    question.correctAnswers.isEmpty() || question.correctAnswers.any { ref ->
                        cleanUser == ref.trim().lowercase() || ref.trim().lowercase().contains(cleanUser)
                    }
                }
            }
            "SHORT_ANSWER" -> {
                val cleanUser = userAnswer.textAnswer.trim()
                if (cleanUser.length < 2) {
                    false
                } else {
                    question.correctAnswers.isEmpty() || question.correctAnswers.any { ref ->
                        cleanUser.contains(ref.trim(), ignoreCase = true) || ref.trim().contains(cleanUser, ignoreCase = true)
                    } || cleanUser.length >= 5
                }
            }
            else -> { // SINGLE_CHOICE or default
                userAnswer.selectedIndex == question.correctOptionIndex
            }
        }
    }

    fun parseUserAnswers(json: String): Map<Int, UserQuizAnswer> {
        val answersType = Types.newParameterizedType(Map::class.java, String::class.java, UserQuizAnswer::class.java)
        val answersAdapter = moshi.adapter<Map<String, UserQuizAnswer>>(answersType)
        return try {
            val map = answersAdapter.fromJson(json) ?: emptyMap()
            map.mapKeys { it.key.toIntOrNull() ?: 0 }
        } catch (e: Exception) {
            emptyMap()
        }
    }

    fun getWrongQuestionsList(
        documentsList: List<QuizDocument>,
        attemptsList: List<QuizAttempt>
    ): List<WrongQuestion> {
        val wrongList = mutableListOf<WrongQuestion>()
        val docMap = documentsList.associateBy { it.id }

        // Group attempts by documentId
        val attemptsByDoc = attemptsList.groupBy { it.documentId }

        for ((docId, docAttempts) in attemptsByDoc) {
            val doc = docMap[docId] ?: continue
            val latestAttempt = docAttempts.maxByOrNull { it.completedAt } ?: continue
            val questions = parseQuestions(doc.questionsJson)
            val userAnswersMap = parseUserAnswers(latestAttempt.answersJson)

            questions.forEachIndexed { qIdx, question ->
                val ans = userAnswersMap[qIdx] ?: UserQuizAnswer()
                val isCorrect = isQuestionAnswerCorrect(question, ans)
                if (!isCorrect) {
                    wrongList.add(
                        WrongQuestion(
                            documentId = docId,
                            docTitle = doc.title,
                            question = question,
                            originalQuestionIndex = qIdx,
                            userAnswer = ans,
                            attemptId = latestAttempt.id,
                            completedAt = latestAttempt.completedAt
                        )
                    )
                }
            }
        }
        return wrongList
    }

    fun deleteDocument(id: Int) {
        viewModelScope.launch {
            repository.deleteDocument(id)
        }
    }

    fun deleteAttempt(id: Int) {
        viewModelScope.launch {
            repository.deleteAttempt(id)
        }
    }

    fun viewAnswerEarly(questionIndex: Int) {
        val current = _activeSession.value ?: return
        if (current.isSubmitted) return
        val updatedAnswers = current.userAnswers.toMutableMap().apply {
            put(questionIndex, UserQuizAnswer(selectedIndex = -1, selectedIndices = emptySet(), textAnswer = ""))
        }
        _activeSession.value = current.copy(userAnswers = updatedAnswers)
    }

    fun setQuestionMastered(key: String, mastered: Boolean) {
        val current = _masteredQuestions.value.toMutableSet()
        if (mastered) {
            current.add(key)
        } else {
            current.remove(key)
        }
        _masteredQuestions.value = current
        getApplication<Application>()
            .getSharedPreferences("mastered_questions_prefs", Context.MODE_PRIVATE)
            .edit()
            .putStringSet("mastered_keys", current)
            .apply()
    }

    fun importFromImages(bitmaps: List<android.graphics.Bitmap>, title: String) {
        viewModelScope.launch {
            val context = getApplication<Application>()
            try {
                val config = AiSettings.getFullConfig(context)

                // ===== 第一步：优先在本机离线 OCR，把图片转成纯文本 =====
                // 这样文本类模型（DeepSeek / 千问）也能处理拍照导入，
                // 不再强依赖 Gemini 的多模态视觉能力。
                var ocrText: String? = null
                if (OcrSettings.isEnabled(context)) {
                    _importState.value = ImportState.OcrRecognizing
                    val ocrResult = OcrProcessor.recognizeAll(context, bitmaps)
                    if (ocrResult != null && !ocrResult.isEmpty) {
                        ocrText = ocrResult.fullText
                        Log.d(
                            TAG,
                            "本地 OCR 完成：${ocrResult.engine.displayName}，" +
                                "${ocrResult.lines.size} 行，${ocrResult.elapsedMs}ms"
                        )
                    } else {
                        Log.w(TAG, "本地 OCR 未产出文本，回退到多模态直传")
                    }
                }

                // ===== 第二步：生成题库 =====
                val result = if (ocrText != null) {
                    // 纯文本路径：任何 provider 都可用
                    _importState.value = ImportState.GeneratingQuiz
                    AiApiClient.generateQuizAndSummary(context, ocrText, config)
                } else {
                    // 回退路径：直接把图片交给多模态模型（目前仅 Gemini 支持）
                    _importState.value = ImportState.GeneratingQuiz
                    AiApiClient.generateQuizAndSummaryFromImages(context, bitmaps, config)
                }

                val listType = Types.newParameterizedType(List::class.java, QuizQuestion::class.java)
                val questionsAdapter = moshi.adapter<List<QuizQuestion>>(listType)
                val questionsJson = questionsAdapter.toJson(result.questions)

                val document = QuizDocument(
                    title = title.trim().ifBlank { "相机识别题库_${System.currentTimeMillis() / 1000}" },
                    fileName = "相机拍摄_${System.currentTimeMillis() / 1000}.jpg",
                    // 保存真正识别出的文字，便于「查看原文」与后续重新生成
                    extractedText = ocrText
                        ?: "【相机图片提取】本内容通过相机拍照并经 AI 智能识别生成。",
                    summary = result.summary,
                    questionsJson = questionsJson
                )
                val id = repository.insertDocument(document)
                val savedDoc = document.copy(id = id.toInt())
                _importState.value = ImportState.Success(savedDoc)
            } catch (e: Exception) {
                Log.e(TAG, "Failed to import from images", e)
                _importState.value = ImportState.Error(
                    e.message ?: "图片识别分析失败，请确认 API Key 并重试"
                )
            }
        }
    }

    fun createManualDocument(title: String, summary: String) {
        viewModelScope.launch {
            val newDoc = QuizDocument(
                title = title,
                fileName = "手动创建",
                extractedText = "手动创建",
                summary = summary.ifBlank { "本课程/题库由用户手动创建，您可以自由添加、编辑任意题目以开展学习评测。" },
                questionsJson = "[]",
                createdAt = System.currentTimeMillis()
            )
            repository.insertDocument(newDoc)
        }
    }

    suspend fun insertDocument(document: QuizDocument): Long {
        return repository.insertDocument(document)
    }

    suspend fun insertAttempt(attempt: QuizAttempt): Long {
        return repository.insertAttempt(attempt)
    }

    // Export PDF Helper
    fun exportQuizToPdf(document: QuizDocument, attempt: QuizAttempt?, outputStream: OutputStream) {
        val context = getApplication<Application>()
        try {
            PdfExporter.exportToPdf(context, document, attempt, outputStream)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to export PDF", e)
        }
    }

    // Parse Questions Helper
    fun parseQuestions(json: String): List<QuizQuestion> {
        val listType = Types.newParameterizedType(List::class.java, QuizQuestion::class.java)
        val adapter = moshi.adapter<List<QuizQuestion>>(listType)
        return try {
            adapter.fromJson(json) ?: emptyList()
        } catch (e: Exception) {
            Log.e(TAG, "Failed to parse questions JSON", e)
            emptyList()
        }
    }

    // Update Questions Helper
    fun updateDocumentQuestions(document: QuizDocument, updatedQuestions: List<QuizQuestion>) {
        viewModelScope.launch {
            val listType = Types.newParameterizedType(List::class.java, QuizQuestion::class.java)
            val questionsAdapter = moshi.adapter<List<QuizQuestion>>(listType)
            val questionsJson = questionsAdapter.toJson(updatedQuestions)
            val updatedDoc = document.copy(questionsJson = questionsJson)
            repository.insertDocument(updatedDoc)
            
            // If active quiz session has this document, update it in session as well
            val currentSession = _activeSession.value
            if (currentSession != null && currentSession.document.id == document.id) {
                _activeSession.value = currentSession.copy(
                    document = updatedDoc,
                    questions = updatedQuestions
                )
            }
        }
    }

    // Factory Provider
    class Factory(private val application: Application) : ViewModelProvider.Factory {
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            if (modelClass.isAssignableFrom(QuizViewModel::class.java)) {
                val database = AppDatabase.getDatabase(application)
                val repository = QuizRepository(database.quizDao())
                @Suppress("UNCHECKED_CAST")
                return QuizViewModel(application, repository) as T
            }
            throw IllegalArgumentException("Unknown ViewModel class")
        }
    }
}

data class WrongQuestion(
    val documentId: Int,
    val docTitle: String,
    val question: QuizQuestion,
    val originalQuestionIndex: Int,
    val userAnswer: UserQuizAnswer?,
    val attemptId: Int,
    val completedAt: Long
)
