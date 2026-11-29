package com.example.ui.screen

import android.content.Context
import android.content.Intent
import android.net.Uri
import kotlinx.coroutines.delay
import android.util.Log
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.QuizAttempt
import com.example.data.QuizDocument
import com.example.model.QuizQuestion
import com.example.ocr.OcrEngineType
import com.example.ocr.OcrProcessor
import com.example.ocr.OcrSettings
import com.example.util.AiApiClient
import com.example.util.AiModelConfig
import com.example.util.AiProvider
import com.example.util.WebDavClient
import com.example.util.QuizBackupHelper
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.QrCode
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.FactCheck
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.ui.layout.ContentScale
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.asImageBitmap
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.*
import com.example.ui.QuizViewModel

// ==================== 4. SETTINGS SCREEN ====================
@Composable
fun SettingsScreen(viewModel: QuizViewModel) {
    val context = LocalContext.current
    val provider by viewModel.provider.collectAsStateWithLifecycle()
    val modelName by viewModel.modelName.collectAsStateWithLifecycle()
    val apiKey by viewModel.apiKey.collectAsStateWithLifecycle()
    val customUrl by viewModel.customUrl.collectAsStateWithLifecycle()

    var tempModelName by remember(modelName) { mutableStateOf(modelName) }
    var tempApiKey by remember(apiKey) { mutableStateOf(apiKey) }
    var tempCustomUrl by remember(customUrl) { mutableStateOf(customUrl) }

    var isPasswordVisible by remember { mutableStateOf(false) }
    var testProgress by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
            .verticalScroll(rememberScrollState())
    ) {
        Text(
            text = "AI 引擎配置中心",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary
        )
        Text(
            text = "配置接入 API，自由选择主流大模型驱动分析（密钥安全保存在本地，绝不上传）",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 16.dp)
        )

        // Provider Selector Tab
        Text("第一步：选择模型提供商", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
        TabRow(
            selectedTabIndex = provider.ordinal,
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp)
                .testTag("provider_tabs")
        ) {
            AiProvider.values().forEach { prov ->
                Tab(
                    selected = provider == prov,
                    onClick = { viewModel.updateProvider(prov) }
                ) {
                    Text(prov.displayName, modifier = Modifier.padding(12.dp), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        Text("第二步：配置该提供商的 API 详情", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
        Spacer(modifier = Modifier.height(8.dp))

        // API Key input
        OutlinedTextField(
            value = tempApiKey,
            onValueChange = { tempApiKey = it },
            label = { Text("API Key 密钥") },
            placeholder = { Text(if (provider == AiProvider.GEMINI) "可选。不填将使用内置 API 密钥" else "必填。请输入该平台的 API 密钥") },
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 10.dp)
                .testTag("api_key_input"),
            singleLine = true,
            visualTransformation = if (isPasswordVisible) VisualTransformation.None else PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            trailingIcon = {
                IconButton(onClick = { isPasswordVisible = !isPasswordVisible }) {
                    Icon(
                        imageVector = if (isPasswordVisible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                        contentDescription = "可见性切换"
                    )
                }
            }
        )

        // Custom Model name input
        OutlinedTextField(
            value = tempModelName,
            onValueChange = { tempModelName = it },
            label = { Text("模型名称 (Model Name)") },
            placeholder = { Text("例: gemini-1.5-flash, deepseek-v4-flash, qwen-3.7") },
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 10.dp)
                .testTag("model_name_input"),
            singleLine = true,
            trailingIcon = {
                IconButton(onClick = {
                    // Reset to recommended defaults
                    tempModelName = when (provider) {
                        AiProvider.GEMINI -> "gemini-1.5-flash"
                        AiProvider.DEEPSEEK -> "deepseek-v4-flash"
                        AiProvider.QWEN -> "qwen-3.7"
                    }
                }) {
                    Icon(Icons.Default.SettingsBackupRestore, contentDescription = "恢复推荐默认模型")
                }
            }
        )

        // Custom base URL (not for Gemini)
        if (provider != AiProvider.GEMINI) {
            OutlinedTextField(
                value = tempCustomUrl,
                onValueChange = { tempCustomUrl = it },
                label = { Text("API 接口基础 URL (Base URL)") },
                placeholder = { Text("请输入接口基础地址（以 http/https 开头）") },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 10.dp)
                    .testTag("base_url_input"),
                singleLine = true,
                trailingIcon = {
                    IconButton(onClick = {
                        // Reset to defaults
                        tempCustomUrl = when (provider) {
                            AiProvider.GEMINI -> ""
                            AiProvider.DEEPSEEK -> "https://api.deepseek.com/v1"
                            AiProvider.QWEN -> "https://dashscope.aliyuncs.com/compatible-mode/v1"
                        }
                    }) {
                        Icon(Icons.Default.SettingsBackupRestore, contentDescription = "恢复推荐默认地址")
                    }
                }
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Question Count setting
        Text("第三步：设置 AI 生成题目数量", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
        Text(
            text = "您可以自定义 AI 在识别分析文档/照片后，为您设计的测验题目总数（推荐 8-15 题，大文件可选更多）。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 2.dp, bottom = 8.dp)
        )

        val activeQuestionCount by viewModel.questionCount.collectAsStateWithLifecycle()
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf(5, 8, 12, 15, 20).forEach { count ->
                val isSelected = activeQuestionCount == count
                FilterChip(
                    selected = isSelected,
                    onClick = { viewModel.updateQuestionCount(count) },
                    label = { Text("${count} 题", fontSize = 11.sp, fontWeight = FontWeight.Bold) },
                    modifier = Modifier.weight(1f)
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // ===== 本地 OCR 引擎 =====
        val ocrPrefsEngine = remember { OcrSettings.getEngine(context) }
        val ocrPrefsEnabled = remember { OcrSettings.isEnabled(context) }
        var ocrEnabled by remember { mutableStateOf(ocrPrefsEnabled) }
        var ocrEngine by remember { mutableStateOf(ocrPrefsEngine) }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("第四步：本地文字识别（OCR）", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
                Text(
                    text = "拍照或扫描件先在本机离线识别成文字，再交给大模型。开启后文本类模型（DeepSeek / 千问）也能处理图片。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Switch(
                checked = ocrEnabled,
                onCheckedChange = {
                    ocrEnabled = it
                    OcrSettings.setEnabled(context, it)
                }
            )
        }

        if (ocrEnabled) {
            Spacer(modifier = Modifier.height(8.dp))
            OcrEngineType.entries.forEach { type ->
                val selected = ocrEngine == type
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable {
                            ocrEngine = type
                            OcrSettings.setEngine(context, type)
                            // 切换引擎后释放旧实例，避免 onnxruntime 会话常驻内存
                            scope.launch { OcrProcessor.release() }
                        }
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(selected = selected, onClick = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text(type.displayName, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            type.description,
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            if (ocrEngine == OcrEngineType.PADDLE_OCR) {
                Text(
                    text = "提示：PP-OCRv6 约占用 45MB，首次识别需加载模型（约 1-2 秒）。",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.outline,
                    modifier = Modifier.padding(start = 8.dp, top = 2.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Save Button
        Button(
            onClick = {
                viewModel.saveModelConfig(tempModelName, tempApiKey, tempCustomUrl)
                Toast.makeText(context, "AI 接口及题目数量配置保存成功", Toast.LENGTH_SHORT).show()
            },
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
                .testTag("save_config_button"),
            shape = RoundedCornerShape(24.dp)
        ) {
            Icon(Icons.Default.Save, contentDescription = null)
            Spacer(modifier = Modifier.width(6.dp))
            Text("保存配置并启用", fontWeight = FontWeight.Bold)
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Test API Connection
        OutlinedButton(
            onClick = {
                scope.launch {
                    testProgress = true
                    val isSuccess = withContext(Dispatchers.IO) {
                        try {
                            val activeConfig = AiModelConfig(
                                provider = provider,
                                modelName = tempModelName,
                                apiKey = tempApiKey,
                                customUrl = tempCustomUrl
                            )
                            // Call quick connectivity check
                            AiApiClient.generateQuizAndSummary(context, "你好，测试连接，仅需返回最简 JSON 即可。", activeConfig)
                            true
                        } catch (e: Exception) {
                            Log.e("Settings", "Test connectivity failed", e)
                            false
                        }
                    }
                    testProgress = false
                    if (isSuccess) {
                        Toast.makeText(context, "🎉 恭喜，API 接口连通测试成功！可以正常使用了。", Toast.LENGTH_LONG).show()
                    } else {
                        Toast.makeText(context, "❌ 接口测试失败，请检查您的 Key、模型名称或 Base URL 是否拼写正确。", Toast.LENGTH_LONG).show()
                    }
                }
            },
            enabled = !testProgress,
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
            shape = RoundedCornerShape(8.dp)
        ) {
            if (testProgress) {
                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                Spacer(modifier = Modifier.width(8.dp))
                Text("正在测试连通性...")
            } else {
                Icon(Icons.Default.NetworkCheck, contentDescription = null)
                Spacer(modifier = Modifier.width(6.dp))
                Text("测试 API 连通性")
            }
        }

        Spacer(modifier = Modifier.height(24.dp))
        
        // Helpful Hints Card
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Text("💡 小贴士：推荐配置参数", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                Spacer(modifier = Modifier.height(6.dp))
                Text("• Google Gemini：\n  模型推荐: `gemini-1.5-flash` (极速，性价比高)\n  API Key：不填默认使用系统预设 API 密钥。", style = MaterialTheme.typography.bodySmall)
                Spacer(modifier = Modifier.height(4.dp))
                Text("• DeepSeek：\n  模型推荐: `deepseek-v4-flash` (新一代极速模型)\n  默认 Base URL: `https://api.deepseek.com/v1`", style = MaterialTheme.typography.bodySmall)
                Spacer(modifier = Modifier.height(4.dp))
                Text("• 阿里云千问：\n  模型推荐: `qwen-3.7` (最新旗舰千问 3.7)\n  默认 Base URL: `https://dashscope.aliyuncs.com/compatible-mode/v1`", style = MaterialTheme.typography.bodySmall)
            }
        }

        Spacer(modifier = Modifier.height(24.dp))

        Text(
            text = "WebDAV 跨设备云同步",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary
        )
        Text(
            text = "配置 WebDAV 实现多设备数据无缝同步，安全备份您的小新 AI 题库（备份采用增量安全合并导入，不覆盖原有数据）",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 12.dp)
        )

        // WebDAV Form Card
        val webdavPrefs = remember { context.getSharedPreferences("webdav_prefs", Context.MODE_PRIVATE) }
        var presetIdx by remember { mutableStateOf(webdavPrefs.getInt("preset_idx", 0)) }
        var urlInput by remember { mutableStateOf(webdavPrefs.getString("url", WebDavClient.PRESETS[0].defaultUrl) ?: "") }
        var userInput by remember { mutableStateOf(webdavPrefs.getString("user", "") ?: "") }
        var passInput by remember { mutableStateOf(webdavPrefs.getString("pass", "") ?: "") }
        
        var presetExpanded by remember { mutableStateOf(false) }
        var isPassVisible by remember { mutableStateOf(false) }
        var syncInProgress by remember { mutableStateOf(false) }
        
        val localDocs by viewModel.documents.collectAsStateWithLifecycle()
        val localAttempts by viewModel.attempts.collectAsStateWithLifecycle()
        val localMastered by viewModel.masteredQuestions.collectAsStateWithLifecycle()

        Card(
            modifier = Modifier.fillMaxWidth().padding(bottom = 20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                // Dropdown selector for presets
                Text(
                    text = "选择云同步服务提供商",
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
                
                Box(modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
                    OutlinedButton(
                        onClick = { presetExpanded = true },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = WebDavClient.PRESETS[presetIdx].name,
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Icon(Icons.Default.ArrowDropDown, contentDescription = null)
                        }
                    }
                    
                    DropdownMenu(
                        expanded = presetExpanded,
                        onDismissRequest = { presetExpanded = false },
                        modifier = Modifier.fillMaxWidth(0.85f)
                    ) {
                        WebDavClient.PRESETS.forEachIndexed { idx, preset ->
                            DropdownMenuItem(
                                text = { Text(preset.name) },
                                onClick = {
                                    presetIdx = idx
                                    urlInput = preset.defaultUrl
                                    presetExpanded = false
                                }
                            )
                        }
                    }
                }

                // Show step-by-step guide
                Card(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.2f))
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.Info,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "如何配置 ${WebDavClient.PRESETS[presetIdx].name}？",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = WebDavClient.PRESETS[presetIdx].guide,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            lineHeight = 16.sp
                        )
                    }
                }

                // Server URL input
                OutlinedTextField(
                    value = urlInput,
                    onValueChange = { urlInput = it },
                    label = { Text("WebDAV 服务器完整地址") },
                    placeholder = { Text("例: https://dav.jianguoyun.com/dav/") },
                    modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp)
                )

                // Username input
                OutlinedTextField(
                    value = userInput,
                    onValueChange = { userInput = it },
                    label = { Text("用户名 / 账号邮箱") },
                    placeholder = { Text("例: example@mail.com") },
                    modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp)
                )

                // Password input
                OutlinedTextField(
                    value = passInput,
                    onValueChange = { passInput = it },
                    label = { Text("密码 / 专属应用密码") },
                    placeholder = { Text("请务必填生成的「第三方应用密码」") },
                    modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    visualTransformation = if (isPassVisible) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { isPassVisible = !isPassVisible }) {
                            Icon(
                                imageVector = if (isPassVisible) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                                contentDescription = if (isPassVisible) "切换密码可见性" else "显示密码"
                            )
                        }
                    }
                )

                // Save Configuration Button
                Button(
                    onClick = {
                        webdavPrefs.edit()
                            .putInt("preset_idx", presetIdx)
                            .putString("url", urlInput)
                            .putString("user", userInput)
                            .putString("pass", passInput)
                            .apply()
                        Toast.makeText(context, "同步配置保存成功！", Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(Icons.Default.Save, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("保存同步配置", fontWeight = FontWeight.Bold)
                }

                Spacer(modifier = Modifier.height(16.dp))
                Divider(color = MaterialTheme.colorScheme.outlineVariant)
                Spacer(modifier = Modifier.height(16.dp))

                // Action Buttons for Upload & Download
                Text(
                    text = "备份与恢复数据",
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(bottom = 8.dp)
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // Upload Button
                    Button(
                        onClick = {
                            if (urlInput.isBlank() || userInput.isBlank() || passInput.isBlank()) {
                                Toast.makeText(context, "请先填写并保存完整的 WebDAV 配置！", Toast.LENGTH_SHORT).show()
                                return@Button
                            }
                            syncInProgress = true
                            val backupJson = QuizBackupHelper.serializeBackup(localDocs, localAttempts, localMastered)
                            WebDavClient.uploadBackup(
                                serverUrl = urlInput,
                                username = userInput,
                                password = passInput,
                                jsonContent = backupJson,
                                onSuccess = {
                                    syncInProgress = false
                                    scope.launch {
                                        Toast.makeText(context, "【同步成功】题库及答题记录已安全备份至云端！", Toast.LENGTH_LONG).show()
                                    }
                                },
                                onError = { errorMsg ->
                                    syncInProgress = false
                                    scope.launch {
                                        Toast.makeText(context, "【同步失败】$errorMsg", Toast.LENGTH_LONG).show()
                                    }
                                }
                            )
                        },
                        enabled = !syncInProgress,
                        modifier = Modifier.weight(1f).height(46.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        if (syncInProgress) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), color = MaterialTheme.colorScheme.onPrimary, strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Default.CloudUpload, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("备份至云端", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    // Restore Button
                    Button(
                        onClick = {
                            if (urlInput.isBlank() || userInput.isBlank() || passInput.isBlank()) {
                                Toast.makeText(context, "请先填写并保存完整的 WebDAV 配置！", Toast.LENGTH_SHORT).show()
                                return@Button
                            }
                            syncInProgress = true
                            WebDavClient.downloadBackup(
                                serverUrl = urlInput,
                                username = userInput,
                                password = passInput,
                                onSuccess = { backupJson ->
                                    scope.launch {
                                        try {
                                            val result = QuizBackupHelper.deserializeAndMerge(
                                                jsonStr = backupJson,
                                                currentDocuments = localDocs,
                                                insertDoc = { viewModel.insertDocument(it) },
                                                insertAttempt = { viewModel.insertAttempt(it) },
                                                onMasteredKeysMerged = { newKeys ->
                                                    newKeys.forEach { viewModel.toggleQuestionMastered(it) }
                                                }
                                            )
                                            syncInProgress = false
                                            Toast.makeText(context, "【同步恢复成功】已新增合并导入了 ${result.first} 个新题库，${result.second} 条历史答题记录！", Toast.LENGTH_LONG).show()
                                        } catch (e: Exception) {
                                            syncInProgress = false
                                            Toast.makeText(context, "解析云端备份数据失败: ${e.localizedMessage}", Toast.LENGTH_LONG).show()
                                        }
                                    }
                                },
                                onNotFound = {
                                    syncInProgress = false
                                    scope.launch {
                                        Toast.makeText(context, "未能在云端找到任何小新 AI 题库备份。请先在旧设备上点击『备份至云端』。", Toast.LENGTH_LONG).show()
                                    }
                                },
                                onError = { errorMsg ->
                                    syncInProgress = false
                                    scope.launch {
                                        Toast.makeText(context, "【下载备份失败】$errorMsg", Toast.LENGTH_LONG).show()
                                    }
                                }
                            )
                        },
                        enabled = !syncInProgress,
                        modifier = Modifier.weight(1f).height(46.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        if (syncInProgress) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), color = MaterialTheme.colorScheme.onSecondary, strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Default.CloudDownload, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("从云端恢复", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(24.dp))
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Spacer(modifier = Modifier.height(16.dp))

        // About Author Section
        Text(
            text = "关于作者与开源项目",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary
        )
        Text(
            text = "小新 AI 题库由热爱技术的开发者精心打造，旨在用 AI 技术助力高效学习与自我测验。欢迎访问我们的 GitHub 开源项目获取最新动态、提交反馈、贡献代码或共同参与建设！",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp, bottom = 12.dp)
        )

        val uriHandler = androidx.compose.ui.platform.LocalUriHandler.current
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .clickable {
                    try {
                        uriHandler.openUri("https://github.com/fuqing200509-eng/xiaoxintiku")
                    } catch (e: Exception) {
                        Toast.makeText(context, "无法打开链接: ${e.localizedMessage}", Toast.LENGTH_SHORT).show()
                    }
                },
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.2f)),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)),
            shape = RoundedCornerShape(12.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.Language,
                    contentDescription = "GitHub 源码",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(24.dp)
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "小新题库开源项目 (GitHub)",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "https://github.com/fuqing200509-eng/xiaoxintiku",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.outline
                    )
                }
                Icon(
                    imageVector = Icons.Default.PlayArrow,
                    contentDescription = "打开链接",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
        Spacer(modifier = Modifier.height(24.dp))
    }
}
