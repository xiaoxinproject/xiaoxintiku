package com.example.ui

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
import com.example.data.AppDatabase
import com.example.data.QuizAttempt
import com.example.data.QuizCodec
import com.example.data.QuizDocument
import com.example.data.QuestionStateStore
import com.example.data.QuizRepository
import com.example.model.QuizQuestion
import com.example.importer.BankJsonCodec
import com.example.importer.ImageMarker
import com.example.importer.MarkdownToText
import com.example.importer.QuizImporter
import com.example.importer.TextDecoder
import com.example.importer.TextQuestionParser
import com.example.importer.XxtArchive
import com.example.importer.XxtMerger
import com.example.ocr.OcrProcessor
import com.example.ocr.OcrReadingOrder
import com.example.ocr.OcrSettings
import com.example.ocr.PdfPageRenderer
import com.example.ocr.layout.LayoutAnalyzer
import com.example.ocr.layout.LayoutEngine
import com.example.ocr.layout.PageLayout
import com.example.util.AiApiClient
import com.example.util.AiProviderConfig
import com.example.util.ProviderRepository
import com.example.util.AiSettings
import com.example.util.DocxParser
import com.example.util.PdfParser
import com.example.util.PdfExporter
import com.example.util.QuestionImageStore
import com.squareup.moshi.JsonClass
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.io.OutputStream

sealed interface ImportState {
    object Idle : ImportState
    object ExtractingText : ImportState

    /** 正在本机离线识别图片 / 扫描件中的文字。 */
    object OcrRecognizing : ImportState
    object GeneratingQuiz : ImportState

    /** 导入前预览：题目已解析/生成完毕，等待用户确认或编辑 */
    data class Preview(val draft: ImportDraft) : ImportState

    /** 合并类导入（.xxt）的完成提示 */
    data class Notice(val message: String) : ImportState

    data class Success(val document: QuizDocument) : ImportState
    data class Error(val message: String) : ImportState
}

/**
 * 一次导入的草稿（导入前预览用）：解析/生成得到的题目与元信息，
 * 用户确认后才写入数据库。
 */
data class ImportDraft(
    val title: String,
    val fileName: String,
    val extractedText: String,
    val summary: String,
    val questions: List<QuizQuestion>,
    /** 题目来源说明：离线文本解析 / AI 生成 / Markdown / JSON 等 */
    val source: String,
    val warnings: List<String> = emptyList(),
)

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
    val sourceWrongQuestions: List<WrongQuestion>? = null,
    /** 刷题模式：标准 / 速刷 / 背题 / 随机巩固 */
    val mode: QuizMode = QuizMode.STANDARD,
    /** 本题开始时间（毫秒），用于计算本次练习用时 */
    val startedAt: Long = System.currentTimeMillis(),
    /** 每道题在题库中的原始索引（斩题/收藏/重点的键基于它；空表示按位置对应） */
    val sourceIndices: List<Int> = emptyList(),
    /** 交卷时间（毫秒）；0 表示尚未交卷 */
    val submittedAt: Long = 0L,
) {
    /** 第 index 题在题库中的原始索引。 */
    fun originalIndexOf(index: Int): Int = sourceIndices.getOrNull(index) ?: index
}

/** 刷题筛选条件。 */
data class PracticeFilter(
    val chapter: String? = null,
    val type: String? = null,
    val onlyFavorite: Boolean = false,
    val onlyImportant: Boolean = false,
    val onlyUnmastered: Boolean = false,
    val onlySlashed: Boolean = false,
) {
    val isEmpty: Boolean
        get() = chapter.isNullOrBlank() && type.isNullOrBlank() && !onlyFavorite &&
            !onlyImportant && !onlyUnmastered && !onlySlashed
}

/** 刷题模式。 */
enum class QuizMode(val label: String, val description: String) {
    STANDARD("标准做题", "作答即判分，手动下一题"),
    FAST("速刷", "作答后展示答案，自动进入下一题"),
    MEMORIZE("背题", "默认显示答案与解析，快速过一遍"),
    RANDOM("随机巩固", "乱序抽题，不重复")
}

class QuizViewModel(application: Application, private val repository: QuizRepository) : AndroidViewModel(application) {
    private val TAG = "QuizViewModel"

    // Database Flows
    val documents: StateFlow<List<QuizDocument>> = repository.allDocumentsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val attempts: StateFlow<List<QuizAttempt>> = repository.allAttemptsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // UI States
    private val _importState = MutableStateFlow<ImportState>(ImportState.Idle)
    val importState: StateFlow<ImportState> = _importState.asStateFlow()

    /** 生成过程中 SSE 流式文本预览（逐字追加） */
    private val _aiStreamText = MutableStateFlow("")
    val aiStreamText: StateFlow<String> = _aiStreamText.asStateFlow()

    /** 生成过程进度（如「第 2/5 段」「模型 xx 正在作答」） */
    private val _aiProgress = MutableStateFlow("")
    val aiProgress: StateFlow<String> = _aiProgress.asStateFlow()

    /**
     * 本次 AI 生成题库的手动题数设置；null 表示由 AI 按内容自行决定。
     * 可在导入页填写，生成结束后不影响后续默认（每次导入可重新设置）。
     */
    private val _questionCountOverride = MutableStateFlow<Int?>(null)
    val questionCountOverride: StateFlow<Int?> = _questionCountOverride.asStateFlow()

    fun setQuestionCountOverride(count: Int?) {
        _questionCountOverride.value = count?.takeIf { it > 0 }
    }

    /** 最近一次 AI 任务的活动信息（批量补全/交叉验证进度与结果） */
    private val _aiTaskMessage = MutableStateFlow("")
    val aiTaskMessage: StateFlow<String> = _aiTaskMessage.asStateFlow()

    /** 应用更新检查结果 */
    private val _updateInfo = MutableStateFlow<com.example.util.UpdateInfo?>(null)
    val updateInfo: StateFlow<com.example.util.UpdateInfo?> = _updateInfo.asStateFlow()

    private val _updateMessage = MutableStateFlow("")
    val updateMessage: StateFlow<String> = _updateMessage.asStateFlow()

