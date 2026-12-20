package com.example.ocr.layout

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.util.Log
import com.example.ocr.OcrBox
import java.io.Closeable
import java.nio.FloatBuffer
import kotlin.math.max
import kotlin.math.min

/**
 * PP-DocLayout-S 版面分析（可选能力，模型缺失时静默降级）。
 *
 * 模型：4.7MB ONNX，输入 `image [1,3,480,480]` + `scale_factor [1,2]`（[s,s]），
 * 输出 `[N,6]` 行 = [labelId, score, x1, y1, x2, y2]（原图坐标）+ `[1]` 有效行数。
 *
 * 参考实现（ShuaLeGeTi LayoutNet.cpp）的结论：
 * - 必须 letterbox 保比例补白到 480×480，直接拉伸会让模型退化成整页一个大框；
 * - raw 输出恒为 100 行，先按 score 过滤再按类别 NMS(>0.5)。
 */
class LayoutEngine(private val context: Context, private val numThreads: Int = 2) : Closeable {

    private var env: OrtEnvironment? = null
    private var session: OrtSession? = null
    private var inputImageName = "image"
    private var inputScaleName = "scale_factor"
    private var closed = false

    /** 模型缺失或加载失败时为 false，调用方应降级为「不做版面分析」。 */
    val available: Boolean
        get() = session != null && !closed

    @Synchronized
    private fun ensureLoaded(): Boolean {
        if (closed) return false
        if (session != null) return true
        return try {
            val raw = context.assets.open(MODEL_PATH).use { it.readBytes() }
            val e = OrtEnvironment.getEnvironment()
            val opts = OrtSession.SessionOptions().apply {
                setIntraOpNumThreads(numThreads.coerceAtLeast(1))
                setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
            }
            val s = try {
                e.createSession(raw, opts)
            } finally {
                opts.close()
            }
            env = e
            session = s
            val names = s.inputNames.toList()
            if (names.size >= 2) {
                inputImageName = names[0]
                inputScaleName = names[1]
            }
            Log.i(TAG, "PP-DocLayout-S 加载完成，inputs=$names")
            true
        } catch (t: Throwable) {
            Log.w(TAG, "版面模型不可用，将不做版面分析: ${t.message}")
            false
        }
    }

