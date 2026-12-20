package com.example.ui.screen

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.QuizDocument
import com.example.importer.XxtMerger
import com.example.ui.QuizViewModel
import com.example.ui.components.EmptyState
import com.example.ui.components.FloatingTabSpacer
import com.example.ui.components.GlassCard
import com.example.ui.components.LargeTitleScaffold
import com.example.ui.components.PillButton
import com.example.ui.components.PillButtonStyle
import com.example.ui.theme.AppTheme
import com.example.ui.theme.Radius
import com.example.ui.theme.Spacing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// ==================== 2. DOCUMENTS LIST SCREEN ====================

/**
 * 题库页。
 *
 * 分享/导入统一约定（v1.1+）：
 * - 分享：把单个题库导出为标准 `.xxt` 题库包（XxtMerger.buildBankPackage），
 *   通过系统蓝牙 / 附近分享发送文件；二维码分享已移除。
 * - 导入：统一走 `.xxt` 文件（题库包 / 全量备份），选择文件后调用 ViewModel.importXxtBytes 增量合并；
 *   其它格式（docx/pdf/markdown/粘贴文本）仍在「导入」页处理。
 */
@Composable
fun DocsScreen(viewModel: QuizViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val documents by viewModel.documents.collectAsStateWithLifecycle()
    var selectedDocForDetail by remember { mutableStateOf<QuizDocument?>(null) }
    var showGlobalSearch by remember { mutableStateOf(false) }
    var docToShare by remember { mutableStateOf<QuizDocument?>(null) }
    var showManualCreateDialog by remember { mutableStateOf(false) }
    var manualTitle by remember { mutableStateOf("") }
    var manualSummary by remember { mutableStateOf("") }
    var showBluetoothReceive by remember { mutableStateOf(false) }
    val aiTaskMessage by viewModel.aiTaskMessage.collectAsStateWithLifecycle()

    // 二级界面（详情 / 全库搜索）时隐藏底部悬浮 Tab 栏
    DisposableEffect(selectedDocForDetail != null, showGlobalSearch) {
        val inSub = selectedDocForDetail != null || showGlobalSearch
        viewModel.setInSubScreen(inSub)
        onDispose { viewModel.setInSubScreen(false) }
    }

    // 统一导入入口：选择 .xxt 文件后增量合并
    val xxtImportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            try {
                val bytes = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        ?: throw IllegalArgumentException("无法读取所选文件")
                }
                viewModel.importXxtBytes(bytes)
            } catch (e: Exception) {
                Toast.makeText(context, "导入失败：${e.localizedMessage}", Toast.LENGTH_LONG).show()
            }
        }
    }

    val listState = rememberLazyListState()

    if (showGlobalSearch) {
        BackHandler { showGlobalSearch = false }
        GlobalSearchScreen(viewModel = viewModel, onClose = { showGlobalSearch = false })
        return
    }

    if (selectedDocForDetail == null) {
        Box(modifier = Modifier.fillMaxSize()) {
            LargeTitleScaffold(
                title = "题库",
                subtitle = if (documents.isEmpty()) "还没有内容" else "共 ${documents.size} 个题库",
                listState = listState,
                actions = {
                    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.xxs)) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(Radius.pill))
                                .background(AppTheme.colors.fillSecondary)
                                .clickable { showGlobalSearch = true }
                                .testTag("global_search_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Default.Search,
                                contentDescription = "全库搜索",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(Radius.pill))
                                .background(AppTheme.colors.fillSecondary)
                                .clickable { xxtImportLauncher.launch(arrayOf("*/*")) }
                                .testTag("import_xxt_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Default.FileDownload,
                                contentDescription = "导入题库包 .xxt",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(Radius.pill))
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f))
                                .clickable { showBluetoothReceive = true }
                                .testTag("bluetooth_receive_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Default.Bluetooth,
                                contentDescription = "蓝牙接收题库",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            ) {
                if (documents.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                        EmptyState(
                            icon = Icons.Default.FolderOpen,
                            title = "暂无题库",
                            description = "在「导入」页选择文档或拍照，即可生成第一个互动题库",
                            modifier = Modifier.padding(top = Spacing.lg)
                        )
                    }
                } else {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(
                            start = Spacing.pageHorizontal,
                            end = Spacing.pageHorizontal,
                            top = Spacing.xs
                        ),
                        verticalArrangement = Arrangement.spacedBy(Spacing.xs)
                    ) {
                        if (aiTaskMessage.isNotBlank()) {
                            item {
                                Text(
                                    text = aiTaskMessage,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                        items(documents, key = { it.id }) { doc ->
                            DocumentRow(
                                doc = doc,
                                onOpen = { selectedDocForDetail = doc },
                                onShare = { docToShare = doc },
                                onDelete = { viewModel.deleteDocument(doc.id) },
                                onStart = { viewModel.startQuiz(doc) }
                            )
                        }
                        item { FloatingTabSpacer() }
                    }
                }
            }

            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = Spacing.pageHorizontal)
                    .padding(bottom = Spacing.floatingTabClearance + Spacing.xs)
                    .size(52.dp)
                    .clip(RoundedCornerShape(Radius.pill))
                    .background(MaterialTheme.colorScheme.primary)
                    .shadow(8.dp, RoundedCornerShape(Radius.pill))
                    .clickable { showManualCreateDialog = true }
                    .testTag("fab_create_manual_quiz"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Default.Add,
                    contentDescription = "手动创建题库",
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(26.dp)
                )
            }
        }
    } else {
        val currentDocId = selectedDocForDetail!!.id
        val doc = documents.find { it.id == currentDocId } ?: selectedDocForDetail!!
        DocumentDetailView(
            document = doc,
            viewModel = viewModel,
            onBack = { selectedDocForDetail = null }
        )
    }

    // ===== 手动创建题库 =====
    if (showManualCreateDialog) {
        AlertDialog(
            onDismissRequest = {
                showManualCreateDialog = false
                manualTitle = ""
                manualSummary = ""
            },
            title = { Text("手动创建新题库", style = MaterialTheme.typography.titleMedium) },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        "手动创建一个空白题库，创建后，您可以在「编辑题库」中自由添加单选、多选、填空、判断或简答/名词解释题。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = manualTitle,
                        onValueChange = { manualTitle = it },
                        label = { Text("题库名称 *") },
                        placeholder = { Text("如：计算机组成原理、我的英语错题") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = manualSummary,
                        onValueChange = { manualSummary = it },
                        label = { Text("题库大纲 / 总结描述 (选填)") },
                        placeholder = { Text("如：本期中复习重点涵盖考点3-7。") },
                        modifier = Modifier.fillMaxWidth(),
                        maxLines = 3
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (manualTitle.isBlank()) {
                            Toast.makeText(context, "题库名称不能为空", Toast.LENGTH_SHORT).show()
                            return@Button
                        }
                        viewModel.createManualDocument(manualTitle, manualSummary)
                        showManualCreateDialog = false
                        manualTitle = ""
                        manualSummary = ""
                    }
                ) {
                    Text("创建")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showManualCreateDialog = false
                        manualTitle = ""
                        manualSummary = ""
                    }
                ) {
                    Text("取消")
                }
            }
        )
    }

    // ===== 分享题库：生成 .xxt 文件并应用内蓝牙发送 / 系统分享 =====
    if (docToShare != null) {
        XxtShareDialog(
            doc = docToShare!!,
            onDismiss = { docToShare = null },
        )
    }

    // ===== 蓝牙接收题库：应用内监听并接收对方的 .xxt，直接合并入库 =====
    if (showBluetoothReceive) {
        BluetoothTransferDialog(
            initialSendBytes = null,
            onDismiss = { showBluetoothReceive = false },
            onReceivedXxt = { bytes -> viewModel.importXxtBytes(bytes) },
        )
    }
}

