package com.xiaoxintiku.flutter

import android.annotation.SuppressLint
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.WifiManager
import android.net.wifi.WifiNetworkSpecifier
import android.os.Build
import android.os.Handler
import android.os.Looper
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.URL
import java.util.concurrent.Executors

/**
 * 原生局域网 Wi-Fi 热点辅助类：
 * - 发送端（Android 8.0+）：通过 WifiManager.startLocalOnlyHotspot 开启临时本地热点，
 *   无需流量或路由器，返回自动生成的 SSID、密码与本机网关 IP。
 * - 接收端（Android 10+）：通过 WifiNetworkSpecifier + ConnectivityManager.requestNetwork
 *   自动连接发送端热点（移除 INTERNET 与 VALIDATED 校验，支持 WPA2→WPA3 回退与超时控制），
 *   并在绑定 Network 上直接拉取 `/bundle.xxt`。
 */
class WifiHotspotHelper(private val context: Context) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val ioExecutor = Executors.newSingleThreadExecutor()
    private var reservation: WifiManager.LocalOnlyHotspotReservation? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    private var boundNetwork: Network? = null

    @SuppressLint("MissingPermission")
    fun startHotspot(onResult: (Map<String, Any?>) -> Unit) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            onResult(mapOf("ok" to false, "error" to "需要 Android 8.0 及以上系统才支持自动开启本地热点"))
            return
        }
        stopHotspot()

        val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        if (wifiManager == null) {
            onResult(mapOf("ok" to false, "error" to "无法获取 Wi-Fi 服务"))
            return
        }

        try {
            wifiManager.startLocalOnlyHotspot(object : WifiManager.LocalOnlyHotspotCallback() {
                override fun onStarted(res: WifiManager.LocalOnlyHotspotReservation) {
                    super.onStarted(res)
                    reservation = res
                    var ssid = ""
                    var password = ""
                    try {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                            val softAp = res.softApConfiguration
                            ssid = softAp.ssid?.removeSurrounding("\"") ?: ""
                            password = softAp.passphrase ?: ""
                        } else {
                            @Suppress("DEPRECATION")
                            val cfg = res.wifiConfiguration
                            @Suppress("DEPRECATION")
                            ssid = cfg?.SSID?.removeSurrounding("\"") ?: ""
                            @Suppress("DEPRECATION")
                            password = cfg?.preSharedKey?.removeSurrounding("\"") ?: ""
                        }
                    } catch (_: Throwable) {
                    }
                    mainHandler.post {
                        onResult(
                            mapOf(
                                "ok" to true,
                                "ssid" to ssid,
                                "password" to password,
                                "gatewayHint" to "192.168.43.1",
                            )
                        )
                    }
                }

                override fun onStopped() {
                    super.onStopped()
                    reservation = null
                }

                override fun onFailed(reason: Int) {
                    super.onFailed(reason)
                    reservation = null
                    val msg = when (reason) {
                        ERROR_TETHERING_DISALLOWED -> "系统限制了热点开启，请检查系统设置或改用同一 Wi-Fi"
                        ERROR_INCOMPATIBLE_MODE -> "当前 Wi-Fi 模式冲突，请先关闭系统热点后再试"
                        ERROR_NO_CHANNEL -> "暂无可用 Wi-Fi 信道，请稍后重试"
                        else -> "开启本地热点失败 (code=$reason)，请确认已授予位置/附近设备权限"
                    }
                    mainHandler.post {
                        onResult(mapOf("ok" to false, "error" to msg))
                    }
                }
            }, mainHandler)
        } catch (e: SecurityException) {
            onResult(mapOf("ok" to false, "error" to "缺少开启热点所需权限：${e.message ?: "请授予附近设备或位置权限"}"))
        } catch (e: Throwable) {
            onResult(mapOf("ok" to false, "error" to (e.message ?: "开启本地热点异常")))
        }
    }

    fun stopHotspot() {
        try {
            reservation?.close()
        } catch (_: Throwable) {
        } finally {
            reservation = null
        }
    }

    fun connectToHotspot(
        ssid: String,
        password: String,
        timeoutMs: Long = 22000L,
        onResult: (Map<String, Any?>) -> Unit
    ) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            onResult(
                mapOf(
                    "ok" to false,
                    "code" to "UNSUPPORTED",
                    "error" to "Android 10 以下暂不支持自动切网，请手动连接热点 $ssid",
                )
            )
            return
        }
        val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        if (wifiManager != null && !wifiManager.isWifiEnabled) {
            onResult(
                mapOf(
                    "ok" to false,
                    "code" to "WIFI_OFF",
                    "error" to "请先开启手机 Wi-Fi 开关后再连接 $ssid",
                )
            )
            return
        }
        disconnectHotspot()
        attemptConnect(ssid, password, useWpa3 = false, timeoutMs = timeoutMs, onResult = onResult)
    }

    private fun attemptConnect(
        ssid: String,
        password: String,
        useWpa3: Boolean,
        timeoutMs: Long,
        onResult: (Map<String, Any?>) -> Unit
    ) {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        if (cm == null) {
            onResult(mapOf("ok" to false, "error" to "无法获取网络服务"))
            return
        }

        val specifierBuilder = WifiNetworkSpecifier.Builder().setSsid(ssid)
        if (password.isNotEmpty()) {
            if (useWpa3 && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                specifierBuilder.setWpa3Passphrase(password)
            } else {
                specifierBuilder.setWpa2Passphrase(password)
            }
        }

        // 移除 INTERNET 与 VALIDATED 校验，避免 MIUI/HyperOS/ColorOS 等系统拒绝绑定无外网本地热点
        val request = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .removeCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            .setNetworkSpecifier(specifierBuilder.build())
            .build()

        var finished = false
        val timeoutRunnable = Runnable {
            if (!finished) {
                finished = true
                disconnectHotspot()
                onResult(
                    mapOf(
                        "ok" to false,
                        "code" to "TIMEOUT",
                        "error" to "连接 $ssid 超时，请确认发送端热点已开启或手动连上后点击「直接下载」",
                    )
                )
            }
        }

        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                super.onAvailable(network)
                boundNetwork = network
                try {
                    cm.bindProcessToNetwork(network)
                } catch (_: Throwable) {
                }
                if (!finished) {
                    finished = true
                    mainHandler.removeCallbacks(timeoutRunnable)
                    mainHandler.post {
                        onResult(mapOf("ok" to true, "ssid" to ssid))
                    }
                }
            }

            override fun onUnavailable() {
                super.onUnavailable()
                if (!finished) {
                    finished = true
                    mainHandler.removeCallbacks(timeoutRunnable)
                    disconnectHotspot()
                    // 部分新机型 LocalOnlyHotspot 默认使用 WPA3，WPA2 失败时自动回退尝试 WPA3 一次
                    if (!useWpa3 && password.isNotEmpty() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        mainHandler.postDelayed({
                            attemptConnect(ssid, password, useWpa3 = true, timeoutMs = 15000L, onResult = onResult)
                        }, 250L)
                        return
                    }
                    mainHandler.post {
                        onResult(
                            mapOf(
                                "ok" to false,
                                "code" to "UNAVAILABLE",
                                "error" to "无法自动连接 $ssid，请确认热点已开启，或手动连上后点「直接下载」",
                            )
                        )
                    }
                }
            }

            override fun onLost(network: Network) {
                super.onLost(network)
                if (boundNetwork == network) {
                    boundNetwork = null
                    try {
                        cm.bindProcessToNetwork(null)
                    } catch (_: Throwable) {
                    }
                }
            }
        }

        networkCallback = callback
        mainHandler.postDelayed(timeoutRunnable, timeoutMs + 1500L)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                cm.requestNetwork(request, callback, timeoutMs.toInt())
            } else {
                cm.requestNetwork(request, callback)
            }
        } catch (e: SecurityException) {
            finished = true
            mainHandler.removeCallbacks(timeoutRunnable)
            onResult(mapOf("ok" to false, "error" to "缺少连接热点权限：${e.message ?: "请授予附近设备/位置权限"}"))
        } catch (e: Throwable) {
            finished = true
            mainHandler.removeCallbacks(timeoutRunnable)
            onResult(mapOf("ok" to false, "error" to (e.message ?: "请求连接热点失败")))
        }
    }

    private fun resolveCandidateHosts(targetNet: Network?, tokenHost: String): List<String> {
        val hosts = LinkedHashSet<String>()
        if (targetNet != null) {
            try {
                val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                val lp = cm?.getLinkProperties(targetNet)
                if (lp != null) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        val dhcp = lp.dhcpServerAddress
                        if (dhcp is Inet4Address) {
                            dhcp.hostAddress?.let { if (it.isNotEmpty() && it != "0.0.0.0") hosts.add(it) }
                        }
                    }
                    for (route in lp.routes) {
                        val gw = route.gateway
                        if (gw is Inet4Address) {
                            gw.hostAddress?.let { if (it.isNotEmpty() && it != "0.0.0.0") hosts.add(it) }
                        }
                    }
                }
            } catch (_: Throwable) {
            }
        }
        if (tokenHost.isNotEmpty()) hosts.add(tokenHost)
        hosts.add("192.168.43.1")
        hosts.add("192.168.49.1")
        return hosts.toList()
    }

    fun fetchUrl(urlStr: String, onResult: (ByteArray?, String?) -> Unit) {
        val targetNet = boundNetwork
        ioExecutor.execute {
            val baseUrl = try {
                URL(urlStr)
            } catch (e: Throwable) {
                mainHandler.post { onResult(null, "无效地址：$urlStr") }
                return@execute
            }
            val port = if (baseUrl.port > 0) baseUrl.port else 8989
            val path = if (baseUrl.file.isNotEmpty()) baseUrl.file else "/bundle.xxt"
            val candidates = resolveCandidateHosts(targetNet, baseUrl.host ?: "")

            var lastErr = "下载失败"
            for (round in 0..1) {
                for (host in candidates) {
                    var conn: HttpURLConnection? = null
                    try {
                        val attemptUrl = URL("http", host, port, path)
                        conn = if (targetNet != null) {
                            targetNet.openConnection(attemptUrl) as HttpURLConnection
                        } else {
                            attemptUrl.openConnection() as HttpURLConnection
                        }
                        conn.connectTimeout = 3500
                        conn.readTimeout = 25000
                        conn.requestMethod = "GET"
                        val code = conn.responseCode
                        if (code !in 200..299) {
                            lastErr = "HTTP $code ($host:$port)"
                            continue
                        }
                        val out = ByteArrayOutputStream()
                        conn.inputStream.use { input ->
                            val buf = ByteArray(16 * 1024)
                            while (true) {
                                val n = input.read(buf)
                                if (n <= 0) break
                                out.write(buf, 0, n)
                            }
                        }
                        val bytes = out.toByteArray()
                        mainHandler.post { onResult(bytes, null) }
                        return@execute
                    } catch (e: Throwable) {
                        lastErr = "无法连接 $host:$port（${e.message ?: "超时"}）"
                    } finally {
                        try {
                            conn?.disconnect()
                        } catch (_: Throwable) {
                        }
                    }
                }
                if (round == 0) {
                    try {
                        Thread.sleep(400L)
                    } catch (_: InterruptedException) {
                    }
                }
            }
            mainHandler.post { onResult(null, lastErr) }
        }
    }

    fun disconnectHotspot() {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        try {
            cm?.bindProcessToNetwork(null)
        } catch (_: Throwable) {
        }
        val cb = networkCallback
        networkCallback = null
        boundNetwork = null
        if (cb != null && cm != null) {
            try {
                cm.unregisterNetworkCallback(cb)
            } catch (_: Throwable) {
            }
        }
    }

    fun release() {
        disconnectHotspot()
        stopHotspot()
        ioExecutor.shutdownNow()
    }
}
