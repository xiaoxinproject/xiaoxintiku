package com.example.ocr

import android.graphics.Bitmap
import android.graphics.RectF

/**
 * 单行 OCR 识别结果。
 * [box] 为图像坐标系下的包围盒，部分引擎可能不提供（为 null）。
 */
data class OcrLine(
    val text: String,
    val confidence: Float = 0f,
    val box: RectF? = null
)

/** 一次 OCR 调用的完整结果。 */
data class OcrResult(
    val lines: List<OcrLine>,
    val engine: OcrEngineType,
    val elapsedMs: Long = 0L
) {
    /** 按行拼接为纯文本，作为发给大模型的输入。 */
    val fullText: String
        get() = lines.map { it.text }.filter { it.isNotBlank() }.joinToString("\n").trim()

    val isEmpty: Boolean
        get() = lines.isEmpty() || fullText.isBlank()

    /** 平均置信度，用于判断识别质量是否值得采信。 */
    val averageConfidence: Float
        get() = if (lines.isEmpty()) 0f else lines.map { it.confidence }.average().toFloat()
}

/**
 * 可选的本地 OCR 引擎。
 *
 * 两种引擎的取舍（实测体积，arm64-v8a）：
 * - [MLKIT]      AAR 1.94 MB，自带离线模型，印刷体准确率高，手写偏弱
 * - [PADDLE_OCR] 模型 6.03 MB + onnxruntime 17.17 MB + opencv 22.27 MB，
 *                复杂版面、表格、手写显著更强
 */
enum class OcrEngineType(
    val displayName: String,
    val description: String
) {
    MLKIT(
        "ML Kit（轻量）",
        "Google ML Kit 中文识别，速度快、体积小，适合印刷体文档"
    ),
    PADDLE_OCR(
        "PP-OCRv6（高精度）",
        "PaddleOCR v6 端侧推理，复杂版面与手写体更强，占用空间较大"
    );

    companion object {
        fun fromName(name: String?): OcrEngineType =
            entries.firstOrNull { it.name == name } ?: PADDLE_OCR
    }
}

/** OCR 引擎统一接口，屏蔽 ML Kit 与 PaddleOCR 的实现差异。 */
interface OcrEngine {

    val type: OcrEngineType

    /**
     * 引擎是否可用。
     * PP-OCRv6 需要检查模型资源是否已内置；ML Kit 依赖已打包即可用。
     */
    suspend fun isAvailable(): Boolean

    /**
     * 对单张图片执行端到端识别（检测 + 识别）。
     * 实现需自行切到 IO 线程。
     */
    suspend fun recognize(bitmap: Bitmap): OcrResult

    /** 释放底层资源（ONNX session 等）。 */
    suspend fun close()
}