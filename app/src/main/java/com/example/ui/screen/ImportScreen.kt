package com.example.ui.screen

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Task
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ocr.OcrImagePreparer
import com.example.ui.ImportDraft
import com.example.ui.ImportState
import com.example.ui.QuizViewModel
import com.example.ui.components.FloatingTabSpacer
import com.example.ui.components.GlassCard
import com.example.ui.components.LargeTitleScaffold
import com.example.ui.components.PillButton
import com.example.ui.components.PillButtonStyle
import com.example.ui.components.SegmentedControl
import com.example.ui.theme.AppTheme
import com.example.ui.theme.Radius
import com.example.ui.theme.Spacing
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

/** 导入方式 */
private enum class ImportMode(val label: String) {
    DOCUMENT("文档导入"),
    CAMERA("拍照识别"),
    PASTE("粘贴文本")
}

/**
 * 导入页（重设计版）。
 *
 * 交互逻辑与旧版完全一致，仅重做视觉：
 * - Material TabRow → iOS 分段控件
 * - Card + 边框 → 无边框浅底卡片（靠明度差区分层级）
 * - Button → 胶囊按钮
 * - 顶部改为 iOS 大标题，随滚动收起
 */
@Composable
fun ImportScreen(viewModel: QuizViewModel) {
    val context = LocalContext.current
    val importState by viewModel.importState.collectAsStateWithLifecycle()
    val aiStreamText by viewModel.aiStreamText.collectAsStateWithLifecycle()
    val aiProgress by viewModel.aiProgress.collectAsStateWithLifecycle()

    var titleInput by remember { mutableStateOf("") }
    var selectedFileUri by remember { mutableStateOf<Uri?>(null) }
    var selectedFileName by remember { mutableStateOf("") }
    var mode by remember { mutableStateOf(ImportMode.DOCUMENT) }
    var selectedImages by remember { mutableStateOf<List<android.graphics.Bitmap>>(emptyList()) }
    var pastedText by remember { mutableStateOf("") }
    // AI 生成题数（可选）：留空则由 AI 按内容自行决定
    var questionCountInput by rememberSaveable { mutableStateOf("") }

    val listState = rememberLazyListState()

    // 拍照输出全分辨率照片的临时 Uri（TakePicturePreview 只给缩略图，小字会被 OCR 漏掉）
    // 用 rememberSaveable 保存 URI 字符串：拍照期间系统回收重建 Activity 后仍能拿到输出位置
    var pendingCaptureUriStr by rememberSaveable { mutableStateOf<String?>(null) }
    val pendingCaptureUri: Uri? = pendingCaptureUriStr?.let { Uri.parse(it) }

    // 带 URI 读写授权的拍照契约：部分 ROM 上不带 grant flag 相机会写入失败
    val takePictureContract = remember {
        object : ActivityResultContracts.TakePicture() {
            override fun createIntent(context: Context, input: Uri): Intent {
                return super.createIntent(context, input).apply {
                    clipData = android.content.ClipData.newRawUri("capture", input)
                    addFlags(
                        Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
                            Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                }
            }
        }
    }

    val cameraLauncher = rememberLauncherForActivityResult(
        contract = takePictureContract
    ) { success: Boolean ->
        val uri = pendingCaptureUri
        if (uri != null) {
            // 以「缓存文件存在且非空」为准：部分相机成功写入仍返回 success=false
            val file = OcrImagePreparer.captureFileOf(context, uri)
            val hasOutput = file != null && file.isFile && file.length() > 0L
            if (success || hasOutput) {
                val bitmap = OcrImagePreparer.decodeCapture(context, uri)
                if (bitmap != null) {
                    selectedImages = selectedImages + bitmap
                } else {
                    Toast.makeText(context, "照片读取失败，请重试或改用相册选择", Toast.LENGTH_SHORT).show()
                }
            } else if (!success) {
                Toast.makeText(context, "未拍摄到照片", Toast.LENGTH_SHORT).show()
            }
        }
        // 相机已把照片写入缓存，解码完成后清理该临时文件
        uri?.let { OcrImagePreparer.deleteCapture(context, it) }
        pendingCaptureUriStr = null
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            val uri = OcrImagePreparer.createCaptureUri(context)
            pendingCaptureUriStr = uri.toString()
            cameraLauncher.launch(uri)
        } else {
            Toast.makeText(context, "请授予相机权限以进行拍照取图", Toast.LENGTH_SHORT).show()
        }
    }

    val galleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetMultipleContents()
    ) { uris: List<Uri> ->
        uris.forEach { uri ->
            try {
                // 按长边上限采样解码 + EXIF 旋转校正，避免 OOM 与竖拍照片横躺
                val bitmap = OcrImagePreparer.decodeFromUri(context, uri)
                if (bitmap != null) {
                    selectedImages = selectedImages + bitmap
                } else {
                    Toast.makeText(context, "加载图片失败", Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                Toast.makeText(context, "加载图片失败: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        uri?.let {
            selectedFileUri = it
            val name = getFileNameFromUri(context, it) ?: "未命名文件"
            selectedFileName = name
            if (titleInput.isBlank()) {
                titleInput = name.substringBeforeLast(".")
            }
        }
    }

    val pickDocument = {
        // 支持：docx / pdf / xxt(自定义题库包) / json 标准题库 / md / txt
        // 扩展名未知时系统会退回 */* 让用户按内容嗅探
        filePickerLauncher.launch(
            arrayOf(
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                "application/pdf",
                "application/json",
                "text/markdown",
                "text/plain",
                "application/octet-stream",
                "*/*"
            )
        )
    }
    val openCamera = {
        if (ContextCompat.checkSelfPermission(
                context, Manifest.permission.CAMERA
            ) == PackageManager.PERMISSION_GRANTED
        ) {
            val uri = OcrImagePreparer.createCaptureUri(context)
            pendingCaptureUriStr = uri.toString()
            cameraLauncher.launch(uri)
        } else {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }
    val openGallery = { galleryLauncher.launch("image/*") }

    LargeTitleScaffold(
        title = "导入",
        subtitle = "把文档或照片变成互动题库",
        listState = listState
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = Spacing.pageHorizontal,
                end = Spacing.pageHorizontal,
                top = Spacing.xs
            ),
            verticalArrangement = Arrangement.spacedBy(Spacing.sm)
        ) {
            item {
                SegmentedControl(
                    options = ImportMode.entries,
                    selected = mode,
                    onSelect = { mode = it },
                    label = { it.label }
                )
            }

            item {
                OutlinedTextField(
                    value = titleInput,
                    onValueChange = { titleInput = it },
                    label = { Text("题库标题") },
                    placeholder = {
                        Text(
                            if (mode == ImportMode.DOCUMENT) "例：计算机网络第一章"
                            else "例：数学期中真题"
                        )
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag(if (mode == ImportMode.DOCUMENT) "import_title_input" else "camera_import_title_input"),
                    singleLine = true,
                    shape = RoundedCornerShape(Radius.sm),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = Color.Transparent,
                        unfocusedContainerColor = AppTheme.colors.fillSecondary,
                        focusedContainerColor = AppTheme.colors.fillSecondary
                    )
                )
            }

            item {
                OutlinedTextField(
                    value = questionCountInput,
                    onValueChange = { raw ->
                        val digits = raw.filter { it.isDigit() }.take(4)
                        questionCountInput = digits
                    },
                    label = { Text("AI 生成题数（可选）") },
                    placeholder = { Text("留空则由 AI 根据内容自行决定") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("ai_question_count_input"),
                    singleLine = true,
                    shape = RoundedCornerShape(Radius.sm),
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                        keyboardType = androidx.compose.ui.text.input.KeyboardType.Number
                    ),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = Color.Transparent,
                        unfocusedContainerColor = AppTheme.colors.fillSecondary,
                        focusedContainerColor = AppTheme.colors.fillSecondary
                    )
                )
                Text(
                    text = if (questionCountInput.isBlank()) "未设置题数：AI 会根据内容信息量自行决定（提问型文档 15-25 题，简略内容 5-10 题）。"
                    else "已设置生成 ${questionCountInput} 题；若内容本身有完整题目且离线解析成功，仍以原文题目为准。",
                    style = MaterialTheme.typography.labelSmall,
                    color = AppTheme.colors.secondaryLabel,
                    modifier = Modifier.padding(top = Spacing.xxs, start = Spacing.xxs)
                )
            }

            if (mode == ImportMode.DOCUMENT) {
                item {
                    DocumentPickerCard(
                        fileName = selectedFileName,
                        hasFile = selectedFileUri != null,
                        onClick = pickDocument
                    )
                }
            } else if (mode == ImportMode.PASTE) {
                item {
                    OutlinedTextField(
                        value = pastedText,
                        onValueChange = { pastedText = it },
                        label = { Text("粘贴题目文本（支持 Markdown / 题号+选项 / 答案+解析）") },
                        placeholder = { Text("例如：\n1. 题干……\nA. 选项  B. 选项\n答案：A\n解析：……") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 140.dp)
                            .testTag("paste_text_input"),
                        shape = RoundedCornerShape(Radius.sm),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = MaterialTheme.colorScheme.primary,
                            unfocusedBorderColor = Color.Transparent,
                            unfocusedContainerColor = AppTheme.colors.fillSecondary,
                            focusedContainerColor = AppTheme.colors.fillSecondary
                        )
                    )
                }
            } else {
                item {
                    if (selectedImages.isEmpty()) {
                        ImageEmptyCard(onCamera = openCamera, onGallery = openGallery)
                    } else {
                        ImageThumbnailStrip(
                            images = selectedImages,
                            onRemove = { idx ->
                                selectedImages = selectedImages.toMutableList().apply { removeAt(idx) }
                            },
                            onClear = { selectedImages = emptyList() }
                        )
                    }
                }
                if (selectedImages.isNotEmpty()) {
                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                            PillButton(
                                text = "拍照",
                                icon = Icons.Default.PhotoCamera,
                                style = PillButtonStyle.Neutral,
                                onClick = openCamera,
                                modifier = Modifier.weight(1f)
                            )
                            PillButton(
                                text = "相册",
                                icon = Icons.Default.PhotoLibrary,
                                style = PillButtonStyle.Neutral,
                                onClick = openGallery,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }

            if (importState is ImportState.Idle) {
                item {
                    PillButton(
                        text = when (mode) {
                            ImportMode.DOCUMENT -> "解析并生成题库"
                            ImportMode.CAMERA -> "识别并生成题库"
                            ImportMode.PASTE -> "解析粘贴文本"
                        },
                        icon = Icons.Default.AutoAwesome,
                        onClick = {
                            viewModel.setQuestionCountOverride(questionCountInput.toIntOrNull())
                            when (mode) {
                                ImportMode.DOCUMENT -> {
                                    val uri = selectedFileUri
                                    if (uri == null) {
                                        Toast.makeText(context, "请先选择文档 / 题库包", Toast.LENGTH_SHORT).show()
                                    } else {
                                        viewModel.importDocxFile(uri, titleInput)
                                    }
                                }
                                ImportMode.CAMERA -> {
                                    if (selectedImages.isEmpty()) {
                                        Toast.makeText(context, "请先拍摄或选择至少一张图片", Toast.LENGTH_SHORT).show()
                                    } else {
                                        viewModel.importFromImages(selectedImages, titleInput)
                                    }
                                }
                                ImportMode.PASTE -> {
                                    viewModel.importFromText(pastedText, titleInput)
                                }
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag(
                                when (mode) {
                                    ImportMode.DOCUMENT -> "start_import_button"
                                    ImportMode.CAMERA -> "start_camera_import_button"
                                    ImportMode.PASTE -> "start_paste_import_button"
                                }
                            )
                    )
                }
            }

            item {
                when (val state = importState) {
                    is ImportState.Idle -> {}
                    is ImportState.ExtractingText -> StatusCard(
                        title = "提取文档文本中",
                        message = "正在读取并解析本地文档内容…",
                        tint = MaterialTheme.colorScheme.primary,
                        loading = true
                    )
                    is ImportState.OcrRecognizing -> StatusCard(
                        title = "本机识别图片文字",
                        message = "使用本地 OCR 离线识别，图片不会上传",
                        tint = MaterialTheme.colorScheme.primary,
                        loading = true
                    )
                    is ImportState.GeneratingQuiz -> StatusCard(
                        title = "AI 正在分析",
                        message = aiProgress.ifBlank { "理解内容、撰写总结并设计题目，请稍候…" },
                        tint = MaterialTheme.colorScheme.primary,
                        loading = true,
                        streamText = aiStreamText
                    )
                    is ImportState.Preview -> PreviewCard(
                        draft = state.draft,
                        onConfirm = { draft -> viewModel.confirmImportDraft(draft) },
                        onCancel = { viewModel.resetImportState() }
                    )
                    is ImportState.Notice -> NoticeCard(
                        message = state.message,
                        onDismiss = { viewModel.resetImportState() }
                    )
                    is ImportState.Success -> SuccessCard(
                        title = state.document.title,
                        onContinue = {
                            selectedFileUri = null
                            selectedFileName = ""
                            titleInput = ""
                            selectedImages = emptyList()
                            viewModel.resetImportState()
                        },
                        onStartQuiz = {
                            viewModel.startQuiz(state.document)
                            viewModel.resetImportState()
                        }
                    )
                    is ImportState.Error -> ErrorCard(
                        message = state.message,
                        onRetry = { viewModel.resetImportState() }
                    )
                }
            }

            item { FloatingTabSpacer() }
        }
    }
}

// ===== 以下为视觉子组件，不承载业务逻辑 =====

@Composable
private fun DocumentPickerCard(fileName: String, hasFile: Boolean, onClick: () -> Unit) {
    val primary = MaterialTheme.colorScheme.primary
    GlassCard(
        onClick = onClick,
        containerColor = if (hasFile) primary.copy(alpha = 0.08f) else AppTheme.colors.fillSecondary,
        contentPadding = Spacing.xl,
        modifier = Modifier.testTag("file_picker_card")
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(RoundedCornerShape(Radius.md))
                    .background(primary.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (hasFile) Icons.Default.Task else Icons.Default.CloudUpload,
                    contentDescription = null,
                    tint = primary,
                    modifier = Modifier.size(26.dp)
                )
            }
            Spacer(Modifier.height(Spacing.sm))
            Text(
                text = if (hasFile) fileName else "选择文档 / 题库包",
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
                maxLines = 1
            )
            Spacer(Modifier.height(Spacing.xxs))
            Text(
                text = if (hasFile) "点击可重新选择" else "支持 docx / pdf / xxt / json / md / txt",
                style = MaterialTheme.typography.labelSmall,
                color = AppTheme.colors.secondaryLabel,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun ImageEmptyCard(onCamera: () -> Unit, onGallery: () -> Unit) {
    GlassCard(
        containerColor = AppTheme.colors.fillSecondary,
        contentPadding = Spacing.xl
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(RoundedCornerShape(Radius.md))
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Default.PhotoCamera,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(26.dp)
                )
            }
            Spacer(Modifier.height(Spacing.sm))
            Text(
                text = "拍摄试卷或从相册选择",
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(Modifier.height(Spacing.xxs))
            Text(
                text = "支持多张图片，先本地 OCR 再交给 AI",
                style = MaterialTheme.typography.labelSmall,
                color = AppTheme.colors.secondaryLabel,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(Spacing.md))
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                PillButton(
                    text = "拍照",
                    icon = Icons.Default.PhotoCamera,
                    style = PillButtonStyle.Tinted,
                    onClick = onCamera,
                    modifier = Modifier.weight(1f)
                )
                PillButton(
                    text = "相册",
                    icon = Icons.Default.PhotoLibrary,
                    style = PillButtonStyle.Neutral,
                    onClick = onGallery,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun ImageThumbnailStrip(
    images: List<android.graphics.Bitmap>,
    onRemove: (Int) -> Unit,
    onClear: () -> Unit
) {
    GlassCard(contentPadding = Spacing.sm) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "已添加 ${images.size} 张",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(start = Spacing.xxs)
            )
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(Radius.xs))
                    .clickable(onClick = onClear)
                    .padding(horizontal = Spacing.xs, vertical = Spacing.xxs),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    Icons.Default.Delete,
                    contentDescription = null,
                    tint = AppTheme.colors.danger,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(Modifier.width(Spacing.xxs))
                Text(
                    text = "清除",
                    style = MaterialTheme.typography.labelSmall,
                    color = AppTheme.colors.danger
                )
            }
        }
        Spacer(Modifier.height(Spacing.xs))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
            items(images.size) { index ->
                Box(
                    modifier = Modifier
                        .size(84.dp)
                        .clip(RoundedCornerShape(Radius.xs))
                ) {
                    Image(
                        bitmap = images[index].asImageBitmap(),
                        contentDescription = "照片 ${index + 1}",
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop
                    )
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(3.dp)
                            .size(20.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.55f))
                            .clickable { onRemove(index) },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Default.Close,
                            contentDescription = "删除",
                            tint = Color.White,
                            modifier = Modifier.size(12.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusCard(
    title: String,
    message: String,
    tint: Color,
    loading: Boolean,
    streamText: String = "",
) {
    GlassCard(containerColor = tint.copy(alpha = 0.08f)) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (loading) {
                    CircularProgressIndicator(
                        color = tint,
                        strokeWidth = 2.5.dp,
                        modifier = Modifier.size(28.dp)
                    )
                } else {
                    Icon(Icons.Default.CheckCircle, contentDescription = null, tint = tint)
                }
                Spacer(Modifier.width(Spacing.sm))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = message,
                        style = MaterialTheme.typography.labelSmall,
                        color = AppTheme.colors.secondaryLabel
                    )
                }
            }
            if (streamText.isNotBlank()) {
                Spacer(Modifier.height(Spacing.xs))
                Text(
                    text = streamText.takeLast(800),
                    style = MaterialTheme.typography.labelSmall,
                    color = AppTheme.colors.tertiaryLabel,
                    maxLines = 8
                )
            }
        }
    }
}

@Composable
private fun SuccessCard(title: String, onContinue: () -> Unit, onStartQuiz: () -> Unit) {
    val success = AppTheme.colors.success
    GlassCard(containerColor = success.copy(alpha = 0.10f)) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                Icons.Default.CheckCircle,
                contentDescription = null,
                tint = success,
                modifier = Modifier.size(38.dp)
            )
            Spacer(Modifier.height(Spacing.xs))
            Text(
                "生成完成",
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                "《$title》已就绪",
                style = MaterialTheme.typography.labelSmall,
                color = AppTheme.colors.secondaryLabel,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(Spacing.md))
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                PillButton(
                    text = "再导一份",
                    style = PillButtonStyle.Neutral,
                    onClick = onContinue,
                    modifier = Modifier.weight(1f)
                )
                PillButton(
                    text = "开始练习",
                    icon = Icons.Default.PlayArrow,
                    style = PillButtonStyle.Primary,
                    onClick = onStartQuiz,
                    modifier = Modifier.weight(1.2f)
                )
            }
        }
    }
}

