package com.example.sync

import android.content.Context
import android.util.Log
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.BuildConfig
import com.example.data.AppDatabase
import com.example.data.QuestionStateStore
import com.example.importer.XxtMerger
import com.example.util.QuestionImageStore
import com.example.util.WebDavClient
import com.example.util.WebDavSyncSettings
import java.util.concurrent.TimeUnit

/**
 * 后台 WebDAV 自动同步 Worker（基于 WorkManager）。
 *
 * 相比旧版前台 `LaunchedEffect` 轮询：
 * - 切后台、锁屏或进程被回收后由系统按周期重新唤醒执行；
 * - 自动约束网络连接（`NetworkType.CONNECTED`），离线不空耗电量；
 * - 失败支持指数退避重试（最多 3 次）。
 * - 上传内容统一为 `.xxt` v2 容器（含配图、四态题目标记、版本号与 SHA-256 校验）。
 */
class WebDavSyncWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val cfg = WebDavSyncSettings.load(applicationContext)
        if (!cfg.autoSyncEnabled || !cfg.isComplete) {
            return Result.success()
        }

        return try {
            val dao = AppDatabase.getDatabase(applicationContext).quizDao()
            val docs = dao.getAllDocumentsOnce()
            if (docs.isEmpty()) {
                return Result.success()
            }
            val attempts = dao.getAllAttemptsOnce()
            val images = QuestionImageStore.readAll(applicationContext)
            val archiveBytes = XxtMerger.buildBackup(
                documents = docs,
                attempts = attempts,
                masteredKeys = QuestionStateStore.getMastered(applicationContext),
                images = images,
                favoriteKeys = QuestionStateStore.getFavorite(applicationContext),
                importantKeys = QuestionStateStore.getImportant(applicationContext),
                slashedKeys = QuestionStateStore.getSlashed(applicationContext),
                appVersionName = BuildConfig.VERSION_NAME,
                appVersionCode = BuildConfig.VERSION_CODE,
                dbVersion = 2,
            )

            val uploadResult = WebDavClient.uploadXxtBackupSuspend(
                serverUrl = cfg.url,
                username = cfg.user,
                password = cfg.pass,
                archiveBytes = archiveBytes,
            )
            uploadResult.fold(
                onSuccess = {
                    WebDavSyncSettings.recordSyncResult(
                        applicationContext,
                        true,
                        "后台已备份 ${docs.size} 个题库（.xxt）",
                    )
                    Result.success()
                },
                onFailure = { err ->
                    val msg = err.message ?: "网络异常"
                    WebDavSyncSettings.recordSyncResult(applicationContext, false, msg)
                    Log.w(TAG, "WebDAV background sync failed (attempt $runAttemptCount): $msg")
                    if (runAttemptCount < MAX_RETRIES) Result.retry() else Result.failure()
                },
            )
        } catch (e: Exception) {
            Log.e(TAG, "WebDAV background sync crashed", e)
            WebDavSyncSettings.recordSyncResult(applicationContext, false, e.message ?: "后台同步异常")
            if (runAttemptCount < MAX_RETRIES) Result.retry() else Result.failure()
        }
    }

    companion object {
        private const val TAG = "WebDavSyncWorker"
        private const val MAX_RETRIES = 3
    }
}

/** WorkManager 定时任务调度入口。 */
object WebDavSyncScheduler {
    private const val PERIODIC_WORK_NAME = "xiaoxintiku_webdav_periodic_sync"
    private const val IMMEDIATE_WORK_NAME = "xiaoxintiku_webdav_immediate_sync"

    private fun networkConstraints(): Constraints = Constraints.Builder()
        .setRequiredNetworkType(NetworkType.CONNECTED)
        .build()

    /**
     * 按配置启用或取消周期性后台 WebDAV 备份。
     * 注意：WorkManager 周期任务最小间隔为 15 分钟，这里按用户选择的小时数调度（至少 1 小时）。
     */
    fun schedule(context: Context, enabled: Boolean, intervalHours: Int) {
        val wm = WorkManager.getInstance(context.applicationContext)
        if (!enabled) {
            wm.cancelUniqueWork(PERIODIC_WORK_NAME)
            return
        }
        val safeHours = intervalHours.coerceAtLeast(1).toLong()
        val request = PeriodicWorkRequestBuilder<WebDavSyncWorker>(safeHours, TimeUnit.HOURS)
            .setConstraints(networkConstraints())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.MINUTES)
            .build()
        wm.enqueueUniquePeriodicWork(
            PERIODIC_WORK_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            request,
        )
    }

    /** 若当前已到期且已启用自动同步，立即派发一次后台同步任务。 */
    fun enqueueIfDue(context: Context) {
        val cfg = WebDavSyncSettings.load(context)
        if (!cfg.autoSyncEnabled || !cfg.isComplete || !WebDavSyncSettings.isSyncDue(cfg)) return
        val wm = WorkManager.getInstance(context.applicationContext)
        val request = OneTimeWorkRequestBuilder<WebDavSyncWorker>()
            .setConstraints(networkConstraints())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 10, TimeUnit.MINUTES)
            .build()
        wm.enqueueUniqueWork(
            IMMEDIATE_WORK_NAME,
            ExistingWorkPolicy.KEEP,
            request,
        )
    }
}
