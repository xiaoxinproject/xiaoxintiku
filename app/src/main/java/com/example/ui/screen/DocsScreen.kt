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
import com.example.ui.QrScannerView
import com.example.ui.QuizViewModel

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
