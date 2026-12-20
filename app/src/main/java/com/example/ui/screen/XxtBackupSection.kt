package com.example.ui.screen

import android.content.Context
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.importer.XxtArchive
import com.example.importer.XxtMerger
import com.example.ui.QuizViewModel
import com.example.ui.components.GlassCard
import com.example.ui.components.PillButton
import com.example.ui.components.PillButtonStyle
import com.example.ui.theme.AppTheme
import com.example.ui.theme.Spacing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * D1：`.xxt` 自定义格式的全量备份 / 恢复。
 *
 * - 导出：把全部题库、作答记录、已掌握题键打包为一个 `.xxt`（ZIP 内含 manifest.json + data.json）
 * - 导入：选择 `.xxt` 文件，增量合并（不覆盖同名题库），与「导入」页共用同一套合并逻辑
 */
@Composable
fun XxtBackupSection(viewModel: QuizViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val docs by viewModel.documents.collectAsStateWithLifecycle()
    val attempts by viewModel.attempts.collectAsStateWithLifecycle()
    val mastered by viewModel.masteredQuestions.collectAsStateWithLifecycle()
    val mergeMessage by viewModel.aiTaskMessage.collectAsStateWithLifecycle()
    var showBluetoothTransfer by remember { mutableStateOf(false) }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            try {
                val totalQ = docs.sumOf { viewModel.parseQuestions(it.questionsJson).size }
                val bytes = withContext(Dispatchers.IO) {
                    val images = collectImages(context)
                    XxtMerger.buildBackup(docs, attempts, mastered, images)
                }
                val written = withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.use {
                        it.write(bytes)
                        true
                    } ?: false
                }
                if (written) {
                    Toast.makeText(
                        context,
                        "已导出 ${docs.size} 个题库（$totalQ 题）",
                        Toast.LENGTH_SHORT
                    ).show()
                } else {
                    Toast.makeText(context, "导出失败：无法写入目标文件", Toast.LENGTH_LONG).show()
                }
            } catch (e: Exception) {
                Toast.makeText(context, "导出失败: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            try {
                val bytes = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        ?: throw IllegalArgumentException("无法读取所选文件")
                }
                viewModel.importXxtBytes(bytes)
            } catch (e: Exception) {
                Toast.makeText(context, "导入失败: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    GlassCard(contentPadding = Spacing.md) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = Spacing.xs),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    Icons.Default.Info,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(Spacing.xxs))
                Text(
                    text = "使用自定义 .xxt 格式打包题库、作答记录与配图；导入为增量合并，不覆盖已有题库",
                    style = MaterialTheme.typography.labelSmall,
                    color = AppTheme.colors.secondaryLabel
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                PillButton(
                    text = "导出备份 (.xxt)",
                    icon = Icons.Default.FileDownload,
                    style = PillButtonStyle.Primary,
                    enabled = docs.isNotEmpty(),
                    onClick = {
                        exportLauncher.launch("xiaoxintiku_backup_${System.currentTimeMillis() / 1000}.${XxtArchive.EXTENSION}")
                    },
                    modifier = Modifier.weight(1f)
                )
                PillButton(
                    text = "导入备份 (.xxt)",
                    icon = Icons.Default.FileUpload,
                    style = PillButtonStyle.Tinted,
                    onClick = {
                        importLauncher.launch(arrayOf("*/*"))
                    },
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(Spacing.xxs))
            Text(
                text = "当前本地：${docs.size} 个题库 · ${attempts.size} 条记录 · ${mastered.size} 条掌握标记",
                style = MaterialTheme.typography.labelSmall,
                color = AppTheme.colors.tertiaryLabel
            )
            Spacer(Modifier.height(Spacing.xs))
            PillButton(
                text = "蓝牙传输题库 (.xxt)",
                icon = Icons.Default.Bluetooth,
                style = PillButtonStyle.Tinted,
                onClick = { showBluetoothTransfer = true },
                modifier = Modifier.fillMaxWidth()
            )
            Text(
                text = "发送方选一台已配对设备发送，接收方点「开始等待接收」；全程在应用内完成，不跳转系统蓝牙设置，双方都能看到实时进度。",
                style = MaterialTheme.typography.labelSmall,
                color = AppTheme.colors.secondaryLabel
            )
            if (mergeMessage.isNotBlank()) {
                Spacer(Modifier.height(Spacing.xxs))
                Text(
                    text = mergeMessage,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
    }

    if (showBluetoothTransfer) {
        BluetoothTransferDialog(
            initialSendBytes = null,
            onDismiss = { showBluetoothTransfer = false },
            onReceivedXxt = { bytes -> viewModel.importXxtBytes(bytes) },
        )
    }
}

/** 收集本地题目配图（限制单个文件不超过 3MB，避免备份过大）。 */
private fun collectImages(context: Context): Map<String, ByteArray> {
    val dir = File(context.filesDir, "question_images")
    if (!dir.isDirectory) return emptyMap()
    val result = LinkedHashMap<String, ByteArray>()
    dir.listFiles()?.forEach { file ->
        if (file.isFile && file.length() in 1..(3L * 1024 * 1024)) {
            runCatching { result[file.name] = file.readBytes() }
        }
    }
    return result
}