/**
 * 题库分享弹窗：把题库导出为 .xxt 文件（标准题库包），
 * 支持「蓝牙发送」（应用内点对点，带实时进度）与「其他应用 / 附近分享」；二维码分享已移除。
 */
@Composable
private fun XxtShareDialog(doc: QuizDocument, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var xxtBytes by remember(doc) { mutableStateOf<ByteArray?>(null) }
    var shareUri by remember(doc) { mutableStateOf<Uri?>(null) }
    var errorText by remember(doc) { mutableStateOf<String?>(null) }
    var generating by remember(doc) { mutableStateOf(true) }
    var showBluetoothSend by remember(doc) { mutableStateOf(false) }

    LaunchedEffect(doc) {
        generating = true
        withContext(Dispatchers.IO) {
            try {
                val dir = File(context.cacheDir, "xxt_share").apply { mkdirs() }
                val safeName = doc.title.replace(Regex("""[\\/:*?"<>|]"""), "_").take(40)
                    .ifBlank { "quiz_${System.currentTimeMillis() / 1000}" }
                val file = File(dir, "$safeName.xxt")
                // 导出时附带题干配图，保证图片随 .xxt 一起传输
                val bytes = XxtMerger.buildBankPackage(
                    doc = doc,
                    images = collectQuestionImages(context, viewModelQuestionImages(doc)),
                )
                file.writeBytes(bytes)
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                xxtBytes = bytes
                shareUri = uri
            } catch (e: Exception) {
                errorText = e.localizedMessage ?: "生成题库包失败"
            } finally {
                generating = false
            }
        }
    }

    if (showBluetoothSend && xxtBytes != null) {
        BluetoothTransferDialog(
            initialSendBytes = xxtBytes,
            initialSendTitle = doc.title,
            onDismiss = { showBluetoothSend = false },
            onReceivedXxt = {},
        )
        return
    }

    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(Radius.lg))
                .background(MaterialTheme.colorScheme.surface)
                .padding(Spacing.md)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Default.Share,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "分享题库",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(Spacing.xs))
            Text(
                text = "《${doc.title}》",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(Spacing.xxs))
            Text(
                text = if (generating) "正在生成 .xxt 题库包…"
                else errorText?.let { "生成失败：$it" }
                    ?: "已生成 .xxt 题库包。对方在「题库」页点蓝牙图标进入「接收题库」，即可直接接收并合并入库，不会覆盖已有题库。",
                style = MaterialTheme.typography.labelSmall,
                color = if (errorText != null) AppTheme.colors.danger else AppTheme.colors.secondaryLabel
            )
            Spacer(Modifier.height(Spacing.md))
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                Button(
                    onClick = {
                        if (xxtBytes == null) return@Button
                        showBluetoothSend = true
                    },
                    enabled = xxtBytes != null,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(Radius.sm)
                ) {
                    Icon(Icons.Default.Bluetooth, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("蓝牙发送", fontSize = 13.sp)
                }
                OutlinedButton(
                    onClick = {
                        val uri = shareUri ?: return@OutlinedButton
                        sendXxtBySystemChooser(context, uri, doc.title)
                    },
                    enabled = shareUri != null,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(Radius.sm)
                ) {
                    Text("更多方式", fontSize = 13.sp)
                }
            }
            Spacer(Modifier.height(Spacing.xs))
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.align(Alignment.End)
            ) {
                Text("关闭")
            }
        }
    }
}

