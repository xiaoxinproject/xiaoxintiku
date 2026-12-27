package com.xiaoxintiku.flutter

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Rect
import java.io.File
import java.nio.FloatBuffer
import java.util.ArrayDeque
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * 原生 Android PP-OCRv6 (ONNX Runtime) 端侧离线推理引擎。
 * 无 OpenCV 依赖：纯 Kotlin 实现图像缩放归一化、DB 概率图阈值化、
 * BFS 连通域、unclip 外扩、阅读顺序排序、行裁剪、H=48 识别与 CTC 解码。
 */
object PpOcrEngine {
    private val env: OrtEnvironment by lazy { OrtEnvironment.getEnvironment() }

    private var cachedDetPath: String? = null
    private var cachedDetSession: OrtSession? = null

    private var cachedRecPath: String? = null
    private var cachedRecSession: OrtSession? = null

    private var cachedDictPath: String? = null
    private var cachedDict: List<String>? = null

    @Synchronized
    private fun getDetSession(detPath: String): OrtSession {
        if (cachedDetPath == detPath && cachedDetSession != null) {
            return cachedDetSession!!
        }
        try {
            cachedDetSession?.close()
        } catch (_: Throwable) {}
        val opts = OrtSession.SessionOptions().apply {
            setIntraOpNumThreads(2)
            setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
        }
        val session = env.createSession(detPath, opts)
        cachedDetPath = detPath
        cachedDetSession = session
        return session
    }

    @Synchronized
    private fun getRecSession(recPath: String): OrtSession {
        if (cachedRecPath == recPath && cachedRecSession != null) {
            return cachedRecSession!!
        }
        try {
            cachedRecSession?.close()
        } catch (_: Throwable) {}
        val opts = OrtSession.SessionOptions().apply {
            setIntraOpNumThreads(2)
            setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
        }
        val session = env.createSession(recPath, opts)
        cachedRecPath = recPath
        cachedRecSession = session
        return session
    }

    /**
     * 优先从 ONNX 模型 metadata 读取字符字典（适配 PP-OCRv6 6906/18710 维），
     * 再回退解析 inference.yml 中的 character_dict YAML 列表或纯文本字典文件。
     */
    @Synchronized
    private fun loadDict(recSession: OrtSession, configPath: String): List<String> {
        val cacheKey = "$configPath::${cachedRecPath ?: ""}"
        if (cachedDictPath == cacheKey && !cachedDict.isNullOrEmpty()) {
            return cachedDict!!
        }

        // 1. 尝试从 ONNX metadata 读取
        try {
            val meta = recSession.metadata?.customMetadata
            if (meta != null) {
                for (key in listOf("character", "character_dict", "dict", "characters")) {
                    val raw = meta[key]
                    if (!raw.isNullOrBlank()) {
                        val lines = raw.split('\n').map { it.trimEnd('\r') }
                        if (lines.size > 100) {
                            cachedDictPath = cacheKey
                            cachedDict = lines
                            return lines
                        }
                    }
                }
            }
        } catch (_: Throwable) {}

        // 2. 从 inference.yml / .txt 读取
        val file = File(configPath)
        if (!file.exists() || !file.canRead()) {
            throw IllegalStateException("找不到 PP-OCRv6 字典配置：$configPath")
        }
        val lines = file.readLines(Charsets.UTF_8)
        val parsed = ArrayList<String>(19000)

        if (configPath.endsWith(".yml", ignoreCase = true) ||
            configPath.endsWith(".yaml", ignoreCase = true)
        ) {
            var inDict = false
            var baseIndent = -1
            for (raw in lines) {
                val trimmed = raw.trim()
                if (!inDict) {
                    if (trimmed.startsWith("character_dict:")) {
                        inDict = true
                        baseIndent = raw.indexOf("character_dict:")
                    }
                    continue
                }
                if (trimmed.isEmpty() || trimmed.startsWith("#")) continue
                val indent = raw.indexOfFirst { !it.isWhitespace() }
                if (indent <= baseIndent && !trimmed.startsWith("-")) {
                    break
                }
                if (trimmed.startsWith("-")) {
                    var item = trimmed.substring(1).trim()
                    if ((item.startsWith("'") && item.endsWith("'") && item.length >= 2) ||
                        (item.startsWith("\"") && item.endsWith("\"") && item.length >= 2)
                    ) {
                        item = item.substring(1, item.length - 1)
                            .replace("''", "'")
                            .replace("\\\"", "\"")
                            .replace("\\\\", "\\")
                    }
                    parsed.add(item)
                }
            }
        }

        // 若不是 YAML 列表（纯文本每行一个字符）
        if (parsed.isEmpty()) {
            for (raw in lines) {
                val ch = raw.trimEnd('\r')
                if (ch.isNotEmpty()) parsed.add(ch)
            }
        }

        if (parsed.isEmpty()) {
            throw IllegalStateException("未能从 $configPath 解析出字符字典")
        }
        cachedDictPath = cacheKey
        cachedDict = parsed
        return parsed
    }

