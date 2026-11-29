package com.example.ui.screen

import android.Manifest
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
    CAMERA("拍照识别")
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

    var titleInput by remember { mutableStateOf("") }
    var selectedFileUri by remember { mutableStateOf<Uri?>(null) }
    var selectedFileName by remember { mutableStateOf("") }
    var mode by remember { mutableStateOf(ImportMode.DOCUMENT) }
    var selectedImages by remember { mutableStateOf<List<android.graphics.Bitmap>>(emptyList()) }

    val listState = rememberLazyListState()

    // ===== 四个 launcher，逻辑与旧版一致 =====
    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicturePreview()
    ) { bitmap: android.graphics.Bitmap? ->
        bitmap?.let { selectedImages = selectedImages + it }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            cameraLauncher.launch(null)
        } else {
            Toast.makeText(context, "请授予相机权限以进行拍照取图", Toast.LENGTH_SHORT).show()
        }
    }

    val galleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetMultipleContents()
    ) { uris: List<Uri> ->
        uris.forEach { uri ->
            try {
                val inputStream = context.contentResolver.openInputStream(uri)
                val bitmap = android.graphics.BitmapFactory.decodeStream(inputStream)
                inputStream?.close()
                bitmap?.let { selectedImages = selectedImages + it }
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
        filePickerLauncher.launch(
            arrayOf(
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                "application/pdf"
            )
        )
    }
    val openCamera = {
        if (ContextCompat.checkSelfPermission(
                context, Manifest.permission.CAMERA
            ) == PackageManager.PERMISSION_GRANTED
        ) {
            cameraLauncher.launch(null)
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

            if (mode == ImportMode.DOCUMENT) {
                item {
                    DocumentPickerCard(
                        fileName = selectedFileName,
                        hasFile = selectedFileUri != null,
                        onClick = pickDocument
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
                        text = if (mode == ImportMode.DOCUMENT) "开始生成题库" else "识别并生成题库",
                        icon = Icons.Default.AutoAwesome,
                        onClick = {
                            if (mode == ImportMode.DOCUMENT) {
                                val uri = selectedFileUri
                                if (uri == null) {
                                    Toast.makeText(context, "请先选择一个 Word 或 PDF 文档", Toast.LENGTH_SHORT).show()
                                } else {
                                    viewModel.importDocxFile(uri, titleInput)
                                }
                            } else {
                                if (selectedImages.isEmpty()) {
                                    Toast.makeText(context, "请先拍摄或选择至少一张图片", Toast.LENGTH_SHORT).show()
                                } else {
                                    viewModel.importFromImages(selectedImages, titleInput)
                                }
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag(
                                if (mode == ImportMode.DOCUMENT) "start_import_button"
                                else "start_camera_import_button"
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
                        message = "理解内容、撰写总结并设计题目，请稍候…",
                        tint = MaterialTheme.colorScheme.primary,
                        loading = true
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
                text = if (hasFile) fileName else "选择 .docx 或 .pdf 文档",
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
                maxLines = 1
            )
            Spacer(Modifier.height(Spacing.xxs))
            Text(
                text = if (hasFile) "点击可重新选择" else "由 AI 生成大纲与互动题目",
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
private fun StatusCard(title: String, message: String, tint: Color, loading: Boolean) {
    GlassCard(containerColor = tint.copy(alpha = 0.08f)) {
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