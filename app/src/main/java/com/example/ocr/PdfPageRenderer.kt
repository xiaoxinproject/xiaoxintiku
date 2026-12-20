package com.example.ocr

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 把 PDF 页面渲染成位图，供「扫描件 PDF」回退到本地 OCR 使用。
 *
 * 仅在文字提取失败时调用。逐页渲染 + 回调处理，调用方处理完每页即可回收，
 * 不会因为整本扫描件一次性保留大量位图而 OOM。
 */
object PdfPageRenderer {

    private const val TAG = "PdfPageRenderer"

    /**
     * 最多渲染的页数。扫描件 PDF 往往整本没有文字层，
     * 旧版 10 页的上限会让 10 页以后的题目全部丢失；逐页流式处理内存安全后放宽到 60 页。
     */
    const val MAX_PAGES = 60

    /**
     * 渲染宽度（像素）。
     *
     * **不能直接用 PDF 的原始点数**：A4 页的 page.width 是 595pt（约 72dpi），
     * 直接按原尺寸渲染出来只有 595×842，10pt 正文只剩 8px 高 —— 检测模型几乎必漏，
     * 识别准确率也会断崖式下跌。这里统一按 ~1400px 宽（约 170dpi）渲染，
     * 与参考实现（刷了个题）一致。
     */
    private const val TARGET_WIDTH = 1400
    private const val MAX_HEIGHT = 4000

    /** 一页的渲染结果。 */
    data class RenderedPage(
        val index: Int,
        val pageCount: Int,
        val bitmap: Bitmap,
    )

    /**
     * 逐页渲染 PDF 并交给 [onPage] 处理；每页处理完位图立即回收。
     *
     * @return 实际渲染并处理过的页数；打不开或没有页面时返回 0。
     */
    suspend fun forEachPage(
        context: Context,
        uri: Uri,
        maxPages: Int = MAX_PAGES,
        onPage: suspend (RenderedPage) -> Unit,
    ): Int {
        var descriptor: ParcelFileDescriptor? = null
        var renderer: PdfRenderer? = null
        var rendered = 0

        try {
            descriptor = context.contentResolver.openFileDescriptor(uri, "r")
                ?: run {
                    Log.w(TAG, "无法打开 PDF 文件描述符")
                    return 0
                }
            renderer = PdfRenderer(descriptor)

            val pageCount = renderer.pageCount
            if (pageCount <= 0) return 0

            val limit = minOf(pageCount, maxPages)
            Log.d(TAG, "PDF 共 $pageCount 页，渲染前 $limit 页")

            for (index in 0 until limit) {
                val bitmap = withContext(Dispatchers.IO) {
                    renderer.openPage(index).use { page ->
                        if (page.width <= 0 || page.height <= 0) return@use null
                        // 按目标宽度渲染（不再按 1:1，避免 595pt 低清页面导致 OCR 失败），
                        // 已超过目标宽度的大页或超长页按比例缩小，避免 OOM 与推理开销。
                        val scale = minOf(
                            TARGET_WIDTH.toFloat() / page.width,
                            MAX_HEIGHT.toFloat() / page.height
                        )
                        val width = (page.width * scale).toInt().coerceAtLeast(1)
                        val height = (page.height * scale).toInt().coerceAtLeast(1)
                        Log.d(TAG, "第 ${index + 1} 页: ${page.width}x${page.height}pt -> ${width}x${height}px")

                        // 用 ARGB_8888 保证文字边缘清晰（RGB_565 会导致细笔画锯齿影响识别）；
                        // 先铺白底，否则透明区域会被 OCR 当成黑色块
                        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                        bmp.eraseColor(Color.WHITE)
                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        bmp
                    }
                } ?: continue
                rendered++
                try {
                    onPage(RenderedPage(index, pageCount, bitmap))
                } finally {
                    runCatching { bitmap.recycle() }
                }
            }
        } catch (t: Throwable) {
            // 加密 PDF、损坏文件、或 PdfRenderer 不支持的情况
            Log.e(TAG, "PDF 渲染失败：${t.message}", t)
        } finally {
            runCatching { renderer?.close() }
            runCatching { descriptor?.close() }
        }

        return rendered
    }
}