    fun recognize(
        imagePath: String,
        detModelPath: String,
        recModelPath: String,
        configPath: String
    ): String {
        val srcFile = File(imagePath)
        if (!srcFile.exists()) {
            throw IllegalArgumentException("图片不存在：$imagePath")
        }
        val origBitmap = BitmapFactory.decodeFile(imagePath)
            ?: throw IllegalStateException("无法解码图片：$imagePath")

        try {
            val detSession = getDetSession(detModelPath)
            val recSession = getRecSession(recModelPath)
            val dict = loadDict(recSession, configPath)

            val boxes = detectTextBoxes(detSession, origBitmap)
            if (boxes.isEmpty()) {
                return ""
            }

            val results = ArrayList<String>(boxes.size)
            for (rect in boxes) {
                val safeLeft = rect.left.coerceIn(0, origBitmap.width - 1)
                val safeTop = rect.top.coerceIn(0, origBitmap.height - 1)
                val safeW = rect.width().coerceIn(1, origBitmap.width - safeLeft)
                val safeH = rect.height().coerceIn(1, origBitmap.height - safeTop)
                if (safeW < 4 || safeH < 4) continue

                val crop = Bitmap.createBitmap(origBitmap, safeLeft, safeTop, safeW, safeH)
                try {
                    val line = recognizeLine(recSession, crop, dict)
                    if (line.isNotBlank()) {
                        results.add(line)
                    }
                } finally {
                    if (crop !== origBitmap) crop.recycle()
                }
            }
            return results.joinToString("\n").trim()
        } finally {
            origBitmap.recycle()
        }
    }

    private fun detectTextBoxes(detSession: OrtSession, src: Bitmap): List<Rect> {
        val origW = src.width
        val origH = src.height
        val maxSide = 1280f
        var scale = 1f
        val longer = max(origW, origH).toFloat()
        if (longer > maxSide) {
            scale = maxSide / longer
        }
        var targetW = max(32, ((origW * scale) / 32f).roundToInt() * 32)
        var targetH = max(32, ((origH * scale) / 32f).roundToInt() * 32)
        // 避免极端尺寸 OOM
        targetW = min(targetW, 1280)
        targetH = min(targetH, 1280)

        val resized = Bitmap.createScaledBitmap(src, targetW, targetH, true)
        val inputData = FloatArray(3 * targetH * targetW)
        val pixels = IntArray(targetW * targetH)
        resized.getPixels(pixels, 0, targetW, 0, 0, targetW, targetH)
        if (resized !== src) resized.recycle()

        val hw = targetW * targetH
        // ImageNet 均值方差归一化（CHW）
        val meanR = 0.485f
        val meanG = 0.456f
        val meanB = 0.406f
        val stdR = 0.229f
        val stdG = 0.224f
        val stdB = 0.225f
        for (i in 0 until hw) {
            val px = pixels[i]
            val r = ((px shr 16) and 0xFF) / 255f
            val g = ((px shr 8) and 0xFF) / 255f
            val b = (px and 0xFF) / 255f
            inputData[i] = (r - meanR) / stdR
            inputData[hw + i] = (g - meanG) / stdG
            inputData[2 * hw + i] = (b - meanB) / stdB
        }

        val inputName = detSession.inputNames.first()
        val tensor = OnnxTensor.createTensor(
            env,
            FloatBuffer.wrap(inputData),
            longArrayOf(1L, 3L, targetH.toLong(), targetW.toLong())
        )
        val probMap: FloatArray
        val outH: Int
        val outW: Int
        tensor.use { t ->
            detSession.run(mapOf(inputName to t)).use { res ->
                val outTensor = res[0] as OnnxTensor
                val info = outTensor.info.shape
                outH = info[info.size - 2].toInt()
                outW = info[info.size - 1].toInt()
                val fb = outTensor.floatBuffer
                probMap = FloatArray(outH * outW)
                fb.get(probMap, 0, min(probMap.size, fb.remaining()))
            }
        }

        // 二值化 + BFS 连通域提取文本框
        val thresh = 0.22f
        val visited = BooleanArray(outH * outW)
        val scaleX = origW.toFloat() / outW.toFloat()
        val scaleY = origH.toFloat() / outH.toFloat()
        val rawBoxes = ArrayList<Rect>()
        val queue = ArrayDeque<Int>()

        val dx = intArrayOf(1, -1, 0, 0)
        val dy = intArrayOf(0, 0, 1, -1)

        for (y in 0 until outH) {
            for (x in 0 until outW) {
                val startIdx = y * outW + x
                if (visited[startIdx] || probMap[startIdx] < thresh) continue

                visited[startIdx] = true
                queue.clear()
                queue.add(startIdx)

                var minX = x
                var maxX = x
                var minY = y
                var maxY = y
                var area = 0
                var probSum = 0f

                while (queue.isNotEmpty()) {
                    val cur = queue.removeFirst()
                    val cy = cur / outW
                    val cx = cur % outW
                    area++
                    probSum += probMap[cur]
                    if (cx < minX) minX = cx
                    if (cx > maxX) maxX = cx
                    if (cy < minY) minY = cy
                    if (cy > maxY) maxY = cy

                    for (k in 0 until 4) {
                        val nx = cx + dx[k]
                        val ny = cy + dy[k]
                        if (nx in 0 until outW && ny in 0 until outH) {
                            val nIdx = ny * outW + nx
                            if (!visited[nIdx] && probMap[nIdx] >= thresh) {
                                visited[nIdx] = true
                                queue.add(nIdx)
                            }
                        }
                    }
                }

                val bw = maxX - minX + 1
                val bh = maxY - minY + 1
                val meanProb = if (area > 0) probSum / area else 0f
                if (bw < 4 || bh < 4 || area < 12 || meanProb < 0.35f) continue

                // 近似 unclip 外扩（系数 1.4，对应 PP-OCRv6 标准推荐值）
                val perim = 2f * (bw + bh)
                val pad = if (perim > 0f) (area * 1.4f / perim) else 2f
                val ox1 = ((minX - pad) * scaleX).roundToInt().coerceIn(0, origW - 1)
                val oy1 = ((minY - pad) * scaleY).roundToInt().coerceIn(0, origH - 1)
                val ox2 = ((maxX + pad + 1) * scaleX).roundToInt().coerceIn(ox1 + 1, origW)
                val oy2 = ((maxY + pad + 1) * scaleY).roundToInt().coerceIn(oy1 + 1, origH)
                rawBoxes.add(Rect(ox1, oy1, ox2, oy2))
            }
        }

        // 阅读顺序排序：按 y 中心分行，同行按 x 左到右
        rawBoxes.sortWith { a, b ->
            val hRef = max(8, min(a.height(), b.height()) / 2)
            if (kotlin.math.abs(a.centerY() - b.centerY()) > hRef) {
                a.centerY().compareTo(b.centerY())
            } else {
                a.left.compareTo(b.left)
            }
        }
        return rawBoxes
    }

