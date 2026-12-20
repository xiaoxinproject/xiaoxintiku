package com.example.util

import android.content.Context
import android.util.Base64
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

object WebDavSyncSettings {
    const val PREFS_NAME = "webdav_prefs"
    const val KEY_PRESET_IDX = "preset_idx"
    const val KEY_URL = "url"
    const val KEY_USER = "user"
    const val KEY_PASS = "pass"
    const val KEY_AUTO_SYNC_ENABLED = "auto_sync_enabled"
    const val KEY_AUTO_SYNC_INTERVAL_HOURS = "auto_sync_interval_hours"
    const val KEY_LAST_SYNC_TIME = "last_sync_time"
    const val KEY_LAST_SYNC_STATUS = "last_sync_status"

    val INTERVAL_OPTIONS = listOf(1, 6, 12, 24)

    data class Config(
        val presetIdx: Int,
        val url: String,
        val user: String,
        val pass: String,
        val autoSyncEnabled: Boolean,
        val intervalHours: Int,
        val lastSyncTime: Long,
        val lastSyncStatus: String,
    ) {
        val isComplete: Boolean
            get() = url.isNotBlank() && user.isNotBlank() && pass.isNotBlank()
    }

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun load(context: Context): Config {
        val p = prefs(context)
        val rawInterval = p.getInt(KEY_AUTO_SYNC_INTERVAL_HOURS, 24)
        val safeInterval = if (rawInterval in INTERVAL_OPTIONS) rawInterval else 24
        return Config(
            presetIdx = p.getInt(KEY_PRESET_IDX, 0).coerceIn(0, WebDavClient.PRESETS.lastIndex),
            url = p.getString(KEY_URL, WebDavClient.PRESETS[0].defaultUrl) ?: "",
            user = p.getString(KEY_USER, "") ?: "",
            pass = p.getString(KEY_PASS, "") ?: "",
            autoSyncEnabled = p.getBoolean(KEY_AUTO_SYNC_ENABLED, false),
            intervalHours = safeInterval,
            lastSyncTime = p.getLong(KEY_LAST_SYNC_TIME, 0L),
            lastSyncStatus = p.getString(KEY_LAST_SYNC_STATUS, "") ?: "",
        )
    }

    fun saveCredentials(context: Context, presetIdx: Int, url: String, user: String, pass: String) {
        prefs(context).edit()
            .putInt(KEY_PRESET_IDX, presetIdx)
            .putString(KEY_URL, url.trim())
            .putString(KEY_USER, user.trim())
            .putString(KEY_PASS, pass.trim())
            .apply()
    }

    fun setAutoSync(context: Context, enabled: Boolean, intervalHours: Int) {
        prefs(context).edit()
            .putBoolean(KEY_AUTO_SYNC_ENABLED, enabled)
            .putInt(KEY_AUTO_SYNC_INTERVAL_HOURS, intervalHours)
            .apply()
    }

    fun recordSyncResult(context: Context, success: Boolean, message: String) {
        val status = if (success) "成功：$message" else "失败：$message"
        prefs(context).edit()
            .putLong(KEY_LAST_SYNC_TIME, System.currentTimeMillis())
            .putString(KEY_LAST_SYNC_STATUS, status)
            .apply()
    }

    fun isSyncDue(config: Config, nowMs: Long = System.currentTimeMillis()): Boolean {
        if (!config.autoSyncEnabled || !config.isComplete) return false
        val intervalMs = config.intervalHours * 60L * 60L * 1000L
        return config.lastSyncTime <= 0L || (nowMs - config.lastSyncTime) >= intervalMs
    }

    fun formatTimestamp(timeMs: Long): String {
        if (timeMs <= 0L) return "尚未同步"
        return SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(timeMs))
    }
}

object WebDavClient {
    private const val TAG = "WebDavClient"
    internal const val BACKUP_FILENAME = "xiaoxin_quiz_backup.json"
    internal const val BACKUP_FILENAME_XXT = "xiaoxin_quiz_backup.xxt"
    private const val NUTSTORE_SUBDIR = "xiaoxintiku"
    private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    private val XXT_MEDIA_TYPE = "application/octet-stream".toMediaType()

