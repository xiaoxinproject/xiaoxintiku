package com.example.util

import com.example.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * 应用更新检查：按多源镜像顺序读取静态 update.json 清单并与当前 versionCode 比较。
 *
 * 清单格式（兼容常见静态托管）：
 * ```json
 * { "versionCode": 2, "versionName": "1.1.0", "changelog": "...", "downloadUrl": "...", "force": false }
 * ```
 * 未知字段忽略；单个源失败或解析失败时静默跳过并尝试下一个镜像源。
 */
data class UpdateInfo(
    val versionCode: Int,
    val versionName: String,
    val changelog: String = "",
    val downloadUrl: String = "",
    val force: Boolean = false,
)

object UpdateChecker {

    /**
     * 默认多源清单地址：优先国内可达的 jsDelivr / Gitee 镜像，GitHub Raw 兜底。
     * 发布前请确认对应仓库与分支下的 `update.json` 已更新。
     */
    var manifestUrls: List<String> = listOf(
        "https://cdn.jsdelivr.net/gh/xiaoxinproject/xiaoxintiku@main/update.json",
        "https://gitee.com/xiaoxinproject/xiaoxintiku/raw/main/update.json",
        "https://raw.githubusercontent.com/xiaoxinproject/xiaoxintiku/main/update.json",
    )

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    /** 纯逻辑：判断远端版本是否比当前版本新。 */
    fun isNewer(remoteVersionCode: Int, currentVersionCode: Int = BuildConfig.VERSION_CODE): Boolean =
        remoteVersionCode > currentVersionCode

    /** 解析 update.json 文本 -> UpdateInfo；格式不合法的字段回退默认值。 */
    fun parseManifest(json: String): UpdateInfo? {
        return runCatching {
            val obj = JSONObject(json)
            val code = obj.optInt("versionCode", 0)
            if (code <= 0) return null
            UpdateInfo(
                versionCode = code,
                versionName = obj.optString("versionName", ""),
                changelog = obj.optString("changelog", obj.optString("changes", "")),
                downloadUrl = obj.optString("downloadUrl", obj.optString("url", "")),
                force = obj.optBoolean("force", false),
            )
        }.getOrNull()
    }

    /**
     * 多源顺序回退检查（纯逻辑，便于 JVM 单元测试）：
     * 依次调用 [fetcher] 拉取清单文本，跳过失败、解析错误与非更新版本，返回首个更新版本。
     */
    internal fun fetchFirstNewer(
        urls: List<String>,
        currentVersionCode: Int,
        fetcher: (String) -> String?,
    ): UpdateInfo? {
        for (url in urls) {
            val body = runCatching { fetcher(url) }.getOrNull() ?: continue
            val info = parseManifest(body) ?: continue
            if (isNewer(info.versionCode, currentVersionCode)) return info
        }
        return null
    }

    /** 依次尝试清单地址，返回第一个有效且更新的版本；没有更新时返回 null。 */
    suspend fun checkForUpdate(currentVersionCode: Int = BuildConfig.VERSION_CODE): UpdateInfo? =
        withContext(Dispatchers.IO) {
            fetchFirstNewer(manifestUrls, currentVersionCode) { url ->
                val request = Request.Builder().url(url).build()
                client.newCall(request).execute().use { resp ->
                    if (!resp.isSuccessful) null else resp.body?.string()
                }
            }
        }
}
