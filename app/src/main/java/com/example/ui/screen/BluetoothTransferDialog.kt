package com.example.ui.screen

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Send
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.transfer.BluetoothXxtTransfer
import com.example.ui.theme.AppTheme
import com.example.ui.theme.Radius
import com.example.ui.theme.Spacing
import kotlinx.coroutines.launch

private enum class BtMode(val label: String) {
    RECEIVE("接收题库"),
    SEND("发送题库"),
}

/**
 * 应用内蓝牙传输弹窗（`.xxt` 题库包点对点传输）。
 *
 * 全流程在应用内完成，不跳转系统蓝牙设置 / 分享面板：
 * - 接收方：点「开始等待接收」→ 本机作为蓝牙服务端监听 → 收到数据后直接回调 [onReceivedXxt] 合并入库
 * - 发送方：传入 [initialSendBytes]，选择一台已配对设备发送，双方界面都能看到实时进度
 */
@Composable
fun BluetoothTransferDialog(
    initialSendBytes: ByteArray? = null,
    initialSendTitle: String = "",
    onDismiss: () -> Unit,
    onReceivedXxt: (ByteArray) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var mode by remember { mutableStateOf(if (initialSendBytes != null) BtMode.SEND else BtMode.RECEIVE) }
    var permissionsGranted by remember { mutableStateOf(BluetoothXxtTransfer.hasPermissions(context)) }
    var btEnabled by remember { mutableStateOf(BluetoothXxtTransfer.isEnabled(context)) }
    var devices by remember { mutableStateOf<List<BluetoothDevice>>(emptyList()) }
    var status by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var progress by remember { mutableStateOf<BluetoothXxtTransfer.Progress?>(null) }
    var running by remember { mutableStateOf(false) }
    var waiting by remember { mutableStateOf(false) }
    var receivedDone by remember { mutableStateOf(false) }
    var userCancelled by remember { mutableStateOf(false) }

    val permissionsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        permissionsGranted = BluetoothXxtTransfer.hasPermissions(context)
        btEnabled = BluetoothXxtTransfer.isEnabled(context)
        devices = if (permissionsGranted) BluetoothXxtTransfer.bondedDevices(context) else emptyList()
    }

    // 用户从系统「开启蓝牙」对话框返回后，刷新本页状态（不跳转系统设置页）
    val enableBtLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        btEnabled = BluetoothXxtTransfer.isEnabled(context)
        if (btEnabled && permissionsGranted) {
            devices = BluetoothXxtTransfer.bondedDevices(context)
        }
    }

    // 关闭弹窗时取消仍在等待的连接，避免 socket 泄漏
    DisposableEffect(Unit) {
        onDispose { BluetoothXxtTransfer.cancelPending() }
    }

    LaunchedEffect(permissionsGranted, btEnabled, mode) {
        if (permissionsGranted) {
            devices = BluetoothXxtTransfer.bondedDevices(context)
            btEnabled = BluetoothXxtTransfer.isEnabled(context)
        }
    }

    fun requestPermissions() {
        permissionsLauncher.launch(BluetoothXxtTransfer.requiredPermissions())
    }

    fun startReceive() {
        error = null
        progress = BluetoothXxtTransfer.Progress(0L, 0L)
        running = true
        waiting = true
        receivedDone = false
        userCancelled = false
        status = "等待对方发送…"
        scope.launch {
            try {
                val bytes = BluetoothXxtTransfer.receive(
                    context = context,
                    onWaiting = { waiting = true },
                    onProgress = { p ->
                        waiting = false
                        progress = p
                        status = "正在接收 ${p.percent}%"
                    },
                )
                receivedDone = true
                progress = BluetoothXxtTransfer.Progress(bytes.size.toLong(), bytes.size.toLong())
                status = "接收完成：${bytes.size / 1024} KB，正在合并入库…"
                onReceivedXxt(bytes)
            } catch (e: Exception) {
                if (!receivedDone && !userCancelled) error = e.localizedMessage ?: "接收失败"
            } finally {
                running = false
                waiting = false
            }
        }
    }

    fun startSend(device: BluetoothDevice) {
        val payload = initialSendBytes ?: return
        error = null
        progress = BluetoothXxtTransfer.Progress(0L, payload.size.toLong())
        running = true
        status = "正在连接 ${BluetoothXxtTransfer.deviceLabel(device)}…"
        scope.launch {
            try {
                BluetoothXxtTransfer.send(
                    context = context,
                    device = device,
                    bytes = payload,
                    onProgress = { p ->
                        progress = p
                        status = if (p.fraction >= 1f) "发送完成" else "正在发送 ${p.percent}%"
                    },
                )
                status = "发送完成：${payload.size / 1024} KB"
            } catch (e: Exception) {
                error = e.localizedMessage ?: "发送失败"
            } finally {
                running = false
            }
        }
    }

    Dialog(onDismissRequest = {
        userCancelled = true
        BluetoothXxtTransfer.cancelPending()
        onDismiss()
    }) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(Radius.lg))
                .background(MaterialTheme.colorScheme.surface)
                .padding(Spacing.md)
                .verticalScroll(rememberScrollState())
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Default.Bluetooth,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "蓝牙传输题库",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(Spacing.xxs))
            Text(
                text = "两台手机都打开本应用即可互传 .xxt 题库包，无需跳转系统蓝牙页面。",
                style = MaterialTheme.typography.labelSmall,
                color = AppTheme.colors.secondaryLabel
            )

            Spacer(Modifier.height(Spacing.xs))

            // 模式切换（无发送内容时不显示「发送」）
            if (initialSendBytes != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                    BtMode.entries.forEach { m ->
                        val selected = mode == m
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(Radius.pill))
                                .background(
                                    if (selected) MaterialTheme.colorScheme.primary
                                    else AppTheme.colors.fillSecondary
                                )
                                .clickable(enabled = !running) { mode = m; error = null; status = "" }
                                .padding(vertical = Spacing.xs),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = m.label,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (selected) MaterialTheme.colorScheme.onPrimary
                                else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
                Spacer(Modifier.height(Spacing.xs))
            }

            // ===== 前置条件：权限 / 蓝牙开关 =====
            if (!permissionsGranted) {
                Text(
                    text = "需要蓝牙连接权限才能与对方手机建立连接。",
                    style = MaterialTheme.typography.labelSmall,
                    color = AppTheme.colors.danger
                )
                Spacer(Modifier.height(Spacing.xs))
                Button(
                    onClick = { requestPermissions() },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(Radius.sm)
                ) {
                    Text("授予蓝牙权限")
                }
            } else if (!btEnabled) {
                Text(
                    text = "当前蓝牙未开启。",
                    style = MaterialTheme.typography.labelSmall,
                    color = AppTheme.colors.danger
                )
                Spacer(Modifier.height(Spacing.xs))
                Button(
                    onClick = {
                        try {
                            enableBtLauncher.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
                        } catch (e: Exception) {
                            Toast.makeText(context, "无法开启蓝牙：${e.localizedMessage}", Toast.LENGTH_SHORT).show()
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(Radius.sm)
                ) {
                    Text("开启蓝牙")
                }
            } else {
                when (mode) {
                    BtMode.RECEIVE -> ReceivePanel(
                        running = running,
                        waiting = waiting,
                        progress = progress,
                        status = status,
                        error = error,
                        deviceName = BluetoothXxtTransfer.deviceName(context),
                        onStartReceive = { startReceive() },
                        onCancel = {
                            userCancelled = true
                            BluetoothXxtTransfer.cancelPending()
                            running = false
                            waiting = false
                            status = "已取消接收"
                        },
                    )
                    BtMode.SEND -> SendPanel(
                        title = initialSendTitle,
                        bytes = initialSendBytes,
                        devices = devices,
                        running = running,
                        progress = progress,
                        status = status,
                        error = error,
                        onSend = { device -> startSend(device) },
                    )
                }
            }

            Spacer(Modifier.height(Spacing.xs))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(onClick = {
                    userCancelled = true
                    BluetoothXxtTransfer.cancelPending()
                    onDismiss()
                }) {
                    Text("关闭")
                }
            }
        }
    }
}

