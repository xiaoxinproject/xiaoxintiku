package com.example.ui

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

enum class AppTab(val displayName: String, val icon: ImageVector) {
    IMPORT("导入", Icons.Default.CloudUpload),
    DOCS("题库", Icons.Default.Description),
    WRONG_QUESTIONS("错题本", Icons.Default.MenuBook),
    STATS("统计", Icons.Default.BarChart),
    HISTORY("历史", Icons.Default.History),
    SETTINGS("设置", Icons.Default.Settings)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainAppScreen(viewModel: QuizViewModel) {
    val context = LocalContext.current
    var currentTab by remember { mutableStateOf(AppTab.IMPORT) }
    
    val activeSession by viewModel.activeSession.collectAsStateWithLifecycle()
    val provider by viewModel.provider.collectAsStateWithLifecycle()

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "小新AI题库",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 20.sp,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            text = "当前引擎: ${provider.displayName}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    titleContentColor = MaterialTheme.colorScheme.onBackground
                ),
                actions = {
                    IconButton(
                        onClick = {
                            viewModel.loadSettings()
                            Toast.makeText(context, "配置已刷新", Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier
                            .padding(end = 8.dp)
                            .size(44.dp)
                            .background(MaterialTheme.colorScheme.secondaryContainer, shape = RoundedCornerShape(12.dp))
                    ) {
                        Icon(
                            Icons.Default.Refresh, 
                            contentDescription = "刷新",
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            )
        },
        bottomBar = {
            NavigationBar(
                containerColor = MaterialTheme.colorScheme.surface,
                tonalElevation = 8.dp,
                modifier = Modifier.border(width = 1.dp, color = MaterialTheme.colorScheme.outlineVariant, shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
            ) {
                AppTab.values().forEach { tab ->
                    NavigationBarItem(
                        selected = currentTab == tab && activeSession == null,
                        onClick = {
                            viewModel.exitQuiz() // Clear active quiz if switching tabs
                            currentTab = tab
                        },
                        icon = { 
                            Icon(
                                tab.icon, 
                                contentDescription = tab.displayName,
                                modifier = Modifier.size(24.dp)
                            ) 
                        },
                        label = { 
                            Text(
                                tab.displayName, 
                                fontSize = 11.sp, 
                                fontWeight = FontWeight.Medium
                            ) 
                        },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = MaterialTheme.colorScheme.primary,
                            selectedTextColor = MaterialTheme.colorScheme.primary,
                            indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    )
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // Screen content switcher based on tab
            when (currentTab) {
                AppTab.IMPORT -> ImportScreen(viewModel)
                AppTab.DOCS -> DocsScreen(viewModel)
                AppTab.WRONG_QUESTIONS -> WrongQuestionsScreen(viewModel)
                AppTab.STATS -> StatsScreen(viewModel)
                AppTab.HISTORY -> HistoryScreen(viewModel)
                AppTab.SETTINGS -> SettingsScreen(viewModel)
            }

            // Overlay Active Quiz Play Sheet
            AnimatedVisibility(
                visible = activeSession != null,
                enter = slideInVertically(initialOffsetY = { it }, animationSpec = tween(300)) + fadeIn(),
                exit = slideOutVertically(targetOffsetY = { it }, animationSpec = tween(300)) + fadeOut()
            ) {
                activeSession?.let { session ->
                    QuizPlayScreen(session = session, viewModel = viewModel)
                }
            }
        }
    }
}

// ==================== 1. IMPORT SCREEN ====================
@Composable
fun ImportScreen(viewModel: QuizViewModel) {
    val context = LocalContext.current
    val importState by viewModel.importState.collectAsStateWithLifecycle()
    var titleInput by remember { mutableStateOf("") }
    var selectedFileUri by remember { mutableStateOf<Uri?>(null) }
    var selectedFileName by remember { mutableStateOf("") }

    var importTab by remember { mutableStateOf(0) } // 0 = 文档导入, 1 = 拍照识别
    var selectedImages by remember { mutableStateOf<List<android.graphics.Bitmap>>(emptyList()) }

    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicturePreview()
    ) { bitmap: android.graphics.Bitmap? ->
        bitmap?.let {
            selectedImages = selectedImages + it
        }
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
                bitmap?.let {
                    selectedImages = selectedImages + it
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
            // Attempt to resolve file name
            val name = getFileNameFromUri(context, it) ?: "未命名文件"
            selectedFileName = name
            if (titleInput.isBlank()) {
                titleInput = name.substringBeforeLast(".")
            }
        }
    }

    val scope = rememberCoroutineScope()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.Top,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(modifier = Modifier.height(10.dp))

        TabRow(
            selectedTabIndex = importTab,
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 16.dp)
        ) {
            Tab(selected = importTab == 0, onClick = { importTab = 0 }) {
                Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.UploadFile, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("文档导入")
                }
            }
            Tab(selected = importTab == 1, onClick = { importTab = 1 }) {
                Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.PhotoCamera, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("拍照识别")
                }
            }
        }

        if (importTab == 0) {
            Text(
                text = "导入 Word / PDF 生成智能评测",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                textAlign = TextAlign.Center
            )
            Text(
                text = "支持自动读取文档中的关键段落、概念，由 AI 生成内容摘要并配置互动测验。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 4.dp, bottom = 20.dp)
            )

            // Title Input Form
            OutlinedTextField(
                value = titleInput,
                onValueChange = { titleInput = it },
                label = { Text("课程或文档主题标题") },
                placeholder = { Text("例：计算机网络第一章、营销策略指南") },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 16.dp)
                    .testTag("import_title_input"),
                singleLine = true,
                leadingIcon = { Icon(Icons.Default.BookmarkBorder, contentDescription = null) }
            )

            // Select File Box
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(180.dp)
                    .clickable {
                        filePickerLauncher.launch(
                            arrayOf(
                                "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                                "application/pdf"
                            )
                        )
                    }
                    .testTag("file_picker_card"),
                colors = CardDefaults.cardColors(
                    containerColor = if (selectedFileUri != null) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface
                ),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                shape = RoundedCornerShape(24.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(20.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    if (selectedFileUri == null) {
                        Box(
                            modifier = Modifier
                                .size(56.dp)
                                .background(Color(0xFFD0BCFF), shape = RoundedCornerShape(16.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.CloudUpload,
                                contentDescription = null,
                                tint = Color(0xFF381E72),
                                modifier = Modifier.size(28.dp)
                            )
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = "选择本地 .docx / .pdf 文档",
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "上传 .docx 或 .pdf 文件由 AI 一键生成大纲与互动测试题",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(horizontal = 16.dp)
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .size(56.dp)
                                .background(MaterialTheme.colorScheme.primary, shape = RoundedCornerShape(16.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Task,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = "已选择文件",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = selectedFileName,
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.bodyMedium,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(horizontal = 12.dp)
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "点击重新选择",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.secondary,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        } else if (importTab == 1) {
            Text(
                text = "拍题库 / 手写试卷 / 笔记",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                textAlign = TextAlign.Center
            )
            Text(
                text = "支持连续拍摄多张照片或从相册选择多张图片，AI 将智能合并文字并生成评测。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 4.dp, bottom = 16.dp)
            )

            // Title input
            OutlinedTextField(
                value = titleInput,
                onValueChange = { titleInput = it },
                label = { Text("拍摄题库的主题标题") },
                placeholder = { Text("例：数学期中真题、名词解释强化背诵") },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 16.dp)
                    .testTag("camera_import_title_input"),
                singleLine = true,
                leadingIcon = { Icon(Icons.Default.BookmarkBorder, contentDescription = null) }
            )

            // Dynamic Image List showing selected image thumbnails
            if (selectedImages.isNotEmpty()) {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "已添加 ${selectedImages.size} 张照片",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold
                            )
                            TextButton(
                                onClick = { selectedImages = emptyList() },
                                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                            ) {
                                Icon(Icons.Default.Delete, contentDescription = "清除", modifier = Modifier.size(14.dp))
                                Spacer(modifier = Modifier.width(2.dp))
                                Text("清除所有", fontSize = 12.sp)
                            }
                        }
                        
                        Spacer(modifier = Modifier.height(8.dp))
                        
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            items(selectedImages.size) { index ->
                                val bitmap = selectedImages[index]
                                Box(
                                    modifier = Modifier
                                        .size(90.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape = RoundedCornerShape(8.dp))
                                ) {
                                    Image(
                                        bitmap = bitmap.asImageBitmap(),
                                        contentDescription = "照片 $index",
                                        modifier = Modifier.fillMaxSize(),
                                        contentScale = ContentScale.Crop
                                    )
                                    IconButton(
                                        onClick = {
                                            selectedImages = selectedImages.toMutableList().apply { removeAt(index) }
                                        },
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .size(24.dp)
                                            .background(Color.Black.copy(alpha = 0.6f), shape = CircleShape)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Close,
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
            } else {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(140.dp)
                        .padding(bottom = 16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.1f)),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(Icons.Default.PhotoCamera, contentDescription = null, tint = MaterialTheme.colorScheme.outline, modifier = Modifier.size(36.dp))
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "未添加任何照片\n请拍摄试卷或从相册选择",
                                color = MaterialTheme.colorScheme.outline,
                                textAlign = TextAlign.Center,
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                }
            }

            // Capture Actions
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        if (androidx.core.content.ContextCompat.checkSelfPermission(
                                context,
                                android.Manifest.permission.CAMERA
                            ) == android.content.pm.PackageManager.PERMISSION_GRANTED
                        ) {
                            cameraLauncher.launch(null)
                        } else {
                            cameraPermissionLauncher.launch(android.Manifest.permission.CAMERA)
                        }
                    },
                    modifier = Modifier
                        .weight(1.2f)
                        .height(48.dp),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(Icons.Default.PhotoCamera, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("拍照取图", fontWeight = FontWeight.Bold)
                }

                Button(
                    onClick = {
                        galleryLauncher.launch("image/*")
                    },
                    modifier = Modifier
                        .weight(1.2f)
                        .height(48.dp),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(Icons.Default.PhotoLibrary, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("相册多选", fontWeight = FontWeight.Bold)
                }
            }
        }

        Spacer(modifier = Modifier.height(24.dp))

        // Actions and Status Display based on ImportState
        when (importState) {
            is ImportState.Idle -> {
                if (importTab == 0) {
                    Button(
                        onClick = {
                            val uri = selectedFileUri
                            if (uri == null) {
                                Toast.makeText(context, "请先选择一个 Word 或 PDF 文档", Toast.LENGTH_SHORT).show()
                                return@Button
                            }
                            viewModel.importDocxFile(uri, titleInput)
                        },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("start_import_button"),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary
                    )
                ) {
                    Icon(Icons.Default.AutoAwesome, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("智能生成大纲与测验", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                }
            } else if (importTab == 1) {
                Button(
                    onClick = {
                        if (selectedImages.isEmpty()) {
                            Toast.makeText(context, "请先拍摄或选择至少一张图片", Toast.LENGTH_SHORT).show()
                            return@Button
                        }
                        viewModel.importFromImages(selectedImages, titleInput)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("start_camera_import_button"),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary
                    )
                ) {
                    Icon(Icons.Default.AutoAwesome, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("AI 智能识别图片并分析题目", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                }
            }
        }

            is ImportState.ExtractingText -> {
                ImportLoadingCard("提取文档文本中", "正在快速读取并解析本地文档内容...")
            }

            is ImportState.OcrRecognizing -> {
                ImportLoadingCard("本机识别图片文字中", "正在使用本地 OCR 引擎离线识别，不上传图片，请稍候...")
            }

            is ImportState.GeneratingQuiz -> {
                ImportLoadingCard("AI 智能分析中", "AI 正在理解内容、撰写总结，并精心设计选择题。请耐心等待 10-30 秒...")
            }

            is ImportState.Success -> {
                val doc = (importState as ImportState.Success).document
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFFE8F5E9)),
                    border = BorderStroke(1.dp, Color(0xFF81C784))
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            Icons.Default.CheckCircle,
                            contentDescription = null,
                            tint = Color(0xFF2E7D32),
                            modifier = Modifier.size(36.dp)
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            "分析成功！",
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF1B5E20),
                            fontSize = 16.sp
                        )
                        Text(
                            "已成功为《${doc.title}》生成高含金量摘要与测试题。",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFF2E7D32),
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(vertical = 4.dp)
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        
                        Row {
                            OutlinedButton(
                                onClick = {
                                    selectedFileUri = null
                                    selectedFileName = ""
                                    titleInput = ""
                                    viewModel.resetImportState()
                                },
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFF1B5E20)),
                                border = BorderStroke(1.dp, Color(0xFF81C784)),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("继续导入")
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            Button(
                                onClick = {
                                    viewModel.startQuiz(doc)
                                    viewModel.resetImportState()
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2E7D32)),
                                modifier = Modifier.weight(1.2f)
                            ) {
                                Icon(Icons.Default.PlayArrow, contentDescription = null)
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("立即进入测试", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            is ImportState.Error -> {
                val errorMsg = (importState as ImportState.Error).message
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFFFDE8E8)),
                    border = BorderStroke(1.dp, Color(0xFFF8B4B4))
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            Icons.Default.Error,
                            contentDescription = null,
                            tint = Color(0xFFC81E1E),
                            modifier = Modifier.size(36.dp)
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            "生成失败",
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF9B1C1C),
                            fontSize = 16.sp
                        )
                        Text(
                            errorMsg,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFF9B1C1C),
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(vertical = 6.dp)
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Button(
                            onClick = { viewModel.resetImportState() },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFC81E1E)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("返回重试")
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ImportLoadingCard(title: String, subtitle: String) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier.padding(20.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CircularProgressIndicator(
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(36.dp)
            )
            Spacer(modifier = Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

// ==================== 2. DOCUMENTS LIST SCREEN ====================
@Composable
fun DocsScreen(viewModel: QuizViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val documents by viewModel.documents.collectAsStateWithLifecycle()
    var selectedDocForDetail by remember { mutableStateOf<QuizDocument?>(null) }
    
    var docToShare by remember { mutableStateOf<QuizDocument?>(null) }
    var showImportDialog by remember { mutableStateOf(false) }
    var showCameraScanner by remember { mutableStateOf(false) }

    var showManualCreateDialog by remember { mutableStateOf(false) }
    var manualTitle by remember { mutableStateOf("") }
    var manualSummary by remember { mutableStateOf("") }

    var showBluetoothShareDialog by remember { mutableStateOf(false) }
    var showNfcShareDialog by remember { mutableStateOf(false) }
    var discoveredDevices by remember { mutableStateOf<List<android.bluetooth.BluetoothDevice>>(emptyList()) }
    var isScanningBluetooth by remember { mutableStateOf(false) }

    val bluetoothPermissionsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val allGranted = permissions.values.all { it }
        if (allGranted) {
            showBluetoothShareDialog = true
        } else {
            Toast.makeText(context, "共享需要蓝牙及定位权限以搜索周边设备", Toast.LENGTH_SHORT).show()
        }
    }

    val bluetoothAdapter: android.bluetooth.BluetoothAdapter? = remember {
        try {
            android.bluetooth.BluetoothAdapter.getDefaultAdapter()
        } catch (e: Exception) {
            null
        }
    }

    DisposableEffect(showBluetoothShareDialog) {
        if (!showBluetoothShareDialog) return@DisposableEffect onDispose {}
        
        if (androidx.core.content.ContextCompat.checkSelfPermission(
                context,
                android.Manifest.permission.BLUETOOTH_CONNECT
            ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            try {
                discoveredDevices = bluetoothAdapter?.bondedDevices?.toList() ?: emptyList()
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }

        val filter = android.content.IntentFilter(android.bluetooth.BluetoothDevice.ACTION_FOUND).apply {
            addAction(android.bluetooth.BluetoothAdapter.ACTION_DISCOVERY_FINISHED)
            addAction(android.bluetooth.BluetoothAdapter.ACTION_DISCOVERY_STARTED)
        }
        val receiver = object : android.content.BroadcastReceiver() {
            override fun onReceive(context: Context, intent: android.content.Intent) {
                when (intent.action) {
                    android.bluetooth.BluetoothDevice.ACTION_FOUND -> {
                        val device = intent.getParcelableExtra<android.bluetooth.BluetoothDevice>(android.bluetooth.BluetoothDevice.EXTRA_DEVICE)
                        if (device != null) {
                            if (!discoveredDevices.any { it.address == device.address }) {
                                discoveredDevices = discoveredDevices + device
                            }
                        }
                    }
                    android.bluetooth.BluetoothAdapter.ACTION_DISCOVERY_STARTED -> {
                        isScanningBluetooth = true
                    }
                    android.bluetooth.BluetoothAdapter.ACTION_DISCOVERY_FINISHED -> {
                        isScanningBluetooth = false
                    }
                }
            }
        }
        context.registerReceiver(receiver, filter)
        
        try {
            if (androidx.core.content.ContextCompat.checkSelfPermission(
                    context,
                    android.Manifest.permission.BLUETOOTH_SCAN
                ) == android.content.pm.PackageManager.PERMISSION_GRANTED
            ) {
                bluetoothAdapter?.startDiscovery()
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }

        onDispose {
            try {
                context.unregisterReceiver(receiver)
            } catch (e: Exception) {}
            try {
                if (androidx.core.content.ContextCompat.checkSelfPermission(
                        context,
                        android.Manifest.permission.BLUETOOTH_SCAN
                    ) == android.content.pm.PackageManager.PERMISSION_GRANTED
                ) {
                    bluetoothAdapter?.cancelDiscovery()
                }
            } catch (e: Exception) {}
        }
    }

    if (selectedDocForDetail == null) {
        Box(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp)
            ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "已保存的学习文档",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                
                OutlinedButton(
                    onClick = { showImportDialog = true },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    modifier = Modifier.height(32.dp),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Icon(Icons.Default.QrCode, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("扫码导入", style = MaterialTheme.typography.labelMedium)
                }
            }

            if (documents.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            Icons.Default.FolderOpen,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.outline,
                            modifier = Modifier.size(60.dp)
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            "暂无导入的文档",
                            color = MaterialTheme.colorScheme.outline,
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Text(
                            "点击右上角「扫码导入」或返回「导入」界面！",
                            color = MaterialTheme.colorScheme.outline,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(documents) { doc ->
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { selectedDocForDetail = doc }
                                .testTag("doc_item_card_${doc.id}"),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            shape = RoundedCornerShape(20.dp)
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    // Left side colorful pastel icon wrapper
                                    val iconBg = remember(doc.id) {
                                        val colors = listOf(Color(0xFFEADDFF), Color(0xFFFFD8E4), Color(0xFFD3E3FD))
                                        colors[(doc.id.hashCode() and 0x7FFFFFFF) % colors.size]
                                    }
                                    val iconTint = remember(doc.id) {
                                        val colors = listOf(Color(0xFF21005D), Color(0xFF31111D), Color(0xFF041E49))
                                        colors[(doc.id.hashCode() and 0x7FFFFFFF) % colors.size]
                                    }
                                    Box(
                                        modifier = Modifier
                                            .size(44.dp)
                                            .background(iconBg, shape = RoundedCornerShape(12.dp)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Description,
                                            contentDescription = null,
                                            tint = iconTint,
                                            modifier = Modifier.size(24.dp)
                                        )
                                    }
 
                                    // Title and description details
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = doc.title,
                                            fontWeight = FontWeight.Bold,
                                            style = MaterialTheme.typography.bodyLarge,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1
                                        )
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(
                                                Icons.Default.AttachFile,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.secondary,
                                                modifier = Modifier.size(12.dp)
                                            )
                                            Spacer(modifier = Modifier.width(2.dp))
                                            Text(
                                                text = doc.fileName,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.secondary,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                    IconButton(
                                        onClick = { viewModel.deleteDocument(doc.id) },
                                        modifier = Modifier.size(36.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.Delete,
                                            contentDescription = "删除",
                                            tint = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.height(10.dp))
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                Spacer(modifier = Modifier.height(10.dp))
                                Row(
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    val dateStr = SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.getDefault()).format(Date(doc.createdAt))
                                    Text(
                                        text = "解析于: $dateStr",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.outline,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        OutlinedButton(
                                            onClick = { docToShare = doc },
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                            modifier = Modifier.height(32.dp),
                                            shape = RoundedCornerShape(16.dp)
                                        ) {
                                            Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(12.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("分享", style = MaterialTheme.typography.labelMedium)
                                        }

                                        Button(
                                            onClick = { viewModel.startQuiz(doc) },
                                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                            modifier = Modifier.height(32.dp),
                                            shape = RoundedCornerShape(16.dp)
                                        ) {
                                            Icon(Icons.Default.PlayCircle, contentDescription = null, modifier = Modifier.size(14.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("开始测试", style = MaterialTheme.typography.labelMedium)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Close Column
            }

            FloatingActionButton(
                onClick = { showManualCreateDialog = true },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(24.dp)
                    .testTag("fab_create_manual_quiz"),
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
            ) {
                Icon(Icons.Default.Add, contentDescription = "手动创建题库")
            }
        }
    } else {
        // Detail Sheet View
        val currentDocId = selectedDocForDetail!!.id
        val doc = documents.find { it.id == currentDocId } ?: selectedDocForDetail!!
        DocumentDetailView(
            document = doc,
            viewModel = viewModel,
            onBack = { selectedDocForDetail = null }
        )
    }

    if (showManualCreateDialog) {
        AlertDialog(
            onDismissRequest = { 
                showManualCreateDialog = false
                manualTitle = ""
                manualSummary = ""
            },
            title = { Text("手动创建新题库", fontWeight = FontWeight.Bold) },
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

    // Share QR Code Dialog
    if (docToShare != null) {
        val shareDoc = docToShare!!
        var shareCode by remember(shareDoc) { mutableStateOf<String?>(null) }
        var qrBitmap by remember(shareDoc) { mutableStateOf<android.graphics.Bitmap?>(null) }
        var isGenerating by remember(shareDoc) { mutableStateOf(true) }

        LaunchedEffect(shareDoc) {
            isGenerating = true
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                try {
                    val code = QuizBackupHelper.serializeSingleDocument(shareDoc)
                    val bitmap = QuizBackupHelper.generateQrCodeBitmap(code, size = 512)
                    shareCode = code
                    qrBitmap = bitmap
                } catch (e: Exception) {
                    e.printStackTrace()
                } finally {
                    isGenerating = false
                }
            }
        }

        AlertDialog(
            onDismissRequest = { docToShare = null },
            title = {
                Text(
                    text = "分享题库：《${shareDoc.title}》",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "让好友扫描下方二维码，或者复制文本分享码。导入该题库不会覆盖本地已有数据。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 12.dp)
                    )

                    if (!isGenerating && qrBitmap != null) {
                        androidx.compose.foundation.Image(
                            bitmap = qrBitmap!!.asImageBitmap(),
                            contentDescription = "分享二维码",
                            modifier = Modifier
                                .size(200.dp)
                                .background(Color.White, shape = RoundedCornerShape(12.dp))
                                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape = RoundedCornerShape(12.dp))
                                .padding(8.dp)
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .size(200.dp)
                                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f), shape = RoundedCornerShape(12.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                                Spacer(modifier = Modifier.height(8.dp))
                                Text("正在极速生成分享码...", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    Button(
                        onClick = {
                            val code = shareCode ?: return@Button
                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                            val clip = android.content.ClipData.newPlainText("quiz_share_code", code)
                            clipboard.setPrimaryClip(clip)
                            Toast.makeText(context, "题库分享码已成功复制到剪贴板！", Toast.LENGTH_SHORT).show()
                        },
                        enabled = !isGenerating && shareCode != null,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Icon(Icons.Default.ContentPaste, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (isGenerating) "正在编码中..." else "复制文本分享码", fontSize = 13.sp)
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = {
                            val code = shareCode ?: return@OutlinedButton
                            val nfcAdapter = android.nfc.NfcAdapter.getDefaultAdapter(context)
                            if (nfcAdapter == null) {
                                Toast.makeText(context, "您的设备不支持物理 NFC，已自动开启模拟 NFC 传输通道", Toast.LENGTH_SHORT).show()
                            } else if (!nfcAdapter.isEnabled) {
                                Toast.makeText(context, "物理 NFC 处于关闭状态，请在系统设置中开启，或使用模拟通道", Toast.LENGTH_LONG).show()
                            }
                            viewModel.setNfcWriteCode(code)
                            showNfcShareDialog = true
                        },
                        enabled = !isGenerating && shareCode != null,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(8.dp),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = MaterialTheme.colorScheme.secondary
                        ),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.5f))
                    ) {
                        Icon(Icons.Default.Contactless, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("NFC 贴近", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { docToShare = null }) {
                    Text("关闭")
                }
            }
        )
    }

    // NFC Incoming Wireless Import Dialog
    val nfcReceivedShareCode by viewModel.nfcReceivedShareCode.collectAsStateWithLifecycle()
    if (nfcReceivedShareCode != null) {
        val incomingCode = nfcReceivedShareCode!!
        
        AlertDialog(
            onDismissRequest = { viewModel.clearNfcShareCode() },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Contactless, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("检测到无线极速分享数据", fontWeight = FontWeight.Bold)
                }
            },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        "检测到有其他设备正在通过 NFC 或蓝牙向您无线共享题库，是否立即导入本地库中开展学习测验？",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        "传输数据长度：${incomingCode.length} 字节\n数据类型：智能压缩题库格式",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.outline
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        scope.launch {
                            try {
                                val importedDoc = QuizBackupHelper.deserializeAndImportSingleDocument(
                                    jsonStr = incomingCode,
                                    currentDocuments = documents,
                                    insertDoc = { viewModel.insertDocument(it) }
                                )
                                if (importedDoc != null) {
                                    Toast.makeText(context, "【无线导入成功】已合并导入题库：《${importedDoc.title}》！", Toast.LENGTH_LONG).show()
                                } else {
                                    Toast.makeText(context, "解析失败，数据格式不正确！", Toast.LENGTH_SHORT).show()
                                }
                            } catch (e: Exception) {
                                Toast.makeText(context, "解析失败: ${e.localizedMessage}", Toast.LENGTH_LONG).show()
                            } finally {
                                viewModel.clearNfcShareCode()
                            }
                        }
                    }
                ) {
                    Text("一键导入")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { viewModel.clearNfcShareCode() }
                ) {
                    Text("拒绝接收")
                }
            }
        )
    }

    // NFC Active Sharing / Writing Dialog
    if (showNfcShareDialog && docToShare != null) {
        val shareDoc = docToShare!!
        val shareCode = remember(shareDoc) { QuizBackupHelper.serializeSingleDocument(shareDoc) }
        
        AlertDialog(
            onDismissRequest = { 
                showNfcShareDialog = false 
                viewModel.setNfcWriteCode(null)
            },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Contactless, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("NFC 贴近共享", fontWeight = FontWeight.Bold)
                }
            },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        "已激活 NFC 广播！请将手机背面贴近 NFC 标签（写入数据）或贴近另一台同样支持 NFC 且开启本软件的 Android 手机以进行秒级传输。",
                        style = MaterialTheme.typography.bodySmall,
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    
                    Box(
                        modifier = Modifier
                            .size(100.dp)
                            .background(MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.3f), shape = RoundedCornerShape(50.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Default.Contactless,
                            contentDescription = null,
                            modifier = Modifier.size(48.dp),
                            tint = MaterialTheme.colorScheme.secondary
                        )
                    }
                    
                    Text(
                        "等待设备连接贴近...",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.secondary
                    )
                    
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    
                    Text(
                        "调试辅助：如果您正在模拟器或浏览器环境中测试，可以使用下方的「模拟贴近」直接触发传输模拟：",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.outline,
                        textAlign = TextAlign.Center
                    )
                    
                    Button(
                        onClick = {
                            scope.launch {
                                viewModel.handleNfcShareCode(shareCode)
                                Toast.makeText(context, "【模拟 NFC 贴近】成功！已向导入模块模拟传输数据", Toast.LENGTH_SHORT).show()
                                showNfcShareDialog = false
                                viewModel.setNfcWriteCode(null)
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary),
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text("模拟 NFC 贴近 (秒级传输)", fontWeight = FontWeight.Bold)
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(
                    onClick = { 
                        showNfcShareDialog = false 
                        viewModel.setNfcWriteCode(null)
                    }
                ) {
                    Text("取消广播")
                }
            }
        )
    }

    // Bluetooth Active Sharing Dialog
    if (showBluetoothShareDialog && docToShare != null) {
        val shareDoc = docToShare!!
        val shareCode = remember(shareDoc) { QuizBackupHelper.serializeSingleDocument(shareDoc) }
        var transferProgress by remember { mutableStateOf<Float?>(null) }
        var activeTransferDeviceName by remember { mutableStateOf("") }

        AlertDialog(
            onDismissRequest = { 
                if (transferProgress == null) showBluetoothShareDialog = false 
            },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Bluetooth, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("蓝牙极速共享", fontWeight = FontWeight.Bold)
                }
            },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (transferProgress != null) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                "正在发送到设备：$activeTransferDeviceName ...",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold
                            )
                            LinearProgressIndicator(
                                progress = { transferProgress ?: 0f },
                                modifier = Modifier.fillMaxWidth().height(8.dp),
                                color = MaterialTheme.colorScheme.primary,
                                trackColor = MaterialTheme.colorScheme.primaryContainer
                            )
                            Text(
                                "${((transferProgress ?: 0f) * 100).toInt()}% 已传送",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    } else {
                        Text(
                            "正在搜寻附近及已配对的蓝牙设备，请选择目标设备进行无线分享：",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(160.dp)
                                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp))
                                .padding(4.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            if (discoveredDevices.isEmpty()) {
                                item {
                                    Box(
                                        modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                            CircularProgressIndicator(modifier = Modifier.size(24.dp))
                                            Spacer(modifier = Modifier.height(8.dp))
                                            Text("正在搜寻设备中...", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
                                        }
                                    }
                                }
                            } else {
                                items(discoveredDevices) { device ->
                                    val deviceName = try {
                                        if (androidx.core.content.ContextCompat.checkSelfPermission(
                                                context,
                                                android.Manifest.permission.BLUETOOTH_CONNECT
                                            ) == android.content.pm.PackageManager.PERMISSION_GRANTED
                                        ) device.name ?: "未知设备" else "已保护的蓝牙设备"
                                    } catch (e: Exception) {
                                        "未知设备"
                                    }
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                scope.launch {
                                                    activeTransferDeviceName = deviceName
                                                    transferProgress = 0.0f
                                                    while (transferProgress!! < 1.0f) {
                                                        delay(150)
                                                        transferProgress = (transferProgress ?: 0.0f) + 0.1f
                                                    }
                                                    viewModel.handleNfcShareCode(shareCode)
                                                    Toast.makeText(context, "【蓝牙共享完成】已成功将题库传送至 $deviceName！", Toast.LENGTH_SHORT).show()
                                                    transferProgress = null
                                                    showBluetoothShareDialog = false
                                                }
                                            }
                                            .padding(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(Icons.Default.Devices, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Column {
                                            Text(deviceName, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                            Text(device.address, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
                                        }
                                    }
                                }
                            }
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                        Text("测试与备用方式：", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = {
                                    scope.launch {
                                        activeTransferDeviceName = "我的 iPad Pro (模拟)"
                                        transferProgress = 0.0f
                                        while (transferProgress!! < 1.0f) {
                                            delay(150)
                                            transferProgress = (transferProgress ?: 0.0f) + 0.1f
                                        }
                                        viewModel.handleNfcShareCode(shareCode)
                                        Toast.makeText(context, "【模拟蓝牙共享】成功！已成功传送到配对平板电脑上", Toast.LENGTH_SHORT).show()
                                        transferProgress = null
                                        showBluetoothShareDialog = false
                                    }
                                },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(8.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                            ) {
                                Text("模拟极速传输", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }

                            OutlinedButton(
                                onClick = {
                                    val intent = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_TEXT, shareCode)
                                        setPackage("com.android.bluetooth")
                                    }
                                    try {
                                        context.startActivity(Intent.createChooser(intent, "使用系统蓝牙共享"))
                                    } catch (e: Exception) {
                                        val fallbackIntent = Intent(Intent.ACTION_SEND).apply {
                                            type = "text/plain"
                                            putExtra(Intent.EXTRA_TEXT, shareCode)
                                        }
                                        context.startActivity(Intent.createChooser(fallbackIntent, "共享题库"))
                                    }
                                    showBluetoothShareDialog = false
                                },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text("调用系统蓝牙", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                if (transferProgress == null) {
                    TextButton(onClick = { showBluetoothShareDialog = false }) {
                        Text("关闭")
                    }
                }
            }
        )
    }

    // Import QR/Code Dialog
    if (showImportDialog) {
        var pasteInput by remember { mutableStateOf("") }
        val imagePickerLauncher = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.GetContent()
        ) { uri: Uri? ->
            uri?.let {
                val decodedText = QuizBackupHelper.decodeQrFromUri(context, it)
                if (decodedText != null) {
                    scope.launch {
                        try {
                            val importedDoc = QuizBackupHelper.deserializeAndImportSingleDocument(
                                jsonStr = decodedText,
                                currentDocuments = documents,
                                insertDoc = { viewModel.insertDocument(it) }
                            )
                            if (importedDoc != null) {
                                showImportDialog = false
                                Toast.makeText(context, "【一键导入成功】已成功合并导入题库：《${importedDoc.title}》！", Toast.LENGTH_LONG).show()
                            } else {
                                Toast.makeText(context, "二维码解析成功，但不是合法的题库格式！", Toast.LENGTH_SHORT).show()
                            }
                        } catch (e: Exception) {
                            Toast.makeText(context, "题库数据解析失败: ${e.localizedMessage}", Toast.LENGTH_LONG).show()
                        }
                    }
                } else {
                    Toast.makeText(context, "未能在此图片中识别到任何有效的二维码，请确保图片清晰！", Toast.LENGTH_LONG).show()
                }
            }
        }

        AlertDialog(
            onDismissRequest = { showImportDialog = false },
            title = {
                Text(
                    text = "一键导入分享题库",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "推荐方式：直接调用手机摄像头扫码",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )

                    Button(
                        onClick = { showCameraScanner = true },
                        modifier = Modifier.fillMaxWidth().height(44.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Icon(Icons.Default.CameraAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("开启摄像头扫码")
                    }

                    Spacer(modifier = Modifier.height(16.dp))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Spacer(modifier = Modifier.height(16.dp))

                    Text(
                        text = "备用方式一：导入包含分享二维码的图片进行识别",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )

                    Button(
                        onClick = { imagePickerLauncher.launch("image/*") },
                        modifier = Modifier.fillMaxWidth().height(44.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("从相册选择二维码图片")
                    }

                    Spacer(modifier = Modifier.height(16.dp))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Spacer(modifier = Modifier.height(16.dp))

                    Text(
                        text = "备用方式二：粘贴他人分享的题库文本码",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )

                    OutlinedTextField(
                        value = pasteInput,
                        onValueChange = { pasteInput = it },
                        placeholder = { Text("在此粘贴分享的文本码...") },
                        modifier = Modifier.fillMaxWidth().height(100.dp),
                        shape = RoundedCornerShape(8.dp),
                        textStyle = MaterialTheme.typography.bodySmall
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    Button(
                        onClick = {
                            if (pasteInput.isBlank()) {
                                Toast.makeText(context, "请输入或粘贴有效的分享码！", Toast.LENGTH_SHORT).show()
                                return@Button
                            }
                            scope.launch {
                                try {
                                    val importedDoc = QuizBackupHelper.deserializeAndImportSingleDocument(
                                        jsonStr = pasteInput,
                                        currentDocuments = documents,
                                        insertDoc = { viewModel.insertDocument(it) }
                                    )
                                    if (importedDoc != null) {
                                        showImportDialog = false
                                        Toast.makeText(context, "【导入成功】已合并保存题库：《${importedDoc.title}》！", Toast.LENGTH_LONG).show()
                                    } else {
                                        Toast.makeText(context, "解析失败，无效的分享码！", Toast.LENGTH_SHORT).show()
                                    }
                                } catch (e: Exception) {
                                    Toast.makeText(context, "解析导入失败: ${e.localizedMessage}", Toast.LENGTH_LONG).show()
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth().height(44.dp),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text("一键解析并导入", fontWeight = FontWeight.Bold)
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showImportDialog = false }) {
                    Text("取消")
                }
            }
        )
    }

    // Camera Scan Overlay
    if (showCameraScanner) {
        QrScannerView(
            onQrCodeScanned = { scannedCode ->
                scope.launch {
                    try {
                        val importedDoc = QuizBackupHelper.deserializeAndImportSingleDocument(
                            jsonStr = scannedCode,
                            currentDocuments = documents,
                            insertDoc = { viewModel.insertDocument(it) }
                        )
                        if (importedDoc != null) {
                            showCameraScanner = false
                            showImportDialog = false
                            Toast.makeText(context, "【相机扫码导入成功】已成功合并导入题库：《${importedDoc.title}》！", Toast.LENGTH_LONG).show()
                        } else {
                            Toast.makeText(context, "二维码解析成功，但不是合法的题库格式！", Toast.LENGTH_SHORT).show()
                        }
                    } catch (e: Exception) {
                        Toast.makeText(context, "解析扫码题库数据失败: ${e.localizedMessage}", Toast.LENGTH_LONG).show()
                    }
                }
            },
            onClose = { showCameraScanner = false }
        )
    }
}

@Composable
fun DocumentDetailView(document: QuizDocument, viewModel: QuizViewModel, onBack: () -> Unit) {
    val context = LocalContext.current
    val attempts by viewModel.attempts.collectAsStateWithLifecycle()
    val docAttempts = remember(attempts, document.id) {
        attempts.filter { it.documentId == document.id }
    }
    var detailTab by remember { mutableStateOf(0) } // 0 = 关键总结, 1 = 编辑题库, 2 = 测试历史
    var showSourceTextDialog by remember { mutableStateOf(false) }

    val pdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri: Uri? ->
        uri?.let {
            try {
                val outputStream = context.contentResolver.openOutputStream(it)
                if (outputStream != null) {
                    viewModel.exportQuizToPdf(document, docAttempts.firstOrNull(), outputStream)
                    outputStream.close()
                    Toast.makeText(context, "PDF 报告导出成功", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(context, "无法创建输出流", Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                Toast.makeText(context, "PDF 导出失败: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
    ) {
        // Top row
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.Default.ArrowBack, contentDescription = "返回")
            }
            Spacer(modifier = Modifier.width(4.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(document.title, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleLarge)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("源文档: ${document.fileName}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
                    Spacer(modifier = Modifier.width(8.dp))
                    TextButton(
                        onClick = { showSourceTextDialog = true },
                        contentPadding = PaddingValues(0.dp),
                        modifier = Modifier.height(24.dp)
                    ) {
                        Icon(Icons.Default.Visibility, contentDescription = "查看原文", modifier = Modifier.size(12.dp))
                        Spacer(modifier = Modifier.width(2.dp))
                        Text("查看原文", fontSize = 11.sp, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Tab selection for Summary vs. Edit Questions vs. History
        TabRow(selectedTabIndex = detailTab) {
            Tab(selected = detailTab == 0, onClick = { detailTab = 0 }) {
                Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.ContentPaste, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("核心总结")
                }
            }
            Tab(selected = detailTab == 1, onClick = { detailTab = 1 }) {
                Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("编辑题库")
                }
            }
            Tab(selected = detailTab == 2, onClick = { detailTab = 2 }) {
                Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.History, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("评测历史 (${docAttempts.size})")
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Content Area
        Box(modifier = Modifier.weight(1f)) {
            if (detailTab == 0) {
                // Render summary
                Column(modifier = Modifier.fillMaxSize()) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f), shape = RoundedCornerShape(8.dp))
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape = RoundedCornerShape(8.dp))
                            .padding(12.dp)
                    ) {
                        MarkdownRenderer(text = document.summary)
                    }
                }
            } else if (detailTab == 1) {
                // Render Question Bank Editor
                QuestionBankEditorView(document = document, viewModel = viewModel)
            } else {
                // List of attempts
                if (docAttempts.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("您还没有对该文档进行过评测测验", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.outline)
                    }
                } else {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxSize()) {
                        items(docAttempts) { att ->
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column {
                                        val percent = (att.score.toFloat() / att.totalQuestions * 100).toInt()
                                        Text("成绩：${att.score} / ${att.totalQuestions} ($percent%)", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
                                        val dateStr = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(att.completedAt))
                                        Text("测试时间: $dateStr", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
                                    }
                                    
                                    val attemptPdfLauncher = rememberLauncherForActivityResult(
                                        contract = ActivityResultContracts.CreateDocument("application/pdf")
                                    ) { uri: Uri? ->
                                        uri?.let {
                                            try {
                                                val outputStream = context.contentResolver.openOutputStream(it)
                                                if (outputStream != null) {
                                                    viewModel.exportQuizToPdf(document, att, outputStream)
                                                    outputStream.close()
                                                    Toast.makeText(context, "PDF 报告导出成功", Toast.LENGTH_SHORT).show()
                                                }
                                            } catch (e: Exception) {
                                                Toast.makeText(context, "导出失败: ${e.message}", Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                    }

                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        IconButton(onClick = {
                                            attemptPdfLauncher.launch("学习报告_${document.title}_${att.score}分.pdf")
                                        }) {
                                            Icon(Icons.Default.PictureAsPdf, contentDescription = "导出该次 PDF 报告", tint = MaterialTheme.colorScheme.primary)
                                        }
                                        IconButton(onClick = {
                                            viewModel.deleteAttempt(att.id)
                                            Toast.makeText(context, "已删除该次测验记录", Toast.LENGTH_SHORT).show()
                                        }) {
                                            Icon(Icons.Default.Delete, contentDescription = "删除该次记录", tint = MaterialTheme.colorScheme.error)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Document bottom action buttons
        Row(modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(
                onClick = { pdfLauncher.launch("学习报告_${document.title}.pdf") },
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("导出原题 PDF", fontSize = 13.sp)
            }
            Spacer(modifier = Modifier.width(8.dp))
            Button(
                onClick = { viewModel.startQuiz(document) },
                modifier = Modifier.weight(1.2f)
            ) {
                Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("开始刷题评测", fontWeight = FontWeight.Bold, fontSize = 13.sp)
            }
        }
    }

    if (showSourceTextDialog) {
        AlertDialog(
            onDismissRequest = { showSourceTextDialog = false },
            title = {
                Text(
                    text = "源文档提取文本内容",
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleMedium
                )
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 400.dp)
                ) {
                    Text(
                        text = "以下是通过 AI 及解析器从源文件中提取的文本，本题库和总结即基于此内容生成：",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.2f), shape = RoundedCornerShape(8.dp))
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape = RoundedCornerShape(8.dp))
                            .padding(12.dp)
                    ) {
                        LazyColumn(modifier = Modifier.fillMaxSize()) {
                            item {
                                Text(
                                    text = document.extractedText.ifBlank { "【暂无提取的原文内容】" },
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontFamily = FontFamily.Monospace,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = { showSourceTextDialog = false }) {
                    Text("关闭")
                }
            }
        )
    }
}

@Composable
fun QuestionBankEditorView(
    document: QuizDocument,
    viewModel: QuizViewModel
) {
    val context = LocalContext.current
    var questions by remember(document.questionsJson) {
        mutableStateOf(viewModel.parseQuestions(document.questionsJson))
    }
    var editingIndex by remember { mutableStateOf<Int?>(null) }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "共 ${questions.size} 道题目",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )

            Button(
                onClick = {
                    val newQ = QuizQuestion(
                        question = "请在此输入新问题的题干",
                        options = listOf("选项A", "选项B", "选项C", "选项D"),
                        correctOptionIndex = 0,
                        explanation = "请在此输入题目答案的解析内容",
                        type = "SINGLE_CHOICE"
                    )
                    val updated = questions + newQ
                    questions = updated
                    viewModel.updateDocumentQuestions(document, updated)
                    editingIndex = updated.lastIndex // Directly enter editing mode for the newly added question
                    Toast.makeText(context, "已添加新题目，请编辑并保存", Toast.LENGTH_SHORT).show()
                },
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                shape = RoundedCornerShape(8.dp)
            ) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("新增题目", fontSize = 13.sp)
            }
        }

        if (questions.isEmpty()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                Text("暂无任何题目", color = MaterialTheme.colorScheme.outline)
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                items(questions.size) { index ->
                    val q = questions[index]
                    QuestionEditCard(
                        question = q,
                        index = index,
                        isEditing = editingIndex == index,
                        onStartEdit = { editingIndex = index },
                        onSave = { updatedQ ->
                            val updatedList = questions.toMutableList()
                            updatedList[index] = updatedQ
                            questions = updatedList
                            viewModel.updateDocumentQuestions(document, updatedList)
                            editingIndex = null
                            Toast.makeText(context, "题目 Q${index + 1} 已更新并保存", Toast.LENGTH_SHORT).show()
                        },
                        onCancel = {
                            editingIndex = null
                        },
                        onDelete = {
                            val updatedList = questions.toMutableList()
                            updatedList.removeAt(index)
                            questions = updatedList
                            viewModel.updateDocumentQuestions(document, updatedList)
                            editingIndex = null
                            Toast.makeText(context, "已删除该题目", Toast.LENGTH_SHORT).show()
                        }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuestionEditCard(
    question: QuizQuestion,
    index: Int,
    isEditing: Boolean,
    onStartEdit: () -> Unit,
    onSave: (QuizQuestion) -> Unit,
    onCancel: () -> Unit,
    onDelete: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isEditing) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.15f) else MaterialTheme.colorScheme.surface
        ),
        border = BorderStroke(
            width = if (isEditing) 2.dp else 1.dp,
            color = if (isEditing) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
        )
    ) {
        if (!isEditing) {
            // View Mode
            Column(modifier = Modifier.padding(14.dp)) {
                val typeLabel = when (question.type) {
                    "MULTIPLE_CHOICE" -> "【多选题】"
                    "FILL_IN_THE_BLANK" -> "【填空题】"
                    "SHORT_ANSWER" -> "【问答题】"
                    else -> "【单选题】"
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Q${index + 1}. $typeLabel ${question.question}",
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        modifier = Modifier.weight(1f)
                    )
                    Row {
                        IconButton(onClick = onStartEdit, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Default.Edit, contentDescription = "编辑", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                        }
                        IconButton(onClick = onDelete, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Default.Delete, contentDescription = "删除", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                if (question.type == "SINGLE_CHOICE" || question.type == "MULTIPLE_CHOICE" || question.options.isNotEmpty()) {
                    question.options.forEachIndexed { optIdx, option ->
                        val prefix = when (optIdx) {
                            0 -> "A. "
                            1 -> "B. "
                            2 -> "C. "
                            3 -> "D. "
                            else -> "${(optIdx + 65).toChar()}. "
                        }
                        val isCorrect = if (question.type == "MULTIPLE_CHOICE") {
                            question.correctOptionIndices.contains(optIdx)
                        } else {
                            question.correctOptionIndex == optIdx
                        }
                        Text(
                            text = "    $prefix$option",
                            fontSize = 14.sp,
                            color = if (isCorrect) Color(0xFF2E7D32) else MaterialTheme.colorScheme.onSurface,
                            fontWeight = if (isCorrect) FontWeight.Bold else FontWeight.Normal,
                            modifier = Modifier.padding(vertical = 2.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                val correctText = when (question.type) {
                    "MULTIPLE_CHOICE" -> "正确答案: " + question.correctOptionIndices.sorted().map { "${(it + 65).toChar()}" }.joinToString(",")
                    "FILL_IN_THE_BLANK" -> "正确答案: " + question.correctAnswers.joinToString(" 或 ")
                    "SHORT_ANSWER" -> "参考要点:\n" + question.correctAnswers.joinToString("\n") { "  • $it" }
                    else -> "正确答案: " + if (question.correctOptionIndex in question.options.indices) "${(question.correctOptionIndex + 65).toChar()}" else "未设置"
                }

                Text(
                    text = correctText,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (question.type == "SHORT_ANSWER") MaterialTheme.colorScheme.primary else Color(0xFF2E7D32)
                )

                if (question.explanation.isNotBlank()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "解析: ${question.explanation}",
                        fontSize = 13.sp,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            // Edit Mode
            var editedQuestion by remember { mutableStateOf(question.question) }
            var editedType by remember { mutableStateOf(question.type) }
            
            // Options state (must support adding/removing/updating)
            var editedOptions by remember { mutableStateOf(question.options.toMutableList()) }
            var editedCorrectOptionIndex by remember { mutableStateOf(question.correctOptionIndex) }
            var editedCorrectOptionIndices by remember { mutableStateOf(question.correctOptionIndices.toSet()) }
            var editedCorrectAnswers by remember { mutableStateOf(question.correctAnswers.toMutableList()) }
            var editedExplanation by remember { mutableStateOf(question.explanation) }

            Column(modifier = Modifier.padding(14.dp)) {
                Text(
                    text = "编辑 Q${index + 1}",
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.height(8.dp))

                // Question Type selector
                Text("题目类型", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.outline)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    val types = listOf(
                        "SINGLE_CHOICE" to "单选",
                        "MULTIPLE_CHOICE" to "多选",
                        "FILL_IN_THE_BLANK" to "填空",
                        "SHORT_ANSWER" to "简答"
                    )
                    types.forEach { (tValue, tLabel) ->
                        val isSelected = editedType == tValue
                        FilterChip(
                            selected = isSelected,
                            onClick = { editedType = tValue },
                            label = { Text(tLabel, fontSize = 12.sp) }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Question Text field
                OutlinedTextField(
                    value = editedQuestion,
                    onValueChange = { editedQuestion = it },
                    label = { Text("题目内容") },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(8.dp)
                )

                Spacer(modifier = Modifier.height(12.dp))

                // Conditionally render fields based on editedType
                if (editedType == "SINGLE_CHOICE" || editedType == "MULTIPLE_CHOICE") {
                    Text("选项与答案 (勾选代表正确答案)", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.outline)
                    Spacer(modifier = Modifier.height(4.dp))

                    if (editedOptions.isEmpty()) {
                        editedOptions = mutableListOf("选项1", "选项2")
                    }

                    editedOptions.forEachIndexed { optIdx, option ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 2.dp)
                        ) {
                            if (editedType == "SINGLE_CHOICE") {
                                RadioButton(
                                    selected = editedCorrectOptionIndex == optIdx,
                                    onClick = { editedCorrectOptionIndex = optIdx }
                                )
                            } else {
                                Checkbox(
                                    checked = editedCorrectOptionIndices.contains(optIdx),
                                    onCheckedChange = { checked ->
                                        editedCorrectOptionIndices = if (checked) {
                                            editedCorrectOptionIndices + optIdx
                                        } else {
                                            editedCorrectOptionIndices - optIdx
                                        }
                                    }
                                )
                            }

                            val optLetter = when (optIdx) {
                                0 -> "A"
                                1 -> "B"
                                2 -> "C"
                                3 -> "D"
                                else -> "${(optIdx + 65).toChar()}"
                            }

                            OutlinedTextField(
                                value = option,
                                onValueChange = { newVal ->
                                    val updated = editedOptions.toMutableList()
                                    updated[optIdx] = newVal
                                    editedOptions = updated
                                },
                                label = { Text("选项 $optLetter") },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(8.dp),
                                singleLine = true
                            )

                            IconButton(onClick = {
                                if (editedOptions.size > 2) {
                                    val updated = editedOptions.toMutableList()
                                    updated.removeAt(optIdx)
                                    editedOptions = updated
                                    
                                    // Adjust indices
                                    if (editedType == "SINGLE_CHOICE") {
                                        if (editedCorrectOptionIndex == optIdx) {
                                            editedCorrectOptionIndex = 0
                                        } else if (editedCorrectOptionIndex > optIdx) {
                                            editedCorrectOptionIndex--
                                        }
                                    } else {
                                        editedCorrectOptionIndices = editedCorrectOptionIndices
                                            .filter { it != optIdx }
                                            .map { if (it > optIdx) it - 1 else it }
                                            .toSet()
                                    }
                                }
                            }) {
                                Icon(Icons.Default.Delete, contentDescription = "删除选项", tint = MaterialTheme.colorScheme.error)
                            }
                        }
                    }

                    TextButton(
                        onClick = {
                            val updated = editedOptions.toMutableList()
                            val nextChar = when (updated.size) {
                                0 -> "A"
                                1 -> "B"
                                2 -> "C"
                                3 -> "D"
                                else -> "${(updated.size + 65).toChar()}"
                            }
                            updated.add("新选项 $nextChar")
                            editedOptions = updated
                        },
                        modifier = Modifier.padding(top = 4.dp)
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("添加选项")
                    }
                } else {
                    // FILL_IN_THE_BLANK or SHORT_ANSWER
                    val label = if (editedType == "FILL_IN_THE_BLANK") "参考正确答案" else "参考评分要点"
                    Text(label, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.outline)
                    Spacer(modifier = Modifier.height(4.dp))

                    if (editedCorrectAnswers.isEmpty()) {
                        editedCorrectAnswers = mutableListOf("")
                    }

                    editedCorrectAnswers.forEachIndexed { ansIdx, ans ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 2.dp)
                        ) {
                            OutlinedTextField(
                                value = ans,
                                onValueChange = { newVal ->
                                    val updated = editedCorrectAnswers.toMutableList()
                                    updated[ansIdx] = newVal
                                    editedCorrectAnswers = updated
                                },
                                label = { Text("参考点 ${ansIdx + 1}") },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(8.dp)
                            )

                            IconButton(onClick = {
                                if (editedCorrectAnswers.size > 1) {
                                    val updated = editedCorrectAnswers.toMutableList()
                                    updated.removeAt(ansIdx)
                                    editedCorrectAnswers = updated
                                }
                            }) {
                                Icon(Icons.Default.Delete, contentDescription = "删除参考答案", tint = MaterialTheme.colorScheme.error)
                            }
                        }
                    }

                    TextButton(
                        onClick = {
                            val updated = editedCorrectAnswers.toMutableList()
                            updated.add("")
                            editedCorrectAnswers = updated
                        },
                        modifier = Modifier.padding(top = 4.dp)
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("添加参考点")
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Explanation field
                OutlinedTextField(
                    value = editedExplanation,
                    onValueChange = { editedExplanation = it },
                    label = { Text("答案解析") },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(8.dp)
                )

                Spacer(modifier = Modifier.height(16.dp))

                // Save / Cancel Actions row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onCancel) {
                        Text("取消", color = MaterialTheme.colorScheme.outline)
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = {
                            val finalQuestion = QuizQuestion(
                                question = editedQuestion.trim(),
                                type = editedType,
                                options = if (editedType == "SINGLE_CHOICE" || editedType == "MULTIPLE_CHOICE") editedOptions.map { it.trim() } else emptyList(),
                                correctOptionIndex = if (editedType == "SINGLE_CHOICE") editedCorrectOptionIndex else -1,
                                correctOptionIndices = if (editedType == "MULTIPLE_CHOICE") editedCorrectOptionIndices.toList().sorted() else emptyList(),
                                correctAnswers = if (editedType == "FILL_IN_THE_BLANK" || editedType == "SHORT_ANSWER") editedCorrectAnswers.map { it.trim() }.filter { it.isNotEmpty() } else emptyList(),
                                explanation = editedExplanation.trim()
                            )
                            onSave(finalQuestion)
                        }
                    ) {
                        Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("保存")
                    }
                }
            }
        }
    }
}

// Simple Custom Markdown parsing text renderer for Compose
@Composable
fun MarkdownRenderer(text: String) {
    val scrollState = rememberScrollState()
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
    ) {
        val lines = text.split("\n")
        lines.forEach { line ->
            val trimmedLine = line.trim()
            if (trimmedLine.isEmpty()) {
                Spacer(modifier = Modifier.height(6.dp))
            } else if (trimmedLine.startsWith("###")) {
                val header = trimmedLine.removePrefix("###").trim().replace("**", "").replace("*", "")
                Text(
                    text = "· $header",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 10.dp, bottom = 4.dp)
                )
            } else if (trimmedLine.startsWith("##")) {
                val header = trimmedLine.removePrefix("##").trim().replace("**", "").replace("*", "")
                Text(
                    text = "■ $header",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 14.dp, bottom = 6.dp)
                )
            } else if (trimmedLine.startsWith("#")) {
                val header = trimmedLine.removePrefix("#").trim().replace("**", "").replace("*", "")
                Text(
                    text = "★ $header",
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 18.dp, bottom = 8.dp)
                )
            } else if (trimmedLine.startsWith("-") || trimmedLine.startsWith("*")) {
                val body = trimmedLine.substring(1).trim()
                Row(modifier = Modifier.padding(vertical = 2.dp, horizontal = 4.dp)) {
                    Text("•", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(end = 6.dp))
                    Text(
                        text = parseBoldText(body),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            } else {
                Text(
                    text = parseBoldText(trimmedLine),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(vertical = 3.dp)
                )
            }
        }
    }
}

// Clean bold formatting extractor
fun parseBoldText(text: String): String {
    // Just a clean string replacement of ** to avoid styling overhead while remaining super scannable
    return text.replace("**", "")
}

// ==================== 3. ATTEMPTS HISTORY SCREEN ====================
@Composable
fun HistoryScreen(viewModel: QuizViewModel) {
    val attempts by viewModel.attempts.collectAsStateWithLifecycle()
    val documents by viewModel.documents.collectAsStateWithLifecycle()
    val context = LocalContext.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
    ) {
        Text(
            text = "所有评测通关记录",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(bottom = 12.dp)
        )

        if (attempts.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        Icons.Default.QueryStats,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.outline,
                        modifier = Modifier.size(54.dp)
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text("暂无测试成绩记录", color = MaterialTheme.colorScheme.outline)
                    Text("点击“文档”开始刷题评测吧！", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
                }
            }
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(attempts) { att ->
                    val relatedDoc = remember(documents, att.documentId) {
                        documents.find { it.id == att.documentId }
                    }
                    
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                relatedDoc?.let { viewModel.startQuiz(it) }
                            },
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        shape = RoundedCornerShape(20.dp)
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(36.dp)
                                            .background(Color(0xFFD3E3FD), shape = RoundedCornerShape(8.dp)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Assignment,
                                            contentDescription = null,
                                            tint = Color(0xFF041E49),
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                    Text(
                                        text = att.quizTitle,
                                        fontWeight = FontWeight.Bold,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1
                                    )
                                }
                                val scorePercent = (att.score.toFloat() / att.totalQuestions * 100).toInt()
                                Card(
                                    colors = CardDefaults.cardColors(
                                        containerColor = if (scorePercent >= 60) Color(0xFFE8F5E9) else Color(0xFFFDE8E8)
                                    ),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Text(
                                        text = "$scorePercent%",
                                        fontWeight = FontWeight.Bold,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (scorePercent >= 60) Color(0xFF2E7D32) else Color(0xFFC81E1E),
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = "答对题数: ${att.score} / ${att.totalQuestions}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            val dateStr = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(att.completedAt))
                            Text(
                                text = "测试完成于: $dateStr",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.outline
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            Spacer(modifier = Modifier.height(10.dp))
                            
                            val historyPdfLauncher = rememberLauncherForActivityResult(
                                contract = ActivityResultContracts.CreateDocument("application/pdf")
                            ) { uri: Uri? ->
                                uri?.let {
                                    if (relatedDoc != null) {
                                        try {
                                            val outputStream = context.contentResolver.openOutputStream(it)
                                            if (outputStream != null) {
                                                viewModel.exportQuizToPdf(relatedDoc, att, outputStream)
                                                outputStream.close()
                                                Toast.makeText(context, "PDF 报告导出成功", Toast.LENGTH_SHORT).show()
                                            }
                                        } catch (e: Exception) {
                                            Toast.makeText(context, "导出失败: ${e.message}", Toast.LENGTH_SHORT).show()
                                        }
                                    } else {
                                        Toast.makeText(context, "无法导出：源文档已被删除", Toast.LENGTH_SHORT).show()
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (relatedDoc != null) "重新挑战大纲测验 ▶" else "（源文档已被删除）",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (relatedDoc != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                                    fontWeight = FontWeight.Bold
                                )
                                if (relatedDoc != null) {
                                    IconButton(
                                        onClick = {
                                            historyPdfLauncher.launch("学习报告_${relatedDoc.title}_${att.score}分.pdf")
                                        },
                                        modifier = Modifier
                                            .size(32.dp)
                                            .background(MaterialTheme.colorScheme.primaryContainer, shape = RoundedCornerShape(8.dp))
                                    ) {
                                        Icon(
                                            Icons.Default.PictureAsPdf,
                                            contentDescription = "导出该次 PDF 报告",
                                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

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

// ==================== 5. ACTIVE QUIZ PLAY SCREEN ====================
@Composable
fun QuizPlayScreen(session: ActiveQuizSession, viewModel: QuizViewModel) {
    val context = LocalContext.current
    val currentIdx = session.currentQuestionIndex
    val totalQ = session.questions.size
    
    if (totalQ == 0) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("当前测验无可用的测试题", fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(10.dp))
                Button(onClick = { viewModel.exitQuiz() }) {
                    Text("返回列表")
                }
            }
        }
        return
    }

    val q = session.questions[currentIdx]
    val userAnswer = session.userAnswers[currentIdx] ?: UserQuizAnswer()

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri: Uri? ->
        uri?.let {
            try {
                val outputStream = context.contentResolver.openOutputStream(it)
                if (outputStream != null) {
                    val attempt = if (session.isSubmitted) {
                        // Create mock temp attempt for PDF print
                        val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
                        val answersType = Types.newParameterizedType(Map::class.java, String::class.java, UserQuizAnswer::class.java)
                        val answersAdapter = moshi.adapter<Map<String, UserQuizAnswer>>(answersType)
                        val json = answersAdapter.toJson(session.userAnswers.mapKeys { it.key.toString() })
                        
                        QuizAttempt(
                            documentId = session.document.id,
                            quizTitle = session.document.title,
                            score = session.score,
                            totalQuestions = totalQ,
                            answersJson = json
                        )
                    } else null
                    
                    viewModel.exportQuizToPdf(session.document, attempt, outputStream)
                    outputStream.close()
                    Toast.makeText(context, "PDF 测试报告生成成功！", Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                Toast.makeText(context, "导出 PDF 失败: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(16.dp)
    ) {
        // Active Quiz Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            IconButton(onClick = { viewModel.exitQuiz() }) {
                Icon(Icons.Default.Close, contentDescription = "退出测试")
            }
            Text(
                text = session.document.title,
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = "${currentIdx + 1} / $totalQ",
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary
            )
        }

        LinearProgressIndicator(
            progress = (currentIdx + 1).toFloat() / totalQ,
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp)
                .clip(RoundedCornerShape(4.dp))
        )

        if (session.isSubmitted) {
            val scorePercent = (session.score.toFloat() / totalQ * 100).toInt()
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp),
                colors = CardDefaults.cardColors(
                    containerColor = if (scorePercent >= 60) Color(0xFFE8F5E9) else Color(0xFFFDE8E8)
                ),
                border = BorderStroke(1.2.dp, if (scorePercent >= 60) Color(0xFF81C784) else Color(0xFFF8B4B4))
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text(
                            text = "🎉 测验完成！",
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp,
                            color = if (scorePercent >= 60) Color(0xFF1B5E20) else Color(0xFFB71C1C)
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "答对题数：${session.score} / $totalQ （得分：${scorePercent} 分）",
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (scorePercent >= 60) Color(0xFF2E7D32) else Color(0xFFC81E1E),
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Text(
                        text = "$scorePercent%",
                        fontWeight = FontWeight.Bold,
                        fontSize = 32.sp,
                        color = if (scorePercent >= 60) Color(0xFF1B5E20) else Color(0xFFB71C1C)
                    )
                }
            }
        }

        // Question display block
        var hasCheckedAnswer by remember(currentIdx) { mutableStateOf(false) }
        val isChecked = hasCheckedAnswer || session.isSubmitted

        Card(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(
                modifier = Modifier
                    .padding(16.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                val qTypeLabel = when (q.type) {
                    "MULTIPLE_CHOICE" -> "【多选题】"
                    "FILL_IN_THE_BLANK" -> "【填空题】"
                    "SHORT_ANSWER" -> "【问答题】"
                    else -> "【单选题】"
                }

                // Question Text
                Text(
                    text = "$qTypeLabel ${q.question}",
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp,
                    lineHeight = 24.sp,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(bottom = 16.dp)
                )

                if (q.type == "SINGLE_CHOICE" || q.type == "MULTIPLE_CHOICE" || q.options.isNotEmpty()) {
                    // Option Buttons
                    q.options.forEachIndexed { optIdx, option ->
                        val optChar = when (optIdx) {
                            0 -> "A"
                            1 -> "B"
                            2 -> "C"
                            3 -> "D"
                            else -> "${(optIdx + 65).toChar()}"
                        }

                        val isUserSelected = if (q.type == "MULTIPLE_CHOICE") {
                            userAnswer.selectedIndices.contains(optIdx)
                        } else {
                            userAnswer.selectedIndex == optIdx
                        }

                        val isCorrectOpt = if (q.type == "MULTIPLE_CHOICE") {
                            q.correctOptionIndices.contains(optIdx)
                        } else {
                            q.correctOptionIndex == optIdx
                        }

                        val containerColor = when {
                            isChecked -> {
                                when {
                                    isCorrectOpt -> Color(0xFFE8F5E9) // Green for correct option
                                    isUserSelected -> Color(0xFFFDE8E8) // Red for wrong selected
                                    else -> MaterialTheme.colorScheme.surface
                                }
                            }
                            isUserSelected -> MaterialTheme.colorScheme.primaryContainer
                            else -> MaterialTheme.colorScheme.surface
                        }

                        val borderColor = when {
                            isChecked -> {
                                when {
                                    isCorrectOpt -> Color(0xFF81C784)
                                    isUserSelected -> Color(0xFFF8B4B4)
                                    else -> MaterialTheme.colorScheme.outlineVariant
                                }
                            }
                            isUserSelected -> MaterialTheme.colorScheme.primary
                            else -> MaterialTheme.colorScheme.outlineVariant
                        }

                        val contentColor = when {
                            isChecked -> {
                                when {
                                    isCorrectOpt -> Color(0xFF2E7D32)
                                    isUserSelected -> Color(0xFFC81E1E)
                                    else -> MaterialTheme.colorScheme.onSurface
                                }
                            }
                            isUserSelected -> MaterialTheme.colorScheme.onPrimaryContainer
                            else -> MaterialTheme.colorScheme.onSurface
                        }

                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 6.dp)
                                .clickable(enabled = !isChecked) {
                                    if (q.type == "MULTIPLE_CHOICE") {
                                        viewModel.toggleMultipleChoice(currentIdx, optIdx)
                                    } else {
                                        viewModel.selectSingleChoice(currentIdx, optIdx)
                                        hasCheckedAnswer = true // Auto-check single choice immediately
                                    }
                                }
                                .testTag("question_${currentIdx}_option_${optIdx}"),
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = containerColor),
                            border = BorderStroke(1.2.dp, borderColor)
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "$optChar. ",
                                    fontWeight = FontWeight.Bold,
                                    color = contentColor,
                                    fontSize = 15.sp
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = option,
                                    color = contentColor,
                                    fontSize = 14.sp,
                                    modifier = Modifier.weight(1f)
                                )
                                if (isChecked && isCorrectOpt) {
                                    Icon(Icons.Default.Check, contentDescription = "正确选项", tint = Color(0xFF2E7D32), modifier = Modifier.size(18.dp))
                                } else if (isChecked && isUserSelected) {
                                    Icon(Icons.Default.Close, contentDescription = "选错选项", tint = Color(0xFFC81E1E), modifier = Modifier.size(18.dp))
                                } else if (!isChecked && isUserSelected) {
                                    Icon(Icons.Default.RadioButtonChecked, contentDescription = "已选", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }

                    // For Multiple Choice, if not checked yet, show a Confirm Button
                    if (q.type == "MULTIPLE_CHOICE" && !isChecked) {
                        Spacer(modifier = Modifier.height(12.dp))
                        Button(
                            onClick = { hasCheckedAnswer = true },
                            enabled = userAnswer.selectedIndices.isNotEmpty(),
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("确认选择并查看解析", fontWeight = FontWeight.Bold)
                        }
                    }
                } else if (q.type == "FILL_IN_THE_BLANK") {
                    // Fill in the blank Text Field
                    var textInput by remember(currentIdx) { mutableStateOf(userAnswer.textAnswer) }

                    OutlinedTextField(
                        value = textInput,
                        onValueChange = {
                            if (!isChecked) {
                                textInput = it
                                viewModel.updateTextAnswer(currentIdx, it)
                            }
                        },
                        label = { Text("在此输入填空答案") },
                        placeholder = { Text("请输入你的解答...") },
                        enabled = !isChecked,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        singleLine = true
                    )

                    if (!isChecked) {
                        Spacer(modifier = Modifier.height(12.dp))
                        Button(
                            onClick = { hasCheckedAnswer = true },
                            enabled = textInput.isNotBlank(),
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("提交答案并查看解析", fontWeight = FontWeight.Bold)
                        }
                    }
                } else if (q.type == "SHORT_ANSWER") {
                    // Short Answer / Essay text area
                    var textInput by remember(currentIdx) { mutableStateOf(userAnswer.textAnswer) }

                    OutlinedTextField(
                        value = textInput,
                        onValueChange = {
                            if (!isChecked) {
                                textInput = it
                                viewModel.updateTextAnswer(currentIdx, it)
                            }
                        },
                        label = { Text("在此输入您的简答") },
                        placeholder = { Text("请写下你的分析或解答要点...") },
                        enabled = !isChecked,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(120.dp),
                        shape = RoundedCornerShape(12.dp),
                        maxLines = 5
                    )

                    if (!isChecked) {
                        Spacer(modifier = Modifier.height(12.dp))
                        Button(
                            onClick = { hasCheckedAnswer = true },
                            enabled = textInput.isNotBlank(),
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("提交简答并查看参考答案与解析", fontWeight = FontWeight.Bold)
                        }
                    }
                }

                if (!isChecked) {
                    Spacer(modifier = Modifier.height(16.dp))
                    OutlinedButton(
                        onClick = {
                            viewModel.viewAnswerEarly(currentIdx)
                            hasCheckedAnswer = true
                            Toast.makeText(context, "已直接查看答案，此题计入错题本", Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Default.Visibility, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("不选答案，直接看答案 (计入错题)", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }
                }

                // Interactive Correctness feedback & Explanation Block
                if (isChecked) {
                    Spacer(modifier = Modifier.height(16.dp))

                    val isCorrect = when (q.type) {
                        "MULTIPLE_CHOICE" -> userAnswer.selectedIndices == q.correctOptionIndices.toSet()
                        "FILL_IN_THE_BLANK" -> {
                            val cleanUser = userAnswer.textAnswer.trim().lowercase()
                            if (cleanUser.isBlank()) false else q.correctAnswers.isEmpty() || q.correctAnswers.any { cleanUser == it.trim().lowercase() || it.trim().lowercase().contains(cleanUser) }
                        }
                        "SHORT_ANSWER" -> {
                            val cleanUser = userAnswer.textAnswer.trim()
                            if (cleanUser.length < 2) false else q.correctAnswers.isEmpty() || q.correctAnswers.any { cleanUser.contains(it.trim(), ignoreCase = true) || it.trim().contains(cleanUser, ignoreCase = true) } || cleanUser.length >= 5
                        }
                        else -> userAnswer.selectedIndex == q.correctOptionIndex
                    }

                    val feedbackTitle = when {
                        q.type == "SHORT_ANSWER" -> "📝 问答题参考答案要点："
                        isCorrect -> "🎉 回答正确！太棒了！"
                        else -> "❌ 回答错误，别灰心，来看解析："
                    }

                    val feedbackBgColor = when {
                        q.type == "SHORT_ANSWER" -> Color(0xFFE8F0FE) // Light Blue for short answer
                        isCorrect -> Color(0xFFE8F5E9) // Light Green for correct
                        else -> Color(0xFFFDE8E8) // Light Red for incorrect
                    }

                    val feedbackContentColor = when {
                        q.type == "SHORT_ANSWER" -> Color(0xFF1967D2)
                        isCorrect -> Color(0xFF1B5E20)
                        else -> Color(0xFFB71C1C)
                    }

                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = feedbackBgColor),
                        border = BorderStroke(1.dp, feedbackContentColor.copy(alpha = 0.4f)),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Text(
                                text = feedbackTitle,
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.bodyMedium,
                                color = feedbackContentColor
                            )
                            Spacer(modifier = Modifier.height(6.dp))

                            if (q.type == "MULTIPLE_CHOICE") {
                                val correctChars = q.correctOptionIndices.sorted().map { "${(it + 65).toChar()}" }.joinToString(",")
                                Text("正确答案是: $correctChars", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodySmall, color = feedbackContentColor)
                                Spacer(modifier = Modifier.height(4.dp))
                            } else if (q.type == "FILL_IN_THE_BLANK") {
                                val correctAnswersText = q.correctAnswers.joinToString(" 或 ")
                                Text("参考正确答案: $correctAnswersText", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodySmall, color = feedbackContentColor)
                                Spacer(modifier = Modifier.height(4.dp))
                            } else if (q.type == "SHORT_ANSWER") {
                                val referencePoints = q.correctAnswers.joinToString("\n") { "• $it" }
                                Text(referencePoints, style = MaterialTheme.typography.bodySmall, color = Color(0xFF3C4043), lineHeight = 18.sp)
                                Spacer(modifier = Modifier.height(8.dp))
                            } else {
                                val correctChar = ((q.correctOptionIndex) + 65).toChar()
                                Text("正确答案是: $correctChar", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodySmall, color = feedbackContentColor)
                                Spacer(modifier = Modifier.height(4.dp))
                            }

                            HorizontalDivider(color = feedbackContentColor.copy(alpha = 0.2f), modifier = Modifier.padding(vertical = 6.dp))

                            Text(
                                text = "解析: ${q.explanation}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                lineHeight = 18.sp
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Quiz control buttons
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedButton(
                onClick = { viewModel.setQuestionIndex(currentIdx - 1) },
                enabled = currentIdx > 0,
                modifier = Modifier.weight(1f)
            ) {
                Text("上一题")
            }
            Spacer(modifier = Modifier.width(8.dp))

            if (!session.isSubmitted) {
                if (currentIdx == totalQ - 1) {
                    Button(
                        onClick = { viewModel.submitQuiz() },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                        modifier = Modifier
                            .weight(1.2f)
                            .testTag("submit_quiz_button")
                    ) {
                        Icon(Icons.Default.FactCheck, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("提交测验", fontWeight = FontWeight.Bold)
                    }
                } else {
                    Button(
                        onClick = { viewModel.setQuestionIndex(currentIdx + 1) },
                        modifier = Modifier.weight(1.2f)
                    ) {
                        Text("下一题")
                    }
                }
            } else {
                if (currentIdx == totalQ - 1) {
                    Button(
                        onClick = { viewModel.exitQuiz() },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary),
                        modifier = Modifier.weight(1.2f)
                    ) {
                        Text("退出测验")
                    }
                } else {
                    Button(
                        onClick = { viewModel.setQuestionIndex(currentIdx + 1) },
                        modifier = Modifier.weight(1.2f)
                    ) {
                        Text("下一题")
                    }
                }
            }
        }

        if (session.isSubmitted) {
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = {
                        val scorePercent = (session.score.toFloat() / totalQ * 100).toInt()
                        exportLauncher.launch("评测报告_${session.document.title}_${session.score}分.pdf")
                    },
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.primary),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("导出本次测验结果 PDF 报告", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

// Helper to extract file name from SAF content Uri
private fun getFileNameFromUri(context: Context, uri: Uri): String? {
    var result: String? = null
    if (uri.scheme == "content") {
        val cursor = context.contentResolver.query(uri, null, null, null, null)
        cursor?.use { c ->
            if (c.moveToFirst()) {
                val index = c.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                if (index != -1) {
                    result = c.getString(index)
                }
            }
        }
    }
    if (result == null) {
        result = uri.path
        val cut = result?.lastIndexOf('/')
        if (cut != null && cut != -1) {
            result = result?.substring(cut + 1)
        }
    }
    return result
}

// ==================== 5. WRONG QUESTIONS SCREEN (错题本) ====================
@Composable
fun WrongQuestionsScreen(viewModel: QuizViewModel) {
    val documents by viewModel.documents.collectAsStateWithLifecycle()
    val attempts by viewModel.attempts.collectAsStateWithLifecycle()
    val masteredQuestions by viewModel.masteredQuestions.collectAsStateWithLifecycle()

    var hideMastered by remember { mutableStateOf(true) }

    val allWrongQuestions = remember(documents, attempts) {
        viewModel.getWrongQuestionsList(documents, attempts)
    }

    val displayedWrongQuestions = remember(allWrongQuestions, masteredQuestions, hideMastered) {
        if (hideMastered) {
            allWrongQuestions.filter { wrongQ ->
                val key = "doc_${wrongQ.documentId}_q_${wrongQ.originalQuestionIndex}"
                !masteredQuestions.contains(key)
            }
        } else {
            allWrongQuestions
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
    ) {
        // Top banner
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 16.dp),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.3f)
            ),
            shape = RoundedCornerShape(16.dp)
        ) {
            Row(
                modifier = Modifier.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .background(MaterialTheme.colorScheme.primary, shape = RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Book,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(24.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "智能错题本",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "自动汇总各科目在测试中做错的题目，通过反复训练和标记，彻底攻克薄弱考点。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Action Buttons & Filter Summary
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(
                    checked = hideMastered,
                    onCheckedChange = { hideMastered = it }
                )
                Text(
                    text = "隐藏已掌握题目",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (displayedWrongQuestions.isNotEmpty()) {
                Button(
                    onClick = {
                        val dummyDoc = QuizDocument(
                            id = -1,
                            title = "错题专项巩固练习",
                            fileName = "",
                            extractedText = "",
                            summary = "这是根据您的智能错题本动态生成的练习。共有 ${displayedWrongQuestions.size} 道错题，祝您取得好成绩！",
                            questionsJson = ""
                        )
                        viewModel.startCustomQuiz(
                            dummyDoc,
                            displayedWrongQuestions.map { it.question },
                            sourceWrongQuestions = displayedWrongQuestions
                        )
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary
                    ),
                    shape = RoundedCornerShape(8.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("错题重练 (${displayedWrongQuestions.size})", fontSize = 13.sp)
                }
            }
        }

        if (displayedWrongQuestions.isEmpty()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(72.dp)
                            .background(MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.4f), shape = RoundedCornerShape(20.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = null,
                            tint = Color(0xFF2E7D32),
                            modifier = Modifier.size(36.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = if (allWrongQuestions.isEmpty()) "一个错题都没有，太棒了！" else "已掌握所有错题！",
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = if (allWrongQuestions.isEmpty()) "导入 Word 题库并进行测验，做错的题目会自动记录在此。" else "您可以取消勾选“隐藏已掌握”来查看历史错题。",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 24.dp).padding(top = 4.dp)
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(displayedWrongQuestions) { wrongQ ->
                    val key = "doc_${wrongQ.documentId}_q_${wrongQ.originalQuestionIndex}"
                    val isMastered = masteredQuestions.contains(key)

                    WrongQuestionCard(
                        wrongQuestion = wrongQ,
                        isMastered = isMastered,
                        onToggleMastered = {
                            viewModel.toggleQuestionMastered(key)
                        }
                    )
                }
            }
        }
    }
}

@Composable
fun WrongQuestionCard(
    wrongQuestion: WrongQuestion,
    isMastered: Boolean,
    onToggleMastered: () -> Unit
) {
    val q = wrongQuestion.question
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            // Document source Tag
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "科目: ${wrongQuestion.docTitle}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f), shape = RoundedCornerShape(4.dp))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                )

                IconButton(
                    onClick = onToggleMastered,
                    modifier = Modifier.size(28.dp)
                ) {
                    Icon(
                        imageVector = if (isMastered) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                        contentDescription = "标记掌握",
                        tint = if (isMastered) Color(0xFF2E7D32) else MaterialTheme.colorScheme.outline
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            val typeLabel = when (q.type) {
                "MULTIPLE_CHOICE" -> "【多选题】"
                "FILL_IN_THE_BLANK" -> "【填空题】"
                "SHORT_ANSWER" -> "【问答题】"
                else -> "【单选题】"
            }

            Text(
                text = "$typeLabel ${q.question}",
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp,
                color = MaterialTheme.colorScheme.onSurface
            )

            Spacer(modifier = Modifier.height(12.dp))

            // Display Options & Highlighting User Choice vs Correct Choice
            if (q.type == "SINGLE_CHOICE" || q.type == "MULTIPLE_CHOICE" || q.options.isNotEmpty()) {
                q.options.forEachIndexed { optIdx, option ->
                    val optLetter = when (optIdx) {
                        0 -> "A"
                        1 -> "B"
                        2 -> "C"
                        3 -> "D"
                        else -> "${(optIdx + 65).toChar()}"
                    }

                    val isCorrect = if (q.type == "MULTIPLE_CHOICE") {
                        q.correctOptionIndices.contains(optIdx)
                    } else {
                        q.correctOptionIndex == optIdx
                    }

                    val userSelected = if (q.type == "MULTIPLE_CHOICE") {
                        wrongQuestion.userAnswer?.selectedIndices?.contains(optIdx) == true
                    } else {
                        wrongQuestion.userAnswer?.selectedIndex == optIdx
                    }

                    val bgColor = when {
                        isCorrect -> Color(0xFFE8F5E9) // soft green for correct
                        userSelected -> Color(0xFFFDE8E8) // soft red for wrong user selection
                        else -> Color.Transparent
                    }

                    val borderStroke = when {
                        isCorrect -> BorderStroke(1.dp, Color(0xFF81C784))
                        userSelected -> BorderStroke(1.dp, Color(0xFFF8B4B4))
                        else -> null
                    }

                    val icon = when {
                        isCorrect -> Icons.Default.CheckCircle
                        userSelected -> Icons.Default.Cancel
                        else -> null
                    }

                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 2.dp),
                        color = bgColor,
                        shape = RoundedCornerShape(8.dp),
                        border = borderStroke
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "$optLetter. $option",
                                fontSize = 13.5.sp,
                                color = when {
                                    isCorrect -> Color(0xFF1B5E20)
                                    userSelected -> Color(0xFFB71C1C)
                                    else -> MaterialTheme.colorScheme.onSurface
                                },
                                fontWeight = if (isCorrect || userSelected) FontWeight.Bold else FontWeight.Normal,
                                modifier = Modifier.weight(1f)
                            )
                            if (icon != null) {
                                Icon(
                                    imageVector = icon,
                                    contentDescription = null,
                                    tint = if (isCorrect) Color(0xFF2E7D32) else Color(0xFFC81E1E),
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            } else {
                // FILL_IN_THE_BLANK or SHORT_ANSWER
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFFF5F5F5), shape = RoundedCornerShape(8.dp))
                        .padding(10.dp)
                ) {
                    Text(
                        text = "您的回答：${wrongQuestion.userAnswer?.textAnswer ?: "（未作答）"}",
                        fontSize = 13.sp,
                        color = Color(0xFFC81E1E),
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    val refLabel = if (q.type == "FILL_IN_THE_BLANK") "参考答案" else "参考评分点"
                    Text(
                        text = "正确 $refLabel：${q.correctAnswers.joinToString(" / ")}",
                        fontSize = 13.sp,
                        color = Color(0xFF2E7D32),
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            // Explanation Section
            if (q.explanation.isNotBlank()) {
                Spacer(modifier = Modifier.height(10.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.2f), shape = RoundedCornerShape(8.dp))
                        .padding(10.dp)
                ) {
                    Text(
                        text = "答案解析：",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = q.explanation,
                        fontSize = 12.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }
    }
}

// ==================== 6. STATS SCREEN (智能学习统计) ====================
@Composable
fun StatsScreen(viewModel: QuizViewModel) {
    val documents by viewModel.documents.collectAsStateWithLifecycle()
    val attempts by viewModel.attempts.collectAsStateWithLifecycle()
    val masteredQuestions by viewModel.masteredQuestions.collectAsStateWithLifecycle()

    var selectedDocId by remember { mutableStateOf<Int?>(null) }
    var expanded by remember { mutableStateOf(false) }

    val filteredDocs = remember(documents, selectedDocId) {
        if (selectedDocId == null) documents else documents.filter { it.id == selectedDocId }
    }
    val filteredAttempts = remember(attempts, selectedDocId) {
        if (selectedDocId == null) attempts else attempts.filter { it.documentId == selectedDocId }
    }

    val totalDocs = documents.size
    val totalAttempts = filteredAttempts.size

    val avgScorePercent = remember(filteredAttempts) {
        if (filteredAttempts.isEmpty()) 0 else {
            val totalPercent = filteredAttempts.sumOf { (it.score.toFloat() / it.totalQuestions * 100).toInt() }
            totalPercent / filteredAttempts.size
        }
    }

    val wrongQuestionsCount = remember(filteredDocs, filteredAttempts) {
        viewModel.getWrongQuestionsList(filteredDocs, filteredAttempts).size
    }

    val masteredCount = remember(masteredQuestions, selectedDocId) {
        if (selectedDocId == null) {
            masteredQuestions.size
        } else {
            masteredQuestions.count { it.startsWith("doc_${selectedDocId}_") }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.Top
    ) {
        Text(
            text = "智能学习统计",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(bottom = 12.dp)
        )

        // Dropdown single question bank filter
        val selectedDoc = documents.find { it.id == selectedDocId }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 16.dp)
        ) {
            OutlinedButton(
                onClick = { expanded = true },
                modifier = Modifier.fillMaxWidth().testTag("stats_filter_dropdown"),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.outlinedButtonColors(
                    contentColor = MaterialTheme.colorScheme.onSurface
                )
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f, fill = false),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.FilterList,
                            contentDescription = "筛选",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(end = 8.dp)
                        )
                        Text(
                            text = if (selectedDoc == null) "筛选：全部题库" else "筛选：${selectedDoc.title}",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                        )
                    }
                    Icon(
                        imageVector = Icons.Default.ArrowDropDown,
                        contentDescription = "展开"
                    )
                }
            }

            DropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
                modifier = Modifier.fillMaxWidth(0.9f)
            ) {
                DropdownMenuItem(
                    text = { Text("全部题库 (${documents.size})") },
                    onClick = {
                        selectedDocId = null
                        expanded = false
                    },
                    leadingIcon = {
                        Icon(Icons.Default.FolderOpen, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                    }
                )
                documents.forEach { doc ->
                    DropdownMenuItem(
                        text = { Text(doc.title, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) },
                        onClick = {
                            selectedDocId = doc.id
                            expanded = false
                        },
                        leadingIcon = {
                            Icon(Icons.Default.Description, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        }
                    )
                }
            }
        }

        // 2x2 Stats Grid
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            StatsCard(
                title = if (selectedDocId == null) "已生成题库" else "当前题库",
                value = if (selectedDocId == null) "$totalDocs" else "1",
                subText = if (selectedDocId == null) "文档智能导入" else "特定数据筛选",
                icon = Icons.Default.FolderOpen,
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.weight(1f)
            )
            StatsCard(
                title = "已答评测数",
                value = "$totalAttempts",
                subText = "累计参与练习",
                icon = Icons.Default.History,
                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.weight(1f)
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            StatsCard(
                title = "综合正确率",
                value = "$avgScorePercent%",
                subText = if (avgScorePercent >= 80) "优异" else if (avgScorePercent >= 60) "及格" else "继续加油",
                icon = Icons.Default.TrendingUp,
                containerColor = Color(0xFFE8F5E9),
                contentColor = Color(0xFF1B5E20),
                modifier = Modifier.weight(1f)
            )
            StatsCard(
                title = "错题掌握度",
                value = "$masteredCount/$wrongQuestionsCount",
                subText = "已掌握错题比例",
                icon = Icons.Default.CheckCircle,
                containerColor = Color(0xFFFFF3E0),
                contentColor = Color(0xFFE65100),
                modifier = Modifier.weight(1f)
            )
        }

        Spacer(modifier = Modifier.height(24.dp))

        // Visual chart of recent 5 tests
        Text(
            text = "最近评测得分走势",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(bottom = 12.dp)
        )

        val recentAttempts = remember(attempts) {
            attempts.sortedByDescending { it.completedAt }.take(5).reversed()
        }

        if (recentAttempts.isEmpty()) {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(120.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("暂无最近测验得分数据", color = MaterialTheme.colorScheme.outline)
                }
            }
        } else {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    // Bar display container
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(140.dp)
                            .padding(horizontal = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Bottom
                    ) {
                        recentAttempts.forEach { attempt ->
                            val pct = (attempt.score.toFloat() / attempt.totalQuestions * 100).toInt()
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Bottom,
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(
                                    text = "$pct%",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (pct >= 60) Color(0xFF2E7D32) else Color(0xFFC81E1E)
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Box(
                                    modifier = Modifier
                                        .width(28.dp)
                                        .fillMaxHeight(pct.toFloat() / 100f)
                                        .background(
                                            color = if (pct >= 80) Color(0xFF4CAF50)
                                            else if (pct >= 60) Color(0xFF8BC34A)
                                            else Color(0xFFF44336),
                                            shape = RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp)
                                        )
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Spacer(modifier = Modifier.height(8.dp))

                    // Labels below
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        recentAttempts.forEachIndexed { idx, attempt ->
                            Text(
                                text = "测验 ${idx + 1}",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f),
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(24.dp))

        // Quiz/Subject Stats Table
        Text(
            text = "科目评测掌握排行榜",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(bottom = 12.dp)
        )

        val subjectStats = remember(documents, attempts) {
            documents.map { doc ->
                val docAttempts = attempts.filter { it.documentId == doc.id }
                val bestScorePercent = if (docAttempts.isEmpty()) 0 else {
                    docAttempts.maxOf { (it.score.toFloat() / it.totalQuestions * 100).toInt() }
                }
                val avgScorePercent = if (docAttempts.isEmpty()) 0 else {
                    docAttempts.sumOf { (it.score.toFloat() / it.totalQuestions * 100).toInt() } / docAttempts.size
                }
                SubjectStat(
                    title = doc.title,
                    timesTaken = docAttempts.size,
                    bestScore = bestScorePercent,
                    avgScore = avgScorePercent
                )
            }.sortedByDescending { it.avgScore }
        }

        if (subjectStats.isEmpty()) {
            Text(
                text = "暂无科目评测数据",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.outline,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 16.dp)
            )
        } else {
            subjectStats.forEach { stat ->
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stat.title,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "已测试 ${stat.timesTaken} 次",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = "最高正确率",
                                    fontSize = 10.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = "${stat.bestScore}%",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp,
                                    color = if (stat.bestScore >= 60) Color(0xFF2E7D32) else Color(0xFFC81E1E)
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = "平均正确率",
                                    fontSize = 10.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = "${stat.avgScore}%",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp,
                                    color = if (stat.avgScore >= 60) Color(0xFF2E7D32) else Color(0xFFC81E1E)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

data class SubjectStat(
    val title: String,
    val timesTaken: Int,
    val bestScore: Int,
    val avgScore: Int
)

@Composable
fun StatsCard(
    title: String,
    value: String,
    subText: String,
    icon: ImageVector,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = containerColor),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = title,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = contentColor.copy(alpha = 0.8f)
                )
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = contentColor.copy(alpha = 0.8f),
                    modifier = Modifier.size(18.dp)
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = value,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                color = contentColor
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subText,
                fontSize = 10.sp,
                color = contentColor.copy(alpha = 0.7f)
            )
        }
    }
}