    private fun recognizeLine(
        recSession: OrtSession,
        crop: Bitmap,
        dict: List<String>
    ): String {
        val targetH = 48
        val ratio = crop.width.toFloat() / max(1, crop.height).toFloat()
        val targetW = (targetH * ratio).roundToInt().coerceIn(16, 1280)

        val resized = Bitmap.createScaledBitmap(crop, targetW, targetH, true)
        val pixels = IntArray(targetW * targetH)
        resized.getPixels(pixels, 0, targetW, 0, 0, targetW, targetH)
        if (resized !== crop) resized.recycle()

        val hw = targetW * targetH
        val inputData = FloatArray(3 * hw)
        // Rec 标准归一化：(pixel / 255 - 0.5) / 0.5
        for (i in 0 until hw) {
            val px = pixels[i]
            val r = (((px shr 16) and 0xFF) / 255f - 0.5f) / 0.5f
            val g = (((px shr 8) and 0xFF) / 255f - 0.5f) / 0.5f
            val b = ((px and 0xFF) / 255f - 0.5f) / 0.5f
            inputData[i] = r
            inputData[hw + i] = g
            inputData[2 * hw + i] = b
        }

        val inputName = recSession.inputNames.first()
        val tensor = OnnxTensor.createTensor(
            env,
            FloatBuffer.wrap(inputData),
            longArrayOf(1L, 3L, targetH.toLong(), targetW.toLong())
        )

        val outData: FloatArray
        val steps: Int
        val classes: Int
        tensor.use { t ->
            recSession.run(mapOf(inputName to t)).use { res ->
                val outTensor = res[0] as OnnxTensor
                val shape = outTensor.info.shape
                steps = shape[shape.size - 2].toInt()
                classes = shape[shape.size - 1].toInt()
                val fb = outTensor.floatBuffer
                outData = FloatArray(steps * classes)
                fb.get(outData, 0, min(outData.size, fb.remaining()))
            }
        }

        // Greedy CTC 解码（index 0 为 blank；若最后一个索引为 space 兜底）
        val sb = StringBuilder()
        var prevIdx = -1
        for (t in 0 until steps) {
            val offset = t * classes
            var bestIdx = 0
            var bestVal = outData[offset]
            for (c in 1 until classes) {
                val v = outData[offset + c]
                if (v > bestVal) {
                    bestVal = v
                    bestIdx = c
                }
            }
            if (bestIdx != 0 && bestIdx != prevIdx) {
                val dictIdx = bestIdx - 1
                if (dictIdx in dict.indices) {
                    sb.append(dict[dictIdx])
                } else if (dictIdx == dict.size) {
                    sb.append(' ')
                }
            }
            prevIdx = bestIdx
        }
        return sb.toString().trim()
    }

    @Synchronized
    fun release() {
        try {
            cachedDetSession?.close()
        } catch (_: Throwable) {}
        try {
            cachedRecSession?.close()
        } catch (_: Throwable) {}
        cachedDetSession = null
        cachedRecSession = null
        cachedDetPath = null
        cachedRecPath = null
        cachedDictPath = null
        cachedDict = null
    }
}
