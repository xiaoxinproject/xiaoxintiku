package com.xiaoxintiku.flutter

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattServer
import android.bluetooth.BluetoothGattServerCallback
import android.bluetooth.BluetoothGattService
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.AdvertiseCallback
import android.bluetooth.le.AdvertiseData
import android.bluetooth.le.AdvertiseSettings
import android.bluetooth.le.BluetoothLeAdvertiser
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.ParcelUuid
import io.flutter.embedding.android.FlutterActivity
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.plugin.common.MethodChannel
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

class MainActivity : FlutterActivity() {
    companion object {
        private const val BLE_CHANNEL = "com.xiaoxintiku.flutter/ble_peripheral"
        private const val OCR_CHANNEL = "com.xiaoxintiku.flutter/ppocr"
        private const val WIDGET_CHANNEL = "com.xiaoxintiku.flutter/home_widget"
        private const val WIFI_HOTSPOT_CHANNEL = "com.xiaoxintiku.flutter/wifi_hotspot"
        private const val NATIVE_PDF_CHANNEL = "com.xiaoxintiku.flutter/native_pdf"
        private val SERVICE_UUID: UUID = UUID.fromString("0000ffe0-0000-1000-8000-00805f9b34fb")
        private val CHAR_UUID: UUID = UUID.fromString("0000ffe1-0000-1000-8000-00805f9b34fb")
        private val HOTSPOT_CHAR_UUID: UUID = UUID.fromString("0000ffe2-0000-1000-8000-00805f9b34fb")
        private const val PROGRESS_INTERVAL_MS = 180L
    }

    private data class RxState(
        val buffer: ByteArrayOutputStream = ByteArrayOutputStream(),
        var expectedBytes: Int = 0,
        var lastProgressMs: Long = 0L
    )

    private var bleChannel: MethodChannel? = null
    private var gattServer: BluetoothGattServer? = null
    private var advertiser: BluetoothLeAdvertiser? = null
    private var advertiseCallback: AdvertiseCallback? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private val ocrExecutor = Executors.newSingleThreadExecutor()
    private val pdfExecutor = Executors.newSingleThreadExecutor()
    private val wifiHotspotHelper by lazy { WifiHotspotHelper(this) }
    private val rxStates = ConcurrentHashMap<String, RxState>()
    @Volatile private var hotspotTokenBytes: ByteArray = ByteArray(0)

