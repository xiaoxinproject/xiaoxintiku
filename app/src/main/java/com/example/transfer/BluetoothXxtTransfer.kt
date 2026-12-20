package com.example.transfer

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothServerSocket
import android.bluetooth.BluetoothSocket
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.IOException
import java.util.UUID

/**
 * 应用内蓝牙点对点 `.xxt` 传输（经典蓝牙 RFCOMM）。
 *
 * 相比旧版「Intent 交给系统蓝牙 App」，这里由应用自己建立 socket：
 * - 发送方与接收方都在应用内完成，**不跳转系统蓝牙 / 系统设置页面**；
 * - 双方都能拿到字节级进度（[Progress]），用于实时进度条；
 * - 协议：4 字节大端长度 + 原始字节流 + 接收方 1 字节 ACK 确认，避免发送方过早关闭 socket
 *   导致接收方抛出 `bt socket closed, read return: -1`。
 *
 * 需要运行时权限：Android 12+ 为 BLUETOOTH_CONNECT / BLUETOOTH_SCAN，
 * Android 11 及以下为 ACCESS_FINE_LOCATION（用于设备发现）。
 */
object BluetoothXxtTransfer {

    private const val TAG = "BluetoothXxtTransfer"
    const val SERVICE_NAME = "xiaoxintiku-xxt"
    val SERVICE_UUID: UUID = UUID.fromString("8b6f7c2e-9a1d-4e3b-b5c4-2f7a6d1e0c93")

    private const val CHUNK = 8 * 1024
    private const val MAX_BYTES = 64 * 1024 * 1024
    private const val ACK_BYTE = 0x01
    private const val ACK_WAIT_MS = 2500L

    /** 传输进度。 */
    data class Progress(val done: Long, val total: Long) {
        val fraction: Float
            get() = if (total <= 0L) 0f else (done.toFloat() / total.toFloat()).coerceIn(0f, 1f)
        val percent: Int
            get() = (fraction * 100f).toInt().coerceIn(0, 100)
    }

    @Volatile
    private var activeServer: BluetoothServerSocket? = null

    @Volatile
    private var activeSocket: BluetoothSocket? = null

