package com.example.util

import android.util.Base64
import android.util.Log
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

object WebDavClient {
    private const val TAG = "WebDavClient"
    
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .build()

    // Presets for China-accessible sync platforms
    data class PresetServer(
        val name: String,
        val defaultUrl: String,
        val guide: String
    )

    val PRESETS = listOf(
        PresetServer(
            name = "坚果云 (Nutstore)",
            defaultUrl = "https://dav.jianguoyun.com/dav/",
            guide = "1. 注册/登录坚果云账号。\n2. 在「账户信息」->「安全选项」中，开启「第三方应用管理」，添加新应用以获得专门的「应用密码」。\n3. 在本软件中输入您的坚果云账号以及生成的应用密码进行同步。"
        ),
        PresetServer(
            name = "OneDrive WebDAV",
            defaultUrl = "https://d.docs.live.net/",
            guide = "1. 登录微软 OneDrive 网页版，复制地址栏中 cid= 后面的一串 16 进制字符（例如: 5A1C234D5678EFB9）。\n2. 将该字符拼接到通用地址尾部（例: https://d.docs.live.net/您的CID/ ）。\n3. 使用微软账号和您的「应用密码」(若开启双重验证) 或常规密码进行登录。"
        ),
        PresetServer(
            name = "InfiniCLOUD (日式免费云)",
            defaultUrl = "https://terracloud.jp/dav/",
            guide = "1. 注册并登录 InfiniCLOUD (原 TeraCLOUD)。\n2. 在「My Page」开启「Connection with Apps」或「WebDAV Connection」。\n3. 复制 WebDAV Connection URL，并使用系统提供的 WebDAV 密码和用户名登录。"
        ),
        PresetServer(
            name = "自定义 WebDAV",
            defaultUrl = "https://",
            guide = "请输入您自建的 WebDAV 服务器（如群晖 Synology WebDAV、Nextcloud 等）的完整 HTTPS 地址及账号密码。"
        )
    )

    /**
     * Upload backup JSON to WebDAV server
     */
    fun uploadBackup(
        serverUrl: String,
        username: String,
        password: String,
        jsonContent: String,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        val auth = Base64.encodeToString("$username:$password".toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
        val fullUrl = buildFullUrl(serverUrl, "xiaoxin_quiz_backup.json")
        
        val mediaType = "application/json; charset=utf-8".toMediaType()
        val body = jsonContent.toRequestBody(mediaType)
        
        val request = Request.Builder()
            .url(fullUrl)
            .put(body)
            .addHeader("Authorization", "Basic $auth")
            .addHeader("Content-Type", "application/json")
            .build()
            
        client.newCall(request).enqueue(object : okhttp3.Callback {
            override fun onFailure(call: okhttp3.Call, e: IOException) {
                Log.e(TAG, "WebDAV Upload Failed", e)
                onError("网络连接失败，请检查您的网络设置和 WebDAV 地址是否能连通。")
            }

            override fun onResponse(call: okhttp3.Call, response: okhttp3.Response) {
                response.use {
                    if (response.isSuccessful || response.code == 200 || response.code == 201 || response.code == 204) {
                        onSuccess()
                    } else {
                        Log.e(TAG, "WebDAV Upload Response Error Code: ${response.code}")
                        if (response.code == 401) {
                            onError("WebDAV 登录验证失败，请确认账号或应用密码是否正确。")
                        } else {
                            onError("WebDAV 上传失败，服务器返回状态码: ${response.code}")
                        }
                    }
                }
            }
        })
    }

    /**
     * Download backup JSON from WebDAV server
     */
    fun downloadBackup(
        serverUrl: String,
        username: String,
        password: String,
        onSuccess: (String) -> Unit,
        onNotFound: () -> Unit,
        onError: (String) -> Unit
    ) {
        val auth = Base64.encodeToString("$username:$password".toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
        val fullUrl = buildFullUrl(serverUrl, "xiaoxin_quiz_backup.json")
        
        val request = Request.Builder()
            .url(fullUrl)
            .get()
            .addHeader("Authorization", "Basic $auth")
            .build()
            
        client.newCall(request).enqueue(object : okhttp3.Callback {
            override fun onFailure(call: okhttp3.Call, e: IOException) {
                Log.e(TAG, "WebDAV Download Failed", e)
                onError("网络下载失败，请检查网络是否畅通。")
            }

            override fun onResponse(call: okhttp3.Call, response: okhttp3.Response) {
                response.use {
                    if (response.code == 404) {
                        onNotFound()
                    } else if (response.isSuccessful) {
                        val bodyText = response.body?.string() ?: ""
                        if (bodyText.isNotBlank()) {
                            onSuccess(bodyText)
                        } else {
                            onError("备份文件为空，无可用导入数据。")
                        }
                    } else {
                        Log.e(TAG, "WebDAV Download Response Error Code: ${response.code}")
                        if (response.code == 401) {
                            onError("WebDAV 登录验证失败，请核对您的账号和密码。")
                        } else {
                            onError("下载备份失败，错误代码: ${response.code}")
                        }
                    }
                }
            }
        })
    }

    private fun buildFullUrl(serverUrl: String, filename: String): String {
        val trimmed = serverUrl.trim()
        return if (trimmed.endsWith("/")) {
            "$trimmed$filename"
        } else {
            "$trimmed/$filename"
        }
    }
}