    override fun configureFlutterEngine(flutterEngine: FlutterEngine) {
        super.configureFlutterEngine(flutterEngine)
        val channel = MethodChannel(flutterEngine.dartExecutor.binaryMessenger, BLE_CHANNEL)
        bleChannel = channel
        channel.setMethodCallHandler { call, result ->
            when (call.method) {
                "startAdvertising" -> {
                    startBlePeripheralAsync { ok ->
                        mainHandler.post { result.success(ok) }
                    }
                }
                "stopAdvertising" -> {
                    stopBlePeripheral()
                    result.success(true)
                }
                else -> result.notImplemented()
            }
        }

        MethodChannel(flutterEngine.dartExecutor.binaryMessenger, OCR_CHANNEL)
            .setMethodCallHandler { call, result ->
                when (call.method) {
                    "recognize" -> {
                        val imagePath = call.argument<String>("imagePath") ?: ""
                        val detPath = call.argument<String>("detModelPath") ?: ""
                        val recPath = call.argument<String>("recModelPath") ?: ""
                        val configPath = call.argument<String>("configPath") ?: ""
                        ocrExecutor.execute {
                            try {
                                val text = PpOcrEngine.recognize(
                                    imagePath = imagePath,
                                    detModelPath = detPath,
                                    recModelPath = recPath,
                                    configPath = configPath
                                )
                                mainHandler.post { result.success(text) }
                            } catch (e: Throwable) {
                                mainHandler.post {
                                    result.error(
                                        "PPOCR_ERROR",
                                        e.message ?: "PP-OCRv6 推理失败",
                                        null
                                    )
                                }
                            }
                        }
                    }
                    "release" -> {
                        ocrExecutor.execute {
                            PpOcrEngine.release()
                            mainHandler.post { result.success(true) }
                        }
                    }
                    else -> result.notImplemented()
                }
            }

        MethodChannel(flutterEngine.dartExecutor.binaryMessenger, WIDGET_CHANNEL)
            .setMethodCallHandler { call, result ->
                when (call.method) {
                    "updateWidget" -> {
                        val today = call.argument<Int>("todayCount") ?: 0
                        val goal = call.argument<Int>("dailyGoal") ?: 30
                        val wrong = call.argument<Int>("wrongCount") ?: 0
                        val banks = call.argument<Int>("bankCount") ?: 0
                        getSharedPreferences(StudyWidgetProvider.PREFS_NAME, Context.MODE_PRIVATE)
                            .edit()
                            .putInt(StudyWidgetProvider.KEY_TODAY, today)
                            .putInt(StudyWidgetProvider.KEY_GOAL, goal)
                            .putInt(StudyWidgetProvider.KEY_WRONG, wrong)
                            .putInt(StudyWidgetProvider.KEY_BANKS, banks)
                            .apply()
                        StudyWidgetProvider.updateAll(this)
                        result.success(true)
                    }
                    "syncMicroReview" -> {
                        val queueJson = call.argument<String>("queueJson") ?: "[]"
                        MicroReviewWidgetProvider.syncQueue(this, queueJson)
                        result.success(true)
                    }
                    "drainPendingAnswers" -> {
                        result.success(MicroReviewWidgetProvider.drainPendingAnswers(this))
                    }
                    "showMicroReviewNotification" -> {
                        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                            if (checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)
                                != android.content.pm.PackageManager.PERMISSION_GRANTED
                            ) {
                                requestPermissions(
                                    arrayOf(android.Manifest.permission.POST_NOTIFICATIONS),
                                    9011
                                )
                                result.success(false)
                                return@setMethodCallHandler
                            }
                        }
                        result.success(MicroReviewWidgetProvider.showNotification(this))
                    }
                    else -> result.notImplemented()
                }
            }

        MethodChannel(flutterEngine.dartExecutor.binaryMessenger, WIFI_HOTSPOT_CHANNEL)
            .setMethodCallHandler { call, result ->
                when (call.method) {
                    "startHotspot" -> wifiHotspotHelper.startHotspot { map -> result.success(map) }
                    "stopHotspot" -> {
                        wifiHotspotHelper.stopHotspot()
                        result.success(true)
                    }
                    "connectToHotspot" -> {
                        val ssid = call.argument<String>("ssid") ?: ""
                        val password = call.argument<String>("password") ?: ""
                        wifiHotspotHelper.connectToHotspot(ssid, password) { map ->
                            result.success(map)
                        }
                    }
                    "fetchUrl" -> {
                        val url = call.argument<String>("url") ?: ""
                        wifiHotspotHelper.fetchUrl(url) { bytes, err ->
                            if (bytes != null) {
                                result.success(bytes)
                            } else {
                                result.error("HOTSPOT_HTTP_ERROR", err ?: "下载失败", null)
                            }
                        }
                    }
                    "disconnectHotspot" -> {
                        wifiHotspotHelper.disconnectHotspot()
                        result.success(true)
                    }
                    "startHotspotBeacon" -> {
                        val token = call.argument<String>("token") ?: ""
                        hotspotTokenBytes = token.toByteArray(StandardCharsets.UTF_8)
                        startBlePeripheralAsync { ok ->
                            mainHandler.post { result.success(ok) }
                        }
                    }
                    "stopHotspotBeacon" -> {
                        hotspotTokenBytes = ByteArray(0)
                        stopBlePeripheral()
                        result.success(true)
                    }
                    else -> result.notImplemented()
                }
            }

        MethodChannel(flutterEngine.dartExecutor.binaryMessenger, NATIVE_PDF_CHANNEL)
            .setMethodCallHandler { call, result ->
                when (call.method) {
                    "renderPaperPdf" -> {
                        @Suppress("UNCHECKED_CAST")
                        val payload = call.arguments as? Map<String, Any?> ?: emptyMap()
                        pdfExecutor.execute {
                            try {
                                val bytes = NativePdfRenderer.renderPaperPdf(payload)
                                mainHandler.post { result.success(bytes) }
                            } catch (t: Throwable) {
                                mainHandler.post {
                                    result.error("NATIVE_PDF_ERROR", t.message ?: "原生 PDF 渲染失败", null)
                                }
                            }
                        }
                    }
                    "renderReportPdf" -> {
                        @Suppress("UNCHECKED_CAST")
                        val payload = call.arguments as? Map<String, Any?> ?: emptyMap()
                        pdfExecutor.execute {
                            try {
                                val bytes = NativePdfRenderer.renderReportPdf(payload)
                                mainHandler.post { result.success(bytes) }
                            } catch (t: Throwable) {
                                mainHandler.post {
                                    result.error("NATIVE_PDF_ERROR", t.message ?: "原生 PDF 报告渲染失败", null)
                                }
                            }
                        }
                    }
                    else -> result.notImplemented()
                }
            }
    }

    @SuppressLint("MissingPermission")
    private fun startBlePeripheralAsync(onDone: (Boolean) -> Unit) {
        val finished = AtomicBoolean(false)
        fun finish(ok: Boolean) {
            if (finished.compareAndSet(false, true)) {
                onDone(ok)
            }
        }

        try {
            stopBlePeripheral()
            val btManager = getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
                ?: return finish(false)
            val adapter: BluetoothAdapter = btManager.adapter ?: return finish(false)
            if (!adapter.isEnabled) return finish(false)
            val leAdv = adapter.bluetoothLeAdvertiser ?: return finish(false)

            val serviceAdded = AtomicBoolean(false)
            val startAdvBlock: () -> Unit = {
                if (serviceAdded.compareAndSet(false, true) && gattServer != null) {
                    try {
                        advertiser = leAdv
                        val settings = AdvertiseSettings.Builder()
                            .setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_LOW_LATENCY)
                            .setTxPowerLevel(AdvertiseSettings.ADVERTISE_TX_POWER_HIGH)
                            .setConnectable(true)
                            .build()
                        val data = AdvertiseData.Builder()
                            .setIncludeDeviceName(false)
                            .addServiceUuid(ParcelUuid(SERVICE_UUID))
                            .build()
                        val scanResponse = AdvertiseData.Builder()
                            .setIncludeDeviceName(true)
                            .build()
                        val advCb = object : AdvertiseCallback() {
                            override fun onStartSuccess(settingsInEffect: AdvertiseSettings?) {
                                finish(true)
                            }

                            override fun onStartFailure(errorCode: Int) {
                                stopBlePeripheral()
                                finish(false)
                            }
                        }
                        advertiseCallback = advCb
                        leAdv.startAdvertising(settings, data, scanResponse, advCb)
                    } catch (_: Throwable) {
                        stopBlePeripheral()
                        finish(false)
                    }
                }
            }

            val callback = object : BluetoothGattServerCallback() {
                override fun onServiceAdded(status: Int, service: BluetoothGattService?) {
                    if (status == BluetoothGatt.GATT_SUCCESS) {
                        mainHandler.post { startAdvBlock() }
                    } else {
                        stopBlePeripheral()
                        finish(false)
                    }
                }

                override fun onConnectionStateChange(
                    device: BluetoothDevice,
                    status: Int,
                    newState: Int
                ) {
                    if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                        rxStates.remove(device.address)
                    }
                }

                override fun onCharacteristicReadRequest(
                    device: BluetoothDevice,
                    requestId: Int,
                    offset: Int,
                    characteristic: BluetoothGattCharacteristic
                ) {
                    if (characteristic.uuid == HOTSPOT_CHAR_UUID) {
                        val payload = hotspotTokenBytes
                        val slice = if (offset >= payload.size) {
                            ByteArray(0)
                        } else {
                            payload.copyOfRange(offset, payload.size)
                        }
                        try {
                            gattServer?.sendResponse(
                                device,
                                requestId,
                                BluetoothGatt.GATT_SUCCESS,
                                offset,
                                slice
                            )
                        } catch (_: Throwable) {}
                    } else {
                        try {
                            gattServer?.sendResponse(
                                device,
                                requestId,
                                BluetoothGatt.GATT_FAILURE,
                                offset,
                                null
                            )
                        } catch (_: Throwable) {}
                    }
                }

                override fun onCharacteristicWriteRequest(
                    device: BluetoothDevice,
                    requestId: Int,
                    characteristic: BluetoothGattCharacteristic,
                    preparedWrite: Boolean,
                    responseNeeded: Boolean,
                    offset: Int,
                    value: ByteArray?
                ) {
                    if (responseNeeded) {
                        try {
                            gattServer?.sendResponse(
                                device,
                                requestId,
                                BluetoothGatt.GATT_SUCCESS,
                                offset,
                                value
                            )
                        } catch (_: Throwable) {}
                    }
                    if (characteristic.uuid != CHAR_UUID || value == null || value.isEmpty()) {
                        return
                    }
                    val state = rxStates.getOrPut(device.address) { RxState() }
                    synchronized(state) {
                        // 仅检测当前分片是否包含换行符，避免对整个缓冲反复 toByteArray() 造成 O(N²) 内存抖动
                        val hasNewline = value.indexOf('\n'.code.toByte()) >= 0
                        state.buffer.write(value)

                        if (!hasNewline) {
                            val now = System.currentTimeMillis()
                            if (now - state.lastProgressMs >= PROGRESS_INTERVAL_MS) {
                                state.lastProgressMs = now
                                val received = state.buffer.size()
                                val expected = state.expectedBytes
                                mainHandler.post {
                                    bleChannel?.invokeMethod(
                                        "onReceiveProgress",
                                        mapOf(
                                            "receivedBytes" to received,
                                            "totalBytes" to expected,
                                            "sender" to (device.name ?: device.address)
                                        )
                                    )
                                }
                            }
                            return
                        }

                        // 支持单包内包含多行（例如 LEN:<n>\n<json>\n）
                        val allBytes = state.buffer.toByteArray()
                        state.buffer.reset()
                        var start = 0
                        val nlByte = '\n'.code.toByte()
                        for (i in allBytes.indices) {
                            if (allBytes[i] == nlByte) {
                                val lineLen = i - start
                                if (lineLen > 0) {
                                    val line = String(allBytes, start, lineLen, StandardCharsets.UTF_8).trim()
                                    if (line.startsWith("LEN:")) {
                                        val lenNum = line.substring(4).trim().toIntOrNull() ?: 0
                                        state.expectedBytes = lenNum
                                        state.lastProgressMs = System.currentTimeMillis()
                                        mainHandler.post {
                                            bleChannel?.invokeMethod(
                                                "onReceiveProgress",
                                                mapOf(
                                                    "receivedBytes" to 0,
                                                    "totalBytes" to lenNum,
                                                    "sender" to (device.name ?: device.address)
                                                )
                                            )
                                        }
                                    } else if (line.isNotEmpty()) {
                                        val expected = if (state.expectedBytes > 0) state.expectedBytes else lineLen
                                        state.expectedBytes = 0
                                        mainHandler.post {
                                            bleChannel?.invokeMethod(
                                                "onReceiveProgress",
                                                mapOf(
                                                    "receivedBytes" to lineLen,
                                                    "totalBytes" to expected,
                                                    "sender" to (device.name ?: device.address)
                                                )
                                            )
                                            bleChannel?.invokeMethod(
                                                "onPayloadReceived",
                                                mapOf(
                                                    "payload" to line,
                                                    "sender" to (device.name ?: device.address)
                                                )
                                            )
                                        }
                                    }
                                }
                                start = i + 1
                            }
                        }
                        if (start < allBytes.size) {
                            state.buffer.write(allBytes, start, allBytes.size - start)
                        }
                    }
                }
            }

            gattServer = btManager.openGattServer(this, callback) ?: return finish(false)
            val service = BluetoothGattService(
                SERVICE_UUID,
                BluetoothGattService.SERVICE_TYPE_PRIMARY
            )
            val characteristic = BluetoothGattCharacteristic(
                CHAR_UUID,
                BluetoothGattCharacteristic.PROPERTY_WRITE or
                    BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE or
                    BluetoothGattCharacteristic.PROPERTY_READ,
                BluetoothGattCharacteristic.PERMISSION_WRITE or
                    BluetoothGattCharacteristic.PERMISSION_READ
            )
            service.addCharacteristic(characteristic)
            val hotspotCh = BluetoothGattCharacteristic(
                HOTSPOT_CHAR_UUID,
                BluetoothGattCharacteristic.PROPERTY_READ,
                BluetoothGattCharacteristic.PERMISSION_READ
            )
            service.addCharacteristic(hotspotCh)
            val queued = gattServer?.addService(service) ?: false
            if (!queued) {
                stopBlePeripheral()
                return finish(false)
            }
            // 兜底：部分机型 onServiceAdded 回调延迟，600ms 后若仍未启动则尝试启动广播
            mainHandler.postDelayed({ startAdvBlock() }, 600L)
        } catch (_: Throwable) {
            stopBlePeripheral()
            finish(false)
        }
    }

    @SuppressLint("MissingPermission")
    private fun stopBlePeripheral() {
        try {
            advertiseCallback?.let { advertiser?.stopAdvertising(it) }
        } catch (_: Throwable) {}
        advertiseCallback = null
        advertiser = null
        try {
            gattServer?.close()
        } catch (_: Throwable) {}
        gattServer = null
        rxStates.clear()
    }

    override fun onDestroy() {
        wifiHotspotHelper.release()
        stopBlePeripheral()
        ocrExecutor.shutdownNow()
        PpOcrEngine.release()
        super.onDestroy()
    }
}
