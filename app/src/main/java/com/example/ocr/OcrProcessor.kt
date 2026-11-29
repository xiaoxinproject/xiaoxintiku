package com.example.ocr

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import com.example.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * 本地 OCR 的统一入口。
 *
 * 职责：
 * 1. 按 [OcrSettings] 的配置懒加载对应引擎，并在切换引擎时释放旧实例；
 * 2. 对多张图片串行识别（OCR 引擎本身不是线程安全的）；
 * 3. 任一引擎不可用时返回 null，由调用方回退到「直接调用多模态大模型」的旧路径。
 */
object OcrProcessor {

    private const val TAG = "OcrProcessor"

    private val lock = Mutex()
    private var cachedEngine: OcrEngine? = null
    private var cachedType: OcrEngineType? = null

    /** 获取（或创建）指定引擎实例。 */
    private suspend fun engine(context: Context, type: OcrEngineType): OcrEngine? = lock.withLock {
        if (cachedEngine != null && cachedType == type) return cachedEngine

        // 引擎切换或首次创建：先释放旧的
        cachedEngine?.let {
            runCatching { it.close() }.onFailure { e ->
                Log.w(TAG, "释放旧 OCR 引擎失败", e)
            }
        }
        cachedEngine = null
        cachedType = null

        val created = createEngine(context.applicationContext, type)
        if (created != null && created.isAvailable()) {
            cachedEngine = created
            cachedType = type
        } else {
            created?.let { runCatching { it.close() } }
        }
        cachedEngine
    }

    private fun createEngine(context: Context, type: OcrEngineType): OcrEngine? = when (type) {
        OcrEngineType.MLKIT -> runCatching { MlKitOcrEngine(context) }
            .onFailure { Log.e(TAG, "ML Kit 引擎初始化失败", it) }
            .getOrNull()

        OcrEngineType.PADDLE_OCR -> runCatching { PaddleOcrEngine(context) }
            .onFailure { Log.e(TAG, "PP-OCRv6 引擎初始化失败", it) }
            .getOrNull()
    }

    /**
     * 识别多张图片并合并文本。
     *
     * @return 合并后的结果；OCR 未启用、引擎不可用或全部识别为空时返回 null，
     *         调用方可据此回退到多模态直传。
     */
    suspend fun recognizeAll(
        context: Context,
        bitmaps: List<Bitmap>,
        type: OcrEngineType = OcrSettings.getEngine(context)
    ): OcrResult? = withContext(Dispatchers.Default) {
        if (bitmaps.isEmpty()) return@withContext null

        val engine = engine(context, type) ?: return@withContext null
        val minConfidence = OcrSettings.getMinConfidence(context)

        val merged = mutableListOf<OcrLine>()
        var totalMs = 0L

        for ((index, bitmap) in bitmaps.withIndex()) {
            val result = runCatching { engine.recognize(bitmap) }
                .onFailure { Log.e(TAG, "第 ${index + 1} 张图片识别失败", it) }
                .getOrNull() ?: continue

            totalMs += result.elapsedMs
            result.lines
                .filter { it.text.isNotBlank() && it.confidence >= minConfidence }
                .forEach { merged.add(it) }

            Log.d(
                TAG,
                "图 ${index + 1}/${bitmaps.size}: ${result.lines.size} 行, " +
                    "保留 ${merged.size} 行, ${result.elapsedMs}ms"
            )
        }

        if (merged.isEmpty()) return@withContext null

        val result = OcrResult(lines = merged, engine = type, elapsedMs = totalMs)
        // 仅在调试包打印预览：用户文档内容不应写入 logcat
        if (BuildConfig.DEBUG) {
            Log.d(TAG, "OCR 全文预览[${type.displayName}]: ${result.fullText.take(300)}")
        }
        return@withContext result
    }

    /** 释放当前引擎，通常在应用退出或切换引擎后调用。 */
    suspend fun release() {
        lock.withLock {
            cachedEngine?.let { runCatching { it.close() } }
            cachedEngine = null
            cachedType = null
        }
    }
}