    /** 检查应用更新（静默/手动共用）；发现新版本写入 updateInfo，否则写入 updateMessage。 */
    fun checkForUpdate(silent: Boolean = false) {
        viewModelScope.launch {
            if (!silent) _updateMessage.value = "正在检查更新…"
            val info = runCatching { com.example.util.UpdateChecker.checkForUpdate() }.getOrNull()
            if (info != null) {
                _updateInfo.value = info
                _updateMessage.value = "发现新版本 ${info.versionName.ifBlank { "v${info.versionCode}" }}"
            } else {
                _updateInfo.value = null
                _updateMessage.value = if (silent) "" else "当前已是最新版本"
            }
        }
    }

    fun dismissUpdate() {
        _updateInfo.value = null
        _updateMessage.value = ""
    }

    private val _activeSession = MutableStateFlow<ActiveQuizSession?>(null)
    val activeSession: StateFlow<ActiveQuizSession?> = _activeSession.asStateFlow()

    /**
     * 是否展示独立的「测验结果」界面（交卷后为 true）。
     * false 且 session.isSubmitted 时表示用户主动进入了逐题解析回顾（QuizPlayScreen）。
     */
    private val _showQuizResult = MutableStateFlow(false)
    val showQuizResult: StateFlow<Boolean> = _showQuizResult.asStateFlow()

    /** 交卷后进入逐题解析回顾。 */
    fun openQuizReview() {
        _showQuizResult.value = false
    }

    /** 从逐题回顾返回测验结果界面。 */
    fun backToQuizResult() {
        if (_activeSession.value?.isSubmitted == true) _showQuizResult.value = true
    }

    // ===== 服务商配置状态 =====
    private val _providers = MutableStateFlow<List<AiProviderConfig>>(emptyList())
    val providers: StateFlow<List<AiProviderConfig>> = _providers.asStateFlow()

    private val _activeProviderId = MutableStateFlow("")
    val activeProviderId: StateFlow<String> = _activeProviderId.asStateFlow()

    /** 当前激活的服务商（未加载完成时为 null） */
    val activeProvider: StateFlow<AiProviderConfig?> = combine(_providers, _activeProviderId) { list, id ->
        list.firstOrNull { it.id == id } ?: list.firstOrNull()
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    private val _masteredQuestions = MutableStateFlow<Set<String>>(emptySet())
    val masteredQuestions: StateFlow<Set<String>> = _masteredQuestions.asStateFlow()

    private val _favoriteQuestions = MutableStateFlow<Set<String>>(emptySet())
    val favoriteQuestions: StateFlow<Set<String>> = _favoriteQuestions.asStateFlow()

    private val _importantQuestions = MutableStateFlow<Set<String>>(emptySet())
    val importantQuestions: StateFlow<Set<String>> = _importantQuestions.asStateFlow()

    private val _slashedQuestions = MutableStateFlow<Set<String>>(emptySet())
    val slashedQuestions: StateFlow<Set<String>> = _slashedQuestions.asStateFlow()

    /** 当前是否处于二级页面（题库详情 / 全库搜索 / 知识库等）；用于隐藏底部悬浮 Tab 栏 */
    private val _inSubScreen = MutableStateFlow(false)
    val inSubScreen: StateFlow<Boolean> = _inSubScreen.asStateFlow()

    fun setInSubScreen(value: Boolean) {
        _inSubScreen.value = value
    }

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
        val app = getApplication<Application>()
        // 旧数据：mastered_questions_prefs.mastered_keys 继续视为「已掌握」
        _masteredQuestions.value = QuestionStateStore.getMastered(app)
        _favoriteQuestions.value = QuestionStateStore.getFavorite(app)
        _importantQuestions.value = QuestionStateStore.getImportant(app)
        _slashedQuestions.value = QuestionStateStore.getSlashed(app)
    }

    fun toggleQuestionMastered(key: String) {
        val current = _masteredQuestions.value.toMutableSet()
        if (current.contains(key)) current.remove(key) else current.add(key)
        _masteredQuestions.value = current
        QuestionStateStore.saveMastered(getApplication(), current)
    }

    /** 切换收藏状态 */
    fun toggleFavorite(key: String) {
        val current = _favoriteQuestions.value.toMutableSet()
        if (current.contains(key)) current.remove(key) else current.add(key)
        _favoriteQuestions.value = current
        QuestionStateStore.saveFavorite(getApplication(), current)
    }

    /** 切换重点标记 */
    fun toggleImportant(key: String) {
        val current = _importantQuestions.value.toMutableSet()
        if (current.contains(key)) current.remove(key) else current.add(key)
        _importantQuestions.value = current
        QuestionStateStore.saveImportant(getApplication(), current)
    }

    /** 切换斩题状态（已斩的题默认不再出现在练习中） */
    fun toggleSlashed(key: String) {
        val current = _slashedQuestions.value.toMutableSet()
        if (current.contains(key)) current.remove(key) else current.add(key)
        _slashedQuestions.value = current
        QuestionStateStore.saveSlashed(getApplication(), current)
    }

    fun loadSettings() {
        val context = getApplication<Application>()
        _providers.value = ProviderRepository.getAll(context)
        _activeProviderId.value = ProviderRepository.getActiveId(context)
    }

    /** 切换当前使用的服务商 */
    fun setActiveProvider(id: String) {
        val context = getApplication<Application>()
        ProviderRepository.setActiveId(context, id)
        _activeProviderId.value = id
    }

    /** 新增服务商并立即切换过去 */
    fun addProvider(config: AiProviderConfig): AiProviderConfig {
        val context = getApplication<Application>()
        val created = ProviderRepository.add(context, config)
        loadSettings()
        setActiveProvider(created.id)
        return created
    }

    /** 更新服务商配置（保存当前编辑内容） */
    fun updateProvider(config: AiProviderConfig) {
        val context = getApplication<Application>()
        ProviderRepository.update(context, config)
        loadSettings()
    }

    /** 删除服务商；内置的不允许删除 */
    fun deleteProvider(id: String): Boolean {
        val context = getApplication<Application>()
        val ok = ProviderRepository.delete(context, id)
        if (ok) loadSettings()
        return ok
    }

    fun resetImportState() {
        _importState.value = ImportState.Idle
        _aiStreamText.value = ""
        _aiProgress.value = ""
    }