@Composable
private fun ErrorCard(message: String, onRetry: () -> Unit) {
    val danger = AppTheme.colors.danger
    GlassCard(containerColor = danger.copy(alpha = 0.10f)) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                Icons.Default.Error,
                contentDescription = null,
                tint = danger,
                modifier = Modifier.size(38.dp)
            )
            Spacer(Modifier.height(Spacing.xs))
            Text(
                "生成失败",
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(Modifier.height(Spacing.xxs))
            Text(
                message,
                style = MaterialTheme.typography.labelSmall,
                color = AppTheme.colors.secondaryLabel,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(Spacing.md))
            PillButton(
                text = "重新尝试",
                style = PillButtonStyle.Destructive,
                onClick = onRetry,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

/** 保留原名，供其他页面继续使用 */
@Composable
fun ImportLoadingCard(title: String, subtitle: String) {
    StatusCard(title = title, message = subtitle, tint = MaterialTheme.colorScheme.primary, loading = true)
}

/**
 * 导入前预览卡片（可编辑）：可改标题、展开修改题干、删除或新增题目，确认后才入库。
 */
@Composable
private fun PreviewCard(
    draft: ImportDraft,
    onConfirm: (ImportDraft) -> Unit,
    onCancel: () -> Unit
) {
    val primary = MaterialTheme.colorScheme.primary
    // 本地编辑状态：以 draft 为 key，重新进入预览时重置
    var editedTitle by remember(draft) { mutableStateOf(draft.title) }
    var editedQuestions by remember(draft) { mutableStateOf(draft.questions) }
    var expandedIndex by remember(draft) { mutableStateOf<Int?>(null) }

    val finalDraft = remember(draft, editedTitle, editedQuestions) {
        draft.copy(title = editedTitle, questions = editedQuestions)
    }

    GlassCard(containerColor = primary.copy(alpha = 0.06f)) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Default.Task,
                    contentDescription = null,
                    tint = primary,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(Modifier.width(Spacing.xs))
                Text(
                    text = "导入前预览（可编辑）",
                    style = MaterialTheme.typography.labelMedium,
                    color = AppTheme.colors.secondaryLabel
                )
            }
            Spacer(Modifier.height(Spacing.xs))
            OutlinedTextField(
                value = editedTitle,
                onValueChange = { editedTitle = it },
                label = { Text("题库标题") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(Radius.sm),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                    unfocusedBorderColor = Color.Transparent,
                    unfocusedContainerColor = AppTheme.colors.fillSecondary,
                    focusedContainerColor = AppTheme.colors.fillSecondary
                )
            )
            Spacer(Modifier.height(Spacing.xs))
            Text(
                text = "来源：${draft.source} · 共 ${editedQuestions.size} 道题",
                style = MaterialTheme.typography.labelSmall,
                color = AppTheme.colors.secondaryLabel
            )
            if (draft.warnings.isNotEmpty()) {
                Spacer(Modifier.height(Spacing.xs))
                Text(
                    text = "提示：${draft.warnings.take(3).joinToString("；")}",
                    style = MaterialTheme.typography.labelSmall,
                    color = AppTheme.colors.danger
                )
            }
            Spacer(Modifier.height(Spacing.sm))

            // 题目列表：可展开编辑题干 / 删除
            editedQuestions.forEachIndexed { idx, q ->
                val typeLabel = when (q.type) {
                    "MULTIPLE_CHOICE" -> "多选"
                    "FILL_IN_THE_BLANK" -> "填空"
                    "SHORT_ANSWER" -> "问答"
                    else -> "单选"
                }
                val expanded = expandedIndex == idx
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 3.dp)
                        .clip(RoundedCornerShape(Radius.xs))
                        .background(AppTheme.colors.fillSecondary)
                        .padding(horizontal = Spacing.xs, vertical = Spacing.xxs)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${idx + 1}. 【$typeLabel】${q.question}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = if (expanded) Int.MAX_VALUE else 2,
                            modifier = Modifier
                                .weight(1f)
                                .clickable { expandedIndex = if (expanded) null else idx }
                        )
                        Icon(
                            imageVector = if (expanded) Icons.Default.CheckCircle else Icons.Default.Edit,
                            contentDescription = if (expanded) "完成编辑" else "编辑",
                            tint = primary,
                            modifier = Modifier
                                .size(18.dp)
                                .clickable { expandedIndex = if (expanded) null else idx }
                        )
                        Spacer(Modifier.width(Spacing.xs))
                        Icon(
                            imageVector = Icons.Default.Delete,
                            contentDescription = "删除",
                            tint = AppTheme.colors.danger,
                            modifier = Modifier
                                .size(18.dp)
                                .clickable {
                                    editedQuestions = editedQuestions.toMutableList().apply { removeAt(idx) }
                                    expandedIndex = null
                                }
                        )
                    }
                    if (expanded) {
                        Spacer(Modifier.height(Spacing.xxs))
                        OutlinedTextField(
                            value = q.question,
                            onValueChange = { newStem ->
                                editedQuestions = editedQuestions.toMutableList().also { list ->
                                    list[idx] = list[idx].copy(question = newStem)
                                }
                            },
                            label = { Text("题干") },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(Radius.xs),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = MaterialTheme.colorScheme.primary,
                                unfocusedBorderColor = Color.Transparent,
                                unfocusedContainerColor = AppTheme.colors.fillSecondary,
                                focusedContainerColor = AppTheme.colors.fillSecondary
                            )
                        )
                        Spacer(Modifier.height(Spacing.xxs))
                        val answerSummary = when (q.type) {
                            "MULTIPLE_CHOICE" -> q.correctOptionIndices.sorted()
                                .joinToString(",") { "${(it + 65).toChar()}" }
                            "FILL_IN_THE_BLANK", "SHORT_ANSWER" -> q.correctAnswers.joinToString(" / ")
                            else -> if (q.correctOptionIndex in q.options.indices)
                                "${(q.correctOptionIndex + 65).toChar()}" else "未设置"
                        }
                        Text(
                            text = "答案：${answerSummary.ifBlank { "未设置" }}",
                            style = MaterialTheme.typography.labelSmall,
                            color = AppTheme.colors.secondaryLabel
                        )
                    }
                }
            }

            Spacer(Modifier.height(Spacing.xs))
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                PillButton(
                    text = "取消",
                    style = PillButtonStyle.Neutral,
                    onClick = onCancel,
                    modifier = Modifier.weight(1f)
                )
                PillButton(
                    text = "确认导入 ${editedQuestions.size} 题",
                    icon = Icons.Default.CheckCircle,
                    style = PillButtonStyle.Primary,
                    enabled = editedQuestions.isNotEmpty(),
                    onClick = { onConfirm(finalDraft) },
                    modifier = Modifier.weight(1.3f)
                )
            }
        }
    }
}

/** 合并类导入（.xxt）完成后的提示卡片。 */
@Composable
private fun NoticeCard(message: String, onDismiss: () -> Unit) {
    val success = AppTheme.colors.success
    GlassCard(containerColor = success.copy(alpha = 0.10f)) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                Icons.Default.CheckCircle,
                contentDescription = null,
                tint = success,
                modifier = Modifier.size(34.dp)
            )
            Spacer(Modifier.height(Spacing.xs))
            Text(
                text = message,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(Spacing.sm))
            PillButton(
                text = "好的",
                style = PillButtonStyle.Tinted,
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}