@Composable
private fun ReceivePanel(
    running: Boolean,
    waiting: Boolean,
    progress: BluetoothXxtTransfer.Progress?,
    status: String,
    error: String?,
    deviceName: String,
    onStartReceive: () -> Unit,
    onCancel: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = "本机名称：$deviceName",
            style = MaterialTheme.typography.labelSmall,
            color = AppTheme.colors.tertiaryLabel
        )
        Spacer(Modifier.height(Spacing.xs))
        if (!running) {
            Button(
                onClick = onStartReceive,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(Radius.sm)
            ) {
                Icon(Icons.Default.PhoneAndroid, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (error == null) "开始等待接收" else "重新开始接收")
            }
        }
        if (running || error != null) {
            val activeProgress = progress
            if (activeProgress != null && activeProgress.total > 0L) {
                LinearProgressIndicator(
                    progress = { activeProgress.fraction },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(4.dp))
                )
                Spacer(Modifier.height(Spacing.xxs))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = status.ifBlank { "正在接收…" },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "${activeProgress.percent}%",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            } else {
                Text(
                    text = status.ifBlank { if (waiting) "等待对方发送…" else "准备中…" },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Spacer(Modifier.height(Spacing.xxs))
            error?.let {
                Text(
                    text = "接收失败：$it",
                    style = MaterialTheme.typography.labelSmall,
                    color = AppTheme.colors.danger
                )
                Spacer(Modifier.height(Spacing.xxs))
            }
            if (running) {
                OutlinedButton(
                    onClick = onCancel,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(Radius.sm)
                ) {
                    Text("取消接收")
                }
            }
        }
    }
}