    /**
     * 调 AI 分块生成题库并实时更新流式预览/进度。
     */
    private suspend fun generateQuizWithProgress(
        context: Context,
        text: String,
        purposeLabel: String = "AI 生成",
    ): com.example.model.QuizResponse {
        _aiStreamText.value = ""
        _aiProgress.value = "正在请求 AI…"
        val config = AiSettings.getFullConfig(context)
        val countOverride = _questionCountOverride.value
        val streamBuffer = StringBuilder()
        return com.example.ai.QuizGenerationService.generateQuizAndSummary(
            context = context,
            documentText = text,
            config = config,
            questionCount = countOverride,
            onDelta = { delta ->
                synchronized(streamBuffer) {
                    streamBuffer.append(delta)
                    if (streamBuffer.length > 4000) {
                        streamBuffer.delete(0, streamBuffer.length - 4000)
                    }
                    _aiStreamText.value = streamBuffer.toString()
                }
            },
            onProgress = { cur, total ->
                _aiProgress.value = if (total <= 1) purposeLabel else "正在解析第 $cur / $total 段"
            },
        )
    }

    // ===== 统一文件导入入口：按 .docx / .pdf / .xxt / .json / .md / .txt 分流 =====
    fun importDocxFile(uri: Uri, titleInput: String) {
        val context = getApplication<Application>()
        viewModelScope.launch {
            _importState.value = ImportState.ExtractingText
            try {
                val fileName = getFileName(uri) ?: "未命名文档.docx"
                val mime = runCatching { context.contentResolver.getType(uri) }.getOrNull()
                val loaded = withContext(Dispatchers.IO) {
                    QuizImporter.load(context, uri, fileName, mime)
                }

                when (loaded.kind) {
                    QuizImporter.Kind.XXT -> {
                        val msg = importXxtBytesInternal(loaded.bytes ?: throw Exception("文件为空"))
                        _importState.value = ImportState.Notice(msg)
                    }
                    QuizImporter.Kind.JSON -> {
                        importJsonBytes(loaded.bytes ?: throw Exception("文件为空"), fileName, titleInput)
                    }
                    QuizImporter.Kind.MARKDOWN, QuizImporter.Kind.TEXT -> {
                        // 扩展名为 .txt 但内容其实是 JSON 的，也走 JSON 分支
                        val rawText = loaded.text
                        val trimmed = rawText.trimStart()
                        if (loaded.kind == QuizImporter.Kind.TEXT &&
                            (trimmed.startsWith("{") || trimmed.startsWith("["))
                        ) {
                            importJsonBytes(rawText.toByteArray(Charsets.UTF_8), fileName, titleInput)
                            return@launch
                        }
                        importTextContent(
                            text = rawText,
                            fileName = fileName,
                            titleInput = titleInput,
                            sourceLabel = if (loaded.kind == QuizImporter.Kind.MARKDOWN) "Markdown 离线解析" else "文本离线解析",
                        )
                    }
                    QuizImporter.Kind.DOCX, QuizImporter.Kind.PDF, QuizImporter.Kind.UNKNOWN -> {
                        importDocOrPdf(context, uri, loaded.kind, fileName, titleInput)
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Import failed", e)
                _importState.value = ImportState.Error(e.localizedMessage ?: "导入文件失败，未知错误")
            }
        }
    }

    // ===== 粘贴文本导入 =====
    fun importFromText(text: String, titleInput: String) {
        val context = getApplication<Application>()
        val trimmed = text.trim()
        if (trimmed.isEmpty()) {
            _importState.value = ImportState.Error("请先粘贴题目文本")
            return
        }
        viewModelScope.launch {
            _importState.value = ImportState.ExtractingText
            try {
                val normalized = MarkdownToText.normalize(trimmed)
                // JSON 文本直接按题库解析
                if (normalized.trimStart().startsWith("{") || normalized.trimStart().startsWith("[")) {
                    importJsonBytes(normalized.toByteArray(Charsets.UTF_8), "粘贴文本.json", titleInput)
                    return@launch
                }
                importTextContent(
                    text = normalized,
                    fileName = "粘贴文本.txt",
                    titleInput = titleInput,
                    sourceLabel = "粘贴文本离线解析",
                )
            } catch (e: Exception) {
                Log.e(TAG, "Paste import failed", e)
                _importState.value = ImportState.Error(e.localizedMessage ?: "解析粘贴文本失败")
            }
        }
    }

    /** 文本类输入：先本地离线解析成题目直接预览；解析不出题目再交给 AI。 */
    private suspend fun importTextContent(
        text: String,
        fileName: String,
        titleInput: String,
        sourceLabel: String,
    ) {
        val context = getApplication<Application>()
        val parsed = withContext(Dispatchers.Default) { TextQuestionParser.parse(text) }
        if (parsed.questions.isNotEmpty()) {
            val title = titleInput.trim().ifBlank { fileName.substringBeforeLast(".") }
            _importState.value = ImportState.Preview(
                ImportDraft(
                    title = title,
                    fileName = fileName,
                    extractedText = text,
                    summary = "由本地离线解析生成，共 ${parsed.questions.size} 题。",
                    questions = parsed.questions,
                    source = sourceLabel,
                    warnings = com.example.importer.ImportReportBuilder.warnings(parsed.questions, parsed.warnings),
                )
            )
            Log.d(TAG, "$sourceLabel 成功：${parsed.questions.size} 题")
            return
        }
        // 解析不出题目：如果启用 AI 且有配置，交给大模型生成；否则给出提示
        _importState.value = ImportState.GeneratingQuiz
        val response = generateQuizWithProgress(context, text)
        val title = titleInput.trim().ifBlank { fileName.substringBeforeLast(".") }
        _importState.value = ImportState.Preview(
            ImportDraft(
                title = title,
                fileName = fileName,
                extractedText = text,
                summary = response.summary,
                questions = response.questions,
                source = "AI 生成",
            )
        )
    }

    /** 标准题库 JSON 导入：单个题库进预览，多个题库批量入库。 */
    private suspend fun importJsonBytes(bytes: ByteArray, fileName: String, titleInput: String) {
        val json = TextDecoder.decode(bytes)
        val banks = BankJsonCodec.parseBanks(json)
        if (banks.isEmpty()) throw Exception("题库 JSON 中没有题目")
        if (banks.size == 1) {
            val bank = banks[0]
            if (bank.questions.isEmpty()) throw Exception("题库 JSON 中没有题目")
            val title = titleInput.trim().ifBlank { bank.title.ifBlank { fileName.substringBeforeLast(".") } }
            _importState.value = ImportState.Preview(
                ImportDraft(
                    title = title,
                    fileName = fileName,
                    extractedText = bank.extractedText,
                    summary = bank.summary.ifBlank { "从 JSON 题库导入，共 ${bank.questions.size} 题。" },
                    questions = bank.questions,
                    source = "JSON 题库导入",
                )
            )
            return
        }
        var count = 0
        var totalQ = 0
        for (bank in banks) {
            if (bank.questions.isEmpty()) continue
            val title = bank.title.ifBlank { "导入题库_${System.currentTimeMillis() / 1000}_$count" }
            val doc = QuizDocument(
                title = title,
                fileName = fileName,
                extractedText = bank.extractedText,
                summary = bank.summary.ifBlank { "从 JSON 题库导入，共 ${bank.questions.size} 题。" },
                questionsJson = QuizCodec.encodeQuestions(bank.questions),
            )
            repository.insertDocument(doc)
            count++
            totalQ += bank.questions.size
        }
        _importState.value = ImportState.Notice("已导入 $count 个题库，共 $totalQ 道题")
    }

    /** 构建全量 `.xxt` 备份字节（含配图、四态题目标记、应用/数据库版本与 SHA-256 校验）。 */
    suspend fun buildXxtBackupBytes(): ByteArray = withContext(Dispatchers.IO) {
        val app = getApplication<Application>()
        val docs = repository.getAllDocumentsOnce()
        val attempts = repository.getAllAttemptsOnce()
        val images = QuestionImageStore.readAll(app)
        XxtMerger.buildBackup(
            documents = docs,
            attempts = attempts,
            masteredKeys = QuestionStateStore.getMastered(app),
            images = images,
            favoriteKeys = QuestionStateStore.getFavorite(app),
            importantKeys = QuestionStateStore.getImportant(app),
            slashedKeys = QuestionStateStore.getSlashed(app),
            appVersionName = BuildConfig.VERSION_NAME,
            appVersionCode = BuildConfig.VERSION_CODE,
            dbVersion = 2,
        )
    }

    /** 导入 `.xxt` 备份/题库包：供设置页备份区使用；结果写入 aiTaskMessage，不干扰导入页状态。 */
    fun importXxtBytes(bytes: ByteArray) {
        viewModelScope.launch {
            try {
                _aiTaskMessage.value = importXxtBytesInternal(bytes)
            } catch (e: Exception) {
                Log.e(TAG, "xxt import failed", e)
                _aiTaskMessage.value = "导入 .xxt 失败：${e.localizedMessage ?: "未知错误"}"
            }
        }
    }

    /** 协程版导入 `.xxt` 备份/题库包：供 WebDAV 云端恢复等场景直接获取结果文案。 */
    suspend fun importXxtBytesSuspend(bytes: ByteArray): String = importXxtBytesInternal(bytes)

    /** 导入 `.xxt` 备份/题库包：增量合并，不覆盖已有数据，并校验 SHA-256。 */
    private suspend fun importXxtBytesInternal(bytes: ByteArray): String {
        val content = withContext(Dispatchers.IO) { XxtArchive.read(bytes) }
        val app = getApplication<Application>()
        val result = XxtMerger.merge(
            content = content,
            currentDocuments = repository.getAllDocumentsOnce(),
            currentAttempts = repository.getAllAttemptsOnce(),
            insertDocument = { repository.insertDocument(it) },
            insertAttempt = { repository.insertAttempt(it) },
            mergeMasteredKeys = { newKeys ->
                _masteredQuestions.value = QuestionStateStore.mergeMastered(app, newKeys)
            },
            writeImage = { name, imageBytes ->
                runCatching {
                    val target = QuestionImageStore.fileOf(app, name)
                    target.writeBytes(imageBytes)
                }
            },
            mergeFavoriteKeys = { newKeys ->
                _favoriteQuestions.value = QuestionStateStore.mergeFavorite(app, newKeys)
            },
            mergeImportantKeys = { newKeys ->
                _importantQuestions.value = QuestionStateStore.mergeImportant(app, newKeys)
            },
            mergeSlashedKeys = { newKeys ->
                _slashedQuestions.value = QuestionStateStore.mergeSlashed(app, newKeys)
            },
        )
        Log.d(TAG, "xxt 合并完成: $result")
        return buildString {
            append("已合并 ${result.importedDocuments} 个题库（${result.importedQuestions} 道题）")
            if (result.skippedDocuments > 0) append("，跳过同名 ${result.skippedDocuments} 个")
            if (result.importedAttempts > 0) append("，新增 ${result.importedAttempts} 条记录")
            if (result.importedImages > 0) append("，恢复 ${result.importedImages} 张配图")
        }
    }

    /** 原 docx/pdf 导入流程：抽文本（扫描版 PDF 走 OCR）→ AI 生成 → 进入导入前预览。 */
    private suspend fun importDocOrPdf(
        context: Context,
        uri: Uri,
        kind: QuizImporter.Kind,
        fileName: String,
        titleInput: String,
    ) {
        val resolvedTitle = titleInput.trim().ifBlank { fileName.substringBeforeLast(".") }
        val isPdf = kind == QuizImporter.Kind.PDF ||
            fileName.lowercase().endsWith(".pdf") ||
            context.contentResolver.getType(uri) == "application/pdf"
        var extractedText = withContext(Dispatchers.IO) {
            val inputStream: InputStream = context.contentResolver.openInputStream(uri)
                ?: throw Exception("无法读取所选文件，InputStream 为空")
            if (isPdf) {
                inputStream.use { stream -> PdfParser.extractText(stream) }
            } else {
                // docx：同时抽取正文与内嵌配图；图片存入本地并把文本里的标记改名为保存后的文件名
                inputStream.use { stream ->
                    val extraction = DocxParser.extractWithImages(stream)
                    var text = extraction.text
                    for ((origName, bytes) in extraction.images) {
                        val ext = origName.substringAfterLast('.', "png")
                        val saved = QuestionImageStore.saveBytes(context, bytes, ext, "docx")
                        if (saved.isNotEmpty()) {
                            text = text.replace(ImageMarker.marker(origName), ImageMarker.marker(saved))
                        }
                    }
                    text
                }
            }
        }

        // 扫描件 PDF 没有文字层：回退到「渲染成图 + 版面分析/本地 OCR + 配图裁切」
        if (isPdf && OcrSettings.isEnabled(context) && PdfParser.isTextless(extractedText)) {
            Log.d(TAG, "PDF 无可提取文字，尝试本地 OCR 回退")
            _importState.value = ImportState.OcrRecognizing

            // 逐页渲染 → 逐页识别 → 立即回收位图，避免一次性保留整本扫描件位图。
            val session = OcrProcessor.open(context)
                ?: throw Exception(
                    "本地 OCR 引擎不可用：请确认已启用本地 OCR，或在设置中切换为 ML Kit 引擎。"
                )
            val minConfidence = OcrSettings.getMinConfidence(context)
            val layoutEngine = try {
                LayoutEngine(context, numThreads = 2)
            } catch (t: Throwable) {
                Log.w(TAG, "版面分析引擎初始化失败，将仅做文字识别", t)
                null
            }
            val pageTexts = mutableListOf<String>()
            val rendered = try {
                PdfPageRenderer.forEachPage(context, uri) { page ->
                    // 版面分析：可选（模型缺失时返回 PageLayout.NONE）
                    val layout = layoutEngine?.let {
                        withContext(Dispatchers.Default) { runCatching { it.analyze(page.bitmap) }.getOrNull() }
                    } ?: PageLayout.NONE

                    val pageOcr = session.recognize(page.bitmap)
                    val ordered = pageOcr?.let { res ->
                        OcrReadingOrder.reorder(res.lines, page.bitmap.width)
                            .filter { it.text.isNotBlank() && it.confidence >= minConfidence }
                    } ?: emptyList()

                    val pageText = buildString {
                        ordered.forEach { line ->
                            append(line.text).append('\n')
                        }
                        // 页面配图：按版面模型给出的插图区域裁切保存，并在文本中留标记
                        for (box in layout.figureBoxes) {
                            val exp = LayoutAnalyzer.expandWithMargin(box, page.bitmap.width, page.bitmap.height)
                            val w = exp.width.coerceAtLeast(1)
                            val h = exp.height.coerceAtLeast(1)
                            if (w <= 16 || h <= 16) continue
                            val left = exp.left.coerceIn(0, (page.bitmap.width - 1).coerceAtLeast(0))
                            val top = exp.top.coerceIn(0, (page.bitmap.height - 1).coerceAtLeast(0))
                            val safeW = w.coerceAtMost(page.bitmap.width - left)
                            val safeH = h.coerceAtMost(page.bitmap.height - top)
                            if (safeW <= 16 || safeH <= 16) continue
                            val crop = runCatching {
                                Bitmap.createBitmap(page.bitmap, left, top, safeW, safeH)
                            }.getOrNull() ?: continue
                            val name = QuestionImageStore.saveBitmap(context, crop, "pdf_fig")
                            runCatching { crop.recycle() }
                            if (name.isNotEmpty()) {
                                append(ImageMarker.marker(name)).append('\n')
                            }
                        }
                        // 表格 / 公式区域在文本里留轻量提示（便于后续人工核对）
                        if (layout.tableBoxes.isNotEmpty()) append("[表格区域]\n")
                        if (layout.formulaBoxes.isNotEmpty()) append("[公式区域]\n")
                    }
                    pageTexts.add(pageText.trim())
                }
            } finally {
                runCatching { layoutEngine?.close() }
            }
            if (rendered == 0) {
                throw Exception(
                    "无法解析该 PDF：文件既没有可提取的文字层，也无法渲染成图片进行识别。" +
                        "请确认文件未加密或损坏。"
                )
            }

            val ocrResult = session.result()
            if (ocrResult == null || ocrResult.isEmpty) {
                throw Exception(
                    "该 PDF 疑似纯图片扫描件，本地 OCR 未能识别出文字。" +
                        "可以尝试提高图片清晰度，或在设置中切换高精度引擎（PP-OCRv6）。"
                )
            }
            extractedText = pageTexts.filter { it.isNotBlank() }.joinToString("\n")
            Log.d(TAG, "PDF OCR 回退成功：${ocrResult.lines.size} 行（$rendered 页）")
        }

        if (extractedText.isBlank() || (isPdf && PdfParser.isTextless(extractedText))) {
            throw Exception(if (isPdf) "未能从 PDF 文档中解析出任何文本内容。请确认该 PDF 包含可编辑文字，而不是纯图片扫描件。" else "未能从 Word 文档中解析出任何文本内容。请确认该文件不是加密文件，或者文件损坏。")
        }

        // 先尝试离线解析（如果文档本身就是规整题库，可以省掉 AI 调用）；
        // 离线解析成功且题目数合理时直接进预览，否则交给 AI 结构化。
        val offline = withContext(Dispatchers.Default) { TextQuestionParser.parse(extractedText) }
        if (offline.questions.size >= 3) {
            _importState.value = ImportState.Preview(
                ImportDraft(
                    title = resolvedTitle,
                    fileName = fileName,
                    extractedText = extractedText,
                    summary = "由本地离线解析生成，共 ${offline.questions.size} 题。",
                    questions = offline.questions,
                    source = "文档离线解析",
                    warnings = com.example.importer.ImportReportBuilder.warnings(offline.questions, offline.warnings),
                )
            )
            return
        }

        _importState.value = ImportState.GeneratingQuiz

        // 2. Load API settings and generate content（分块 + 流式）
        val response = generateQuizWithProgress(context, extractedText)

        _importState.value = ImportState.Preview(
            ImportDraft(
                title = resolvedTitle,
                fileName = fileName,
                extractedText = extractedText,
                summary = response.summary,
                questions = response.questions,
                source = "AI 生成",
            )
        )
    }

    /** 确认导入草稿：写入数据库并进入成功状态。 */
    fun confirmImportDraft(draft: ImportDraft) {
        viewModelScope.launch {
            try {
                val newDoc = QuizDocument(
                    title = draft.title.ifBlank { "未命名题库" },
                    fileName = draft.fileName,
                    extractedText = draft.extractedText,
                    summary = draft.summary,
                    questionsJson = QuizCodec.encodeQuestions(draft.questions),
                )
                val docId = repository.insertDocument(newDoc)
                _importState.value = ImportState.Success(newDoc.copy(id = docId.toInt()))
            } catch (e: Exception) {
                Log.e(TAG, "Confirm import failed", e)
                _importState.value = ImportState.Error(e.localizedMessage ?: "保存题库失败")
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
        startPractice(document, QuizMode.STANDARD)
    }

    /**
     * 按模式与筛选条件开始一次练习。
     *
     * - 已斩题默认排除（可取消筛选项恢复）
     * - RANDOM 模式打乱顺序
     * - 保留每道题在题库中的原始索引（sourceIndices），斩题/收藏/重点的键基于它
     */
    fun startPractice(
        document: QuizDocument,
        mode: QuizMode = QuizMode.STANDARD,
        filter: PracticeFilter = PracticeFilter(),
        extraWrongKeys: Set<String>? = null,
    ) {
        val all = QuizCodec.decodeQuestions(document.questionsJson)
        if (all.isEmpty()) {
            _activeSession.value = ActiveQuizSession(
                document = document,
                questions = emptyList(),
                mode = mode,
            )
            return
        }
        val slashed = _slashedQuestions.value
        val favorite = _favoriteQuestions.value
        val important = _importantQuestions.value
        val mastered = _masteredQuestions.value

        // extraWrongKeys 非空时只保留这些题（错题重练场景）
        val indexed = all.mapIndexed { idx, q -> idx to q }.filter { (idx, q) ->
            val key = QuestionStateStore.flagKey(document.id, idx)
            val keep = when {
                extraWrongKeys != null -> key in extraWrongKeys
                else -> {
                    if (filter.onlySlashed) {
                        key in slashed
                    } else {
                        if (key in slashed) return@filter false
                        true
                    }
                }
            }
            keep &&
                (filter.chapter.isNullOrBlank() || q.chapter == filter.chapter) &&
                (filter.type.isNullOrBlank() || q.type == filter.type) &&
                (!filter.onlyFavorite || key in favorite) &&
                (!filter.onlyImportant || key in important) &&
                (!filter.onlyUnmastered || key !in mastered)
        }
        val finalList = if (mode == QuizMode.RANDOM) indexed.shuffled() else indexed
        _activeSession.value = ActiveQuizSession(
            document = document,
            questions = finalList.map { it.second },
            sourceIndices = finalList.map { it.first },
            mode = mode,
            startedAt = System.currentTimeMillis(),
        )
    }

    /** 题库中所有出现过的章节名（按首次出现顺序去重）。 */
    fun listChapters(document: QuizDocument): List<String> =
        QuizCodec.decodeQuestions(document.questionsJson)
            .map { it.chapter }
            .filter { it.isNotBlank() }
            .distinct()

    /**
     * 批量分章：把 [indexRange] 内的题目章节改为 [chapter]。
     * @param indexRange 题目索引范围（inclusive），默认全部
     */
    fun assignChapter(document: QuizDocument, chapter: String, indexRange: IntRange? = null) {
        val questions = QuizCodec.decodeQuestions(document.questionsJson).toMutableList()
        val indices = indexRange?.filter { it in questions.indices } ?: questions.indices
        for (i in indices) {
            questions[i] = questions[i].copy(chapter = chapter.trim())
        }
        updateDocumentQuestions(document, questions)
    }

    /** 把题目从某位置移动到新位置（编辑页拖拽/上移下移）并持久化。 */
    fun moveQuestion(document: QuizDocument, from: Int, to: Int) {
        val questions = QuizCodec.decodeQuestions(document.questionsJson).toMutableList()
        if (from !in questions.indices || to !in questions.indices || from == to) return
        val item = questions.removeAt(from)
        questions.add(to, item)
        updateDocumentQuestions(document, questions)
    }

    /** 切换题目斩题状态；返回切换后的状态（true=已斩）。 */
    fun toggleSlashedFlag(documentId: Int, questionIndex: Int): Boolean {
        val key = QuestionStateStore.flagKey(documentId, questionIndex)
        val current = _slashedQuestions.value.toMutableSet()
        val nowSlashed = if (current.contains(key)) {
            current.remove(key); false
        } else {
            current.add(key); true
        }
        _slashedQuestions.value = current
        QuestionStateStore.saveSlashed(getApplication(), current)
        return nowSlashed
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
            if (isQuestionAnswerCorrect(question, userAnswer)) {
                score++
            }
        }

        val submittedSession = current.copy(
            isSubmitted = true,
            score = score,
            submittedAt = System.currentTimeMillis(),
        )
        _activeSession.value = submittedSession
        _showQuizResult.value = true

        // If this is a wrong questions practice session, mark correctly answered questions as mastered automatically
        if (current.sourceWrongQuestions != null) {
            current.questions.forEachIndexed { index, question ->
                val userAnswer = current.userAnswers[index] ?: UserQuizAnswer()
                if (isQuestionAnswerCorrect(question, userAnswer)) {
                    val wq = current.sourceWrongQuestions.getOrNull(index)
                    val key = if (wq != null) {
                        "doc_${wq.documentId}_q_${wq.originalQuestionIndex}"
                    } else {
                        QuestionStateStore.flagKey(current.document.id, current.originalIndexOf(index))
                    }
                    setQuestionMastered(key, true)
                }
            }
        }

        // Save Attempt to Database
        if (current.document.id != -1) {
            viewModelScope.launch {
                // 按原始题库索引重映射答案键，避免乱序/筛选练习后错题本与题干错位
                val mappedAnswers = if (current.sourceIndices.isNotEmpty() && current.sourceWrongQuestions == null) {
                    buildMap {
                        current.questions.indices.forEach { sessionIdx ->
                            val origIdx = current.originalIndexOf(sessionIdx)
                            put(origIdx, current.userAnswers[sessionIdx] ?: UserQuizAnswer())
                        }
                    }
                } else {
                    current.userAnswers
                }
                val answersJson = QuizCodec.encodeAnswers(mappedAnswers)
                val durationSeconds = ((System.currentTimeMillis() - current.startedAt) / 1000L)
                    .coerceAtLeast(0L)

                val attempt = QuizAttempt(
                    documentId = current.document.id,
                    quizTitle = current.document.title,
                    score = score,
                    totalQuestions = current.questions.size,
                    answersJson = answersJson,
                    durationSeconds = durationSeconds
                )
                repository.insertAttempt(attempt)
            }
        }
    }

    fun exitQuiz() {
        _activeSession.value = null
        _showQuizResult.value = false
    }

    /** 结果界面「再练一次」：沿用同一批题目与模式，清空作答与判分。 */
    fun restartQuiz() {
        val current = _activeSession.value ?: return
        _activeSession.value = current.copy(
            userAnswers = emptyMap(),
            currentQuestionIndex = 0,
            isSubmitted = false,
            score = 0,
            startedAt = System.currentTimeMillis(),
            submittedAt = 0L,
        )
        _showQuizResult.value = false
    }

    fun startCustomQuiz(
        document: QuizDocument,
        questions: List<QuizQuestion>,
        sourceWrongQuestions: List<WrongQuestion>? = null,
        mode: QuizMode = QuizMode.STANDARD,
        sourceIndices: List<Int>? = null,
    ) {
        _activeSession.value = ActiveQuizSession(
            document = document,
            questions = questions,
            sourceWrongQuestions = sourceWrongQuestions,
            mode = mode,
            sourceIndices = sourceIndices
                ?: sourceWrongQuestions?.map { it.originalQuestionIndex }
                ?: emptyList(),
            startedAt = System.currentTimeMillis(),
        )
    }

    fun isQuestionAnswerCorrect(question: QuizQuestion, userAnswer: UserQuizAnswer): Boolean =
        checkAnswerCorrect(question, userAnswer)

    fun parseUserAnswers(json: String): Map<Int, UserQuizAnswer> =
        QuizCodec.decodeAnswers(json)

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
            val isSubsetAttempt = latestAttempt.totalQuestions in 1 until questions.size

            questions.forEachIndexed { qIdx, question ->
                // 子集练习（按章节/收藏/错题筛选）仅判断本次实际作答过的题目
                if (isSubsetAttempt && !userAnswersMap.containsKey(qIdx)) return@forEachIndexed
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
        if (mastered) current.add(key) else current.remove(key)
        _masteredQuestions.value = current
        QuestionStateStore.saveMastered(getApplication(), current)
    }

    // ===== C2/C3/C4：AI 批量补全、多模型交叉验证、知识库 =====

    /** 批量补全当前题库中缺失的答案与解析（每批 12 题）。 */
    fun batchFillAnswers(document: QuizDocument) {
        viewModelScope.launch {
            val context = getApplication<Application>()
            try {
                val provider = activeProvider.value ?: ProviderRepository.getActive(context)
                _aiTaskMessage.value = "正在补全缺失的答案与解析…"
                val questions = QuizCodec.decodeQuestions(document.questionsJson)
                val updated = com.example.ai.QuizGenerationService.fillMissingAnswers(
                    context = context,
                    questions = questions,
                    config = AiSettings.buildConfig(provider),
                    onProgress = { cur, total ->
                        _aiTaskMessage.value = "补全答案解析：第 $cur / $total 批"
                    },
                )
                updateDocumentQuestions(document, updated)
                val filledCount = updated.count { it.explanation.isNotBlank() }
                _aiTaskMessage.value = "已补全：当前 ${filledCount}/${updated.size} 题有解析"
            } catch (e: Exception) {
                Log.e(TAG, "batchFillAnswers failed", e)
                _aiTaskMessage.value = "补全失败：${e.message}"
            }
        }
    }

    /**
     * 多模型交叉验证：主部 = 当前激活服务商，其他已配置密钥的服务商作为「各部」，
     * 综合置信度 = 0.6×主部自评 + 0.4×各部一致率。
     */
    fun crossValidateDocument(document: QuizDocument) {
        viewModelScope.launch {
            val context = getApplication<Application>()
            try {
                val primary = activeProvider.value ?: ProviderRepository.getActive(context)
                val others = (providers.value)
                    .filter { it.id != primary.id && it.apiKey.isNotBlank() }
                    .take(2)
                if (others.isEmpty()) {
                    _aiTaskMessage.value = "交叉验证需要至少 2 个已配置密钥的服务商，已改为单模型补全"
                }
                val questions = QuizCodec.decodeQuestions(document.questionsJson)
                val result = com.example.ai.QuizGenerationService.crossValidate(
                    context = context,
                    questions = questions,
                    primary = primary,
                    others = others,
                    onProgress = { _aiTaskMessage.value = it },
                )
                updateDocumentQuestions(document, result.questions)
                val avgConf = if (result.confidenceByIndex.isEmpty()) 0f
                    else result.confidenceByIndex.values.average().toFloat()
                _aiTaskMessage.value = buildString {
                    append("交叉验证完成：")
                    append(if (result.disagreements.isEmpty()) "各模型答案一致" else "存在 ${result.disagreements.size} 处分歧")
                    if (avgConf > 0f) append("，平均置信度 ${(avgConf * 100).toInt()}%")
                }
            } catch (e: Exception) {
                Log.e(TAG, "crossValidate failed", e)
                _aiTaskMessage.value = "交叉验证失败：${e.message}"
            }
        }
    }

    fun setAiTaskMessage(message: String) {
        _aiTaskMessage.value = message
    }

    // ===== C4：知识库 =====

    private val _knowledgeBases = MutableStateFlow<List<com.example.knowledge.KnowledgeBase>>(emptyList())
    val knowledgeBases: StateFlow<List<com.example.knowledge.KnowledgeBase>> = _knowledgeBases.asStateFlow()

    fun reloadKnowledgeBases() {
        _knowledgeBases.value = com.example.knowledge.KnowledgeStore.getAll(getApplication())
    }

    /** 从题库提炼知识库。 */
    fun extractKnowledgeFromDocument(document: QuizDocument) {
        viewModelScope.launch {
            val context = getApplication<Application>()
            try {
                _aiTaskMessage.value = "正在提炼知识库：${document.title}"
                val text = buildString {
                    // 优先用题目知识点构造输入（更聚焦考点）
                    val qs = QuizCodec.decodeQuestions(document.questionsJson)
                    qs.forEach { q ->
                        append("题干：${q.question}\n")
                        q.options.forEachIndexed { i, o -> append("${(i + 65).toChar()}. $o\n") }
                        when (q.type) {
                            "MULTIPLE_CHOICE" -> if (q.correctOptionIndices.isNotEmpty()) {
                                append("答案：${q.correctOptionIndices.sorted().joinToString(",") { "${(it + 65).toChar()}" }}\n")
                            }
                            "FILL_IN_THE_BLANK", "SHORT_ANSWER" -> if (q.correctAnswers.isNotEmpty()) {
                                append("答案：${q.correctAnswers.joinToString(" / ")}\n")
                            }
                            else -> if (q.correctOptionIndex in q.options.indices) {
                                append("答案：${(q.correctOptionIndex + 65).toChar()}\n")
                            }
                        }
                        if (q.explanation.isNotBlank()) append("解析：${q.explanation}\n")
                    }
                    if (isEmpty()) append(document.extractedText)
                }
                val base = com.example.knowledge.KnowledgeService.extractKnowledgeTree(
                    context = context,
                    name = document.title,
                    text = text,
                ).copy(sourceDocTitle = document.title)
                com.example.knowledge.KnowledgeStore.upsert(context, base)
                reloadKnowledgeBases()
                _aiTaskMessage.value = "知识库「${base.name}」提炼完成：${base.nodes.size} 个知识点"
            } catch (e: Exception) {
                Log.e(TAG, "extractKnowledge failed", e)
                _aiTaskMessage.value = "提炼知识库失败：${e.message}"
            }
        }
    }

    /** 按知识点子树 AI 定制出题，并保存为一个新题库。 */
    fun generateQuizFromKnowledge(
        base: com.example.knowledge.KnowledgeBase,
        rootId: String?,
        questionCount: Int,
        customStyle: String,
    ) {
        viewModelScope.launch {
            val context = getApplication<Application>()
            try {
                _aiTaskMessage.value = "正在按知识点出题（$questionCount 题）…"
                val response = com.example.knowledge.KnowledgeService.generateQuizFromNodes(
                    context = context,
                    base = base,
                    rootId = rootId,
                    questionCount = questionCount.coerceIn(1, 200),
                    customStyle = customStyle,
                )
                val title = "${base.name} · AI出题 · ${System.currentTimeMillis() / 1000 % 100000}"
                val doc = QuizDocument(
                    title = title,
                    fileName = "AI出题_${base.name}",
                    extractedText = "根据知识库「${base.name}」生成的定制练习。",
                    summary = response.summary.ifBlank { "根据知识库「${base.name}」生成的定制练习，共 ${response.questions.size} 题。" },
                    questionsJson = QuizCodec.encodeQuestions(response.questions),
                )
                repository.insertDocument(doc)
                _aiTaskMessage.value = "已生成题库「$title」（${response.questions.size} 题）"
            } catch (e: Exception) {
                Log.e(TAG, "generateQuizFromKnowledge failed", e)
                _aiTaskMessage.value = "AI 出题失败：${e.message}"
            }
        }
    }

    fun deleteKnowledgeBase(id: String) {
        val context = getApplication<Application>()
        com.example.knowledge.KnowledgeStore.delete(context, id)
        reloadKnowledgeBases()
    }

    fun updateKnowledgeMastery(baseId: String, nodeId: String, scoreRatio: Float) {
        val context = getApplication<Application>()
        com.example.knowledge.KnowledgeStore.updateMastery(context, baseId, nodeId, scoreRatio)
        reloadKnowledgeBases()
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
                val countOverride = _questionCountOverride.value
                val result = if (ocrText != null) {
                    // 纯文本路径：任何 provider 都可用，复用 QuizGenerationService（支持分块/自定义提示词/用量统计）
                    _importState.value = ImportState.GeneratingQuiz
                    generateQuizWithProgress(context, ocrText, "AI 正在生成题库")
                } else {
                    // 回退路径：直接把图片交给多模态模型（目前仅 Gemini 支持）
                    _importState.value = ImportState.GeneratingQuiz
                    AiApiClient.generateQuizAndSummaryFromImages(context, bitmaps, config, countOverride)
                }

                val questionsJson = QuizCodec.encodeQuestions(result.questions)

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
    fun exportQuizToPdf(document: QuizDocument, attempt: QuizAttempt?, outputStream: OutputStream): Boolean {
        val context = getApplication<Application>()
        return try {
            PdfExporter.exportToPdf(context, document, attempt, outputStream)
            true
        } catch (e: Exception) {
            Log.e(TAG, "Failed to export PDF", e)
            false
        }
    }

    // Parse Questions Helper
    fun parseQuestions(json: String): List<QuizQuestion> =
        QuizCodec.decodeQuestions(json)

    // Update Questions Helper
    fun updateDocumentQuestions(document: QuizDocument, updatedQuestions: List<QuizQuestion>) {
        viewModelScope.launch {
            val questionsJson = QuizCodec.encodeQuestions(updatedQuestions)
            val updatedDoc = document.copy(questionsJson = questionsJson)
            repository.insertDocument(updatedDoc)

            // If active quiz session has this document and is not a filtered/wrong-question subset, update it
            val currentSession = _activeSession.value
            if (currentSession != null && currentSession.document.id == document.id) {
                val isSubset = currentSession.sourceWrongQuestions != null ||
                    (currentSession.sourceIndices.isNotEmpty() && currentSession.questions.size != updatedQuestions.size)
                _activeSession.value = if (isSubset) {
                    currentSession.copy(document = updatedDoc)
                } else {
                    currentSession.copy(
                        document = updatedDoc,
                        questions = updatedQuestions,
                        sourceIndices = emptyList(),
                    )
                }
            }
        }
    }

    companion object {
        /** 统一的题目判分逻辑（供提交、答题页、PDF 导出共用）。 */
        fun checkAnswerCorrect(question: QuizQuestion, userAnswer: UserQuizAnswer): Boolean {
            return when (question.type) {
                "MULTIPLE_CHOICE" -> {
                    val correctSet = question.correctOptionIndices.toSet()
                    correctSet.isNotEmpty() && userAnswer.selectedIndices == correctSet
                }
                "FILL_IN_THE_BLANK" -> {
                    val cleanUser = userAnswer.textAnswer.trim().lowercase()
                    if (cleanUser.isBlank()) {
                        false
                    } else {
                        question.correctAnswers.isEmpty() || question.correctAnswers.any { ref ->
                            val cleanRef = ref.trim().lowercase()
                            cleanRef.isNotEmpty() && (
                                cleanUser == cleanRef ||
                                    (cleanUser.length >= 2 && cleanRef.contains(cleanUser) && cleanUser.length.toFloat() / cleanRef.length >= 0.5f)
                                )
                        }
                    }
                }
                "SHORT_ANSWER" -> {
                    val cleanUser = userAnswer.textAnswer.trim().lowercase()
                    if (cleanUser.length < 2) {
                        false
                    } else {
                        question.correctAnswers.isEmpty() || question.correctAnswers.any { ref ->
                            val cleanRef = ref.trim().lowercase()
                            cleanRef.isNotEmpty() && (
                                cleanUser.contains(cleanRef) ||
                                    (cleanRef.contains(cleanUser) && cleanUser.length.toFloat() / cleanRef.length >= 0.4f)
                                )
                        }
                    }
                }
                else -> { // SINGLE_CHOICE or default
                    question.correctOptionIndex >= 0 && userAnswer.selectedIndex == question.correctOptionIndex
                }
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
