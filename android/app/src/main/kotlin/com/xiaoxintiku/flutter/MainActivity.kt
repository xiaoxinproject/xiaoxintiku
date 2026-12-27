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

class MainActivity : FlutterActivity() {
    companion object {
        private const val BLE_CHANNEL = "com.xiaoxintiku.flutter/ble_peripheral"
        private const val OCR_CHANNEL = "com.xiaoxintiku.flutter/ppocr"
        private val SERVICE_UUID: UUID = UUID.fromString("0000ffe0-0000-1000-8000-00805f9b34fb")
        private val CHAR_UUID: UUID = UUID.fromString("0000ffe1-0000-1000-8000-00805f9b34fb")
    }

    private var bleChannel: MethodChannel? = null
    private var gattServer: BluetoothGattServer? = null
    private var advertiser: BluetoothLeAdvertiser? = null
    private var advertiseCallback: AdvertiseCallback? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private val ocrExecutor = Executors.newSingleThreadExecutor()
    private val rxBuffers = ConcurrentHashMap<String, ByteArrayOutputStream>()

    override fun configureFlutterEngine(flutterEngine: FlutterEngine) {
        super.configureFlutterEngine(flutterEngine)
        val channel = MethodChannel(flutterEngine.dartExecutor.binaryMessenger, BLE_CHANNEL)
        bleChannel = channel
        channel.setMethodCallHandler { call, result ->
            when (call.method) {
                "startAdvertising" -> {
                    val ok = startBlePeripheral()
                    result.success(ok)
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
    }

    @SuppressLint("MissingPermission")
    private fun startBlePeripheral(): Boolean {
        return try {
            stopBlePeripheral()
            val btManager = getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
                ?: return false
            val adapter: BluetoothAdapter = btManager.adapter ?: return false
            if (!adapter.isEnabled) return false

            val callback = object : BluetoothGattServerCallback() {
                override fun onConnectionStateChange(
                    device: BluetoothDevice,
                    status: Int,
                    newState: Int
                ) {
                    if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                        rxBuffers.remove(device.address)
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
                        gattServer?.sendResponse(
                            device,
                            requestId,
                            BluetoothGatt.GATT_SUCCESS,
                            offset,
                            value
                        )
                    }
                    if (characteristic.uuid != CHAR_UUID || value == null || value.isEmpty()) {
                        return
                    }
                    val buf = rxBuffers.getOrPut(device.address) { ByteArrayOutputStream() }
                    synchronized(buf) {
                        buf.write(value)
                        val bytes = buf.toByteArray()
                        if (bytes.contains('\n'.code.toByte())) {
                            val text = String(bytes, StandardCharsets.UTF_8)
                            val nlIdx = text.indexOf('\n')
                            val payload = text.substring(0, nlIdx).trim()
                            val rest = if (nlIdx + 1 < text.length) text.substring(nlIdx + 1) else ""
                            buf.reset()
                            if (rest.isNotEmpty()) {
                                buf.write(rest.toByteArray(StandardCharsets.UTF_8))
                            }
                            if (payload.isNotEmpty()) {
                                mainHandler.post {
                                    bleChannel?.invokeMethod(
                                        "onPayloadReceived",
                                        mapOf(
                                            "payload" to payload,
                                            "sender" to (device.name ?: device.address)
                                        )
                                    )
                                }
                            }
                        }
                    }
                }
            }

            gattServer = btManager.openGattServer(this, callback) ?: return false
            val service = BluetoothGattService(
                SERVICE_UUID,
                BluetoothGattService.SERVICE_TYPE_PRIMARY
            )
            val characteristic = BluetoothGattCharacteristic(
                CHAR_UUID,
                BluetoothGattCharacteristic.PROPERTY_WRITE or
                    BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE,
                BluetoothGattCharacteristic.PERMISSION_WRITE
            )
            service.addCharacteristic(characteristic)
            gattServer?.addService(service)

            val leAdv = adapter.bluetoothLeAdvertiser ?: return false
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
            val advCb = object : AdvertiseCallback() {}
            advertiseCallback = advCb
            leAdv.startAdvertising(settings, data, advCb)
            true
        } catch (_: Throwable) {
            stopBlePeripheral()
            false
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
        rxBuffers.clear()
    }

    override fun onDestroy() {
        stopBlePeripheral()
        ocrExecutor.shutdownNow()
        PpOcrEngine.release()
        super.onDestroy()
    }
}
