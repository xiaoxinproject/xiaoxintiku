package com.example.ui.screen

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ocr.OcrEngineType
import com.example.ocr.OcrProcessor
import com.example.ocr.OcrSettings
import com.example.ui.QuizViewModel
import com.example.ui.components.FloatingTabSpacer
import com.example.ui.components.GlassCard
import com.example.ui.components.IOSDialog
import com.example.ui.components.IOSListRow
import com.example.ui.components.IOSToggle
import com.example.ui.components.LargeTitleScaffold
import com.example.ui.components.PillButton
import com.example.ui.components.PillButtonStyle
import com.example.ui.components.SectionHeader
import com.example.ui.components.SegmentedControl
import com.example.ui.theme.AppTheme
import com.example.ui.theme.Radius
import com.example.ui.theme.Spacing
import com.example.util.AiApiClient
import com.example.util.AiProtocol
import com.example.util.AiProviderConfig
import com.example.util.AiSettings
import com.example.util.QuizBackupHelper
import com.example.util.WebDavClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

/**
 * 设置页（重设计版）。
 *
 * 三大块：
 * 1. AI 服务商 —— 预设模板 + 任意自定义，可增删改、可测连通性
 * 2. 本地 OCR —— 引擎开关与选择
 * 3. 云同步 / 关于
 *
 * 已移除「题目数量」设置：题量改由模型按内容自主判断。
 */
@Composable
fun SettingsScreen(viewModel: QuizViewModel) {
    val context = LocalContext.current
    val providers by viewModel.providers.collectAsStateWithLifecycle()
    val activeProvider by viewModel.activeProvider.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    var editingProvider by remember { mutableStateOf<AiProviderConfig?>(null) }
    var showAddDialog by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<AiProviderConfig?>(null) }

    LargeTitleScaffold(
        title = "设置",
        subtitle = "服务商、识别引擎与数据同步",
        listState = listState
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Spacing.pageHorizontal)
        ) {
            // ===== AI 服务商 =====
            SectionHeader("AI 服务商")

            activeProvider?.let { current ->
                GlassCard(contentPadding = Spacing.md) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(Radius.xs))
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Default.Check,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Spacer(Modifier.width(Spacing.sm))
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = current.name,
                                style = MaterialTheme.typography.headlineSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "${current.protocol.displayName} · ${current.model.ifBlank { "未设置模型" }}",
                                style = MaterialTheme.typography.labelSmall,
                                color = AppTheme.colors.secondaryLabel,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(Radius.pill))
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.10f))
                                .clickable { editingProvider = current }
                                .padding(horizontal = Spacing.xs, vertical = Spacing.xxs),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                "编辑",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(Spacing.xs))

            GlassCard(contentPadding = 0.dp) {
                providers.forEachIndexed { index, provider ->
                    val isActive = provider.id == activeProvider?.id
                    IOSListRow(
                        title = provider.name,
                        subtitle = buildString {
                            append(provider.protocol.displayName)
                            if (provider.model.isNotBlank()) append(" · ${provider.model}")
                            if (provider.apiKey.isBlank() && provider.protocol == AiProtocol.OPENAI_COMPATIBLE) {
                                append(" · 未配置密钥")
                            }
                        },
                        icon = Icons.Default.Language,
                        iconTint = if (isActive) MaterialTheme.colorScheme.primary
                        else AppTheme.colors.secondaryLabel,
                        onClick = { viewModel.setActiveProvider(provider.id) },
                        showDivider = index < providers.lastIndex,
                        trailing = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (isActive) {
                                    Icon(
                                        Icons.Default.Check,
                                        contentDescription = "当前使用",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(Spacing.xs))
                                }
                                if (!provider.isBuiltIn) {
                                    Box(
                                        modifier = Modifier
                                            .size(30.dp)
                                            .clip(RoundedCornerShape(Radius.pill))
                                            .clickable { pendingDelete = provider },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            Icons.Default.Delete,
                                            contentDescription = "删除",
                                            tint = AppTheme.colors.danger,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        }
                    )
                }
            }

            Spacer(Modifier.height(Spacing.xs))

            PillButton(
                text = "新增服务商",
                icon = Icons.Default.Add,
                style = PillButtonStyle.Tinted,
                onClick = { showAddDialog = true },
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(Modifier.height(Spacing.lg))

            // ===== 本地 OCR =====
            SectionHeader("本地文字识别")
            OcrSection(context = context, scope = scope)

            Spacer(Modifier.height(Spacing.lg))

            // ===== 云同步 =====
            SectionHeader("WebDAV 云同步")
            WebDavSection(viewModel = viewModel)

            Spacer(Modifier.height(Spacing.lg))

            // ===== 关于 =====
            SectionHeader("关于")
            AboutSection()

            Spacer(Modifier.height(Spacing.lg))
            FloatingTabSpacer()
        }
    }

    editingProvider?.let { target ->
        ProviderEditDialog(
            initial = target,
            isNew = false,
            onDismiss = { editingProvider = null },
            onSave = { updated ->
                viewModel.updateProvider(updated)
                editingProvider = null
                Toast.makeText(context, "已保存", Toast.LENGTH_SHORT).show()
            }
        )
    }

    if (showAddDialog) {
        ProviderEditDialog(
            initial = AiProviderConfig(
                id = "", name = "", protocol = AiProtocol.OPENAI_COMPATIBLE
            ),
            isNew = true,
            onDismiss = { showAddDialog = false },
            onSave = { created ->
                if (created.name.isBlank()) {
                    Toast.makeText(context, "请填写服务商名称", Toast.LENGTH_SHORT).show()
                } else {
                    viewModel.addProvider(created)
                    showAddDialog = false
                    Toast.makeText(context, "已添加并切换", Toast.LENGTH_SHORT).show()
                }
            }
        )
    }

    pendingDelete?.let { target ->
        IOSDialog(
            title = "删除服务商？",
            message = "「${target.name}」的配置（含 API 密钥）将被永久移除，此操作不可撤销。",
            confirmText = "删除",
            isDestructive = true,
            onDismiss = { pendingDelete = null },
            onConfirm = {
                val ok = viewModel.deleteProvider(target.id)
                pendingDelete = null
                Toast.makeText(
                    context,
                    if (ok) "已删除" else "内置服务商不可删除",
                    Toast.LENGTH_SHORT
                ).show()
            }
        )
    }
}

