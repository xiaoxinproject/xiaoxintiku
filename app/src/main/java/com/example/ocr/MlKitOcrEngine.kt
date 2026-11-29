package com.example.ocr

import android.content.Context
import android.graphics.Bitmap
import android.graphics.RectF
import android.util.Log
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * 基于 Google ML Kit 的中文文字识别引擎。
 *
 * 采用 **bundled** 版本（模型随 AAR 打包），完全离线可用，不依赖 Google Play Services
 * 在运行时下载模型，符合「本地 OCR」的要求。
 *
 * 注意：ML Kit 的 `Text.Line` 不暴露逐行置信度，因此这里的 [OcrLine.confidence]
 * 统一返回 1.0f（ML Kit 内部已完成低质量结果过滤）。这样 [OcrSettings.getMinConfidence]
 * 的阈值过滤不会误杀 ML Kit 的有效结果。
 */
class MlKitOcrEngine(context: Context) : OcrEngine {

    private companion object {
        const val TAG = "MlKitOcrEngine"

        /** ML Kit 逐行不提供置信度，用满值避免被 minConfidence 误过滤。 */
        const val ASSUMED_CONFIDENCE = 1.0f
    }

    private val recognizer =
        TextRecognition.getClient(ChineseTextRecognizerOptions.Builder().build())

    override val type: OcrEngineType = OcrEngineType.MLKIT

    private var closed = false

    override suspend fun isAvailable(): Boolean = !closed

    override suspend fun recognize(bitmap: Bitmap): OcrResult = withContext(Dispatchers.Default) {
        check(!closed) { "ML Kit 引擎已释放" }

        val start = System.currentTimeMillis()
        val image = InputImage.fromBitmap(bitmap, 0)

        val text = suspendCancellableCoroutine { cont ->
            recognizer.process(image)
                .addOnSuccessListener { cont.resume(it) }
                .addOnFailureListener { cont.resumeWithException(it) }
            cont.invokeOnCancellation {
                // ML Kit 的 Task 无法取消，这里仅记录
                Log.d(TAG, "识别任务被取消")
            }
        }

        val lines = mutableListOf<OcrLine>()
        for (block in text.textBlocks) {
            for (line in block.lines) {
                val content = line.text.trim()
                if (content.isEmpty()) continue
                lines.add(
                    OcrLine(
                        text = content,
                        confidence = ASSUMED_CONFIDENCE,
                        box = line.boundingBox?.toRectF()
                    )
                )
            }
        }

        OcrResult(
            lines = lines,
            engine = OcrEngineType.MLKIT,
            elapsedMs = System.currentTimeMillis() - start
        )
    }

    private fun android.graphics.Rect.toRectF(): RectF =
        RectF(left.toFloat(), top.toFloat(), right.toFloat(), bottom.toFloat())

    override suspend fun close() {
        if (closed) return
        closed = true
        runCatching { recognizer.close() }
            .onFailure { Log.w(TAG, "关闭 ML Kit 识别器失败", it) }
    }
}