    /**
     * 分析一页位图，返回原始区域；模型不可用或失败时返回空列表。
     */
    fun detect(bitmap: Bitmap, scoreThresh: Float = 0.3f): List<LayoutRegion> {
        if (!ensureLoaded()) return emptyList()
        val e = env ?: return emptyList()
        val s = session ?: return emptyList()
        return try {
            val srcW = bitmap.width
            val srcH = bitmap.height
            if (srcW <= 0 || srcH <= 0) return emptyList()

            // letterbox 到 480x480 白底、左上贴边
            val scale = min(INPUT_SIZE.toFloat() / srcW, INPUT_SIZE.toFloat() / srcH)
            val newW = max(1, (srcW * scale).toInt())
            val newH = max(1, (srcH * scale).toInt())
            val scaled = Bitmap.createScaledBitmap(bitmap, newW, newH, true)
            val canvas = Bitmap.createBitmap(INPUT_SIZE, INPUT_SIZE, Bitmap.Config.ARGB_8888)
            val canvasPixels = IntArray(INPUT_SIZE * INPUT_SIZE) { Color.WHITE }
            canvas.setPixels(canvasPixels, 0, INPUT_SIZE, 0, 0, INPUT_SIZE, INPUT_SIZE)
            val scaledPixels = IntArray(newW * newH)
            scaled.getPixels(scaledPixels, 0, newW, 0, 0, newW, newH)
            canvas.setPixels(scaledPixels, 0, INPUT_SIZE, 0, 0, newW, newH)
            if (scaled !== bitmap) runCatching { scaled.recycle() }

            // HWC ARGB -> CHW float RGB，ImageNet 归一化
            val plane = INPUT_SIZE * INPUT_SIZE
            val values = FloatArray(3 * plane)
            val rLut = FloatArray(256) { ((it / 255f) - MEAN[0]) / STD[0] }
            val gLut = FloatArray(256) { ((it / 255f) - MEAN[1]) / STD[1] }
            val bLut = FloatArray(256) { ((it / 255f) - MEAN[2]) / STD[2] }
            val pixels = IntArray(INPUT_SIZE * INPUT_SIZE)
            canvas.getPixels(pixels, 0, INPUT_SIZE, 0, 0, INPUT_SIZE, INPUT_SIZE)
            for (i in 0 until plane) {
                val p = pixels[i]
                values[i] = rLut[(p shr 16) and 0xFF]
                values[plane + i] = gLut[(p shr 8) and 0xFF]
                values[2 * plane + i] = bLut[p and 0xFF]
            }
            canvas.recycle()

            val imageTensor = OnnxTensor.createTensor(
                e, FloatBuffer.wrap(values), longArrayOf(1, 3, INPUT_SIZE.toLong(), INPUT_SIZE.toLong())
            )
            val scaleTensor = OnnxTensor.createTensor(
                e, FloatBuffer.wrap(floatArrayOf(scale, scale)), longArrayOf(1, 2)
            )
            val result = try {
                s.run(mapOf(inputImageName to imageTensor, inputScaleName to scaleTensor))
            } finally {
                imageTensor.close()
                scaleTensor.close()
            }

            val regions = ArrayList<LayoutRegion>()
            result.use { outputs ->
                val valuesList = outputs.toList()
                if (valuesList.isEmpty()) return@use
                val det = (valuesList[0].value as? OnnxTensor) ?: return@use
                val detBuffer = det.floatBuffer
                val detShape = det.info.shape
                val cols = if (detShape.size >= 2) detShape[1].toInt() else 6
                val total = detBuffer.remaining()
                if (cols < 6 || total < 6) return@use
                val rows = total / cols
                detBuffer.rewind()
                val flat = FloatArray(total)
                detBuffer.get(flat)

                var count = rows
                if (valuesList.size >= 2) {
                    val numT = valuesList[1].value as? OnnxTensor
                    if (numT != null) {
                        val n = numT.intBuffer.apply { rewind() }.get(0)
                        if (n in 1 until rows) count = n
                    }
                }

                val raw = ArrayList<Pair<Int, LayoutRegion>>(count)
                for (i in 0 until count) {
                    val base = i * cols
                    val labelId = flat[base].toInt()
                    val score = flat[base + 1]
                    if (score < scoreThresh) continue
                    val x1 = max(0f, flat[base + 2])
                    val y1 = max(0f, flat[base + 3])
                    val x2 = min(srcW.toFloat(), flat[base + 4])
                    val y2 = min(srcH.toFloat(), flat[base + 5])
                    if (x2 - x1 < 2f || y2 - y1 < 2f) continue
                    val name = LABELS.getOrElse(labelId) { "text" }
                    raw.add(
                        labelId to LayoutRegion(
                            type = name,
                            box = OcrBox.of(x1.toInt(), y1.toInt(), x2.toInt(), y2.toInt()),
                            score = score,
                        )
                    )
                }
                // 同类 NMS（IoU > 0.5 去重）
                val sorted = raw.sortedByDescending { it.second.score }
                for ((labelId, region) in sorted) {
                    val dup = regions.any { k ->
                        LABELS.indexOf(k.type) == labelId && iou(k.box, region.box) > 0.5f
                    }
                    if (!dup) regions.add(region)
                }
            }
            regions
        } catch (t: Throwable) {
            Log.w(TAG, "版面分析失败: ${t.message}")
            emptyList()
        }
    }

    /** 分析位图并产出结构化版面结论。 */
    fun analyze(bitmap: Bitmap, scoreThresh: Float = 0.3f): PageLayout {
        val regions = detect(bitmap, scoreThresh)
        if (regions.isEmpty()) return PageLayout.NONE
        return LayoutAnalyzer.fromRegions(regions, bitmap.width, bitmap.height)
    }

    @Synchronized
    override fun close() {
        if (closed) return
        closed = true
        runCatching { session?.close() }
        session = null
        env = null
    }

    private fun iou(a: OcrBox, b: OcrBox): Float {
        val ix1 = maxOf(a.left, b.left)
        val iy1 = maxOf(a.top, b.top)
        val ix2 = minOf(a.right, b.right)
        val iy2 = minOf(a.bottom, b.bottom)
        val inter = (ix2 - ix1).coerceAtLeast(0).toLong() * (iy2 - iy1).coerceAtLeast(0).toLong()
        if (inter <= 0L) return 0f
        val areaA = a.width.toLong() * a.height.toLong()
        val areaB = b.width.toLong() * b.height.toLong()
        return inter.toFloat() / (areaA + areaB - inter).coerceAtLeast(1L).toFloat()
    }

    companion object {
        private const val TAG = "LayoutEngine"
        private const val MODEL_PATH = "models/layout/pp_doclayout_s.onnx"
        private const val INPUT_SIZE = 480
        private val MEAN = floatArrayOf(0.485f, 0.456f, 0.406f)
        private val STD = floatArrayOf(0.229f, 0.224f, 0.225f)

        /** 与模型输出严格对齐，顺序即 labelId。 */
        val LABELS = arrayOf(
            "paragraph_title", "image", "text", "number", "abstract", "content",
            "figure_title", "formula", "table", "table_title", "reference", "doc_title",
            "footnote", "header", "algorithm", "footer", "seal", "chart_title",
            "chart", "formula_number", "header_image", "footer_image", "aside_text"
        )
    }
}
