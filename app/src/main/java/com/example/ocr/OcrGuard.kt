package com.example.ocr

import android.content.Context
import android.util.Log

/**
 * OCR 稳定性守卫（参考「刷了个题」的 RapidOcrRuntimeGuard 思路）：
 *
 * 1. 进程级崩溃/异常标记：OCR 引擎如果以 native 方式异常退出（ONNX/OpenCV 的 SIGSEGV 等），
 *    Java 层 finally 来不及执行，进程重启后通过 SharedPreferences 里残留的 activePid
 *    得知「上次识别没正常收尾」，据此自动降级到备用引擎；
 * 2. 运行期连续失败计数：主引擎连续识别失败或产出空结果达到阈值后，临时停用该引擎并回退。
 *
 * 使用同步 commit() 记录活跃标记，确保 native 崩溃前写入已落盘。
 */
object OcrGuard {

    private const val TAG = "OcrGuard"
    private const val PREFS = "ocr_runtime_guard"
    private const val KEY_ACTIVE_PID = "active_pid"
    private const val KEY_FAILED = "parallel_failed"
    private const val KEY_CONSECUTIVE_FAILURES = "consecutive_failures"
    private const val MAX_CONSECUTIVE_FAILURES = 3

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** 标记一次 OCR 任务开始（同步落盘，防止 native 崩溃来不及写）。 */
    fun markStarted(context: Context) {
        prefs(context).edit()
            .putInt(KEY_ACTIVE_PID, android.os.Process.myPid())
            .commit()
    }

    /** 标记一次 OCR 任务正常结束（仅清理活跃进程标记；连续失败降级由 [recordResult] 计数控制）。 */
    fun markFinished(context: Context, @Suppress("UNUSED_PARAMETER") success: Boolean) {
        prefs(context).edit()
            .remove(KEY_ACTIVE_PID)
            .apply()
    }

    /**
     * 检查上次进程是否异常退出于 OCR 任务中。
     * 返回 true 表示「上次 OCR 异常中断」，调用方应优先/强制使用备用引擎。
     */
    fun consumeInterrupted(context: Context): Boolean {
        val p = prefs(context)
        val activePid = p.getInt(KEY_ACTIVE_PID, 0)
        val myPid = android.os.Process.myPid()
        if (activePid != 0 && activePid != myPid) {
            p.edit().remove(KEY_ACTIVE_PID).putBoolean(KEY_FAILED, true).apply()
            Log.w(TAG, "检测到上次 OCR 进程异常退出（pid=$activePid），本次将优先使用备用引擎")
        }
        return p.getBoolean(KEY_FAILED, false)
    }

    fun clearFailure(context: Context) {
        prefs(context).edit().remove(KEY_FAILED).remove(KEY_CONSECUTIVE_FAILURES).apply()
    }

    /**
     * 记录一次识别结果；成功清零计数，连续失败达到阈值返回 true（建议降级），
     * 并在达到阈值时写入 FAILED 标记，让下一次 [OcrProcessor.open] 优先切到备用引擎。
     */
    fun recordResult(context: Context, success: Boolean): Boolean {
        val p = prefs(context)
        if (success) {
            if (p.getInt(KEY_CONSECUTIVE_FAILURES, 0) != 0) {
                p.edit().putInt(KEY_CONSECUTIVE_FAILURES, 0).apply()
            }
            return false
        }
        val count = p.getInt(KEY_CONSECUTIVE_FAILURES, 0) + 1
        val reached = count >= MAX_CONSECUTIVE_FAILURES
        p.edit()
            .putInt(KEY_CONSECUTIVE_FAILURES, count)
            .putBoolean(KEY_FAILED, reached || p.getBoolean(KEY_FAILED, false))
            .apply()
        Log.w(TAG, "OCR 连续失败 $count 次")
        return reached
    }

    fun consecutiveFailures(context: Context): Int =
        prefs(context).getInt(KEY_CONSECUTIVE_FAILURES, 0)
}