/** 从题库题目中收集被引用的配图文件名。 */
private fun viewModelQuestionImages(doc: QuizDocument): Set<String> =
    com.example.data.QuizCodec.decodeQuestions(doc.questionsJson)
        .flatMap { it.images }
        .filter { it.isNotBlank() }
        .toSet()

/** 读取本地配图文件字节（仅保留被引用的图片，避免题库包过大）。 */
private fun collectQuestionImages(context: Context, names: Set<String>): Map<String, ByteArray> {
    if (names.isEmpty()) return emptyMap()
    val result = LinkedHashMap<String, ByteArray>()
    for (name in names) {
        if (!com.example.util.QuestionImageStore.isSafeName(name)) continue
        val file = runCatching { com.example.util.QuestionImageStore.fileOf(context, name) }.getOrNull() ?: continue
        if (file.isFile && file.length() in 1..(5L * 1024 * 1024)) {
            runCatching { result[name] = file.readBytes() }
        }
    }
    return result
}

private fun sendXxtBySystemChooser(context: Context, uri: Uri, title: String) {
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "application/octet-stream"
        putExtra(Intent.EXTRA_STREAM, uri)
        putExtra(Intent.EXTRA_SUBJECT, "$title.xxt")
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    try {
        context.startActivity(Intent.createChooser(intent, "分享题库包 .xxt"))
    } catch (e: Exception) {
        Toast.makeText(context, "无法打开分享面板：${e.localizedMessage}", Toast.LENGTH_SHORT).show()
    }
}

/**
 * 题库列表行。
 */
@Composable
private fun DocumentRow(
    doc: QuizDocument,
    onOpen: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
    onStart: () -> Unit
) {
    val accentPalette = listOf(
        AppTheme.colors.indigo,
        AppTheme.colors.purple,
        AppTheme.colors.teal,
        MaterialTheme.colorScheme.primary
    )
    val accent = accentPalette[(doc.id.hashCode() and 0x7FFFFFFF) % accentPalette.size]

    GlassCard(
        onClick = onOpen,
        cornerRadius = Radius.lg,
        contentPadding = Spacing.md
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm)
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(Radius.sm))
                    .background(accent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Default.Description,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(22.dp)
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = doc.title,
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.getDefault())
                        .format(Date(doc.createdAt)),
                    style = MaterialTheme.typography.labelSmall,
                    color = AppTheme.colors.secondaryLabel,
                    maxLines = 1
                )
            }

            Row(
                modifier = Modifier
                    .size(32.dp)
                    .clip(RoundedCornerShape(Radius.pill))
                    .clickable(onClick = onDelete),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    Icons.Default.Delete,
                    contentDescription = "删除",
                    tint = AppTheme.colors.danger,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        Spacer(Modifier.height(Spacing.sm))

        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
            PillButton(
                text = "分享",
                icon = Icons.Default.Share,
                style = PillButtonStyle.Neutral,
                onClick = onShare,
                modifier = Modifier
                    .weight(1f)
                    .height(40.dp)
            )
            PillButton(
                text = "开始练习",
                icon = Icons.Default.PlayCircle,
                style = PillButtonStyle.Tinted,
                onClick = onStart,
                modifier = Modifier
                    .weight(1.4f)
                    .height(40.dp)
            )
        }
    }
}
