package com.example.ui.screen

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ai.AiBehaviorSettings
import com.example.ai.AiUsageStore
import com.example.ai.CostCalculator
import com.example.ai.ReasoningEffort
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
import com.example.sync.WebDavSyncScheduler
import com.example.util.WebDavSyncSettings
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
 * 已移除「题目数量」全局设置：题量默认由模型按内容自主判断，
 * 需要指定时在「导入」页填写「AI 生成题数」即可。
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

            // ===== AI 行为与用量（C3） =====
            SectionHeader("AI 行为与用量")
            AiBehaviorSection(context = context, scope = scope, providersKey = providers)

            Spacer(Modifier.height(Spacing.lg))

            // ===== 本地 OCR =====
            SectionHeader("本地文字识别")
            OcrSection(context = context, scope = scope)

            Spacer(Modifier.height(Spacing.lg))

            // ===== 数据备份（D1：.xxt） =====
            SectionHeader("数据备份与迁移")
            XxtBackupSection(viewModel = viewModel)

            Spacer(Modifier.height(Spacing.lg))

            // ===== 云同步 =====
            SectionHeader("WebDAV 云同步")
            WebDavSection(viewModel = viewModel)

            Spacer(Modifier.height(Spacing.lg))

            // ===== 关于 =====
            SectionHeader("关于")
            AboutSection(viewModel = viewModel)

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
    var fetchingModels by remember { mutableStateOf(false) }
    var availableModels by remember { mutableStateOf<List<String>>(emptyList()) }
    var showModelPicker by remember { mutableStateOf(false) }
    // 模型单价（元 / 百万 token）：留空表示未自定义，回退全局默认
    var priceInputMiss by remember {
        mutableStateOf(initial.priceInputMissPerMillion?.let { formatPrice(it) } ?: "")
    }
    var priceInputHit by remember {
        mutableStateOf(initial.priceInputHitPerMillion?.let { formatPrice(it) } ?: "")
    }
    var priceOutput by remember {
        mutableStateOf(initial.priceOutputPerMillion?.let { formatPrice(it) } ?: "")
    }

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
                    model = model.trim(),
                    priceInputMissPerMillion = priceInputMiss.trim().toDoubleOrNull(),
                    priceInputHitPerMillion = priceInputHit.trim().toDoubleOrNull(),
                    priceOutputPerMillion = priceOutput.trim().toDoubleOrNull(),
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

                Row(
                    modifier = Modifier
                        .padding(bottom = Spacing.xs)
                        .clip(RoundedCornerShape(Radius.pill))
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.10f))
                        .clickable(enabled = !fetchingModels) {
                            scope.launch {
                                fetchingModels = true
                                val res = runCatching {
                                    AiApiClient.fetchAvailableModels(
                                        protocol = protocol,
                                        baseUrl = baseUrl,
                                        apiKey = apiKey,
                                    )
                                }
                                fetchingModels = false
                                res.fold(
                                    onSuccess = { list ->
                                        availableModels = list
                                        showModelPicker = true
                                    },
                                    onFailure = { e ->
                                        Toast.makeText(
                                            context,
                                            e.message ?: "拉取模型失败",
                                            Toast.LENGTH_LONG
                                        ).show()
                                    }
                                )
                            }
                        }
                        .padding(horizontal = Spacing.sm, vertical = Spacing.xxs + 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (fetchingModels) {
                        CircularProgressIndicator(
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(14.dp)
                        )
                    } else {
                        Icon(
                            Icons.Default.Search,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                    Spacer(Modifier.width(Spacing.xxs))
                    Text(
                        text = if (fetchingModels) "正在拉取模型…"
                        else if (availableModels.isEmpty()) "拉取可用模型"
                        else "选择模型（已获取 ${availableModels.size} 个）",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(Modifier.height(Spacing.xs))
                Text(
                    "模型单价（元 / 百万 token，可留空）",
                    style = MaterialTheme.typography.labelSmall,
                    color = AppTheme.colors.secondaryLabel
                )
                Spacer(Modifier.height(Spacing.xxs))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                    verticalAlignment = Alignment.Bottom
                ) {
                    PriceField(
                        value = priceInputMiss,
                        onValueChange = { priceInputMiss = it },
                        label = "输入未命中",
                        modifier = Modifier.weight(1f)
                    )
                    PriceField(
                        value = priceInputHit,
                        onValueChange = { priceInputHit = it },
                        label = "输入命中",
                        modifier = Modifier.weight(1f)
                    )
                    PriceField(
                        value = priceOutput,
                        onValueChange = { priceOutput = it },
                        label = "输出",
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(Modifier.height(Spacing.xxs))
                Text(
                    text = "留空则按设置页「AI 行为与用量」中的全局默认单价估算（输入未命中 2.0 / 命中 0.5 / 输出 8.0）。",
                    style = MaterialTheme.typography.labelSmall,
                    color = AppTheme.colors.tertiaryLabel
                )

                Spacer(Modifier.height(Spacing.xs))

                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(Radius.pill))
                        .background(AppTheme.colors.fillSecondary)
                        .clickable(enabled = !testing) {
                            scope.launch {
                                testing = true
                                val ok = withContext(Dispatchers.IO) {
                                    runCatching {
                                        com.example.ai.QuizGenerationService.testConnectivity(
                                            context,
                                            initial.copy(
                                                name = name.trim(),
                                                protocol = protocol,
                                                baseUrl = baseUrl.trim(),
                                                apiKey = apiKey.trim(),
                                                model = model.trim()
                                            )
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

    if (showModelPicker) {
        ModelPickerDialog(
            models = availableModels,
            currentModel = model,
            onDismiss = { showModelPicker = false },
            onSelect = { selected ->
                model = selected
                showModelPicker = false
            }
        )
    }
}

/** 从服务商拉取的可用模型搜索选择弹窗。 */
@Composable
private fun ModelPickerDialog(
    models: List<String>,
    currentModel: String,
    onDismiss: () -> Unit,
    onSelect: (String) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    val filtered = remember(models, query) {
        val q = query.trim()
        if (q.isEmpty()) models
        else models.filter { it.contains(q, ignoreCase = true) }
    }

    IOSDialog(
        title = "选择可用模型",
        dismissText = null,
        confirmText = "关闭",
        onDismiss = onDismiss,
        onConfirm = onDismiss,
        content = {
            Column(modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("搜索模型名称…", style = MaterialTheme.typography.labelSmall) },
                    leadingIcon = {
                        Icon(
                            Icons.Default.Search,
                            contentDescription = null,
                            tint = AppTheme.colors.secondaryLabel,
                            modifier = Modifier.size(18.dp)
                        )
                    },
                    trailingIcon = if (query.isNotEmpty()) {
                        {
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .clickable { query = "" },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Default.Close,
                                    contentDescription = "清除搜索",
                                    tint = AppTheme.colors.secondaryLabel,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    } else null,
                    singleLine = true,
                    shape = RoundedCornerShape(Radius.sm),
                    textStyle = MaterialTheme.typography.labelMedium,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = Color.Transparent,
                        unfocusedContainerColor = AppTheme.colors.fillSecondary,
                        focusedContainerColor = AppTheme.colors.fillSecondary
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(Spacing.xxs))
                Text(
                    text = "共 ${models.size} 个模型，匹配 ${filtered.size} 个",
                    style = MaterialTheme.typography.labelSmall,
                    color = AppTheme.colors.tertiaryLabel
                )
                Spacer(Modifier.height(Spacing.xs))
                if (filtered.isEmpty()) {
                    Text(
                        text = "没有匹配的模型",
                        style = MaterialTheme.typography.labelMedium,
                        color = AppTheme.colors.secondaryLabel,
                        modifier = Modifier.padding(vertical = Spacing.md)
                    )
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 300.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        filtered.forEach { modelId ->
                            val selected = modelId == currentModel.trim()
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(Radius.sm))
                                    .background(
                                        if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                                        else AppTheme.colors.fillSecondary
                                    )
                                    .clickable { onSelect(modelId) }
                                    .padding(horizontal = Spacing.sm, vertical = Spacing.xs),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = modelId,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (selected) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                if (selected) {
                                    Spacer(Modifier.width(Spacing.xxs))
                                    Icon(
                                        Icons.Default.Check,
                                        contentDescription = "当前选中",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    )
}

@Composable
private fun SettingField(    value: String,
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

/** 单价输入框：标签固定在上方单行显示，确保三个输入框高度和宽度完全统一。 */
@Composable
private fun PriceField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        Text(
            text = label,
            fontSize = 11.sp,
            color = AppTheme.colors.secondaryLabel,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 2.dp, bottom = 4.dp)
        )
        OutlinedTextField(
            value = value,
            onValueChange = { raw ->
                // 只保留数字和一个小数点，避免输入非法内容
                val filtered = raw.filter { it.isDigit() || it == '.' }
                if (filtered.count { it == '.' } <= 1) onValueChange(filtered)
            },
            placeholder = {
                Text(
                    "默认",
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            },
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
            singleLine = true,
            shape = RoundedCornerShape(Radius.sm),
            textStyle = MaterialTheme.typography.labelMedium,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = MaterialTheme.colorScheme.primary,
                unfocusedBorderColor = Color.Transparent,
                unfocusedContainerColor = AppTheme.colors.fillSecondary,
                focusedContainerColor = AppTheme.colors.fillSecondary
            )
        )
    }
}

/** 单价格式化：去掉多余的尾随 0（2.0 → 2，0.50 → 0.5）。 */
private fun formatPrice(v: Double): String =
    if (v == v.toLong().toDouble()) v.toLong().toString() else v.toString()

// ==================== OCR 区块 ====================

/**
 * C3：AI 行为设置（思考强度、导入解析关闭思考、自定义系统提示词）与用量/费用统计。
 */
@Composable
private fun AiBehaviorSection(
    context: Context,
    scope: CoroutineScope,
    providersKey: List<AiProviderConfig> = emptyList(),
) {
    var effort by remember { mutableStateOf(AiBehaviorSettings.getReasoningEffort(context)) }
    var parserEffort by remember { mutableStateOf(AiBehaviorSettings.getParserEffort(context)) }
    var prompt by remember { mutableStateOf(AiBehaviorSettings.getCustomSystemPrompt(context)) }
    var showPromptEditor by remember { mutableStateOf(false) }
    var usageRefresh by remember { mutableStateOf(0) }
    val price = remember(usageRefresh) { AiBehaviorSettings.getPrice(context) }
    val recent7 = remember(usageRefresh) { AiUsageStore.recent(context, 7) }
    val recent30 = remember(usageRefresh) { AiUsageStore.recent(context, 30) }
    // 各服务商可在「API 配置」里手填模型单价；未填则回退全局默认单价。
    // providersKey 变化（编辑/新增/删除服务商）时重建解析器，让费用估算立刻按新单价重算。
    val priceResolver = remember(usageRefresh, providersKey) { com.example.ai.AiPricing.resolver(context) }
    val summary7 = remember(recent7, priceResolver) {
        CostCalculator.summarizeBy(recent7, priceResolver)
    }
    val summary30 = remember(recent30, priceResolver) {
        CostCalculator.summarizeBy(recent30, priceResolver)
    }

    GlassCard(contentPadding = Spacing.md) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = "思考强度（深度解题 / 补全解析）",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(Modifier.height(Spacing.xxs))
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.xxs)) {
                ReasoningEffort.entries.forEach { e ->
                    val selected = effort == e
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(Radius.pill))
                            .background(
                                if (selected) MaterialTheme.colorScheme.primary
                                else AppTheme.colors.fillSecondary
                            )
                            .clickable {
                                effort = e
                                AiBehaviorSettings.setReasoningEffort(context, e)
                            }
                            .padding(horizontal = Spacing.sm, vertical = Spacing.xxs),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = e.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (selected) MaterialTheme.colorScheme.onPrimary
                            else MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            Spacer(Modifier.height(Spacing.sm))
            Text(
                text = "导入解析思考强度（结构化抽取建议固定关闭，避免烧掉输出预算）",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(Modifier.height(Spacing.xxs))
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.xxs)) {
                ReasoningEffort.entries.forEach { e ->
                    val selected = parserEffort == e
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(Radius.pill))
                            .background(
                                if (selected) MaterialTheme.colorScheme.primary
                                else AppTheme.colors.fillSecondary
                            )
                            .clickable {
                                parserEffort = e
                                AiBehaviorSettings.setParserEffort(context, e)
                            }
                            .padding(horizontal = Spacing.sm, vertical = Spacing.xxs),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = e.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (selected) MaterialTheme.colorScheme.onPrimary
                            else MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            Spacer(Modifier.height(Spacing.sm))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(Radius.xs))
                    .background(AppTheme.colors.fillSecondary)
                    .clickable { showPromptEditor = !showPromptEditor }
                    .padding(Spacing.xs),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "自定义系统提示词",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = if (prompt.isBlank()) "使用内置默认提示词" else "已自定义（${prompt.length} 字）",
                        style = MaterialTheme.typography.labelSmall,
                        color = AppTheme.colors.secondaryLabel
                    )
                }
                Text(
                    text = if (showPromptEditor) "收起" else "编辑",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            if (showPromptEditor) {
                Spacer(Modifier.height(Spacing.xs))
                OutlinedTextField(
                    value = prompt,
                    onValueChange = { prompt = it },
                    label = { Text("系统提示词（留空则用默认）") },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 4,
                    maxLines = 10,
                    shape = RoundedCornerShape(Radius.sm),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = Color.Transparent,
                        unfocusedContainerColor = AppTheme.colors.fillSecondary,
                        focusedContainerColor = AppTheme.colors.fillSecondary
                    )
                )
                Spacer(Modifier.height(Spacing.xxs))
                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                    PillButton(
                        text = "保存",
                        style = PillButtonStyle.Tinted,
                        onClick = {
                            AiBehaviorSettings.setCustomSystemPrompt(context, prompt)
                            Toast.makeText(context, "系统提示词已保存", Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.weight(1f)
                    )
                    PillButton(
                        text = "恢复默认",
                        style = PillButtonStyle.Neutral,
                        onClick = {
                            prompt = ""
                            AiBehaviorSettings.setCustomSystemPrompt(context, "")
                            Toast.makeText(context, "已恢复默认提示词", Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            Spacer(Modifier.height(Spacing.sm))
            HorizontalDivider(color = AppTheme.colors.fillSecondary)
            Spacer(Modifier.height(Spacing.sm))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "用量情况（热力图）",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(Radius.pill))
                        .background(AppTheme.colors.fillSecondary)
                        .clickable { usageRefresh++ }
                        .padding(horizontal = Spacing.xs, vertical = Spacing.xxs)
                ) {
                    Text(
                        text = "刷新",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
            Spacer(Modifier.height(Spacing.xxs))
            val usageHeatRows = remember(recent30, priceResolver) {
                com.example.ai.UsageHeatmap.build(
                    records = recent30,
                    weeks = 4,
                    price = price,
                    priceOf = priceResolver,
                )
            }
            var selectedUsageCell by remember(recent30) {
                mutableStateOf<com.example.ai.UsageHeatmap.Cell?>(null)
            }
            val usageHeatCells = remember(usageHeatRows) {
                usageHeatRows.map { row ->
                    row.map { cell ->
                        com.example.ui.components.HeatmapCell(
                            dateKey = cell.dateKey,
                            dayOfMonth = cell.dayOfMonth,
                            month = cell.month,
                            year = cell.year,
                            level = if (cell.inFuture) 0 else com.example.ai.UsageHeatmap.intensity(cell.calls),
                            inFuture = cell.inFuture,
                            badge = if (cell.calls > 0) "${cell.calls}" else null,
                        )
                    }
                }
            }
            val cellByKey = remember(usageHeatRows) {
                usageHeatRows.flatten().associateBy { it.dateKey }
            }
            com.example.ui.components.CalendarHeatmap(
                rows = usageHeatCells,
                selectedKey = selectedUsageCell?.dateKey,
                onCellClick = { clicked ->
                    val real = cellByKey[clicked.dateKey]
                    selectedUsageCell = if (selectedUsageCell?.dateKey == clicked.dateKey) null else real
                },
            )
            Spacer(Modifier.height(Spacing.xxs))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "近 4 周 · 每格一天（按日历日期显示日号）",
                    style = MaterialTheme.typography.labelSmall,
                    color = AppTheme.colors.tertiaryLabel,
                    // weight(1f)：先给右侧图例量出自然宽度，剩余空间才给文案，避免长文案把图例挤出屏幕
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(Spacing.xs))
                com.example.ui.components.HeatmapLegend()
            }
            selectedUsageCell?.let { cell ->
                Spacer(Modifier.height(Spacing.xxs))
                Text(
                    text = "${cell.dateKey}：${cell.calls} 次调用 · 输入 ${cell.promptTokens} / 输出 ${cell.completionTokens} tokens · 估算 ¥${"%.4f".format(cell.estimatedYuan)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Spacer(Modifier.height(Spacing.xxs))
            Text(
                text = "近 7 天：${summary7.calls} 次调用，输入 ${summary7.promptTokens} / 输出 ${summary7.completionTokens} tokens，" +
                    "缓存命中 ${(summary7.hitRate * 100).toInt()}%，估算 ¥${"%.3f".format(summary7.estimatedYuan)}",
                style = MaterialTheme.typography.labelSmall,
                color = AppTheme.colors.secondaryLabel
            )
            Text(
                text = "近 30 天：${summary30.calls} 次调用，输入 ${summary30.promptTokens} / 输出 ${summary30.completionTokens} tokens，" +
                    "缓存命中 ${(summary30.hitRate * 100).toInt()}%，估算 ¥${"%.3f".format(summary30.estimatedYuan)}",
                style = MaterialTheme.typography.labelSmall,
                color = AppTheme.colors.secondaryLabel
            )
            Text(
                text = "默认单价（元/百万 token）：输入未命中 ${price.inputMissPerMillion}，命中 ${price.inputHitPerMillion}，输出 ${price.outputPerMillion}。" +
                    "在「AI 服务商 → 编辑」里可为本模型手动填写单价，估算优先使用模型单价。",
                style = MaterialTheme.typography.labelSmall,
                color = AppTheme.colors.tertiaryLabel
            )
        }
    }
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

    val initialCfg = remember { WebDavSyncSettings.load(context) }
    var presetIdx by remember { mutableStateOf(initialCfg.presetIdx) }
    var url by remember { mutableStateOf(initialCfg.url) }
    var user by remember { mutableStateOf(initialCfg.user) }
    var pass by remember { mutableStateOf(initialCfg.pass) }
    var autoSyncEnabled by remember { mutableStateOf(initialCfg.autoSyncEnabled) }
    var intervalHours by remember { mutableStateOf(initialCfg.intervalHours) }
    var lastSyncTime by remember { mutableStateOf(initialCfg.lastSyncTime) }
    var lastSyncStatus by remember { mutableStateOf(initialCfg.lastSyncStatus) }
    var presetExpanded by remember { mutableStateOf(false) }
    var passVisible by remember { mutableStateOf(false) }
    var syncing by remember { mutableStateOf(false) }
    var testing by remember { mutableStateOf(false) }

    fun refreshSyncMeta() {
        val latest = WebDavSyncSettings.load(context)
        lastSyncTime = latest.lastSyncTime
        lastSyncStatus = latest.lastSyncStatus
    }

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

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(Spacing.xs)
        ) {
            PillButton(
                text = if (syncing) "同步中…" else "立即备份",
                style = PillButtonStyle.Tinted,
                enabled = !syncing && !testing,
                horizontalPadding = Spacing.sm,
                buttonHeight = 44.dp,
                textStyle = MaterialTheme.typography.labelMedium,
                onClick = {
                    if (url.isBlank() || user.isBlank() || pass.isBlank()) {
                        Toast.makeText(context, "请先填写完整配置", Toast.LENGTH_SHORT).show()
                    } else {
                        WebDavSyncSettings.saveCredentials(context, presetIdx, url, user, pass)
                        syncing = true
                        scope.launch {
                            val currentDocs = viewModel.documents.value
                            val archiveBytes = viewModel.buildXxtBackupBytes()
                            val result = WebDavClient.uploadXxtBackupSuspend(
                                serverUrl = url,
                                username = user,
                                password = pass,
                                archiveBytes = archiveBytes
                            )
                            syncing = false
                            result.fold(
                                onSuccess = {
                                    WebDavSyncSettings.recordSyncResult(
                                        context, true, "已备份 ${currentDocs.size} 个题库（.xxt）"
                                    )
                                    refreshSyncMeta()
                                    Toast.makeText(context, "已备份 .xxt 至云端", Toast.LENGTH_SHORT).show()
                                },
                                onFailure = { err ->
                                    val msg = err.message ?: "未知错误"
                                    WebDavSyncSettings.recordSyncResult(context, false, msg)
                                    refreshSyncMeta()
                                    Toast.makeText(context, "备份失败：$msg", Toast.LENGTH_LONG).show()
                                }
                            )
                        }
                    }
                },
                modifier = Modifier.weight(1f)
            )
            PillButton(
                text = "云端恢复",
                style = PillButtonStyle.Neutral,
                enabled = !syncing && !testing,
                horizontalPadding = Spacing.sm,
                buttonHeight = 44.dp,
                textStyle = MaterialTheme.typography.labelMedium,
                onClick = {
                    if (url.isBlank() || user.isBlank() || pass.isBlank()) {
                        Toast.makeText(context, "请先填写完整配置", Toast.LENGTH_SHORT).show()
                    } else {
                        WebDavSyncSettings.saveCredentials(context, presetIdx, url, user, pass)
                        syncing = true
                        scope.launch {
                            val result = WebDavClient.downloadXxtOrLegacyBackupSuspend(
                                serverUrl = url,
                                username = user,
                                password = pass
                            )
                            result.fold(
                                onSuccess = { payload ->
                                    if (payload == null) {
                                        syncing = false
                                        Toast.makeText(context, "云端没有备份", Toast.LENGTH_LONG).show()
                                    } else {
                                        try {
                                            val summaryMsg = when (payload) {
                                                is WebDavClient.BackupPayload.Xxt -> {
                                                    viewModel.importXxtBytesSuspend(payload.bytes)
                                                }
                                                is WebDavClient.BackupPayload.LegacyJson -> {
                                                    val currentDocs = viewModel.documents.value
                                                    val mergeResult = withContext(Dispatchers.IO) {
                                                        QuizBackupHelper.deserializeAndMerge(
                                                            jsonStr = payload.json,
                                                            currentDocuments = currentDocs,
                                                            insertDoc = { viewModel.insertDocument(it) },
                                                            insertAttempt = { viewModel.insertAttempt(it) },
                                                            onMasteredKeysMerged = { keys ->
                                                                keys.forEach { viewModel.setQuestionMastered(it, true) }
                                                            }
                                                        )
                                                    }
                                                    "已合并旧版备份 ${mergeResult.first} 个题库、${mergeResult.second} 条记录"
                                                }
                                            }
                                            syncing = false
                                            WebDavSyncSettings.recordSyncResult(context, true, summaryMsg)
                                            refreshSyncMeta()
                                            Toast.makeText(context, summaryMsg, Toast.LENGTH_LONG).show()
                                        } catch (e: Exception) {
                                            syncing = false
                                            WebDavSyncSettings.recordSyncResult(context, false, "校验/解析失败")
                                            refreshSyncMeta()
                                            Toast.makeText(context, "恢复失败：${e.message}", Toast.LENGTH_LONG).show()
                                        }
                                    }
                                },
                                onFailure = { err ->
                                    syncing = false
                                    val msg = err.message ?: "未知错误"
                                    WebDavSyncSettings.recordSyncResult(context, false, msg)
                                    refreshSyncMeta()
                                    Toast.makeText(context, "恢复失败：$msg", Toast.LENGTH_LONG).show()
                                }
                            )
                        }
                    }
                },
                modifier = Modifier.weight(1f)
            )
        }

        Spacer(Modifier.height(Spacing.xs))
        PillButton(
            text = if (testing) "正在测试连接…" else "测试连接",
            icon = Icons.Default.NetworkCheck,
            style = PillButtonStyle.Neutral,
            enabled = !syncing && !testing,
            buttonHeight = 40.dp,
            textStyle = MaterialTheme.typography.labelSmall,
            onClick = {
                if (url.isBlank() || user.isBlank() || pass.isBlank()) {
                    Toast.makeText(context, "请先填写完整配置", Toast.LENGTH_SHORT).show()
                } else {
                    WebDavSyncSettings.saveCredentials(context, presetIdx, url, user, pass)
                    testing = true
                    scope.launch {
                        val res = WebDavClient.testConnection(url, user, pass)
                        testing = false
                        res.fold(
                            onSuccess = {
                                Toast.makeText(context, "WebDAV 连接成功", Toast.LENGTH_SHORT).show()
                            },
                            onFailure = { err ->
                                Toast.makeText(context, err.message ?: "连接失败", Toast.LENGTH_LONG).show()
                            }
                        )
                    }
                }
            },
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(Modifier.height(Spacing.sm))
        HorizontalDivider(color = AppTheme.colors.fillSecondary)
        Spacer(Modifier.height(Spacing.sm))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "定期自动同步",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "打开应用及运行期间按周期自动备份至云端",
                    style = MaterialTheme.typography.labelSmall,
                    color = AppTheme.colors.secondaryLabel
                )
            }
            IOSToggle(
                checked = autoSyncEnabled,
                onCheckedChange = { checked ->
                    if (checked && (url.isBlank() || user.isBlank() || pass.isBlank())) {
                        Toast.makeText(context, "请先填写完整 WebDAV 配置后再开启", Toast.LENGTH_SHORT).show()
                        return@IOSToggle
                    }
                    autoSyncEnabled = checked
                    WebDavSyncSettings.saveCredentials(context, presetIdx, url, user, pass)
                    WebDavSyncSettings.setAutoSync(context, checked, intervalHours)
                    WebDavSyncScheduler.schedule(context, checked, intervalHours)
                }
            )
        }

        if (autoSyncEnabled) {
            Spacer(Modifier.height(Spacing.xs))
            Text(
                text = "同步间隔",
                style = MaterialTheme.typography.labelSmall,
                color = AppTheme.colors.secondaryLabel,
                modifier = Modifier.padding(bottom = Spacing.xxs)
            )
            SegmentedControl(
                options = WebDavSyncSettings.INTERVAL_OPTIONS,
                selected = intervalHours,
                onSelect = { hours ->
                    intervalHours = hours
                    WebDavSyncSettings.setAutoSync(context, autoSyncEnabled, hours)
                    WebDavSyncScheduler.schedule(context, autoSyncEnabled, hours)
                },
                label = { "${it}小时" },
                modifier = Modifier.fillMaxWidth()
            )
        }

        Spacer(Modifier.height(Spacing.xs))
        Text(
            text = buildString {
                append("上次同步：")
                append(WebDavSyncSettings.formatTimestamp(lastSyncTime))
                if (lastSyncStatus.isNotBlank()) append("（$lastSyncStatus）")
            },
            style = MaterialTheme.typography.labelSmall,
            color = AppTheme.colors.tertiaryLabel
        )
    }
}

// ==================== 关于 ====================

@Composable
private fun AboutSection(viewModel: QuizViewModel) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val updateInfo by viewModel.updateInfo.collectAsStateWithLifecycle()
    val updateMessage by viewModel.updateMessage.collectAsStateWithLifecycle()

    Column(modifier = Modifier.fillMaxWidth()) {
        GlassCard(
            onClick = {
                runCatching { uriHandler.openUri("https://github.com/xiaoxinproject/xiaoxintiku") }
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
        Spacer(Modifier.height(Spacing.xs))
        GlassCard(contentPadding = 0.dp) {
            IOSListRow(
                title = "检查更新",
                subtitle = updateMessage.ifBlank { "当前版本 ${com.example.BuildConfig.VERSION_NAME}" },
                icon = Icons.Default.Refresh,
                showDivider = false,
                onClick = { viewModel.checkForUpdate() },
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
        updateInfo?.let { info ->
            Spacer(Modifier.height(Spacing.xs))
            GlassCard(contentPadding = Spacing.md) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "发现新版本 ${info.versionName.ifBlank { "v${info.versionCode}" }}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    if (info.changelog.isNotBlank()) {
                        Spacer(Modifier.height(Spacing.xxs))
                        Text(
                            text = info.changelog,
                            style = MaterialTheme.typography.labelSmall,
                            color = AppTheme.colors.secondaryLabel
                        )
                    }
                    Spacer(Modifier.height(Spacing.xs))
                    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                        if (info.downloadUrl.isNotBlank()) {
                            PillButton(
                                text = "前往下载",
                                style = PillButtonStyle.Tinted,
                                onClick = {
                                    runCatching { uriHandler.openUri(info.downloadUrl) }
                                        .onFailure { Toast.makeText(context, "无法打开下载链接", Toast.LENGTH_SHORT).show() }
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        PillButton(
                            text = "暂不更新",
                            style = PillButtonStyle.Neutral,
                            onClick = { viewModel.dismissUpdate() },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}