@Composable
private fun SendPanel(
    title: String,
    bytes: ByteArray?,
    devices: List<BluetoothDevice>,
    running: Boolean,
    progress: BluetoothXxtTransfer.Progress?,
    status: String,
    error: String?,
    onSend: (BluetoothDevice) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        if (title.isNotBlank()) {
            Text(
                text = "待发送：《$title》",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(Spacing.xxs))
        }
        val sizeKb = (bytes?.size ?: 0) / 1024
        val activeProgress = progress
        if (activeProgress != null && activeProgress.total > 0L) {
            val fraction = if (activeProgress.total > 0) activeProgress.fraction else 0f
            LinearProgressIndicator(
                progress = { fraction },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(RoundedCornerShape(4.dp))
            )
            Spacer(Modifier.height(Spacing.xxs))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = status.ifBlank { "准备发送…" },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = "${activeProgress.percent}%",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        } else {
            Text(
                text = "文件大小：$sizeKb KB，请选择接收方设备（已配对）",
                style = MaterialTheme.typography.labelSmall,
                color = AppTheme.colors.secondaryLabel
            )
        }
        error?.let {
            Spacer(Modifier.height(Spacing.xxs))
            Text(
                text = "发送失败：$it",
                style = MaterialTheme.typography.labelSmall,
                color = AppTheme.colors.danger
            )
        }
        Spacer(Modifier.height(Spacing.xs))

        if (devices.isEmpty()) {
            Text(
                text = "没有找到已配对的蓝牙设备。请先在系统蓝牙里与对方手机配对一次（配对后即可在本应用内直传）。",
                style = MaterialTheme.typography.labelSmall,
                color = AppTheme.colors.tertiaryLabel
            )
        } else {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 220.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                devices.forEach { device ->
                    val label = BluetoothXxtTransfer.deviceLabel(device)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(Radius.sm))
                            .background(AppTheme.colors.fillSecondary)
                            .clickable(enabled = !running) { onSend(device) }
                            .padding(horizontal = Spacing.xs, vertical = Spacing.xs),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Default.Devices,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(Spacing.xs))
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Icon(
                            Icons.Default.Send,
                            contentDescription = "发送到该设备",
                            tint = if (running) AppTheme.colors.tertiaryLabel else MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(Spacing.xxs))
        Text(
            text = "提示：接收方需先打开本应用的「蓝牙传输 → 接收题库」并点击开始等待接收。",
            style = MaterialTheme.typography.labelSmall,
            color = AppTheme.colors.tertiaryLabel
        )
    }
}