// ==================== 服务商编辑弹窗 ====================

@Composable
private fun ProviderEditDialog(
    initial: AiProviderConfig,
    isNew: Boolean,
    onDismiss: () -> Unit,
    onSave: (AiProviderConfig) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var name by remember { mutableStateOf(initial.name) }
    var protocol by remember { mutableStateOf(initial.protocol) }
    var baseUrl by remember { mutableStateOf(initial.baseUrl) }
    var apiKey by remember { mutableStateOf(initial.apiKey) }
    var model by remember { mutableStateOf(initial.model) }
    var keyVisible by remember { mutableStateOf(false) }
    var testing by remember { mutableStateOf(false) }

    IOSDialog(
        title = if (isNew) "新增服务商" else "编辑服务商",
        dismissText = "取消",
        confirmText = "保存",
        onDismiss = onDismiss,
        onConfirm = {
            onSave(
                initial.copy(
                    name = name.trim(),
                    protocol = protocol,
                    baseUrl = baseUrl.trim(),
                    apiKey = apiKey.trim(),
                    model = model.trim()
                )
            )
        },
        content = {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    "接口协议",
                    style = MaterialTheme.typography.labelSmall,
                    color = AppTheme.colors.secondaryLabel,
                    modifier = Modifier.padding(bottom = Spacing.xxs)
                )
                SegmentedControl(
                    options = AiProtocol.entries,
                    selected = protocol,
                    onSelect = { protocol = it },
                    label = { it.displayName }
                )
                Spacer(Modifier.height(Spacing.xxs))
                Text(
                    text = protocol.hint,
                    style = MaterialTheme.typography.labelSmall,
                    color = AppTheme.colors.tertiaryLabel
                )

                Spacer(Modifier.height(Spacing.sm))

                SettingField(name, { name = it }, "名称", "例：我的中转站、本地 Ollama")

                if (protocol == AiProtocol.OPENAI_COMPATIBLE) {
                    SettingField(baseUrl, { baseUrl = it }, "Base URL", "https://api.example.com/v1")
                }

                SettingField(
                    apiKey, { apiKey = it }, "API Key",
                    if (protocol == AiProtocol.GEMINI) "留空则使用内置密钥" else "sk-...",
                    isPassword = true, passwordVisible = keyVisible,
                    onTogglePassword = { keyVisible = !keyVisible }
                )

                SettingField(
                    model, { model = it }, "模型名称",
                    if (protocol == AiProtocol.GEMINI) "gemini-1.5-flash" else "deepseek-chat"
                )

                Spacer(Modifier.height(Spacing.xs))

                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(Radius.pill))
                        .background(AppTheme.colors.fillSecondary)
                        .clickable(enabled = !testing) {
                            scope.launch {
                                testing = true
                                val config = AiSettings.buildConfig(
                                    initial.copy(
                                        name = name.trim(),
                                        protocol = protocol,
                                        baseUrl = baseUrl.trim(),
                                        apiKey = apiKey.trim(),
                                        model = model.trim()
                                    )
                                )
                                val ok = withContext(Dispatchers.IO) {
                                    runCatching {
                                        AiApiClient.generateQuizAndSummary(
                                            context,
                                            "你好，这是连通性测试，请返回最简 JSON。",
                                            config
                                        )
                                    }.isSuccess
                                }
                                testing = false
                                Toast.makeText(
                                    context,
                                    if (ok) "连接成功" else "连接失败，请检查参数",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        }
                        .padding(horizontal = Spacing.sm, vertical = Spacing.xs),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (testing) {
                        CircularProgressIndicator(
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                    } else {
                        Icon(
                            Icons.Default.NetworkCheck,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    Spacer(Modifier.width(Spacing.xxs))
                    Text(
                        text = if (testing) "测试中…" else "测试连通性",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    )
}

@Composable
private fun SettingField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    placeholder: String,
    isPassword: Boolean = false,
    passwordVisible: Boolean = true,
    onTogglePassword: (() -> Unit)? = null
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        placeholder = { Text(placeholder) },
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = Spacing.xs),
        singleLine = true,
        shape = RoundedCornerShape(Radius.sm),
        textStyle = MaterialTheme.typography.labelMedium,
        visualTransformation = if (isPassword && !passwordVisible)
            PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = if (isPassword)
            KeyboardOptions(keyboardType = KeyboardType.Password) else KeyboardOptions.Default,
        trailingIcon = if (isPassword && onTogglePassword != null) {
            {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clickable(onClick = onTogglePassword),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (passwordVisible) Icons.Default.VisibilityOff
                        else Icons.Default.Visibility,
                        contentDescription = "切换可见性",
                        tint = AppTheme.colors.secondaryLabel,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        } else null,
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = MaterialTheme.colorScheme.primary,
            unfocusedBorderColor = Color.Transparent,
            unfocusedContainerColor = AppTheme.colors.fillSecondary,
            focusedContainerColor = AppTheme.colors.fillSecondary
        )
    )
}

// ==================== OCR 区块 ====================

@Composable
private fun OcrSection(context: Context, scope: CoroutineScope) {
    var enabled by remember { mutableStateOf(OcrSettings.isEnabled(context)) }
    var engine by remember { mutableStateOf(OcrSettings.getEngine(context)) }

    GlassCard(contentPadding = 0.dp) {
        IOSListRow(
            title = "启用本地 OCR",
            subtitle = "先在本机识别文字再交给大模型，任意文本模型都能处理图片",
            icon = Icons.Default.Edit,
            onClick = {
                enabled = !enabled
                OcrSettings.setEnabled(context, enabled)
            },
            trailing = {
                IOSToggle(
                    checked = enabled,
                    onCheckedChange = {
                        enabled = it
                        OcrSettings.setEnabled(context, it)
                    }
                )
            },
            showDivider = enabled
        )

        if (enabled) {
            OcrEngineType.entries.forEachIndexed { index, type ->
                IOSListRow(
                    title = type.displayName,
                    subtitle = type.description,
                    onClick = {
                        engine = type
                        OcrSettings.setEngine(context, type)
                        scope.launch { OcrProcessor.release() }
                    },
                    showDivider = index < OcrEngineType.entries.lastIndex,
                    trailing = {
                        if (engine == type) {
                            Icon(
                                Icons.Default.Check,
                                contentDescription = "已选择",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                )
            }
        }
    }

    if (enabled && engine == OcrEngineType.PADDLE_OCR) {
        Spacer(Modifier.height(Spacing.xxs))
        Text(
            text = "PP-OCRv6 首次识别需加载模型，约 1-2 秒。",
            style = MaterialTheme.typography.labelSmall,
            color = AppTheme.colors.tertiaryLabel,
            modifier = Modifier.padding(start = Spacing.xxs)
        )
    }
}

// ==================== WebDAV 区块 ====================

@Composable
private fun WebDavSection(viewModel: QuizViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val prefs = remember { context.getSharedPreferences("webdav_prefs", Context.MODE_PRIVATE) }
    var presetIdx by remember { mutableStateOf(prefs.getInt("preset_idx", 0)) }
    var url by remember { mutableStateOf(prefs.getString("url", WebDavClient.PRESETS[0].defaultUrl) ?: "") }
    var user by remember { mutableStateOf(prefs.getString("user", "") ?: "") }
    var pass by remember { mutableStateOf(prefs.getString("pass", "") ?: "") }
    var presetExpanded by remember { mutableStateOf(false) }
    var passVisible by remember { mutableStateOf(false) }
    var syncing by remember { mutableStateOf(false) }

    val docs by viewModel.documents.collectAsStateWithLifecycle()
    val attempts by viewModel.attempts.collectAsStateWithLifecycle()
    val mastered by viewModel.masteredQuestions.collectAsStateWithLifecycle()

    GlassCard(contentPadding = Spacing.md) {
        Box {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(Radius.sm))
                    .background(AppTheme.colors.fillSecondary)
                    .clickable { presetExpanded = true }
                    .padding(horizontal = Spacing.sm, vertical = Spacing.xs),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = WebDavClient.PRESETS[presetIdx].name,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    Icons.Default.ArrowDropDown,
                    contentDescription = "选择服务",
                    tint = AppTheme.colors.secondaryLabel
                )
            }
            DropdownMenu(
                expanded = presetExpanded,
                onDismissRequest = { presetExpanded = false }
            ) {
                WebDavClient.PRESETS.forEachIndexed { idx, preset ->
                    DropdownMenuItem(
                        text = { Text(preset.name) },
                        onClick = {
                            presetIdx = idx
                            url = preset.defaultUrl
                            presetExpanded = false
                        }
                    )
                }
            }
        }

        Spacer(Modifier.height(Spacing.xs))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(Radius.xs))
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.06f))
                .padding(Spacing.xs)
        ) {
            Icon(
                Icons.Default.Info,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(14.dp)
            )
            Spacer(Modifier.width(Spacing.xxs))
            Text(
                text = WebDavClient.PRESETS[presetIdx].guide,
                style = MaterialTheme.typography.labelSmall,
                color = AppTheme.colors.secondaryLabel
            )
        }

        Spacer(Modifier.height(Spacing.xs))

        SettingField(url, { url = it }, "服务器地址", "https://dav.jianguoyun.com/dav/")
        SettingField(user, { user = it }, "用户名", "账号邮箱")
        SettingField(
            pass, { pass = it }, "密码 / 应用密码", "第三方应用密码",
            isPassword = true, passwordVisible = passVisible,
            onTogglePassword = { passVisible = !passVisible }
        )

        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
            PillButton(
                text = if (syncing) "同步中…" else "备份",
                style = PillButtonStyle.Tinted,
                enabled = !syncing,
                onClick = {
                    if (url.isBlank() || user.isBlank() || pass.isBlank()) {
                        Toast.makeText(context, "请先填写完整配置", Toast.LENGTH_SHORT).show()
                    } else {
                        prefs.edit().putInt("preset_idx", presetIdx).putString("url", url)
                            .putString("user", user).putString("pass", pass).apply()
                        syncing = true
                        val payload = QuizBackupHelper.serializeBackup(docs, attempts, mastered)
                        WebDavClient.uploadBackup(
                            serverUrl = url, username = user, password = pass,
                            jsonContent = payload,
                            onSuccess = {
                                syncing = false
                                scope.launch {
                                    Toast.makeText(context, "已备份至云端", Toast.LENGTH_SHORT).show()
                                }
                            },
                            onError = { err ->
                                syncing = false
                                scope.launch {
                                    Toast.makeText(context, "备份失败：$err", Toast.LENGTH_LONG).show()
                                }
                            }
                        )
                    }
                },
                modifier = Modifier.weight(1f)
            )
            PillButton(
                text = "恢复",
                style = PillButtonStyle.Neutral,
                enabled = !syncing,
                onClick = {
                    if (url.isBlank() || user.isBlank() || pass.isBlank()) {
                        Toast.makeText(context, "请先填写完整配置", Toast.LENGTH_SHORT).show()
                    } else {
                        syncing = true
                        WebDavClient.downloadBackup(
                            serverUrl = url, username = user, password = pass,
                            onSuccess = { json ->
                                scope.launch {
                                    try {
                                        val result = QuizBackupHelper.deserializeAndMerge(
                                            jsonStr = json,
                                            currentDocuments = docs,
                                            insertDoc = { viewModel.insertDocument(it) },
                                            insertAttempt = { viewModel.insertAttempt(it) },
                                            onMasteredKeysMerged = { keys ->
                                                keys.forEach { viewModel.toggleQuestionMastered(it) }
                                            }
                                        )
                                        syncing = false
                                        Toast.makeText(
                                            context,
                                            "已合并 ${result.first} 个题库、${result.second} 条记录",
                                            Toast.LENGTH_LONG
                                        ).show()
                                    } catch (e: Exception) {
                                        syncing = false
                                        Toast.makeText(context, "解析失败：${e.message}", Toast.LENGTH_LONG).show()
                                    }
                                }
                            },
                            onNotFound = {
                                syncing = false
                                scope.launch {
                                    Toast.makeText(context, "云端没有备份", Toast.LENGTH_LONG).show()
                                }
                            },
                            onError = { err ->
                                syncing = false
                                scope.launch {
                                    Toast.makeText(context, "恢复失败：$err", Toast.LENGTH_LONG).show()
                                }
                            }
                        )
                    }
                },
                modifier = Modifier.weight(1f)
            )
        }
    }
}

// ==================== 关于 ====================

@Composable
private fun AboutSection() {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current

    GlassCard(
        onClick = {
            runCatching { uriHandler.openUri("https://github.com/fuqing200509-eng/xiaoxintiku") }
                .onFailure {
                    Toast.makeText(context, "无法打开链接", Toast.LENGTH_SHORT).show()
                }
        },
        contentPadding = 0.dp
    ) {
        IOSListRow(
            title = "小新 AI 题库",
            subtitle = "开源项目 · 欢迎反馈与贡献",
            icon = Icons.Default.Language,
            showDivider = false,
            trailing = {
                Icon(
                    Icons.Default.KeyboardArrowRight,
                    contentDescription = null,
                    tint = AppTheme.colors.tertiaryLabel,
                    modifier = Modifier.size(20.dp)
                )
            }
        )
    }
}