    fun requiredPermissions(): Array<String> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            arrayOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN)
        } else {
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
        }

    fun hasPermissions(context: Context): Boolean =
        requiredPermissions().all {
            ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
        }

    fun adapter(context: Context): BluetoothAdapter? {
        val manager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        return manager?.adapter
    }

    private fun hasConnectPermission(context: Context): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.BLUETOOTH_CONNECT
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }

    private fun hasScanPermission(context: Context): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.BLUETOOTH_SCAN
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }

    fun isEnabled(context: Context): Boolean =
        try {
            adapter(context)?.isEnabled == true
        } catch (_: SecurityException) {
            false
        }

    fun deviceName(context: Context): String {
        if (!hasConnectPermission(context)) return "本机"
        val a = adapter(context) ?: return "本机"
        return try {
            a.name?.takeIf { it.isNotBlank() } ?: "本机"
        } catch (_: SecurityException) {
            "本机"
        }
    }

    fun bondedDevices(context: Context): List<BluetoothDevice> {
        if (!hasConnectPermission(context)) return emptyList()
        return try {
            adapter(context)?.bondedDevices?.toList() ?: emptyList()
        } catch (_: SecurityException) {
            emptyList()
        }
    }

    fun deviceLabel(device: BluetoothDevice): String {
        val name = try {
            device.name
        } catch (_: SecurityException) {
            null
        }
        return name?.takeIf { it.isNotBlank() } ?: try {
            device.address ?: "未知设备"
        } catch (_: SecurityException) {
            "未知设备"
        }
    }

    /** 发送方：连接 [device] 并发送 [bytes]，分块回调进度，并在关闭前等待接收方 ACK。 */
    suspend fun send(
        context: Context,
        device: BluetoothDevice,
        bytes: ByteArray,
        onProgress: (Progress) -> Unit,
    ) = withContext(Dispatchers.IO) {
        if (bytes.isEmpty()) throw IOException("暂无可发送的数据")
        if (!hasConnectPermission(context)) {
            throw IOException("缺少蓝牙连接权限，请先授权")
        }
        val adapter = adapter(context)
        val socket = connectTo(context, adapter, device)
        try {
            val out = DataOutputStream(socket.outputStream.buffered())
            out.writeInt(bytes.size)
            out.flush()
            var sent = 0
            var lastPercent = 0
            publish(onProgress, Progress(0L, bytes.size.toLong()))
            while (sent < bytes.size) {
                val len = minOf(CHUNK, bytes.size - sent)
                out.write(bytes, sent, len)
                out.flush()
                sent += len
                val progress = Progress(sent.toLong(), bytes.size.toLong())
                if (progress.percent != lastPercent || sent >= bytes.size) {
                    lastPercent = progress.percent
                    publish(onProgress, progress)
                }
            }
            out.flush()
            // 等待接收方确认已完整读完数据，防止立即 close() 导致接收端出现 bt socket closed, read return:-1
            awaitAck(socket)
        } catch (e: IOException) {
            throw IOException(friendlySocketError(e, isReceiver = false), e)
        } finally {
            runCatching { socket.close() }
            if (activeSocket === socket) activeSocket = null
        }
    }

    private suspend fun awaitAck(socket: BluetoothSocket) {
        val input = runCatching { socket.inputStream }.getOrNull() ?: run {
            delay(500L)
            return
        }
        val deadline = System.currentTimeMillis() + ACK_WAIT_MS
        while (System.currentTimeMillis() < deadline && socket.isConnected) {
            try {
                if (input.available() > 0) {
                    val ack = input.read()
                    if (ack == ACK_BYTE || ack < 0) return
                } else {
                    delay(50L)
                }
            } catch (_: IOException) {
                // 对端可能为旧版未发 ACK 或已主动关闭，忽略即可
                return
            }
        }
    }

    /** 在主线程更新进度，便于界面直接写入 Compose 状态。 */
    private suspend fun publish(onProgress: (Progress) -> Unit, progress: Progress) {
        withContext(Dispatchers.Main.immediate) { onProgress(progress) }
    }

    private fun connectTo(context: Context, adapter: BluetoothAdapter?, device: BluetoothDevice): BluetoothSocket {
        // 连接前停止设备发现，避免发现过程拖慢或打断连接
        if (hasScanPermission(context)) {
            try {
                adapter?.cancelDiscovery()
            } catch (_: SecurityException) {
            }
        }
        if (!hasConnectPermission(context)) throw IOException("缺少蓝牙连接权限，请先授权")

        val candidates = mutableListOf<BluetoothSocket>()
        runCatching { device.createInsecureRfcommSocketToServiceRecord(SERVICE_UUID) }
            .onSuccess { candidates.add(it) }
        runCatching { device.createRfcommSocketToServiceRecord(SERVICE_UUID) }
            .onSuccess { candidates.add(it) }
        // 兼容部分国产 ROM SDP 查询失败导致 read ret: -1 的情况，反射回退到 RFCOMM channel 1
        createFallbackRfcommSocket(device, secure = false)?.let { candidates.add(it) }
        createFallbackRfcommSocket(device, secure = true)?.let { candidates.add(it) }

        if (candidates.isEmpty()) throw IOException("无法创建蓝牙连接")
        var lastError: Exception? = null
        for (candidate in candidates) {
            try {
                activeSocket = candidate
                candidate.connect()
                return candidate
            } catch (e: Exception) {
                Log.w(TAG, "蓝牙连接尝试失败: ${e.message}")
                lastError = e
                runCatching { candidate.close() }
                if (activeSocket === candidate) activeSocket = null
            }
        }
        throw IOException("连接失败：${friendlySocketError(lastError, isReceiver = false)}")
    }

    private fun createFallbackRfcommSocket(device: BluetoothDevice, secure: Boolean): BluetoothSocket? =
        try {
            val methodName = if (secure) "createRfcommSocket" else "createInsecureRfcommSocket"
            val method = device.javaClass.getMethod(methodName, Int::class.javaPrimitiveType)
            method.invoke(device, 1) as? BluetoothSocket
        } catch (_: Exception) {
            null
        }

    /**
     * 接收方：开始监听并接受一次连接，读完整个文件后返回字节并回发 1 字节 ACK。
     * 阻塞直到收到数据或被 [cancelPending] 取消。
     */
    suspend fun receive(
        context: Context,
        onWaiting: () -> Unit,
        onProgress: (Progress) -> Unit,
    ): ByteArray = withContext(Dispatchers.IO) {
        if (!hasConnectPermission(context)) throw IOException("缺少蓝牙连接权限，请先授权")
        val adapter = adapter(context) ?: throw IOException("本机不支持蓝牙")
        if (!adapter.isEnabled) throw IOException("蓝牙未开启")
        cancelPending()
        val server = try {
            adapter.listenUsingInsecureRfcommWithServiceRecord(SERVICE_NAME, SERVICE_UUID)
        } catch (_: IOException) {
            try {
                adapter.listenUsingRfcommWithServiceRecord(SERVICE_NAME, SERVICE_UUID)
            } catch (e: SecurityException) {
                throw IOException("缺少蓝牙连接权限：${e.message}")
            }
        } catch (e: SecurityException) {
            throw IOException("缺少蓝牙连接权限：${e.message}")
        }
        activeServer = server
        withContext(Dispatchers.Main) { onWaiting() }
        var socket: BluetoothSocket? = null
        try {
            socket = server.accept()
            activeSocket = socket
            // 接受连接后及时关闭监听 socket，避免占用 RFCOMM 通道
            runCatching { server.close() }
            if (activeServer === server) activeServer = null

            val input = DataInputStream(socket.inputStream.buffered())
            val total = input.readInt()
            if (total <= 0 || total > MAX_BYTES) {
                throw IOException("收到的数据长度非法（$total 字节）")
            }
            val data = ByteArray(total)
            var read = 0
            var lastPercent = 0
            publish(onProgress, Progress(0L, total.toLong()))
            while (read < total) {
                val n = input.read(data, read, minOf(CHUNK, total - read))
                if (n < 0) throw IOException("对方已断开连接（已接收 ${read / 1024} / ${total / 1024} KB）")
                read += n
                val progress = Progress(read.toLong(), total.toLong())
                if (progress.percent != lastPercent || read >= total) {
                    lastPercent = progress.percent
                    publish(onProgress, progress)
                }
            }
            // 回发 1 字节 ACK，通知发送方数据已完整接收，可以安全关闭连接
            runCatching {
                socket.outputStream.write(ACK_BYTE)
                socket.outputStream.flush()
            }
            data
        } catch (e: EOFException) {
            throw IOException("对方提前断开连接，请确认双方都在本应用的蓝牙传输界面后重试", e)
        } catch (e: IOException) {
            throw IOException(friendlySocketError(e, isReceiver = true), e)
        } finally {
            runCatching { socket?.close() }
            runCatching { server.close() }
            if (activeSocket === socket) activeSocket = null
            if (activeServer === server) activeServer = null
        }
    }

    private fun friendlySocketError(e: Throwable?, isReceiver: Boolean): String {
        val msg = e?.message.orEmpty()
        return when {
            msg.contains("bt socket closed", ignoreCase = true) ||
                msg.contains("read return: -1", ignoreCase = true) ||
                msg.contains("read ret: -1", ignoreCase = true) -> {
                if (isReceiver) {
                    "蓝牙连接已中断（请保持双方亮屏停留在本界面，确认发送方点击发送后等待传输完成）"
                } else {
                    "无法与对方建立稳定连接，请确认接收方已打开「接收题库」并等待接收，或尝试重新配对"
                }
            }
            msg.isNotBlank() -> msg
            else -> if (isReceiver) "接收失败" else "连接失败"
        }
    }

    /** 取消正在等待/进行的连接。可在界面关闭或用户点取消时调用。 */
    fun cancelPending() {
        runCatching { activeSocket?.close() }
        runCatching { activeServer?.close() }
        activeSocket = null
        activeServer = null
    }
}
