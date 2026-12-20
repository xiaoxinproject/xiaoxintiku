package com.example.ocr

import android.content.Context
import android.graphics.Bitmap
import android.graphics.RectF
import android.util.Log
import com.paddle.ocr.PaddleOCR
import com.paddle.ocr.PaddleOCRConfig
import com.paddle.ocr.EngineConfig
import com.paddle.ocr.util.OpenCVUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 基于 PaddleOCR PP-OCRv6（ONNX Runtime）的本地识别引擎。
 *
 * 资源要求：
 * - 模型放在 `assets/models/det/inference.onnx` 与 `assets/models/rec/inference.onnx`；
 * - 识别字典放 `assets/models/rec/inference.yml`；
 * - 依赖 onnxruntime-android 与 opencv 的原生库。
 *
 * 模型缺失时 [isAvailable] 返回 false，[OcrProcessor] 会据此回退，
 * 不会让导入流程直接失败。
 */
class PaddleOcrEngine(private val context: Context) : OcrEngine {

    private companion object {
        const val TAG = "PaddleOcrEngine"

        // 与 ppocr-sdk 约定的 assets 路径保持一致
        const val DET_MODEL = "models/det/inference.onnx"
        const val DET_CONFIG = "models/det/inference.yml"
        const val REC_MODEL = "models/rec/inference.onnx"
        const val REC_CONFIG = "models/rec/inference.yml"
    }

    override val type: OcrEngineType = OcrEngineType.PADDLE_OCR

    private var ocr: PaddleOCR? = null
    private var initFailed: Throwable? = null
    private var closed = false

    /** 懒加载并缓存 PaddleOCR 实例；模型缺失时返回 null。 */
    private suspend fun ensureEngine(): PaddleOCR? {
        if (closed) return null
        ocr?.let { return it }
        if (initFailed != null) return null

        return try {
            // OpenCV 的 .so 动态依赖 libc++_shared.so。
            // APK 内的 so 经由 classloader 从压缩包中加载时，linker 不一定会自动
            // 解析到同包内的其他 so，会出现
            //   dlopen failed: cannot locate symbol "__lttf2" referenced by libopencv_java4.so
            // 因此这里先显式预加载 C++ 运行时，再加载 OpenCV。
            runCatching { System.loadLibrary("c++_shared") }
                .onFailure { Log.w(TAG, "预加载 libc++_shared.so 失败：${it.message}") }

            // 官方要求：必须在 create() 之前加载 OpenCV 原生库，
            // 否则预处理阶段会抛 UnsatisfiedLinkError。
            if (!OpenCVUtils.init(context)) {
                throw IllegalStateException("OpenCV 原生库加载失败（当前 ABI 可能未打包 .so）")
            }

            val created = PaddleOCR.create(
                context = context,
                config = PaddleOCRConfig(),
                engineConfig = EngineConfig(numThreads = 4),
                detModelAssetPath = DET_MODEL,
                recModelAssetPath = REC_MODEL,
                recConfigAssetPath = REC_CONFIG,
                detConfigAssetPath = DET_CONFIG
            )
            Log.i(TAG, "PP-OCRv6 加载完成，冷启动 ${created.coldLoadTimeMs}ms")
            ocr = created
            created
        } catch (t: Throwable) {
            // 常见原因：assets 中缺模型、ABI 无对应 .so
            Log.e(TAG, "PP-OCRv6 初始化失败，将回退到其他引擎", t)
            initFailed = t
            null
        }
    }

    override suspend fun isAvailable(): Boolean {
        if (closed) return false
        if (assetsModelPresent().not()) return false
        return ensureEngine() != null
    }

    /** 检查模型资源是否齐全，避免无谓地加载 ONNX Runtime。 */
    private fun assetsModelPresent(): Boolean = try {
        context.assets.open(DET_MODEL).close()
        context.assets.open(REC_MODEL).close()
        context.assets.open(REC_CONFIG).close()
        true
    } catch (t: Throwable) {
        Log.w(TAG, "PP-OCRv6 模型资源缺失: ${t.message}")
        false
    }

    override suspend fun recognize(bitmap: Bitmap): OcrResult = withContext(Dispatchers.Default) {
        check(!closed) { "PP-OCRv6 引擎已释放" }
        val engine = ensureEngine()
            ?: throw IllegalStateException("PP-OCRv6 不可用：${initFailed?.message ?: "模型缺失"}")

        val start = System.currentTimeMillis()
        val run = engine.recognize(bitmap)

        val lines = run.results.map { item ->
            OcrLine(
                text = item.text.trim(),
                confidence = item.confidence,
                box = item.box.toRectF()
            )
        }.filter { it.text.isNotEmpty() }

        OcrResult(
            lines = lines,
            engine = OcrEngineType.PADDLE_OCR,
            elapsedMs = System.currentTimeMillis() - start
        )
    }

    /** 四点多边形转轴对齐包围盒。 */
    private fun com.paddle.ocr.model.OCRBox.toRectF(): RectF? {
        if (points.isEmpty()) return null
        val xs = points.map { it.x }
        val ys = points.map { it.y }
        return RectF(xs.min(), ys.min(), xs.max(), ys.max())
    }

    override suspend fun close() {
        if (closed) return
        closed = true
        runCatching { ocr?.release() }
            .onFailure { Log.w(TAG, "释放 PP-OCRv6 资源失败", it) }
        ocr = null
    }
}