    /** WebDAV 下载结果：优先 .xxt 容器，兼容旧版纯 JSON 备份。 */
    sealed class BackupPayload {
        class Xxt(val bytes: ByteArray) : BackupPayload()
        class LegacyJson(val json: String) : BackupPayload()
    }
    private val EMPTY_BODY = ByteArray(0).toRequestBody(null)

    private val client = OkHttpClient.Builder()
        .connectTimeout(25, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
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
            guide = "1. 注册/登录坚果云账号。\n2. 在「账户信息」->「安全选项」中，开启「第三方应用管理」，添加新应用以获得专门的「应用密码」。\n3. 在本软件中输入您的坚果云账号以及生成的应用密码，应用会自动在云端创建 xiaoxintiku 目录进行同步。"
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
            guide = "请输入您自建的 WebDAV 服务器（如群晖 Synology WebDAV、Nextcloud、AList 等）的完整地址（支持 HTTP/HTTPS）及账号密码。"
        )
    )

    private fun buildAuthHeader(username: String, password: String): String {
        val raw = "${username.trim()}:${password.trim()}"
        val encoded = Base64.encodeToString(raw.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
        return "Basic $encoded"
    }

    internal fun normalizeServerBase(serverUrl: String): String {
        var trimmed = serverUrl.trim()
        if (trimmed.isEmpty()) return ""
        if (!trimmed.startsWith("http://", ignoreCase = true) &&
            !trimmed.startsWith("https://", ignoreCase = true)
        ) {
            trimmed = "https://$trimmed"
        }
        // 如果用户误粘贴了备份文件名本身（.xxt 或旧版 .json），去掉文件名还原目录
        if (trimmed.endsWith("/$BACKUP_FILENAME_XXT", ignoreCase = true)) {
            trimmed = trimmed.removeSuffix(BACKUP_FILENAME_XXT)
        } else if (trimmed.endsWith("/$BACKUP_FILENAME", ignoreCase = true)) {
            trimmed = trimmed.removeSuffix(BACKUP_FILENAME)
        }
        return if (trimmed.endsWith("/")) trimmed else "$trimmed/"
    }

    /**
     * 计算目标备份目录与文件路径（默认使用 .xxt 容器）。
     * 坚果云禁止在根目录 /dav/ 下直接 PUT 文件（会返回 403/404），
     * 因此当地址以 /dav/ 结尾且未指定子目录时，自动使用 /dav/xiaoxintiku/。
     */
    internal fun resolveBackupPaths(serverUrl: String, fileName: String = BACKUP_FILENAME): Pair<String, String> {
        val base = normalizeServerBase(serverUrl)
        val isNutstoreRoot = base.contains("jianguoyun.com", ignoreCase = true) &&
            base.trimEnd('/').endsWith("/dav", ignoreCase = true)
        val targetDir = if (isNutstoreRoot) "$base$NUTSTORE_SUBDIR/" else base
        return targetDir to "$targetDir$fileName"
    }

    internal fun resolveXxtBackupPaths(serverUrl: String): Pair<String, String> =
        resolveBackupPaths(serverUrl, BACKUP_FILENAME_XXT)

    /** 尝试创建远程目录（已存在或服务器不支持 MKCOL 时静默放行）。 */
    private fun ensureDirectory(dirUrl: String, auth: String) {
        val request = Request.Builder()
            .url(dirUrl)
            .method("MKCOL", EMPTY_BODY)
            .header("Authorization", auth)
            .build()
        runCatching {
            client.newCall(request).execute().use { response ->
                Log.d(TAG, "MKCOL $dirUrl -> ${response.code}")
            }
        }.onFailure {
            Log.w(TAG, "MKCOL $dirUrl skipped: ${it.message}")
        }
    }

    internal fun statusErrorMessage(code: Int, action: String, detail: String = ""): String = when (code) {
        401 -> "登录验证失败 (401)，请确认账号或「应用密码」是否正确。"
        403 -> "无写入或访问权限 (403)，坚果云请确认使用「应用密码」且目录允许读写。"
        404 -> "目标路径不存在 (404)，请检查服务器地址是否包含正确的目录。"
        405 -> "服务器拒绝该操作 (405)，请检查 WebDAV 地址是否正确。"
        409 -> "远程目录不存在 (409)，请先在云端创建目标文件夹。"
        else -> {
            val suffix = if (detail.isNotBlank()) "（$detail）" else ""
            "WebDAV ${action}失败，服务器返回状态码: $code$suffix"
        }
    }

    /** 测试 WebDAV 连通性与账号权限。 */
    suspend fun testConnection(
        serverUrl: String,
        username: String,
        password: String,
    ): Result<String> = withContext(Dispatchers.IO) {
        val base = normalizeServerBase(serverUrl)
        if (base.isBlank() || base == "https://") {
            return@withContext Result.failure(IllegalArgumentException("请填写有效的 WebDAV 服务器地址"))
        }
        val auth = buildAuthHeader(username, password)
        val request = Request.Builder()
            .url(base)
            .method("PROPFIND", EMPTY_BODY)
            .header("Authorization", auth)
            .header("Depth", "0")
            .build()
        try {
            client.newCall(request).execute().use { response ->
                when {
                    response.code in listOf(200, 207, 204) -> {
                        Result.success("连接成功")
                    }
                    response.code == 405 -> {
                        // 部分服务不支持 PROPFIND，退回 GET 检测鉴权
                        val fallbackReq = Request.Builder()
                            .url(base)
                            .get()
                            .header("Authorization", auth)
                            .build()
                        client.newCall(fallbackReq).execute().use { r2 ->
                            if (r2.isSuccessful || r2.code == 404) {
                                Result.success("连接成功")
                            } else {
                                Result.failure(IOException(statusErrorMessage(r2.code, "连接", r2.message)))
                            }
                        }
                    }
                    else -> Result.failure(IOException(statusErrorMessage(response.code, "连接", response.message)))
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "WebDAV Test Failed", e)
            Result.failure(IOException("网络连接失败：${e.message ?: "请检查网络和服务器地址"}", e))
        }
    }

    /** 协程版上传统一 `.xxt` 备份容器（含配图、四态题目标记与 SHA-256 校验）。 */
    suspend fun uploadXxtBackupSuspend(
        serverUrl: String,
        username: String,
        password: String,
        archiveBytes: ByteArray,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val (targetDir, fullUrl) = resolveXxtBackupPaths(serverUrl)
        if (targetDir.isBlank() || targetDir == "https://") {
            return@withContext Result.failure(IllegalArgumentException("WebDAV 服务器地址无效"))
        }
        val auth = buildAuthHeader(username, password)
        ensureDirectory(targetDir, auth)

        val body = archiveBytes.toRequestBody(XXT_MEDIA_TYPE)
        val request = Request.Builder()
            .url(fullUrl)
            .put(body)
            .header("Authorization", auth)
            .build()

        try {
            client.newCall(request).execute().use { response ->
                if (response.isSuccessful || response.code in listOf(200, 201, 204)) {
                    Result.success(Unit)
                } else {
                    Log.e(TAG, "WebDAV XXT Upload Error ${response.code}: $fullUrl")
                    Result.failure(IOException(statusErrorMessage(response.code, "上传", response.message)))
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "WebDAV XXT Upload Failed", e)
            Result.failure(IOException("网络连接失败：${e.message ?: "请检查网络设置和 WebDAV 地址"}", e))
        }
    }

    /**
     * 协程版下载云端备份：优先读取 `.xxt` 容器；若 404 则回退读取旧版 `.json` 备份。
     * 返回 null 表示云端暂无任何备份文件。
     */
    suspend fun downloadXxtOrLegacyBackupSuspend(
        serverUrl: String,
        username: String,
        password: String,
    ): Result<BackupPayload?> = withContext(Dispatchers.IO) {
        val base = normalizeServerBase(serverUrl)
        if (base.isBlank() || base == "https://") {
            return@withContext Result.failure(IllegalArgumentException("WebDAV 服务器地址无效"))
        }
        val auth = buildAuthHeader(username, password)
        val (_, primaryXxtUrl) = resolveXxtBackupPaths(serverUrl)
        val (_, primaryJsonUrl) = resolveBackupPaths(serverUrl, BACKUP_FILENAME)
        val legacyRootXxtUrl = "$base$BACKUP_FILENAME_XXT"
        val legacyRootJsonUrl = "$base$BACKUP_FILENAME"

        val candidates = linkedMapOf<String, Boolean>().apply {
            put(primaryXxtUrl, true)
            put(legacyRootXxtUrl, true)
            put(primaryJsonUrl, false)
            put(legacyRootJsonUrl, false)
        }

        for ((candidateUrl, isXxt) in candidates) {
            val request = Request.Builder()
                .url(candidateUrl)
                .get()
                .header("Authorization", auth)
                .build()
            try {
                val outcome = client.newCall(request).execute().use { response ->
                    when {
                        response.code == 404 -> "NOT_FOUND" to null
                        response.isSuccessful -> {
                            val bytes = response.body?.bytes() ?: ByteArray(0)
                            if (bytes.isEmpty()) "EMPTY" to null
                            else "OK" to bytes
                        }
                        else -> "ERR_${response.code}" to statusErrorMessage(response.code, "下载", response.message)
                    }
                }
                when (outcome.first) {
                    "OK" -> {
                        val raw = outcome.second as ByteArray
                        return@withContext if (isXxt) {
                            Result.success(BackupPayload.Xxt(raw))
                        } else {
                            Result.success(BackupPayload.LegacyJson(String(raw, Charsets.UTF_8)))
                        }
                    }
                    "EMPTY" -> return@withContext Result.failure(IOException("备份文件为空，无可用导入数据。"))
                    "NOT_FOUND" -> continue
                    else -> return@withContext Result.failure(IOException((outcome.second as? String) ?: "下载备份失败"))
                }
            } catch (e: Exception) {
                Log.e(TAG, "WebDAV Download Failed: $candidateUrl", e)
                return@withContext Result.failure(IOException("网络下载失败：${e.message ?: "请检查网络是否畅通"}", e))
            }
        }
        Result.success(null)
    }

    /** 协程版上传备份 JSON。 */
    suspend fun uploadBackupSuspend(
        serverUrl: String,
        username: String,
        password: String,
        jsonContent: String,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val (targetDir, fullUrl) = resolveBackupPaths(serverUrl)
        if (targetDir.isBlank() || targetDir == "https://") {
            return@withContext Result.failure(IllegalArgumentException("WebDAV 服务器地址无效"))
        }
        val auth = buildAuthHeader(username, password)
        // 先确保目录存在（解决坚果云根目录禁止写入及自定义子目录不存在导致 403/409 的问题）
        ensureDirectory(targetDir, auth)

        val body = jsonContent.toRequestBody(JSON_MEDIA_TYPE)
        val request = Request.Builder()
            .url(fullUrl)
            .put(body)
            .header("Authorization", auth)
            .build()

        try {
            client.newCall(request).execute().use { response ->
                if (response.isSuccessful || response.code in listOf(200, 201, 204)) {
                    Result.success(Unit)
                } else {
                    Log.e(TAG, "WebDAV Upload Error ${response.code}: $fullUrl")
                    Result.failure(IOException(statusErrorMessage(response.code, "上传", response.message)))
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "WebDAV Upload Failed", e)
            Result.failure(IOException("网络连接失败：${e.message ?: "请检查网络设置和 WebDAV 地址"}", e))
        }
    }

    /** 协程版下载备份 JSON，返回 null 表示云端暂无备份文件（404）。 */
    suspend fun downloadBackupSuspend(
        serverUrl: String,
        username: String,
        password: String,
    ): Result<String?> = withContext(Dispatchers.IO) {
        val base = normalizeServerBase(serverUrl)
        val (_, primaryUrl) = resolveBackupPaths(serverUrl)
        if (base.isBlank() || base == "https://") {
            return@withContext Result.failure(IllegalArgumentException("WebDAV 服务器地址无效"))
        }
        val auth = buildAuthHeader(username, password)
        val legacyUrl = "$base$BACKUP_FILENAME"
        val urlsToTry = if (primaryUrl != legacyUrl) listOf(primaryUrl, legacyUrl) else listOf(primaryUrl)

        for (candidateUrl in urlsToTry) {
            val request = Request.Builder()
                .url(candidateUrl)
                .get()
                .header("Authorization", auth)
                .build()
            try {
                val outcome = client.newCall(request).execute().use { response ->
                    when {
                        response.code == 404 -> "NOT_FOUND" to null
                        response.isSuccessful -> {
                            val bodyText = response.body?.string().orEmpty()
                            if (bodyText.isNotBlank()) {
                                "OK" to bodyText
                            } else {
                                "EMPTY" to null
                            }
                        }
                        else -> "ERR_${response.code}" to statusErrorMessage(response.code, "下载", response.message)
                    }
                }
                when (outcome.first) {
                    "OK" -> return@withContext Result.success(outcome.second)
                    "EMPTY" -> return@withContext Result.failure(IOException("备份文件为空，无可用导入数据。"))
                    "NOT_FOUND" -> continue
                    else -> return@withContext Result.failure(IOException(outcome.second ?: "下载备份失败"))
                }
            } catch (e: Exception) {
                Log.e(TAG, "WebDAV Download Failed: $candidateUrl", e)
                return@withContext Result.failure(IOException("网络下载失败：${e.message ?: "请检查网络是否畅通"}", e))
            }
        }
        Result.success(null)
    }

    /** 兼容旧版回调接口：上传备份 JSON。 */
    fun uploadBackup(
        serverUrl: String,
        username: String,
        password: String,
        jsonContent: String,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        val (targetDir, fullUrl) = resolveBackupPaths(serverUrl)
        val auth = buildAuthHeader(username, password)
        val body = jsonContent.toRequestBody(JSON_MEDIA_TYPE)

        Thread {
            ensureDirectory(targetDir, auth)
            val request = Request.Builder()
                .url(fullUrl)
                .put(body)
                .header("Authorization", auth)
                .build()
            client.newCall(request).enqueue(object : okhttp3.Callback {
                override fun onFailure(call: okhttp3.Call, e: IOException) {
                    Log.e(TAG, "WebDAV Upload Failed", e)
                    onError("网络连接失败：${e.message ?: "请检查网络设置和 WebDAV 地址"}")
                }

                override fun onResponse(call: okhttp3.Call, response: okhttp3.Response) {
                    response.use {
                        if (response.isSuccessful || response.code in listOf(200, 201, 204)) {
                            onSuccess()
                        } else {
                            Log.e(TAG, "WebDAV Upload Response Error Code: ${response.code}")
                            onError(statusErrorMessage(response.code, "上传", response.message))
                        }
                    }
                }
            })
        }.start()
    }

    /** 兼容旧版回调接口：下载备份 JSON。 */
    fun downloadBackup(
        serverUrl: String,
        username: String,
        password: String,
        onSuccess: (String) -> Unit,
        onNotFound: () -> Unit,
        onError: (String) -> Unit
    ) {
        val base = normalizeServerBase(serverUrl)
        val (_, primaryUrl) = resolveBackupPaths(serverUrl)
        val auth = buildAuthHeader(username, password)
        val legacyUrl = "$base$BACKUP_FILENAME"
        val urls = if (primaryUrl != legacyUrl) listOf(primaryUrl, legacyUrl) else listOf(primaryUrl)

        fun tryUrl(index: Int) {
            if (index >= urls.size) {
                onNotFound()
                return
            }
            val request = Request.Builder()
                .url(urls[index])
                .get()
                .header("Authorization", auth)
                .build()
            client.newCall(request).enqueue(object : okhttp3.Callback {
                override fun onFailure(call: okhttp3.Call, e: IOException) {
                    Log.e(TAG, "WebDAV Download Failed", e)
                    onError("网络下载失败：${e.message ?: "请检查网络是否畅通"}")
                }

                override fun onResponse(call: okhttp3.Call, response: okhttp3.Response) {
                    response.use {
                        when {
                            response.code == 404 -> tryUrl(index + 1)
                            response.isSuccessful -> {
                                val bodyText = response.body?.string().orEmpty()
                                if (bodyText.isNotBlank()) onSuccess(bodyText)
                                else onError("备份文件为空，无可用导入数据。")
                            }
                            else -> onError(statusErrorMessage(response.code, "下载", response.message))
                        }
                    }
                }
            })
        }
        tryUrl(0)
    }
}
