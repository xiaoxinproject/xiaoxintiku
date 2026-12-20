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
     * 逐页/逐图增量识别器：扫描件 PDF 每渲染一页就可立即识别并回收位图，
     * 不必一次性保留整本 PDF 的所有位图（旧路径 10 页以上会丢题，且大页数容易 OOM）。
     *
     * 用法：`val session = OcrProcessor.open(context); session.recognize(bitmap); ... session.result()`
     */
    class PageRecognizer internal constructor(
        private val type: OcrEngineType,
        private val minConfidence: Float,
        private val recognizePage: suspend (Bitmap) -> OcrResult?,
    ) {
        private val merged = mutableListOf<OcrLine>()
        private var totalMs = 0L
        private var pages = 0

        /** 识别一页并合并其阅读顺序重排后的行；失败返回 null（不影响后续页）。 */
        suspend fun recognize(bitmap: Bitmap): OcrResult? {
            val result = recognizePage(bitmap) ?: return null
            pages++
            totalMs += result.elapsedMs
            // 扫描试卷常为左右双栏：先按包围盒重排单页阅读顺序（双栏先左后右、
            // 单栏按视觉行），再合并到全文，避免左右两栏文字交错错位。
            val orderedLines = OcrReadingOrder.reorder(result.lines, bitmap.width)
            orderedLines
                .filter { it.text.isNotBlank() && it.confidence >= minConfidence }
                .forEach { merged.add(it) }

            Log.d(
                TAG,
                "第 $pages 页/图: ${result.lines.size} 行, 累计 ${merged.size} 行, ${result.elapsedMs}ms"
            )
            return result
        }

        val pageCount: Int get() = pages

        /** 汇总当前已识别的全部行；一行都没有时返回 null。 */
        fun result(): OcrResult? {
            if (merged.isEmpty()) return null
            return OcrResult(lines = merged.toList(), engine = type, elapsedMs = totalMs)
        }
    }

    /**
     * 打开一次识别会话（懒加载引擎）；指定引擎不可用时自动回退到另一个可用引擎，
     * 两个都不可用时返回 null（调用方可回退到多模态直传）。
     *
     * D4 稳定性守卫：若检测到上次 OCR 进程异常退出（[OcrGuard.consumeInterrupted]），
     * 本次会优先使用备用引擎（避免同一原生库再次把进程带崩）；识别过程中连续失败
     * 达到阈值后也会在下次会话自动切换引擎。
     */
    suspend fun open(
        context: Context,
        type: OcrEngineType = OcrSettings.getEngine(context),
    ): PageRecognizer? {
        val appCtx = context.applicationContext
        val interrupted = OcrGuard.consumeInterrupted(appCtx)
        // 候选引擎顺序：异常中断时把另一个引擎放前面（降级），否则按用户配置优先
        val fallbackType = OcrEngineType.entries.firstOrNull { it != type }
        val order = if (interrupted && fallbackType != null) listOf(fallbackType, type) else listOf(type) + listOfNotNull(fallbackType)

        var actualType: OcrEngineType? = null
        var actualEngine: OcrEngine? = null
        for (candidate in order) {
            val e = engine(appCtx, candidate)
            if (e != null) {
                actualType = candidate
                actualEngine = e
                break
            }
        }
        if (actualType == null || actualEngine == null) {
            Log.e(TAG, "无可用 OCR 引擎（${type.displayName} 初始化失败且无回退）")
            return null
        }
        if (actualType != type) {
            Log.w(TAG, "${type.displayName} 不可用/上次异常中断，本次改用 ${actualType.displayName}${if (interrupted) "（崩溃降级）" else ""}")
        }
        if (interrupted) OcrGuard.clearFailure(appCtx)

        val minConfidence = OcrSettings.getMinConfidence(appCtx)
        val engineRef = actualEngine
        val typeRef = actualType
        return PageRecognizer(typeRef, minConfidence) { bitmap ->
            OcrGuard.markStarted(appCtx)
            val res = runCatching { engineRef.recognize(bitmap) }
                .onFailure { Log.e(TAG, "图片识别失败", it) }
                .getOrNull()
            val ok = res != null && !res.isEmpty
            OcrGuard.markFinished(appCtx, ok)
            val shouldDowngrade = OcrGuard.recordResult(appCtx, ok)
            if (shouldDowngrade) {
                Log.w(TAG, "OCR 连续失败，已标记下次会话切换引擎")
            }
            res
        }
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
        val session = open(context, type) ?: return@withContext null
        for (bitmap in bitmaps) {
            session.recognize(bitmap)
        }
        return@withContext session.result()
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
